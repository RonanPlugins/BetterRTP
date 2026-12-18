package me.SuperRonanCraft.BetterRTP.references.rtpinfo;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;

import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.database.DatabaseCooldowns;
import me.SuperRonanCraft.BetterRTP.references.database.DatabaseHandler;
import me.SuperRonanCraft.BetterRTP.references.database.DatabasePlayers;
import me.SuperRonanCraft.BetterRTP.references.file.FileOther;
import me.SuperRonanCraft.BetterRTP.references.player.HelperPlayer;
import me.SuperRonanCraft.BetterRTP.references.player.playerdata.PlayerData;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;

public class CooldownHandler {

    @Getter volatile boolean enabled, loaded, cooldownByWorld;
    @Getter private int defaultCooldownTime; //Global Cooldown timer
    private volatile long limitAmount, limitPeriod;
    private volatile boolean limitEnabled, limitPerWorld;
    // Short critical sections order submissions and completions with quota resets.
    // No SQLite I/O runs while holding the handler lock.
    private final Map<UUID, Integer> pendingWrites = new ConcurrentHashMap<>();

    public boolean isLimitEnabled() {
        return limitEnabled;
    }

    public boolean isLimitPerWorld() {
        return limitPerWorld;
    }

    public void load() {
        FileOther.FILETYPE config = FileOther.FILETYPE.CONFIG;
        enabled = config.getBoolean("Settings.Cooldown.Enabled");

        loaded = false;
        // Admins may reset existing history even while cooldowns are disabled.
        limitEnabled = config.getBoolean("Settings.Limit.Enabled");
        limitAmount = Math.max(0L, config.getLong("Settings.Limit.Amount"));
        long seconds = Math.max(0L, config.getLong("Settings.Limit.Time"));
        limitPeriod = Math.min(seconds, Long.MAX_VALUE / 1000L) * 1000L;
        limitPerWorld = config.getBoolean("Settings.Limit.PerWorld");
        cooldownByWorld = enabled && config.getBoolean("Settings.Cooldown.PerWorld");
        if (enabled) {
            defaultCooldownTime = config.getInt("Settings.Cooldown.Time");
            BetterRTP.debug("Cooldown = " + defaultCooldownTime);
        }
        queueDownload();
    }

    private void queueDownload() {
        AsyncHandler.asyncLater(() -> {
            if (cooldownByWorld && !DatabaseHandler.getCooldowns().isLoaded()) {
               queueDownload();
               return;
            }
            if (!DatabaseHandler.getPlayers().isLoaded()) {
               queueDownload();
               return;
            }
            //Load any online players cooldowns (mostly after a reload)
            for (Player p : Bukkit.getOnlinePlayers())
                loadPlayer(p);
            loaded = true;
        }, 10L);
    }

    /** API used by Addons: record a completed RTP. */
    public void add(Player player, World world) {
        if (player == null || world == null || getData(player) == null) return;
        recordSuccessful(player.getUniqueId(), world,
                enabled && !PermissionNode.BYPASS_COOLDOWN.check(player),
                limitEnabled && !PermissionNode.BYPASS_LIMIT.check(player));
    }

    /**
     * Called when a dispatched teleport actually succeeds, even if its player session retired.
     * The database increment is based on persisted data, not a stale disconnect snapshot.
     */
    public CompletableFuture<DatabasePlayers.Snapshot> recordSuccessful(UUID uuid, World world) {
        return recordSuccessful(uuid, world, enabled, limitEnabled);
    }

