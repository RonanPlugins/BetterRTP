package me.SuperRonanCraft.BetterRTP.references.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Authoritative remote cooldowns. All mutations lock the same player row in a short transaction.
 * A tokenized, expiring reservation bridges the asynchronous Minecraft teleport without keeping
 * a database connection/transaction open across server ticks.
 */
public final class SharedCooldownStore {
    static final long LEASE_MILLIS = TimeUnit.MINUTES.toMillis(5);
    private static final String NOW = "CAST(UNIX_TIMESTAMP(CURRENT_TIMESTAMP(3)) * 1000 AS SIGNED)";
    private final DatabaseHandler handler;
    private final DatabaseStorage storage;
    private final String players, cooldowns;

    SharedCooldownStore(DatabaseHandler handler, DatabaseStorage storage) {
        this.handler = handler;
        this.storage = storage;
        players = storage.dialect.quote(storage.tableName(SQLite.DATABASE_TYPE.PLAYERS, "Players"));
        cooldowns = storage.dialect.quote(storage.tableName(SQLite.DATABASE_TYPE.COOLDOWN, "Cooldowns"));
    }

    /** Immutable configuration/identity, captured on the player's scheduler. */
    public static final class Request {
        public final UUID uuid;
        public final String world;
        public final boolean perWorld, check, apply;
        public final long durationSeconds;
        public final int lockAfter;

        public Request(UUID uuid, String world, boolean perWorld, boolean check, boolean apply, long durationSeconds, int lockAfter) {
            this.uuid = uuid;
            this.world = world;
            this.perWorld = perWorld;
            this.check = check;
            this.apply = apply;
            this.durationSeconds = Math.max(0, durationSeconds);
            this.lockAfter = lockAfter;
        }
    }

    public enum Status { ALLOWED, COOLDOWN, LOCKED, BUSY }

    public static final class State {
        public final int count;
        public final long globalTime, worldTime, now;
        final String token;
        final long claimUntil;

        State(int count, long globalTime, long worldTime, long now, String token, long claimUntil) {
            this.count = count;
            this.globalTime = globalTime;
            this.worldTime = worldTime;
            this.now = now;
            this.token = token;
            this.claimUntil = claimUntil;
        }
    }

    public static final class Decision {
        public final Status status;
        public final long remainingMillis;
        public final State state;
        public final Lease lease;

        Decision(Status status, long remainingMillis, State state, Lease lease) {
            this.status = status;
            this.remainingMillis = remainingMillis;
            this.state = state;
            this.lease = lease;
        }

        public boolean allowed() { return status == Status.ALLOWED; }
    }

    /** Evaluate against database-clock time, not the clocks of individual Minecraft servers. */
    static Decision evaluate(Request request, State state) {
        if (state.token != null && state.claimUntil > state.now)
            return new Decision(Status.BUSY, state.claimUntil - state.now, state, null);
        if (!request.check) return new Decision(Status.ALLOWED, 0, state, null);
        if (request.lockAfter > 0 && state.count >= request.lockAfter)
            return new Decision(Status.LOCKED, -1, state, null);
        long stamp = request.perWorld ? state.worldTime : state.globalTime;
        long duration = Math.min(request.durationSeconds, Long.MAX_VALUE / 1000L) * 1000L;
        long elapsed = Math.max(0, state.now - stamp);
        long remaining = stamp > 0 ? Math.max(0, duration - elapsed) : 0;
        return new Decision(remaining > 0 ? Status.COOLDOWN : Status.ALLOWED, remaining, state, null);
    }

    public CompletableFuture<Decision> check(Request request) {
        return async(() -> {
            requireReady();
            try (Connection conn = storage.connect()) {
                return evaluate(request, read(conn, request));
            }
        });
    }

