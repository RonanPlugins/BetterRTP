package me.SuperRonanCraft.BetterRTPAddons.addons.actionbar;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CancelledEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_FailedEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_SettingUpEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPreEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import me.SuperRonanCraft.BetterRTPAddons.Main;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

/** Observe actual Core lifecycle events; never infer a rejection from a command or rerun RTP checks. */
final class ActionBarEvents implements Listener {
    private final ActionBarSender sender;
    private final String error, success;
    private final AtomicBoolean warned = new AtomicBoolean();
    private volatile boolean active = true;

    ActionBarEvents(YamlConfiguration config, ActionBarSender sender) {
        this.sender = sender;
        error = config.getString("ActionBar.Error", "");
        success = config.getString("ActionBar.Success", "");
    }

    boolean hasMessages() {
        return !error.isEmpty() || !success.isEmpty();
    }

    void unload() {
        active = false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(RTP_TeleportPostEvent event) {
        if (!success.isEmpty())
            show(event.getPlayer(), success, snapshot(event.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSetup(RTP_SettingUpEvent event) {
        if (event.isCancelled()) showCurrent(event.getPlayer(), error);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPre(RTP_TeleportPreEvent event) {
        if (event.isCancelled()) showCurrent(event.getP(), error);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCancelled(RTP_CancelledEvent event) {
        if (!error.isEmpty())
            showCurrent(event.getPlayer(), error);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFailed(RTP_FailedEvent event) {
        if (error.isEmpty()) return;
        String text = withWorld(error, event.getWorld())
                .replace("%attempts%", String.valueOf(event.getAttempts()));
        onOwner(event.getP(), () -> {
            // An already-finalized request must not overwrite a newer active RTP.
            if (!BetterRTP.getInstance().getRTP().getOperations().contains(event.getP().getUniqueId()))
                sender.send(event.getP(), AddonActionBar.render(event.getP(), text, null));
        });
    }

    private static Location snapshot(Location location) {
        return location == null ? null : location.clone();
    }

    private static String withWorld(String text, RTPWorld settings) {
        World world = settings == null ? null : settings.getWorld();
        return world == null ? text : text.replace("%world%", world.getName());
    }

    private void showCurrent(Player player, String text) {
        if (!text.isEmpty())
            onOwner(player, () -> sender.send(player, AddonActionBar.render(player, text, player.getLocation())));
    }

    private void show(Player player, String text, Location location) {
        if (!text.isEmpty())
            onOwner(player, () -> sender.send(player, AddonActionBar.render(player, text, location)));
    }

    private void onOwner(Player player, Runnable display) {
        if (!active || !sender.isAvailable()) return;
        Runnable guarded = () -> {
            if (!active || !sender.isAvailable() || !player.isOnline()) return;
            try {
                display.run();
            } catch (RuntimeException | LinkageError error) {
                warn(error);
            }
        };
        try {
            // Do not assume the event caller owns the target player on Folia.
            if (AsyncHandler.isOwnedByCurrentRegion(player))
                guarded.run();
            else
                AsyncHandler.syncAtEntity(player, guarded, () -> {});
        } catch (RuntimeException | LinkageError error) {
            warn(error);
        }
    }

    private void warn(Throwable error) {
        if (warned.compareAndSet(false, true))
            Main.getInstance().getLogger().log(Level.WARNING, "Could not display an RTP action-bar message.", error);
    }
}

