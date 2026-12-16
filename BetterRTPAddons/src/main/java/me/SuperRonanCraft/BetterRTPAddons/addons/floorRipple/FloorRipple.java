package me.SuperRonanCraft.BetterRTPAddons.addons.floorRipple;

import com.comphenix.protocol.wrappers.BlockPosition;
import com.comphenix.protocol.wrappers.WrappedBlockData;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import me.SuperRonanCraft.BetterRTPAddons.Main;
import me.SuperRonanCraft.BetterRTPAddons.packets.WrapperPlayServerBlockChange;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Sends visual changes only; no block is ever placed, broken or otherwise changed on the server. */
final class FloorRipple {

    private volatile Settings settings;
    private final ConcurrentMap<UUID, Viewer> viewers = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Object> pendingArrivals = new ConcurrentHashMap<>();
    private final AtomicBoolean warned = new AtomicBoolean();

    boolean load(ConfigurationSection config) {
        warned.set(false);
        if (config == null)
            return false;
        List<WrappedBlockData> palette = new ArrayList<>();
        for (String name : config.getStringList("Materials")) {
            try {
                Material material = Material.matchMaterial(name.trim().toUpperCase(Locale.ROOT));
                if (material == null || !material.isBlock() || !material.isSolid())
                    throw new IllegalArgumentException("not a solid block");
                palette.add(WrappedBlockData.createData(material));
            } catch (RuntimeException | LinkageError error) {
                Main.getInstance().getLogger().warning("FloorRipple: unsupported block material '" + name + "'.");
            }
        }
        if (palette.isEmpty()) {
            Main.getInstance().getLogger().warning("FloorRipple disabled: no valid Materials configured.");
            return false;
        }
        settings = new Settings(config, palette);
        return true;
    }

    void unload() {
        // Invalidate queued frames before restoring. Keep the overlay identities across a reload
        // so an old restoration cannot overwrite a newer ripple.
        settings = null;
        pendingArrivals.clear();
        for (Viewer viewer : viewers.values())
            restore(viewer, new ArrayList<>(viewer.overlays.values()));
    }

    void forget(Player player) {
        cancelArrival(player);
        viewers.remove(player.getUniqueId());
    }

    void cancelArrival(Player player) {
        pendingArrivals.remove(player.getUniqueId());
    }

    /** Wait for the floor, including when ExtraEffects.YOffset teleports a player into the air. */
    void startArrival(Player player) {
        Settings run = settings;
        cancelArrival(player);
        if (run == null || !run.onArrival)
            return;
        UUID id = player.getUniqueId();
        Object token = new Object();
        pendingArrivals.put(id, token);
        AsyncHandler.syncAtEntity(player, () -> awaitFloor(player, run, token, player.getLocation(), 67),
                () -> pendingArrivals.remove(id, token));
    }

    private void awaitFloor(Player player, Settings run, Object token, Location origin, int remaining) {
        UUID id = player.getUniqueId();
        if (settings != run || pendingArrivals.get(id) != token || !player.isOnline()) {
            pendingArrivals.remove(id, token);
            return;
        }
        Location here = player.getLocation();
        double dx = here.getX() - origin.getX(), dz = here.getZ() - origin.getZ();
        // Do not leave a pending effect following the player after an unrelated teleport, or
        // wait indefinitely if they fly away. All block reads are in the player's own chunk.
        if (!origin.getWorld().equals(here.getWorld()) || dx * dx + dz * dz > 64 || remaining <= 0) {
            pendingArrivals.remove(id, token);
            return;
        }
        try {
            if (hasFloor(here, run.followTerrain)) {
                if (pendingArrivals.remove(id, token))
                    start(player, here, true);
                return;
            }
        } catch (RuntimeException | LinkageError error) {
            pendingArrivals.remove(id, token);
            warn(error);
            return;
        }
        // Poll on the entity scheduler without delaying the actual RTP (up to ten seconds).
        AsyncHandler.syncLater(() -> {
            if (settings == run && pendingArrivals.get(id) == token)
                AsyncHandler.syncAtEntity(player, () -> awaitFloor(player, run, token, origin, remaining - 1),
                        () -> pendingArrivals.remove(id, token));
        }, 2);
    }

