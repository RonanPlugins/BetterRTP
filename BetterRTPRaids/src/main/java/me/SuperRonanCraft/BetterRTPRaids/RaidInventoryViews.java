package me.SuperRonanCraft.BetterRTPRaids;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPRequestOptions;
import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

/** Session grants belong to the exact successful Near request, not just its player or RTP type. */
final class RaidInventoryViews {
    private final Main plugin;
    private final ReadOnlyInventories inventories;
    private final ConcurrentMap<UUID, Pending> pending = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, Session> sessions = new ConcurrentHashMap<>();

    RaidInventoryViews(Main plugin) {
        this.plugin = plugin;
        inventories = new ReadOnlyInventories(plugin);
    }

    boolean enabled() {
        NearSettings s = plugin.settings();
        return s != null && s.enabled && s.valid() && s.inventoryEnabled && s.inventoryValid();
    }

    private boolean permitted(Player viewer) {
        return PermissionNode.USE.check(viewer) && RaidPermission.NEAR.check(viewer)
                && RaidPermission.NEAR_VIEW.check(viewer);
    }

    synchronized void arm(Player viewer, RTPRequestOptions options, NearSettings settings, String label) {
        pending.remove(viewer.getUniqueId());
        if (enabled() && plugin.isEnabled() && settings == plugin.settings() && permitted(viewer))
            pending.put(viewer.getUniqueId(), new Pending(viewer, options, settings, label));
    }

    void discardIfNotStarted(Player viewer, RTPRequestOptions options) {
        if (!BetterRTP.getInstance().getRTP().getOperations().contains(viewer.getUniqueId())) {
            Pending p = pending.get(viewer.getUniqueId());
            if (p != null && p.options == options) pending.remove(viewer.getUniqueId(), p);
        }
    }

    // Called by Core on the requester's owner, only after its teleport actually succeeds.
    synchronized void onSuccess(RTP_TeleportPostEvent event) {
        Player viewer = event.getPlayer();
        UUID id = viewer.getUniqueId();
        Pending p = pending.get(id);
        if (p == null || p.viewer != viewer || event.getWorldPlayer() == null
                || event.getWorldPlayer().getRequestOptions() != p.options || !pending.remove(id, p)) return;
        if (!plugin.isEnabled() || !enabled() || p.settings != plugin.settings() || !permitted(viewer)
                || !viewer.isOnline()) return;
        Location destination = event.getLocation();
        if (destination == null || !viewer.getWorld().equals(destination.getWorld())) return;
        Session session = new Session(p, destination);
        Session old = sessions.put(id, session);
        if (old != null) inventories.closeSession(old);
        try {
            // Global snapshot, then inspect each entity only on its owner.
            AsyncHandler.sync(() -> discover(session));
            AsyncHandler.syncLater(() -> expire(session), p.settings.inventoryDuration * 20L);
        } catch (RuntimeException | LinkageError error) {
            expire(session);
            log("Could not schedule inventory access.", error);
        }
    }

    private void discover(Session session) {
        if (!active(session)) return;
        try {
            for (Player target : new ArrayList<>(Bukkit.getOnlinePlayers())) {
                if (session.id.equals(target.getUniqueId())) continue;
                AsyncHandler.syncAtEntity(target, () -> inspect(session, target), () -> {});
            }
        } catch (RuntimeException | LinkageError error) {
            log("Could not discover nearby inventory targets.", error);
        }
    }

    private void inspect(Session session, Player target) {
        if (!active(session)) return;
        try {
            if (!NearCommand.eligible(target, session.world)) return;
            Location location = target.getLocation();
            double dx = location.getX() - session.x, dz = location.getZ() - session.z;
            double radius = session.pending.settings.maxRadius;
            if (dx * dx + dz * dz > radius * radius) return;
            String name = target.getName();
            AsyncHandler.syncAtEntity(session.viewer, () -> {
                if (!canAccess(session) || !session.viewer.canSee(target)) return;
                String token = UUID.randomUUID().toString();
                session.targets.put(token, target);
                plugin.send(session.viewer, "Inventory.Target", session.pending.label,
                        "%target%", name, "%token%", token,
                        "%seconds%", String.valueOf(Math.max(0, TimeUnit.NANOSECONDS.toSeconds(session.expires - System.nanoTime()))));
            }, () -> {});
        } catch (RuntimeException | LinkageError error) {
            log("Could not inspect a nearby inventory target.", error);
        }
    }

    List<String> tokens(Player viewer, String prefix) {
        Session session = sessions.get(viewer.getUniqueId());
        if (session == null || session.viewer != viewer || !active(session)) return Collections.emptyList();
        List<String> result = new ArrayList<>();
        String lower = prefix.toLowerCase(Locale.ROOT);
        for (String token : session.targets.keySet()) if (token.startsWith(lower)) result.add(token);
        Collections.sort(result);
        return result;
    }

    void view(Player viewer, String label, String token) {
        Runnable action = () -> open(viewer, label, token.toLowerCase(Locale.ROOT));
        if (AsyncHandler.isOwnedByCurrentRegion(viewer)) action.run();
        else AsyncHandler.syncAtEntity(viewer, action, () -> {});
    }

