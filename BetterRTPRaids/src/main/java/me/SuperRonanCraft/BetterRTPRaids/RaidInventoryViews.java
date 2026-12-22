package me.SuperRonanCraft.BetterRTPRaids;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPRequestOptions;
import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

/** Session grants belong to the exact successful Near request, not just its player or RTP type. */
final class RaidInventoryViews {
    private static final int PAGE_SIZE = 27, PICKER_SIZE = 36, DETAIL_SIZE = 45;
    private static final int PREVIOUS = 27, PAGE = 31, NEXT = 35, BACK = 8;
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
            AsyncHandler.sync(() -> discover(session));
            AsyncHandler.syncLater(() -> expire(session), p.settings.inventoryDuration * 20L);
        } catch (RuntimeException | LinkageError error) {
            expire(session);
            log("Could not schedule inventory access.", error);
        }
    }

    private void discover(Session session) {
        if (!active(session)) return;
        List<Player> candidates;
        try { candidates = new ArrayList<>(Bukkit.getOnlinePlayers()); }
        catch (RuntimeException | LinkageError error) {
            log("Could not enumerate nearby players.", error);
            AsyncHandler.syncAtEntity(session.viewer, () -> finishDiscovery(session, Collections.emptyList()), () -> {});
            return;
        }
        candidates.removeIf(target -> session.id.equals(target.getUniqueId()));
        ConcurrentLinkedQueue<Target> found = new ConcurrentLinkedQueue<>();
        // Include one sentinel so even synchronous scheduling/fallback cannot finish before the loop ends.
        AtomicInteger remaining = new AtomicInteger(candidates.size() + 1);
        Runnable complete = () -> {
            if (remaining.decrementAndGet() != 0 || !active(session)) return;
            try {
                AsyncHandler.syncAtEntity(session.viewer, () -> finishDiscovery(session, found), () -> {});
            } catch (RuntimeException | LinkageError error) {
                log("Could not display the nearby player menu.", error);
            }
        };
        for (Player target : candidates) {
            // Either the owner callback or its retirement callback contributes exactly once.
            AtomicBoolean finished = new AtomicBoolean();
            Runnable done = () -> { if (finished.compareAndSet(false, true)) complete.run(); };
            try {
                AsyncHandler.syncAtEntity(target, () -> {
                    try {
                        if (!active(session) || !NearCommand.eligible(target, session.world)) return;
                        Location location = target.getLocation();
                        double dx = location.getX() - session.x, dz = location.getZ() - session.z;
                        double radius = session.pending.settings.maxRadius;
                        if (dx * dx + dz * dz <= radius * radius)
                            found.add(new Target(target, target.getName(), head(target)));
                    } catch (RuntimeException | LinkageError error) {
                        log("Could not inspect a nearby inventory target.", error);
                    } finally {
                        done.run();
                    }
                }, done);
            } catch (RuntimeException | LinkageError error) {
                log("Could not schedule nearby target inspection.", error);
                done.run();
            }
        }
        complete.run();
    }

    private void finishDiscovery(Session session, Iterable<Target> found) {
        synchronized (this) {
            if (!canAccess(session)) return;
            for (Target target : found) {
                if (!session.retired.contains(target.player.getUniqueId()) && session.viewer.canSee(target.player))
                    session.targets.put(UUID.randomUUID().toString(), target);
            }
            session.ready = true;
            session.retired.clear();
        }
        showMenu(session, 0);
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

    void menu(Player viewer, String label) {
        onViewer(viewer, () -> {
            if (!enabled()) { plugin.send(viewer, "Inventory.Disabled", label); return; }
            Session session = sessions.get(viewer.getUniqueId());
            if (session == null || session.viewer != viewer || !canAccess(session)) {
                unavailable(viewer, label);
            } else if (!session.ready) {
                plugin.send(viewer, "Inventory.Loading", label);
            } else {
                showMenu(session, 0);
            }
        });
    }

    private void showMenu(Session session, int requestedPage) {
        try {
            if (!canAccess(session)) return;
            long request = session.openSequence.incrementAndGet();
            List<Map.Entry<String, Target>> targets = new ArrayList<>(session.targets.entrySet());
            targets.removeIf(entry -> !session.viewer.canSee(entry.getValue().player));
            targets.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.getValue().name, b.getValue().name));
            int pages = Math.max(1, (targets.size() + PAGE_SIZE - 1) / PAGE_SIZE);
            int page = Math.max(0, Math.min(requestedPage, pages - 1));
            ItemStack[] contents = new ItemStack[PICKER_SIZE];
            String[] tokens = new String[PAGE_SIZE];
            for (int i = 0; i < PAGE_SIZE && page * PAGE_SIZE + i < targets.size(); i++) {
                Map.Entry<String, Target> entry = targets.get(page * PAGE_SIZE + i);
                tokens[i] = entry.getKey();
                contents[i] = copy(entry.getValue().icon);
            }
            if (targets.isEmpty()) contents[13] = button(Material.BARRIER, "Inventory.Menu.Empty");
            if (page > 0) contents[PREVIOUS] = button(Material.ARROW, "Inventory.Menu.Previous");
            if (page + 1 < pages) contents[NEXT] = button(Material.ARROW, "Inventory.Menu.Next");
            contents[PAGE] = named(new ItemStack(Material.PAPER), plugin.text("Inventory.Menu.Page")
                    .replace("%page%", Integer.toString(page + 1)).replace("%pages%", Integer.toString(pages)));
            inventories.open(session.viewer, session, color(plugin.text("Inventory.Menu.Title")), contents,
                    () -> active(session) && session.openSequence.get() == request,
                    slot -> {
                        if (!canAccess(session) || session.openSequence.get() != request) return;
                        if (slot == PREVIOUS && page > 0) showMenu(session, page - 1);
                        else if (slot == NEXT && page + 1 < pages) showMenu(session, page + 1);
                        else if (slot < PAGE_SIZE && tokens[slot] != null)
                            open(session.viewer, session.pending.label, tokens[slot], page);
                    });
        } catch (RuntimeException | LinkageError error) {
            log("Could not open the nearby player menu.", error);
            unavailable(session.viewer, session.pending.label);
        }
    }

    void view(Player viewer, String label, String token) {
        onViewer(viewer, () -> open(viewer, label, token.toLowerCase(Locale.ROOT), 0));
    }

    private void onViewer(Player viewer, Runnable action) {
        if (AsyncHandler.isOwnedByCurrentRegion(viewer)) action.run();
        else AsyncHandler.syncAtEntity(viewer, action, () -> {});
    }

    private void open(Player viewer, String label, String token, int returnPage) {
        if (!viewer.isOnline()) return;
        if (!enabled()) {
            plugin.send(viewer, "Inventory.Disabled", label);
            return;
        }
        Session session = sessions.get(viewer.getUniqueId());
        Target target = session == null ? null : session.targets.get(token);
        if (session == null || session.viewer != viewer || target == null || !canAccess(session)
                || !viewer.canSee(target.player)) {
            unavailable(viewer, label);
            return;
        }
        long request = session.openSequence.incrementAndGet();
        try {
            AsyncHandler.syncAtEntity(target.player, () -> snapshot(session, target, token, request, label, returnPage),
                    () -> rejected(session, target, token, request, label, returnPage));
        } catch (RuntimeException | LinkageError error) {
            log("Could not schedule inventory snapshot.", error);
            rejected(session, target, token, request, label, returnPage);
        }
    }

    private void rejected(Session session, Target target, String token, long request, String label, int returnPage) {
        session.targets.remove(token, target);
        onViewer(session.viewer, () -> {
            if (session.openSequence.get() != request || !canAccess(session)) return;
            unavailable(session.viewer, label);
            showMenu(session, returnPage);
        });
    }

    private void snapshot(Session session, Target target, String token, long request, String label, int returnPage) {
        if (!active(session) || session.openSequence.get() != request) return;
        try {
            if (!NearCommand.eligible(target.player, session.world)) {
                rejected(session, target, token, request, label, returnPage);
                return;
            }
            PlayerInventory inventory = target.player.getInventory();
            ItemStack[] contents = new ItemStack[DETAIL_SIZE];
            ItemStack[] storage;
            try { storage = inventory.getStorageContents(); }
            catch (NoSuchMethodError legacy) { storage = inventory.getContents(); }
            ItemStack[] armor = inventory.getArmorContents();
            // Bukkit armor order is boots, leggings, chestplate, helmet; present it from head to feet.
            for (int i = 0; i < Math.min(4, armor.length); i++) contents[3 - i] = copy(armor[i]);
            try { contents[4] = copy(inventory.getItemInOffHand()); }
            catch (NoSuchMethodError legacy) { /* Pre-1.9 has no offhand. */ }
            // Slots 9–35 match the three storage rows; the hotbar belongs on the last row.
            for (int i = 9; i < Math.min(36, storage.length); i++) contents[i] = copy(storage[i]);
            for (int i = 0; i < Math.min(9, storage.length); i++) contents[36 + i] = copy(storage[i]);
            AsyncHandler.syncAtEntity(session.viewer, () -> {
                if (session.openSequence.get() != request) return;
                if (!canAccess(session) || session.targets.get(token) != target || !session.viewer.canSee(target.player)) {
                    unavailable(session.viewer, label);
                    return;
                }
                try {
                    contents[BACK] = button(Material.ARROW, "Inventory.Menu.Back");
                    String title = color(plugin.text("Inventory.Title").replace("%target%", target.name));
                    inventories.open(session.viewer, session, title, contents,
                            () -> active(session) && session.openSequence.get() == request,
                            slot -> {
                                if (slot == BACK && session.openSequence.get() == request && canAccess(session))
                                    showMenu(session, returnPage);
                            });
                } catch (RuntimeException | LinkageError error) {
                    log("Could not open read-only inventory.", error);
                    unavailable(session.viewer, label);
                    if (canAccess(session)) showMenu(session, returnPage);
                }
            }, () -> {});
        } catch (RuntimeException | LinkageError error) {
            log("Could not copy target inventory.", error);
            rejected(session, target, token, request, label, returnPage);
        }
    }

    @SuppressWarnings("deprecation")
    private ItemStack head(Player target) {
        // String lookup avoids linking a 1.13-only Material enum on legacy servers.
        Material modern = Material.matchMaterial("PLAYER_HEAD");
        Material legacy = modern == null ? Material.matchMaterial("SKULL_ITEM") : null;
        ItemStack item = modern != null ? new ItemStack(modern)
                : legacy != null ? new ItemStack(legacy, 1, (short) 3) : new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof SkullMeta) {
            try { ((SkullMeta) meta).setOwningPlayer(target); }
            catch (LinkageError | RuntimeException unavailable) {
                // Some versions or profile implementations cannot resolve a skin. Keep a usable named icon.
                try { ((SkullMeta) meta).setOwner(target.getName()); }
                catch (LinkageError | RuntimeException ignored) { }
            }
        }
        if (meta != null) {
            meta.setDisplayName(color(plugin.text("Inventory.Menu.Player").replace("%target%", target.getName())));
            meta.setLore(Collections.singletonList(color(plugin.text("Inventory.Menu.View"))));
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack button(Material material, String key) { return named(new ItemStack(material), plugin.text(key)); }

    private static ItemStack named(ItemStack item, String name) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(color(name));
            item.setItemMeta(meta);
        }
        return item;
    }

    private static String color(String text) { return ChatColor.translateAlternateColorCodes('&', text); }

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
        for (Session s : sessions.values()) {
            if (!s.ready) s.retired.add(id);
            s.targets.values().removeIf(target -> target.player == player);
        }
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

    private static final class Target {
        final Player player;
        final String name;
        final ItemStack icon;

        Target(Player player, String name, ItemStack icon) {
            this.player = player;
            this.name = name;
            this.icon = icon;
        }
    }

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
        final ConcurrentMap<String, Target> targets = new ConcurrentHashMap<>();
        final AtomicLong openSequence = new AtomicLong();
        final Set<UUID> retired = ConcurrentHashMap.newKeySet();
        volatile boolean ready;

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
