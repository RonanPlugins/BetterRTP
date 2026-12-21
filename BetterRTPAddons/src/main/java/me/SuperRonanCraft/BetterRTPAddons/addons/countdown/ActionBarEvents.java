package me.SuperRonanCraft.BetterRTPAddons.addons.countdown;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_ERROR_REQUEST_REASON;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_RejectedEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CancelledEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_FailedEvent;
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
    private final String error, cooldown, delay, success;
    private final AtomicBoolean warned = new AtomicBoolean();
    private volatile boolean active = true;

    ActionBarEvents(YamlConfiguration config, ActionBarSender sender) {
        this.sender = sender;
        error = config.getString("ActionBar.Error", "");
        cooldown = config.getString("ActionBar.Cooldown", "");
        delay = config.getString("ActionBar.Delay", "");
        success = config.getString("ActionBar.Success", "");
    }

    private static String reasonMessage(String message, Enum<?> reason, String detail) {
        return message.replace("%reason%", reason.name())
                .replace("%detail%", detail == null ? "" : detail);
    }

    boolean hasMessages() {
        return !error.isEmpty() || !cooldown.isEmpty() || !delay.isEmpty() || !success.isEmpty();
    }

    boolean hasDelay() {
        return !delay.isEmpty();
    }

    void unload() {
        active = false;
    }

    void onDelay(Player player, int remaining) {
        if (!hasDelay()) return;
        if (remaining == 0) {
            clear(player); // The delay ended, not the RTP.
        } else {
            showCurrent(player, delay.replace("%time%", String.valueOf(remaining)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(RTP_TeleportPostEvent event) {
        if (!success.isEmpty())
            show(event.getPlayer(), success, snapshot(event.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRejected(RTP_RejectedEvent event) {
        Player player = event.getPlayer();
        if (player == null) return; // A console-only command error has no action bar.
        // A rolling limit is another finite wait. A lifetime lock or unloaded data
        // is not a real cooldown countdown and uses the generic error instead.
        RTP_ERROR_REQUEST_REASON reason = event.getReason();
        boolean waiting = reason == RTP_ERROR_REQUEST_REASON.COOLDOWN || reason == RTP_ERROR_REQUEST_REASON.LIMIT;
        String text = reasonMessage(waiting ? cooldown : error, reason, event.getDetail());
        if (waiting) text = text.replace("%time%", String.valueOf(Math.max(0, event.getWaitSeconds())));
        if (event.getWorld() != null) text = text.replace("%world%", event.getWorld().getName());
        showCurrent(player, text);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCancelled(RTP_CancelledEvent event) {
        if (event.getReason() == RTP_CancelledEvent.Reason.DISCONNECTED) return;
        if (!error.isEmpty())
            showCurrent(event.getPlayer(), reasonMessage(error, event.getReason(), event.getDetail()));
        else if (hasDelay())
            clear(event.getPlayer()); // Remove the last countdown frame even with errors disabled.
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFailed(RTP_FailedEvent event) {
        if (error.isEmpty()) return;
        String text = withWorld(reasonMessage(error, event.getReason(), null), event.getWorld())
                .replace("%attempts%", String.valueOf(event.getAttempts()));
        onOwner(event.getPlayer(), () -> {
            // A result from an asynchronously failed, already finalized operation
            // must not overwrite the display of a new active request.
            if (event.getReason() == RTP_FailedEvent.Reason.UNKNOWN ||
                    !BetterRTP.getInstance().getRTP().getOperations().contains(event.getPlayer().getUniqueId()))
                sender.send(event.getPlayer(), AddonCountdown.render(event.getPlayer(), text, null));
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
            onOwner(player, () -> sender.send(player, AddonCountdown.render(player, text, player.getLocation())));
    }

    private void show(Player player, String text, Location location) {
        if (!text.isEmpty())
            onOwner(player, () -> sender.send(player, AddonCountdown.render(player, text, location)));
    }

    private void clear(Player player) {
        onOwner(player, () -> sender.send(player, ""));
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

