package me.SuperRonanCraft.BetterRTPRaids;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** Virtual inventories never reference a target's live items. Cancel every click and drag, including the bottom inventory. */
final class ReadOnlyInventories implements Listener {
    private final Main plugin;
    private final Set<View> open = ConcurrentHashMap.newKeySet();
    private boolean stopping;

    ReadOnlyInventories(Main plugin) {
        this.plugin = plugin;
        // The safety guard must outlive a disabled addon's scheduled Folia closes.
        // Register against the required Core plugin and explicitly unregister after the last view closes.
        Bukkit.getPluginManager().registerEvents(this, BetterRTP.getInstance());
    }

    void open(Player viewer, Object session, String title, ItemStack[] contents, BooleanSupplier allowed, IntConsumer click) {
        View view = new View(viewer, session, click);
        view.inventory = Bukkit.createInventory(view, contents.length, title);
        view.inventory.setContents(contents);
        synchronized (this) {
            if (stopping || !allowed.getAsBoolean()) {
                view.inventory.clear();
                return;
            }
            open.add(view);
        }
        try {
            viewer.openInventory(view.inventory);
        } finally {
            if (!view.inventory.getViewers().contains(viewer)) discard(view);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (!(holder instanceof View)) return;
        View view = (View) holder;
        event.setCancelled(true);
        int slot = event.getRawSlot();
        // Cancel every interaction, and treat ordinary top-inventory clicks only as navigation.
        if (!open.contains(view) || event.getWhoClicked() != view.viewer || slot < 0
                || slot >= view.inventory.getSize()
                || (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT)) return;
        try {
            // Bukkit forbids opening another inventory directly inside InventoryClickEvent.
            AsyncHandler.syncAtEntity(view.viewer, () -> {
                if (open.contains(view) && view.inventory.getViewers().contains(view.viewer))
                    view.click.accept(slot);
            }, () -> {});
        } catch (RuntimeException | LinkageError error) {
            plugin.getLogger().log(Level.WARNING, "Could not schedule inventory navigation.", error);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof View) event.setCancelled(true);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        InventoryHolder holder = event.getInventory().getHolder();
        if (holder instanceof View && open.contains(holder)) discard((View) holder);
    }

    private synchronized ArrayList<View> snapshot() { return new ArrayList<>(open); }

    void closeSession(Object session) {
        for (View view : snapshot()) if (view.session == session) close(view);
    }

    void closeAll() { for (View view : snapshot()) close(view); }

    void stop() {
        synchronized (this) { stopping = true; }
        closeAll();
        unregisterIfIdle();
    }

    private void close(View view) {
        Runnable action = () -> {
            if (!open.contains(view)) return;
            try {
                // Empty the copy before closing, even if another plugin cancelled an earlier open.
                view.inventory.clear();
                if (view.inventory.getViewers().contains(view.viewer))
                    view.viewer.closeInventory();
                discard(view);
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.WARNING, "Could not close a read-only inventory; keeping its interaction guard.", error);
            }
        };
        try {
            if (AsyncHandler.isOwnedByCurrentRegion(view.viewer)) action.run();
            else AsyncHandler.syncAtEntity(view.viewer, action, () -> {
                // Retired entity cannot interact with the view anymore.
                open.remove(view);
                unregisterIfIdle();
            });
        } catch (RuntimeException | LinkageError error) {
            plugin.getLogger().log(Level.WARNING, "Could not schedule inventory close; keeping its interaction guard.", error);
        }
    }

    private void discard(View view) {
        view.inventory.clear();
        open.remove(view);
        unregisterIfIdle();
    }

    private synchronized void unregisterIfIdle() {
        if (stopping && open.isEmpty()) HandlerList.unregisterAll(this);
    }

    private static final class View implements InventoryHolder {
        final Player viewer;
        final Object session;
        final IntConsumer click;
        Inventory inventory;

        View(Player viewer, Object session, IntConsumer click) {
            this.viewer = viewer;
            this.session = session;
            this.click = click;
        }

        @Override public Inventory getInventory() { return inventory; }
    }
}