    /** Recheck under the row lock immediately before issuing the real teleport. */
    public CompletableFuture<Decision> reserve(Request request) {
        return async(() -> {
            requireReady();
            return transaction(conn -> {
                lockPlayer(conn, request.uuid);
                State state = read(conn, request);
                Decision decision = evaluate(request, state);
                if (!decision.allowed()) return decision;
                String token = UUID.randomUUID().toString();
                try (PreparedStatement ps = conn.prepareStatement("UPDATE " + players
                        + " SET claim_token = ?, claim_until = ? WHERE uuid = ?")) {
                    ps.setString(1, token);
                    ps.setLong(2, state.now + LEASE_MILLIS);
                    ps.setString(3, request.uuid.toString());
                    ps.executeUpdate();
                }
                return new Decision(Status.ALLOWED, 0, state, new Lease(this, request, token));
            });
        });
    }

    /** Lease cleanup is idempotent; a retired entity cannot release a teleport already dispatched. */
    public static final class Lease {
        private final SharedCooldownStore store;
        private final Request request;
        private final String token;
        private final AtomicInteger phase = new AtomicInteger(); // 0 reserved, 1 dispatched, 2 finished
        private final long created = System.nanoTime();

        Lease(SharedCooldownStore store, Request request, String token) {
            this.store = store;
            this.request = request;
            this.token = token;
        }

        public boolean beginTeleport() {
            if (System.nanoTime() - created >= TimeUnit.MILLISECONDS.toNanos(LEASE_MILLIS)) {
                cancelBeforeTeleport();
                return false;
            }
            return phase.compareAndSet(0, 1);
        }

        public void cancelBeforeTeleport() {
            if (phase.compareAndSet(0, 2))
                store.finish(request, token, false).whenComplete((state, error) -> logAsync("Could not release shared cooldown reservation.", error));
        }

        public CompletableFuture<State> complete(boolean teleported) {
            if (!phase.compareAndSet(1, 2)) return CompletableFuture.completedFuture(null);
            return store.finish(request, token, teleported && request.apply);
        }
    }

    private CompletableFuture<State> finish(Request request, String token, boolean apply) {
        return async(() -> transaction(conn -> {
            lockPlayer(conn, request.uuid);
            State state = read(conn, request);
            if (!token.equals(state.token)) {
                // An expired lease may already belong to a different server. Never touch it.
                if (apply) throw new SQLException("Shared cooldown reservation was lost before the successful teleport could be recorded.");
                return null;
            }
            if (apply) record(conn, request, state.now);
            try (PreparedStatement ps = conn.prepareStatement("UPDATE " + players
                    + " SET claim_token = NULL, claim_until = 0 WHERE uuid = ? AND claim_token = ?")) {
                ps.setString(1, request.uuid.toString());
                ps.setString(2, token);
                ps.executeUpdate();
            }
            return read(conn, request);
        }));
    }

    /** Existing API callers (e.g. Addons' party teleports) may explicitly record a cooldown.
     * Apply an atomic increment rather than replacing a possibly stale session snapshot. */
    public CompletableFuture<State> recordExternal(Request request) {
        return async(() -> {
            requireReady();
            return transaction(conn -> {
                lockPlayer(conn, request.uuid);
                State state = read(conn, request);
                record(conn, request, state.now);
                return read(conn, request);
            });
        });
    }

