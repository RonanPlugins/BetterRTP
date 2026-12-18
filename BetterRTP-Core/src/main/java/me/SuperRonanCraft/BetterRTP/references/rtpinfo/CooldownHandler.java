package me.SuperRonanCraft.BetterRTP.references.rtpinfo;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;
import java.util.concurrent.CompletableFuture;
import java.util.UUID;

import javax.annotation.Nullable;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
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
    private volatile boolean limitPerWorld;
    private volatile Map<String, Long> worldLimits = Collections.emptyMap();

    public void load() {
        FileOther.FILETYPE config = FileOther.FILETYPE.CONFIG;
        enabled = config.getBoolean("Settings.Cooldown.Enabled");

        loaded = false;
        if (enabled) {
            defaultCooldownTime = config.getInt("Settings.Cooldown.Time");
            BetterRTP.debug("Cooldown = " + defaultCooldownTime);
            limitAmount = Math.max(0L, config.getLong("Settings.Cooldown.Limit.Amount"));
            long seconds = Math.max(0L, config.getLong("Settings.Cooldown.Limit.Time"));
            limitPeriod = Math.min(seconds, Long.MAX_VALUE / 1000L) * 1000L;
            limitPerWorld = config.getBoolean("Settings.Cooldown.Limit.PerWorld");
            Map<String, Long> overrides = new HashMap<>();
            org.bukkit.configuration.ConfigurationSection section = config.getConfigurationSection("Settings.Cooldown.Limit.Worlds");
            if (section != null) {
                for (Map.Entry<String, Object> entry : section.getValues(false).entrySet()) {
                    if (entry.getValue() instanceof Number) {
                        long amount = ((Number) entry.getValue()).longValue();
                        if (amount >= 0) overrides.put(entry.getKey(), amount);
                    }
                }
            }
            worldLimits = Collections.unmodifiableMap(overrides);
            cooldownByWorld = config.getBoolean("Settings.Cooldown.PerWorld");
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
        if (!enabled || player == null || world == null || getData(player) == null) return;
        recordSuccessful(player.getUniqueId(), world);
    }

    /**
     * Called when a dispatched teleport actually succeeds, even if its player session retired.
     * The database increment is based on persisted data, not a stale disconnect snapshot.
     */
    public CompletableFuture<DatabasePlayers.Snapshot> recordSuccessful(UUID uuid, World world) {
        if (!enabled || world == null) return CompletableFuture.completedFuture(null);
        final long now = System.currentTimeMillis();
        final long period = limitPeriod;
        final boolean byWorld = cooldownByWorld;
        final String worldName = world.getName();
        PlayerData session = BetterRTP.getInstance().getPlayerDataManager().getData(uuid);
        final java.util.concurrent.atomic.AtomicBoolean applied = new java.util.concurrent.atomic.AtomicBoolean();
        if (session != null) {
            BetterRTP.getInstance().getPlayerDataManager().applyIfCurrent(session, current -> {
                synchronized (current) {
                    if (current.cooldownsLoaded) {
                        applied.set(true);
                        if (current.getRtpCount() != Integer.MAX_VALUE)
                            current.setRtpCount(current.getRtpCount() + 1);
                        Map<String, LimitUsage> usage = current.getLimitUsage();
                        usage.compute(LimitUsage.GLOBAL, (key, value) -> (value == null ? LimitUsage.EMPTY : value).record(now, period));
                        usage.compute(worldName, (key, value) -> (value == null ? LimitUsage.EMPTY : value).record(now, period));
                        current.setGlobalCooldown(now);
                        if (byWorld)
                            current.getCooldowns().put(world, new CooldownData(uuid, now));
                    }
                }
            });
        }
        return DatabaseHandler.getPlayers().recordSuccessful(uuid, worldName, now, period, byWorld)
                .thenApply(stored -> {
                    PlayerData latest = BetterRTP.getInstance().getPlayerDataManager().getData(uuid);
                    if (latest != null && (latest != session || !applied.get()))
                        BetterRTP.getInstance().getPlayerDataManager().applyIfCurrent(latest, current -> {
                            synchronized (current) {
                                if (stored.count >= current.getRtpCount()) {
                                    current.setRtpCount(stored.count);
                                    current.setGlobalCooldown(stored.cooldown);
                                    current.getLimitUsage().putAll(stored.usage);
                                    if (byWorld)
                                        current.getCooldowns().put(world, new CooldownData(uuid, now));
                                }
                            }
                        });
                    return stored;
                });
    }

    @Nullable
    public CooldownData get(Player p, World world) {
        PlayerData data = getData(p);
        if (data == null) return null;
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
        if (!enabled || world == null) return 0;
        PlayerData data = getData(player);
        if (data == null) return 0;
        String worldName = world.getName();
        long configured = limitPerWorld ? worldLimits.getOrDefault(worldName, limitAmount) : limitAmount;
        long amount = LimitPermissions.resolve(player, worldName, configured);
        synchronized (data) {
            LimitUsage usage = data.getLimitUsage().getOrDefault(limitPerWorld ? worldName : LimitUsage.GLOBAL, LimitUsage.EMPTY);
            long lifetime = limitPerWorld ? usage.total : data.getRtpCount();
            return usage.waitTime(amount, limitPeriod, System.currentTimeMillis(), lifetime);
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
        if (!isEnabled()) return;
        PlayerData session = getData(player);
        if (session == null) return;
        if (!DatabaseHandler.getPlayers().isLoaded()
                || (cooldownByWorld && !DatabaseHandler.getCooldowns().isLoaded())) {
            AsyncHandler.asyncLater(() -> {
                if (getData(player) == session) loadPlayer(player);
            }, 20L);
            return;
        }
        synchronized (session) {
            if (session.loading || session.cooldownsLoaded) return;
            session.loading = true;
        }
        UUID uuid = player.getUniqueId();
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
                        if (stored.count >= current.getRtpCount()) {
                            current.getCooldowns().putAll(cooldowns);
                            current.setRtpCount(stored.count);
                            current.setGlobalCooldown(stored.cooldown);
                            current.getLimitUsage().putAll(stored.usage);
                        }
                        current.cooldownsLoaded = true;
                    }
                });
            } finally {
                session.loading = false;
                if (!session.cooldownsLoaded && getData(player) == session && enabled)
                    AsyncHandler.asyncLater(() -> {
                        if (getData(player) == session) loadPlayer(player);
                    }, 40L);
            }
        });
    }

    public boolean loadedPlayer(Player player) {
        PlayerData data = getData(player);
        return data != null && data.cooldownsLoaded && !data.loading;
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