    public synchronized CompletableFuture<DatabasePlayers.Snapshot> recordSuccessful(
            UUID uuid, World world, boolean recordCooldown, boolean recordLimit) {
        if ((!recordCooldown && !recordLimit) || world == null) return CompletableFuture.completedFuture(null);
        final long now = System.currentTimeMillis();
        final long period = limitPeriod;
        final boolean byWorld = cooldownByWorld;
        final String worldName = world.getName();
        beginWrite(uuid);
        PlayerData session = BetterRTP.getInstance().getPlayerDataManager().getData(uuid);
        final java.util.concurrent.atomic.AtomicBoolean applied = new java.util.concurrent.atomic.AtomicBoolean();
        if (session != null) {
            BetterRTP.getInstance().getPlayerDataManager().applyIfCurrent(session, current -> {
                synchronized (current) {
                    if (current.cooldownsLoaded) {
                        applied.set(true);
                        if (current.getRtpCount() != Integer.MAX_VALUE)
                            current.setRtpCount(current.getRtpCount() + 1);
                        if (recordCooldown) {
                            current.setGlobalCooldown(now);
                            if (byWorld)
                                current.getCooldowns().put(world, new CooldownData(uuid, now));
                        }
                    }
                }
            });
        }
        try {
            return DatabaseHandler.getPlayers().recordSuccessful(uuid, worldName, now, period, byWorld, recordCooldown, recordLimit)
                    .whenComplete((stored, error) -> {
                        synchronized (this) {
                            try {
                                PlayerData latest = BetterRTP.getInstance().getPlayerDataManager().getData(uuid);
                                if (latest != null)
                                    BetterRTP.getInstance().getPlayerDataManager().applyIfCurrent(latest, current -> {
                                        synchronized (current) {
                                            if (error == null) {
                                                // The single DB executor commits records and resets in order.
                                                // Replace, rather than merge, so deleted scopes never return.
                                                applyUsage(current, stored);
                                                if ((latest != session || !applied.get())
                                                        && stored.count >= current.getRtpCount()) {
                                                    current.setRtpCount(stored.count);
                                                    if (recordCooldown) {
                                                        current.setGlobalCooldown(stored.cooldown);
                                                        if (byWorld)
                                                            current.getCooldowns().put(world, new CooldownData(uuid, now));
                                                    }
                                                }
                                            } else if (recordLimit && current.cooldownsLoaded) {
                                                // Preserve the failed write in this live session if possible.
                                                Map<String, LimitUsage> usage = current.getLimitUsage();
                                                usage.compute(LimitUsage.GLOBAL, (key, value) -> (value == null ? LimitUsage.EMPTY : value).record(now, period));
                                                usage.compute(worldName, (key, value) -> (value == null ? LimitUsage.EMPTY : value).record(now, period));
                                            }
                                        }
                                    });
                            } finally {
                                finishWrite(uuid);
                            }
                        }
                    });
        } catch (RuntimeException ex) {
            finishWrite(uuid);
            throw ex;
        }
    }

    /** Null world resets all usage scopes; ordinary cooldowns and statistics are untouched. */
    public synchronized CompletableFuture<DatabasePlayers.Snapshot> resetLimit(UUID uuid, String world) {
        if (!DatabaseHandler.getPlayers().isLoaded()
                || (world != null && !limitPerWorld)) {
            CompletableFuture<DatabasePlayers.Snapshot> failed = new CompletableFuture<>();
            failed.completeExceptionally(new IllegalStateException("RTP limit storage or scope unavailable"));
            return failed;
        }
        beginWrite(uuid);
        try {
            return DatabaseHandler.getPlayers().resetLimit(uuid, world, limitPeriod)
                    .whenComplete((stored, error) -> {
                        synchronized (this) {
                            try {
                                if (error == null) {
                                    PlayerData latest = BetterRTP.getInstance().getPlayerDataManager().getData(uuid);
                                    if (latest != null)
                                        BetterRTP.getInstance().getPlayerDataManager().applyIfCurrent(latest, current -> {
                                            synchronized (current) {
                                                applyUsage(current, stored);
                                            }
                                        });
                                }
                            } finally {
                                finishWrite(uuid);
                            }
                        }
                    });
        } catch (RuntimeException ex) {
            finishWrite(uuid);
            throw ex;
        }
    }

    private void beginWrite(UUID uuid) {
        pendingWrites.merge(uuid, 1, Integer::sum);
        PlayerData session = BetterRTP.getInstance().getPlayerDataManager().getData(uuid);
        if (session != null)
            BetterRTP.getInstance().getPlayerDataManager().applyIfCurrent(session, current -> {
                synchronized (current) {
                    current.limitRevision++;
                }
            });
    }

    private void finishWrite(UUID uuid) {
        pendingWrites.computeIfPresent(uuid, (id, count) -> count == 1 ? null : count - 1);
    }

    private void applyUsage(PlayerData current, DatabasePlayers.Snapshot stored) {
        current.getLimitUsage().clear();
        current.getLimitUsage().putAll(stored.usage);
    }

    @Nullable
    public CooldownData get(Player p, World world) {
        PlayerData data = getData(p);
        if (!enabled || data == null) return null;
        if (cooldownByWorld) {
            Map<World, CooldownData> cooldownData = data.getCooldowns();
            return cooldownData.getOrDefault(world, null);
        } else if (data.getGlobalCooldown() > 0) {
            return new CooldownData(p.getUniqueId(), data.getGlobalCooldown());
        }
        return null;
    }

    public long timeLeft(CommandSender sendi, CooldownData data, WorldPlayer pWorld) {
        long cooldown = data.getTime();
        long timeLeft = ((cooldown / 1000) + pWorld.getCooldown()) - (System.currentTimeMillis() / 1000);
        return timeLeft * 1000L;
    }