    /** Explicit resets preserve LockAfter counts and any in-flight reservation. */
    public CompletableFuture<State> reset(UUID uuid, String world, boolean perWorld) {
        Request request = new Request(uuid, world, perWorld, false, false, 0, 0);
        CompletableFuture<State> result = async(() -> {
            requireReady();
            return transaction(conn -> {
                lockPlayer(conn, uuid);
                String sql = perWorld ? "DELETE FROM " + cooldowns + " WHERE uuid = ? AND world = ?"
                        : "UPDATE " + players + " SET last_rtp_date = 0 WHERE uuid = ?";
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setString(1, uuid.toString());
                    if (perWorld) ps.setString(2, world);
                    ps.executeUpdate();
                }
                return read(conn, request);
            });
        });
        result.whenComplete((state, error) -> logAsync("Could not reset shared cooldown.", error));
        return result;
    }

    void setWorldCooldown(UUID uuid, String world, long time) {
        async(() -> {
            requireReady();
            return transaction(conn -> {
                lockPlayer(conn, uuid);
                writeWorld(conn, uuid, world, time);
                return null;
            });
        }).whenComplete((state, error) -> logAsync("Could not save shared world cooldown.", error));
    }

    private void requireReady() throws SQLException {
        if (!handler.getDatabasePlayers().isLoaded() || !handler.getDatabaseCooldowns().isLoaded())
            throw new SQLException("Shared cooldown database is not ready.");
    }

    /** The INSERT/duplicate UPDATE obtains an exclusive InnoDB row lock even for first-time players.
     * All mutations acquire that lock before reading/writing the world cooldown. */
    private void lockPlayer(Connection conn, UUID uuid) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO " + players
                + " (uuid, `count`, last_rtp_date) VALUES (?, 0, 0) ON DUPLICATE KEY UPDATE uuid = uuid")) {
            ps.setString(1, uuid.toString());
            ps.executeUpdate();
        }
    }

    private State read(Connection conn, Request request) throws SQLException {
        // One consistent read of the global and requested-world values, including DB time.
        String sql = "SELECT COALESCE(p.`count`, 0) AS rtp_count, COALESCE(p.last_rtp_date, 0) AS global_time, "
                + "COALESCE(w.`date`, 0) AS world_time, p.claim_token, COALESCE(p.claim_until, 0) AS claim_until, "
                + NOW + " AS now_ms FROM (SELECT 1 AS singleton) AS requested LEFT JOIN "
                + players + " p ON p.uuid = ? LEFT JOIN " + cooldowns
                + " w ON w.uuid = ? AND w.world = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, request.uuid.toString());
            ps.setString(2, request.uuid.toString());
            ps.setString(3, request.world);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("No shared cooldown state returned.");
                int count = (int) Math.min(Integer.MAX_VALUE, Math.max(0, rs.getLong("rtp_count")));
                return new State(count, rs.getLong("global_time"), rs.getLong("world_time"), rs.getLong("now_ms"),
                        rs.getString("claim_token"), rs.getLong("claim_until"));
            }
        }
    }

    private void record(Connection conn, Request request, long timestamp) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE " + players
                + " SET `count` = LEAST(COALESCE(`count`, 0) + 1, 2147483647), last_rtp_date = ? WHERE uuid = ?")) {
            ps.setLong(1, timestamp);
            ps.setString(2, request.uuid.toString());
            ps.executeUpdate();
        }
        if (request.perWorld) writeWorld(conn, request.uuid, request.world, timestamp);
    }

    private void writeWorld(Connection conn, UUID uuid, String world, long timestamp) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO " + cooldowns
                + " (uuid, world, `date`) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE `date` = ?")) {
            ps.setString(1, uuid.toString());
            ps.setString(2, world);
            ps.setLong(3, timestamp);
            ps.setLong(4, timestamp);
            ps.executeUpdate();
        }
    }

    private interface SQLTask<T> { T run() throws SQLException; }
    private interface Transaction<T> { T run(Connection conn) throws SQLException; }

    private <T> CompletableFuture<T> async(SQLTask<T> work) {
        return CompletableFuture.supplyAsync(() -> {
            try { return work.run(); }
            catch (SQLException ex) { throw new CompletionException(ex); }
        }, SQLiteExecutor.EXECUTOR);
    }

    private <T> T transaction(Transaction<T> work) throws SQLException {
        try (Connection conn = storage.connect()) {
            conn.setAutoCommit(false);
            try {
                T result = work.run(conn);
                conn.commit();
                return result;
            } catch (SQLException | RuntimeException ex) {
                try { conn.rollback(); } catch (SQLException rollback) { ex.addSuppressed(rollback); }
                throw ex;
            }
        }
    }

    public static void logAsync(String message, Throwable error) {
        if (error == null) return;
        while (error instanceof CompletionException && error.getCause() != null) error = error.getCause();
        SQLite.logFailure(message, error);
    }
}