    private boolean hasFloor(Location here, boolean follow) {
        if (!loaded(here))
            return false;
        World world = here.getWorld();
        int max = world.getMaxHeight(), min = minimumHeight(world);
        int floorY = here.getBlockY() - 1;
        for (int offset = 0; offset <= (follow ? 3 : 0); offset++) {
            int y = floorY - offset;
            if (y >= min && y < max && world.getBlockAt(here.getBlockX(), y, here.getBlockZ()).getType().isSolid())
                return true;
        }
        return false;
    }

    void start(Player subject, Location location, boolean arrival) {
        Settings run = settings;
        if (run == null || location.getWorld() == null ||
                !(arrival ? run.onArrival : run.onDeparture))
            return;
        Location center = new Location(location.getWorld(), location.getBlockX(),
                location.getBlockY() - 1, location.getBlockZ());
        // Enumerate players on the global scheduler, then access each player only on its entity
        // scheduler. Departure effects never delay the actual teleport.
        AsyncHandler.sync(() -> {
            if (settings != run)
                return;
            List<Player> audience = run.visibleToOthers
                    ? new ArrayList<>(Bukkit.getOnlinePlayers()) : Collections.singletonList(subject);
            List<CompletableFuture<Player>> checks = new ArrayList<>();
            for (Player player : audience) {
                CompletableFuture<Player> check = new CompletableFuture<>();
                checks.add(check);
                try {
                    AsyncHandler.syncAtEntity(player, () -> {
                        try {
                            check.complete(isNearby(player, center, run) ? player : null);
                        } catch (RuntimeException | LinkageError error) {
                            check.complete(null);
                            warn(error);
                        }
                    }, () -> check.complete(null));
                } catch (RuntimeException | LinkageError error) {
                    check.complete(null);
                    warn(error);
                }
            }
            // Avoid scheduling every ring for players elsewhere on the server.
            CompletableFuture.allOf(checks.toArray(new CompletableFuture<?>[0])).thenRun(() -> {
                if (settings != run)
                    return;
                List<Player> nearby = new ArrayList<>();
                for (CompletableFuture<Player> check : checks) {
                    Player player = check.join();
                    if (player != null)
                        nearby.add(player);
                }
                if (nearby.isEmpty())
                    return;
                for (int ring = 0; ring <= run.radius; ring++) {
                    final int index = ring;
                    AsyncHandler.syncLater(() -> frame(run, center, index, nearby),
                            1L + (long) ring * run.interval);
                }
            });
        });
    }

    private void frame(Settings run, Location center, int ring, List<Player> audience) {
        if (settings != run)
            return;
        Map<Long, List<Location>> chunks = new HashMap<>();
        for (int dx = -ring; dx <= ring; dx++) {
            for (int dz = -ring; dz <= ring; dz++) {
                int distance = dx * dx + dz * dz;
                if (distance < ring * ring || distance >= (ring + 1) * (ring + 1)
                        || distance > run.radius * run.radius)
                    continue;
                Location column = center.clone().add(dx, 0, dz);
                chunks.computeIfAbsent(chunkKey(column), ignored -> new ArrayList<>()).add(column);
            }
        }
        WrappedBlockData fake = run.palette.get(ring % run.palette.size());
        for (List<Location> columns : chunks.values()) {
            // Every block lookup happens on the location's owning region, even at chunk borders.
            AsyncHandler.syncAtLocation(columns.get(0), () -> {
                if (settings != run || !loaded(columns.get(0)))
                    return;
                List<Location> surface = new ArrayList<>();
                try {
                    for (Location column : columns) {
                        Location block = findSurface(column, run.followTerrain);
                        if (block != null)
                            surface.add(block);
                    }
                } catch (RuntimeException | LinkageError error) {
                    warn(error);
                    return;
                }
                if (surface.isEmpty())
                    return;
                for (Player player : audience)
                    AsyncHandler.syncAtEntity(player, () -> show(run, player, center, surface, fake), () -> {});
            });
        }
    }