    /** Compatibility API: the player's current world is used in per-world mode. */
    public boolean locked(Player player) {
        return player != null && limitWait(player, player.getWorld()) != 0;
    }

    public boolean locked(Player player, World world) {
        return limitWait(player, world) != 0;
    }

    /** Remaining quota wait, or -1 for a lifetime lock. Does not modify cooldown state. */
    public long limitWait(Player player, World world) {
        if (!limitEnabled || world == null || player == null || PermissionNode.BYPASS_LIMIT.check(player)) return 0;
        PlayerData data = getData(player);
        if (data == null) return 0;
        String worldName = world.getName();
        long amount = LimitPermissions.resolve(player, worldName, limitAmount);
        synchronized (data) {
            LimitUsage usage = data.getLimitUsage().getOrDefault(limitPerWorld ? worldName : LimitUsage.GLOBAL, LimitUsage.EMPTY);
            return usage.waitTime(amount, limitPeriod, System.currentTimeMillis(), usage.total);
        }
    }

    public void removeCooldown(Player player, World world) {
        if (!enabled) return;
        PlayerData playerData = getData(player);
        if (playerData == null) return;
        synchronized (playerData) {
            if (cooldownByWorld && world != null) {
                playerData.getCooldowns().remove(world);
                DatabaseHandler.getPlayers().clearWorldCooldown(player.getUniqueId(), world.getName());
            } else if (!cooldownByWorld) {
                playerData.setGlobalCooldown(0);
                DatabaseHandler.getPlayers().clearCooldown(player.getUniqueId());
            }
        }
    }

    /** Capture the session before scheduling; completion cannot affect a reconnect. */
    public void loadPlayer(Player player) {
        if (!enabled && !limitEnabled) return;
        PlayerData session = getData(player);
        if (session == null) return;
        if (!DatabaseHandler.getPlayers().isLoaded()
                || (cooldownByWorld && !DatabaseHandler.getCooldowns().isLoaded())) {
            AsyncHandler.asyncLater(() -> {
                if (getData(player) == session) loadPlayer(player);
            }, 20L);
            return;
        }
        UUID uuid = player.getUniqueId();
        final long revision;
        synchronized (this) {
            if (pendingWrites.containsKey(uuid)) {
                AsyncHandler.asyncLater(() -> {
                    if (getData(player) == session) loadPlayer(player);
                }, 20L);
                return;
            }
            synchronized (session) {
                if (session.loading || session.cooldownsLoaded) return;
                session.loading = true;
                revision = session.limitRevision;
            }
        }
        List<World> worlds = Bukkit.getWorlds();
        DatabaseCooldowns databaseWorlds = getDatabaseWorlds();
        AsyncHandler.async(() -> {
            try {
                if (getData(player) != session) return;
                DatabasePlayers.Snapshot stored = DatabaseHandler.getPlayers().loadData(uuid, limitPeriod);
                if (stored == null) return;
                Map<World, CooldownData> cooldowns = new HashMap<>();
                if (databaseWorlds != null) {
                    for (World world : worlds) {
                        CooldownData cooldown = databaseWorlds.getCooldown(uuid, world);
                        if (cooldown != null) cooldowns.put(world, cooldown);
                    }
                }
                BetterRTP.getInstance().getPlayerDataManager().applyIfCurrent(session, current -> {
                    synchronized (current) {
                        // A reset or record queued during this read invalidates its quota snapshot.
                        if (revision != current.limitRevision) return;
                        if (stored.count >= current.getRtpCount()) {
                            current.getCooldowns().putAll(cooldowns);
                            current.setRtpCount(stored.count);
                            current.setGlobalCooldown(stored.cooldown);
                            applyUsage(current, stored);
                        }
                        current.cooldownsLoaded = true;
                    }
                });
            } finally {
                session.loading = false;
                if (!session.cooldownsLoaded && getData(player) == session && (enabled || limitEnabled))
                    AsyncHandler.asyncLater(() -> {
                        if (getData(player) == session) loadPlayer(player);
                    }, 40L);
            }
        });
    }

    public boolean loadedPlayer(Player player) {
        PlayerData data = getData(player);
        return data != null && data.cooldownsLoaded && !data.loading
                && !pendingWrites.containsKey(player.getUniqueId());
    }

    @Nullable
    private DatabaseCooldowns getDatabaseWorlds() {
        if (cooldownByWorld)
            return DatabaseHandler.getCooldowns();
        return null;
    }

    private PlayerData getData(Player p) {
        return HelperPlayer.getData(p);
    }
}
