package me.SuperRonanCraft.BetterRTP.references.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.player.playerdata.PlayerData;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.LimitUsage;

public class DatabasePlayers extends SQLite {

    private static final String LIMIT_TABLE = "__BetterRTP_RtpLimitEvents";
    private static final String LIMIT_LEGACY_TABLE = "__BetterRTP_RtpLimitLegacy";
    private boolean limitSchemaReady;

    public DatabasePlayers() {
        super(DATABASE_TYPE.PLAYERS);
    }

    @Override
    public List<String> getTables() {
        List<String> list = new ArrayList<>();
        list.add("Players");
        return list;
    }

    public enum COLUMNS {
        UUID("uuid", "varchar(32) PRIMARY KEY"),
        COUNT("count", "long"),
        LAST_COOLDOWN_DATE("last_rtp_date", "long"),
        ;

        public final String name;
        public final String type;

        COLUMNS(String name, String type) {
            this.name = name;
            this.type = type;
        }
    }

    /** Immutable persistence values; never retains a Bukkit player/session. */
    public static final class Snapshot {
        public final UUID uuid;
        public final int count;
        public final long cooldown;
        public final Map<String, LimitUsage> usage;

        public Snapshot(UUID uuid, int count, long cooldown) {
            this(uuid, count, cooldown, Collections.emptyMap());
        }

        public Snapshot(UUID uuid, int count, long cooldown, Map<String, LimitUsage> usage) {
            this.uuid = uuid;
            this.count = count;
            this.cooldown = cooldown;
            this.usage = Collections.unmodifiableMap(new HashMap<>(usage));
        }

        public static Snapshot capture(PlayerData data) {
            return new Snapshot(data.player.getUniqueId(), data.getRtpCount(), data.getGlobalCooldown(), data.getLimitUsage());
        }
    }

    @Override
    protected synchronized void initializeSchema(Connection conn) throws SQLException {
        limitSchemaReady = false;
        ensureLimits(conn);
    }