    private void show(Settings run, Player player, Location center, List<Location> surface, WrappedBlockData fake) {
        if (settings != run || !isNearby(player, center, run))
            return;
        Viewer viewer = viewers.compute(player.getUniqueId(),
                (id, existing) -> existing == null || existing.player != player ? new Viewer(player) : existing);
        List<Overlay> applied = new ArrayList<>();
        for (Location location : surface) {
            Overlay overlay = new Overlay(location);
            try {
                send(player, location, fake);
                viewer.overlays.put(location, overlay);
                applied.add(overlay);
            } catch (RuntimeException | LinkageError error) {
                warn(error);
                break;
            }
        }
        if (!applied.isEmpty())
            AsyncHandler.syncLater(() -> restore(viewer, applied), run.holdTicks);
        else if (viewer.overlays.isEmpty())
            viewers.remove(player.getUniqueId(), viewer);
    }

    private static boolean isNearby(Player player, Location center, Settings run) {
        return player.isOnline() && center.getWorld().equals(player.getWorld())
                && player.getLocation().distanceSquared(center) <= run.viewDistance * run.viewDistance;
    }

    private void restore(Viewer viewer, List<Overlay> overlays) {
        if (viewers.get(viewer.player.getUniqueId()) != viewer)
            return;
        // Each chunk group also needs a world key; a viewer can briefly have overlays in multiple
        // worlds during a teleport. Group by world before grouping by chunk.
        Map<World, Map<Long, List<Overlay>>> worlds = new HashMap<>();
        for (Overlay overlay : overlays) {
            if (viewer.overlays.get(overlay.location) == overlay)
                worlds.computeIfAbsent(overlay.location.getWorld(), ignored -> new HashMap<>())
                        .computeIfAbsent(chunkKey(overlay.location), ignored -> new ArrayList<>()).add(overlay);
        }
        for (Map<Long, List<Overlay>> worldChunks : worlds.values()) {
            for (List<Overlay> group : worldChunks.values()) {
                AsyncHandler.syncAtLocation(group.get(0).location, () -> {
                    Map<Overlay, WrappedBlockData> actual = new HashMap<>();
                    for (Overlay overlay : group) {
                        if (viewer.overlays.get(overlay.location) != overlay)
                            continue;
                        if (!loaded(overlay.location)) {
                            viewer.overlays.remove(overlay.location, overlay);
                            continue;
                        }
                        try {
                            actual.put(overlay, readBlock(overlay.location.getBlock()));
                        } catch (RuntimeException | LinkageError error) {
                            viewer.overlays.remove(overlay.location, overlay);
                            warn(error);
                        }
                    }
                    AsyncHandler.syncAtEntity(viewer.player, () -> {
                        if (viewers.get(viewer.player.getUniqueId()) != viewer)
                            return;
                        actual.forEach((overlay, data) -> {
                            // A subsequent wave may have replaced this particular visual block.
                            if (!viewer.overlays.remove(overlay.location, overlay))
                                return;
                            if (viewer.player.isOnline() && overlay.location.getWorld().equals(viewer.player.getWorld())) {
                                try {
                                    send(viewer.player, overlay.location, data);
                                } catch (RuntimeException | LinkageError error) {
                                    warn(error);
                                }
                            }
                        });
                        // Only the entity scheduler creates/removes Viewer objects for this player.
                        if (viewer.overlays.isEmpty())
                            viewers.remove(viewer.player.getUniqueId(), viewer);
                    }, () -> viewers.remove(viewer.player.getUniqueId(), viewer));
                });
            }
        }
    }

    private Location findSurface(Location column, boolean follow) {
        World world = column.getWorld();
        int min = minimumHeight(world);
        int max = world.getMaxHeight();
        int limit = follow ? 3 : 0;
        for (int offset = 0; offset <= limit; offset++) {
            Location found = surfaceAt(column, column.getBlockY() + offset, min, max);
            if (found != null)
                return found;
            if (offset > 0) {
                found = surfaceAt(column, column.getBlockY() - offset, min, max);
                if (found != null)
                    return found;
            }
        }
        return null;
    }