    private void open(Player viewer, String label, String token) {
        if (!viewer.isOnline()) return;
        if (!enabled()) {
            plugin.send(viewer, "Inventory.Disabled", label);
            return;
        }
        Session session = sessions.get(viewer.getUniqueId());
        Player target = session == null ? null : session.targets.get(token);
        if (session == null || session.viewer != viewer || target == null || !canAccess(session)
                || !viewer.canSee(target)) {
            unavailable(viewer, label);
            return;
        }
        long request = session.openSequence.incrementAndGet();
        try {
            AsyncHandler.syncAtEntity(target, () -> snapshot(session, target, token, request, label),
                    () -> AsyncHandler.syncAtEntity(viewer, () -> unavailable(viewer, label), () -> {}));
        } catch (RuntimeException | LinkageError error) {
            log("Could not schedule inventory snapshot.", error);
            unavailable(viewer, label);
        }
    }

    private void snapshot(Session session, Player target, String token, long request, String label) {
        if (!active(session) || session.openSequence.get() != request) return;
        try {
            if (!NearCommand.eligible(target, session.world)) {
                AsyncHandler.syncAtEntity(session.viewer, () -> unavailable(session.viewer, label), () -> {});
                return;
            }
            PlayerInventory inventory = target.getInventory();
            ItemStack[] contents = new ItemStack[45];
            ItemStack[] storage = inventory.getStorageContents(), armor = inventory.getArmorContents();
            for (int i = 0; i < Math.min(36, storage.length); i++) contents[i] = copy(storage[i]);
            for (int i = 0; i < Math.min(4, armor.length); i++) contents[36 + i] = copy(armor[i]);
            contents[40] = copy(inventory.getItemInOffHand());
            String name = target.getName();
            AsyncHandler.syncAtEntity(session.viewer, () -> {
                if (session.openSequence.get() != request) return;
                if (!canAccess(session) || session.targets.get(token) != target || !session.viewer.canSee(target)) {
                    unavailable(session.viewer, label);
                    return;
                }
                try {
                    String title = ChatColor.translateAlternateColorCodes('&',
                            plugin.text("Inventory.Title").replace("%target%", name));
                    inventories.open(session.viewer, session, title, contents,
                            () -> active(session) && session.openSequence.get() == request);
                } catch (RuntimeException | LinkageError error) {
                    log("Could not open read-only inventory.", error);
                    unavailable(session.viewer, label);
                }
            }, () -> {});
        } catch (RuntimeException | LinkageError error) {
            log("Could not copy target inventory.", error);
            AsyncHandler.syncAtEntity(session.viewer, () -> unavailable(session.viewer, label), () -> {});
        }
    }

    private static ItemStack copy(ItemStack item) { return item == null ? null : item.clone(); }

    private boolean active(Session s) {
        return plugin.isEnabled() && enabled() && s.pending.settings == plugin.settings()
                && sessions.get(s.id) == s && System.nanoTime() - s.expires < 0;
    }

    // Viewer-owned checks only.
    private boolean canAccess(Session s) {
        return active(s) && s.viewer.isOnline() && s.world.equals(s.viewer.getWorld()) && permitted(s.viewer);
    }

    private void unavailable(Player viewer, String label) { plugin.send(viewer, "Inventory.Unavailable", label); }

    private void expire(Session session) {
        if (sessions.remove(session.id, session)) inventories.closeSession(session);
    }

    synchronized void quit(Player player) {
        UUID id = player.getUniqueId();
        pending.remove(id);
        Session session = sessions.remove(id);
        if (session != null) inventories.closeSession(session);
        for (Session s : sessions.values()) s.targets.values().removeIf(target -> target == player);
    }

    synchronized void clear() {
        pending.clear();
        sessions.clear();
        inventories.closeAll();
    }

    synchronized void stop() {
        clear();
        inventories.stop();
    }

    private void log(String msg, Throwable error) { plugin.getLogger().log(Level.WARNING, msg, error); }

    private static final class Pending {
        final Player viewer;
        final RTPRequestOptions options;
        final NearSettings settings;
        final String label;

        Pending(Player viewer, RTPRequestOptions options, NearSettings settings, String label) {
            this.viewer = viewer;
            this.options = options;
            this.settings = settings;
            this.label = label;
        }
    }

    private static final class Session {
        final Pending pending;
        final Player viewer;
        final UUID id;
        final World world;
        final double x, z;
        final long expires;
        final ConcurrentMap<String, Player> targets = new ConcurrentHashMap<>();
        final AtomicLong openSequence = new AtomicLong();

        Session(Pending pending, Location destination) {
            this.pending = pending;
            viewer = pending.viewer;
            id = viewer.getUniqueId();
            world = destination.getWorld();
            x = destination.getX();
            z = destination.getZ();
            expires = System.nanoTime() + TimeUnit.SECONDS.toNanos(pending.settings.inventoryDuration);
        }
    }
}