    private synchronized void ensureLimits(Connection conn) throws SQLException {
        if (limitSchemaReady) return;
        try (Statement statement = conn.createStatement()) {
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + quoteIdentifier(LIMIT_TABLE)
                    + " (id INTEGER PRIMARY KEY, uuid TEXT NOT NULL, world TEXT NOT NULL, used_at BIGINT NOT NULL)");
            // Keep pre-upgrade usage separate from the independently recorded statistics.
            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + quoteIdentifier(LIMIT_LEGACY_TABLE)
                    + " (uuid TEXT PRIMARY KEY, count BIGINT NOT NULL)");
            statement.executeUpdate("CREATE INDEX IF NOT EXISTS " + quoteIdentifier(LIMIT_TABLE + "_player_time")
                    + " ON " + quoteIdentifier(LIMIT_TABLE) + " (uuid, used_at)");
            statement.executeUpdate("CREATE INDEX IF NOT EXISTS " + quoteIdentifier(LIMIT_TABLE + "_player_world")
                    + " ON " + quoteIdentifier(LIMIT_TABLE) + " (uuid, world)");
        }
        limitSchemaReady = true;
    }

    private Connection connection() throws SQLException {
        Connection conn = getSQLConnection();
        if (conn == null) throw new SQLException("SQLite connection unavailable");
        try {
            // Compatibility for callers/tests using the DAO directly before load().
            ensureLimits(conn);
            return conn;
        } catch (SQLException | RuntimeException ex) {
            try { conn.close(); }
            catch (SQLException closeError) { ex.addSuppressed(closeError); }
            throw ex;
        }
    }

    private Snapshot read(Connection conn, UUID uuid, long now, long period) throws SQLException {
        int count = 0;
        long cooldown = 0;
        String id = uuid.toString();
        try (PreparedStatement ps = conn.prepareStatement("SELECT count, last_rtp_date FROM "
                + quoteIdentifier("Players") + " WHERE uuid = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    count = Math.toIntExact(rs.getLong(COLUMNS.COUNT.name));
                    cooldown = rs.getLong(COLUMNS.LAST_COOLDOWN_DATE.name);
                }
            }
        }
        Map<String, Long> totals = new HashMap<>();
        try (PreparedStatement ps = conn.prepareStatement("SELECT world, COUNT(*) AS total FROM "
                + quoteIdentifier(LIMIT_TABLE) + " WHERE uuid = ? GROUP BY world")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) totals.put(rs.getString("world"), rs.getLong("total"));
            }
        }
        long eventTotal = 0;
        for (long total : totals.values()) eventTotal += total;
        // Before the first reset, the difference between lifetime statistics and
        // recorded events is the legacy (pre-event-tracking) global quota.
        long legacy = Math.max(0L, (long) count - eventTotal);
        try (PreparedStatement ps = conn.prepareStatement("SELECT count FROM "
                + quoteIdentifier(LIMIT_LEGACY_TABLE) + " WHERE uuid = ?")) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) legacy = rs.getLong("count");
            }
        }
        totals.put(LimitUsage.GLOBAL, legacy + eventTotal);
        Map<String, List<Long>> times = new HashMap<>();
        if (period > 0) {
            try (PreparedStatement ps = conn.prepareStatement("SELECT world, used_at FROM "
                    + quoteIdentifier(LIMIT_TABLE) + " WHERE uuid = ? AND used_at > ?")) {
                ps.setString(1, id);
                ps.setLong(2, now - period);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        long time = rs.getLong("used_at");
                        times.computeIfAbsent(rs.getString("world"), key -> new ArrayList<>()).add(time);
                        times.computeIfAbsent(LimitUsage.GLOBAL, key -> new ArrayList<>()).add(time);
                    }
                }
            }
        }
        Map<String, LimitUsage> usage = new HashMap<>();
        for (Map.Entry<String, Long> entry : totals.entrySet())
            usage.put(entry.getKey(), new LimitUsage(entry.getValue(),
                    times.getOrDefault(entry.getKey(), Collections.emptyList())));
        return new Snapshot(uuid, count, cooldown, usage);
    }

    private void write(Connection conn, Snapshot data) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("INSERT OR REPLACE INTO " + quoteIdentifier("Players")
                + " (uuid, count, last_rtp_date) VALUES (?, ?, ?)")) {
            ps.setString(1, data.uuid.toString());
            ps.setInt(2, data.count);
            ps.setLong(3, data.cooldown);
            ps.executeUpdate();
        }
    }

    /** Existing API: load into this session only while it is still current. */
    public void setupData(PlayerData data) {
        if (data == null) return;
        final long revision;
        synchronized (data) {
            revision = data.limitRevision;
        }
        Snapshot stored = loadData(data.player.getUniqueId());
        if (stored != null)
            BetterRTP.getInstance().getPlayerDataManager().applyIfCurrent(data, current -> {
                synchronized (current) {
                    if (revision != current.limitRevision) return;
                    current.setRtpCount(stored.count);
                    current.setGlobalCooldown(stored.cooldown);
                    current.getLimitUsage().clear();
                    current.getLimitUsage().putAll(stored.usage);
                }
            });
    }

    /** Returns an empty snapshot for a new player, null only on a storage failure. */
    public Snapshot loadData(UUID uuid) {
        return loadData(uuid, 0);
    }

    public Snapshot loadData(UUID uuid, long period) {
        try {
            return SQLiteExecutor.EXECUTOR.submit(() -> {
                try (Connection conn = connection()) {
                    return read(conn, uuid, System.currentTimeMillis(), period);
                }
            }).get();
        } catch (Exception ex) {
            BetterRTP.getInstance().getLogger().log(Level.SEVERE, Errors.sqlConnectionExecute(), ex);
            return null;
        }
    }

    /** Compatibility entry point: capture before deferring database work. */
    public void setData(PlayerData data) {
        if (data != null) setData(Snapshot.capture(data));
    }

    public void setData(Snapshot data) {
        SQLiteExecutor.EXECUTOR.submit(() -> {
            try (Connection conn = connection()) {
                conn.setAutoCommit(false);
                freezeLegacy(conn, data.uuid.toString());
                write(conn, data);
                conn.commit();
            } catch (SQLException ex) {
                BetterRTP.getInstance().getLogger().log(Level.SEVERE, Errors.sqlConnectionExecute(), ex);
            }
        });
    }

    /** Reset only the cooldown timestamp, never the lifetime count or active quota. */
    public void clearCooldown(UUID uuid) {
        SQLiteExecutor.EXECUTOR.submit(() -> {
            String sql = "UPDATE " + quoteIdentifier("Players") + " SET last_rtp_date = 0 WHERE uuid = ?";
            sqlUpdate(sql, Collections.singletonList(uuid.toString()));
        });
    }

    public void clearWorldCooldown(UUID uuid, String world) {
        SQLiteExecutor.EXECUTOR.submit(() ->
                sqlUpdate("DELETE FROM " + quoteIdentifier(world) + " WHERE uuid = ?", Collections.singletonList(uuid.toString())));
    }

    /**
     * Reset usage history only. A null world resets all scopes, including any
     * legacy lifetime allowance. Never change Players.count or cooldown dates.
     */
    public CompletableFuture<Snapshot> resetLimit(UUID uuid, String world, long period) {
        CompletableFuture<Snapshot> result = new CompletableFuture<>();
        SQLiteExecutor.EXECUTOR.submit(() -> {
            try (Connection conn = connection()) {
                conn.setAutoCommit(false);
                try {
                    String id = uuid.toString();
                    if (world == null) {
                        // The legacy lifetime allowance is also cleared on a full reset.
                        try (PreparedStatement ps = conn.prepareStatement("INSERT OR REPLACE INTO "
                                + quoteIdentifier(LIMIT_LEGACY_TABLE) + " (uuid, count) VALUES (?, 0)")) {
                            ps.setString(1, id);
                            ps.executeUpdate();
                        }
                    } else {
                        freezeLegacy(conn, id);
                    }
                    String sql = "DELETE FROM " + quoteIdentifier(LIMIT_TABLE) + " WHERE uuid = ?"
                            + (world == null ? "" : " AND world = ?");
                    try (PreparedStatement ps = conn.prepareStatement(sql)) {
                        ps.setString(1, id);
                        if (world != null) ps.setString(2, world);
                        ps.executeUpdate();
                    }
                    Snapshot updated = read(conn, uuid, System.currentTimeMillis(), period);
                    conn.commit();
                    result.complete(updated);
                } catch (Exception ex) {
                    conn.rollback();
                    throw ex;
                }
            } catch (Exception ex) {
                BetterRTP.getInstance().getLogger().log(Level.SEVERE, "Could not reset RTP usage limit", ex);
                result.completeExceptionally(ex);
            }
        });
        return result;
    }

    private void freezeLegacy(Connection conn, String id) throws SQLException {
        // Once the lifetime statistic and quota can diverge, the original legacy
        // contribution must be fixed before any increment or world reset.
        try (PreparedStatement ps = conn.prepareStatement("INSERT OR IGNORE INTO "
                + quoteIdentifier(LIMIT_LEGACY_TABLE) + " (uuid, count) SELECT ?, MAX(0,"
                + " COALESCE((SELECT count FROM " + quoteIdentifier("Players") + " WHERE uuid = ?), 0)"
                + " - (SELECT COUNT(*) FROM " + quoteIdentifier(LIMIT_TABLE) + " WHERE uuid = ?))"
                + " WHERE NOT EXISTS (SELECT 1 FROM " + quoteIdentifier(LIMIT_LEGACY_TABLE) + " WHERE uuid = ?)")) {
            ps.setString(1, id);
            ps.setString(2, id);
            ps.setString(3, id);
            ps.setString(4, id);
            ps.executeUpdate();
        }
    }

    /**
     * Increment from persisted values, not a potentially outdated session snapshot.
     * The single SQLite executor orders successful writes and reconnect reads.
     */
    public CompletableFuture<Snapshot> recordSuccessful(UUID uuid, String world, long time, long period,
                                                       boolean perWorldCooldown, boolean recordCooldown, boolean recordLimit) {
        if (!recordCooldown && !recordLimit) return CompletableFuture.completedFuture(null);
        CompletableFuture<Snapshot> result = new CompletableFuture<>();
        SQLiteExecutor.EXECUTOR.submit(() -> {
            try (Connection conn = connection()) {
                conn.setAutoCommit(false);
                try {
                    try (PreparedStatement ps = conn.prepareStatement("INSERT OR IGNORE INTO "
                            + quoteIdentifier("Players") + " (uuid, count, last_rtp_date) VALUES (?, 0, 0)")) {
                        ps.setString(1, uuid.toString());
                        ps.executeUpdate();
                    }
                    freezeLegacy(conn, uuid.toString());
                    try (PreparedStatement ps = conn.prepareStatement("UPDATE " + quoteIdentifier("Players")
                            + " SET count = CASE WHEN count < 2147483647 THEN count + 1 ELSE count END,"
                            + " last_rtp_date = CASE WHEN ? = 1 THEN ? ELSE last_rtp_date END WHERE uuid = ?")) {
                        ps.setInt(1, recordCooldown ? 1 : 0);
                        ps.setLong(2, time);
                        ps.setString(3, uuid.toString());
                        ps.executeUpdate();
                    }
                    if (recordLimit) {
                        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO " + quoteIdentifier(LIMIT_TABLE)
                                + " (uuid, world, used_at) VALUES (?, ?, ?)")) {
                            ps.setString(1, uuid.toString());
                            ps.setString(2, world);
                            ps.setLong(3, time);
                            ps.executeUpdate();
                        }
                    }
                    if (recordCooldown && perWorldCooldown) {
                        String table = quoteIdentifier(world);
                        try (Statement statement = conn.createStatement()) {
                            statement.executeUpdate("CREATE TABLE IF NOT EXISTS " + table + " (uuid varchar(32) PRIMARY KEY, date long)");
                        }
                        try (PreparedStatement ps = conn.prepareStatement("INSERT OR REPLACE INTO " + table + " (uuid, date) VALUES (?, ?)")) {
                            ps.setString(1, uuid.toString());
                            ps.setLong(2, time);
                            ps.executeUpdate();
                        }
                    }
                    Snapshot updated = read(conn, uuid, time, period);
                    conn.commit();
                    result.complete(updated);
                } catch (Exception ex) {
                    conn.rollback();
                    throw ex;
                }
            } catch (Exception ex) {
                BetterRTP.getInstance().getLogger().log(Level.SEVERE, "Could not save successful RTP usage", ex);
                result.completeExceptionally(ex);
            }
        });
        return result;
    }
}