    private Location surfaceAt(Location column, int y, int min, int max) {
        if (y < min || y >= max - 1)
            return null;
        World world = column.getWorld();
        Block block = world.getBlockAt(column.getBlockX(), y, column.getBlockZ());
        Block above = world.getBlockAt(column.getBlockX(), y + 1, column.getBlockZ());
        if (!block.getType().isSolid() || above.getType().isSolid() || above.isLiquid())
            return null;
        // Never hide block entities (chests, signs, etc.): restoring their block data alone
        // would not restore their client-side block entity data.
        BlockState state = block.getState();
        if (isBlockEntity(state))
            return null;
        return new Location(world, column.getBlockX(), y, column.getBlockZ());
    }

    private static boolean isBlockEntity(BlockState state) {
        try {
            return Class.forName("org.bukkit.block.TileState").isInstance(state);
        } catch (ClassNotFoundException unavailableOnLegacy) {
            // Legacy CraftBukkit uses specialized state classes for block entities.
            return !state.getClass().getSimpleName().equals("CraftBlockState");
        }
    }

    private static int minimumHeight(World world) {
        try {
            return (Integer) World.class.getMethod("getMinHeight").invoke(world);
        } catch (ReflectiveOperationException unavailableOnLegacy) {
            return 0;
        }
    }

    private static WrappedBlockData readBlock(Block block) {
        try {
            return WrappedBlockData.createData(block.getBlockData());
        } catch (NoSuchMethodError | NoClassDefFoundError legacy) {
            return WrappedBlockData.createData(block.getType(), block.getData());
        }
    }

    private static void send(Player player, Location location, WrappedBlockData data) {
        WrapperPlayServerBlockChange packet = new WrapperPlayServerBlockChange();
        packet.setLocation(new BlockPosition(location.getBlockX(), location.getBlockY(), location.getBlockZ()));
        packet.setBlockData(data);
        packet.sendPacket(player);
    }

    private static boolean loaded(Location location) {
        return location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    private static long chunkKey(Location location) {
        return ((long) (location.getBlockX() >> 4) << 32) | ((location.getBlockZ() >> 4) & 0xffffffffL);
    }

    private void warn(Throwable error) {
        if (warned.compareAndSet(false, true))
            Main.getInstance().getLogger().warning("FloorRipple packet or terrain lookup failed: " + error);
    }

    private static final class Viewer {
        final Player player;
        final ConcurrentMap<Location, Overlay> overlays = new ConcurrentHashMap<>();

        Viewer(Player player) {
            this.player = player;
        }
    }

    private static final class Overlay {
        final Location location;

        Overlay(Location location) {
            this.location = location;
        }
    }

    private static final class Settings {
        final boolean onArrival, onDeparture, followTerrain, visibleToOthers;
        final int radius, interval, viewDistance;
        final long holdTicks;
        final List<WrappedBlockData> palette;

        Settings(ConfigurationSection config, List<WrappedBlockData> palette) {
            this.palette = Collections.unmodifiableList(palette);
            onArrival = config.getBoolean("OnArrival", true);
            onDeparture = config.getBoolean("OnDeparture", false);
            followTerrain = config.getBoolean("FollowTerrain", true);
            visibleToOthers = config.getBoolean("VisibleToOthers", true);
            radius = bounded(config.getInt("Radius", 5), 1, 12);
            interval = bounded(config.getInt("WaveInterval", 2), 1, 20);
            int width = bounded(config.getInt("WaveWidth", 2), 1, radius + 1);
            holdTicks = (long) width * interval + bounded(config.getInt("RestoreDelay", 10), 0, 200);
            viewDistance = bounded(config.getInt("ViewDistance", 32), 1, 128);
        }

        private static int bounded(int value, int min, int max) {
            return Math.max(min, Math.min(max, value));
        }
    }
}
