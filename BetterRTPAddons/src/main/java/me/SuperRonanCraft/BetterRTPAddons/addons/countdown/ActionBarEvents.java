package me.SuperRonanCraft.BetterRTPAddons.addons.countdown;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_ERROR_REQUEST_REASON;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_RejectedEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CancelledEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_FailedEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_FindLocationEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_SettingUpEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPreEvent;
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

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

/** Observe actual Core lifecycle events; never infer a rejection from a command or rerun RTP checks. */
final class ActionBarEvents implements Listener {
    private final ActionBarSender sender;
    private final String settingUp, preTeleport, delay, searching, loading, teleport, cancelled, failed, rejected;
    private final Map<String, String> reasons = new HashMap<>();
    private final AtomicBoolean warned = new AtomicBoolean();
    private volatile boolean active = true;

    ActionBarEvents(YamlConfiguration config, ActionBarSender sender) {
        this.sender = sender;
        settingUp = config.getString("ActionBar.SettingUp", "");
        preTeleport = config.getString("ActionBar.PreTeleport", "");
        delay = config.getString("ActionBar.Delay", "");
        searching = config.getString("ActionBar.Searching", "");
        loading = config.getString("ActionBar.Loading", "");
        teleport = config.getString("ActionBar.Teleport", "");
        cancelled = config.getString("ActionBar.Cancelled", "");
        failed = config.getString("ActionBar.Failed", "");
        rejected = config.getString("ActionBar.Rejected", "");
        readReasons(config, RTP_ERROR_REQUEST_REASON.values());
        readReasons(config, RTP_CancelledEvent.Reason.values());
        readReasons(config, RTP_FailedEvent.Reason.values());
    }

    private void readReasons(YamlConfiguration config, Enum<?>[] values) {
        for (Enum<?> reason : values) {
            String text = config.getString("ActionBar.Reasons." + reason.name(), null);
            if (text != null) reasons.put(reason.name(), text);
        }
    }

    private String reasonMessage(Enum<?> reason, String fallback, String detail) {
        return reasons.getOrDefault(reason.name(), fallback)
                .replace("%reason%", reason.name())
                .replace("%detail%", detail == null ? "" : detail);
    }

    boolean hasMessages() {
        return !settingUp.isEmpty() || !preTeleport.isEmpty() || !delay.isEmpty() || !searching.isEmpty()
                || !loading.isEmpty() || !teleport.isEmpty() || !cancelled.isEmpty() || !failed.isEmpty()
                || !rejected.isEmpty() || reasons.values().stream().anyMatch(text -> !text.isEmpty());
    }

    boolean hasDelay() {
        return !delay.isEmpty();
    }

    void unload() {
        active = false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSettingUp(RTP_SettingUpEvent event) {
        if (!event.isCancelled()) showCurrent(event.getPlayer(), settingUp);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreTeleport(RTP_TeleportPreEvent event) {
        if (!event.isCancelled()) showCurrent(event.getP(), preTeleport);
    }

    void onDelay(Player player, int remaining) {
        if (!hasDelay()) return;
        if (remaining == 0) {
            clear(player); // The delay ended, not the RTP. Searching/Failed follows on Core's thread.
        } else {
            showCurrent(player, delay.replace("%time%", String.valueOf(remaining)));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onSearching(RTP_FindLocationEvent event) {
        // Cancelling this event rejects one candidate, not the entire teleport.
        if (!searching.isEmpty())
            show(event.getPlayer(), withWorld(searching, event.getWorld()), null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoading(RTP_TeleportEvent event) {
        if (!loading.isEmpty())
            show(event.getPlayer(), loading, snapshot(event.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(RTP_TeleportPostEvent event) {
        if (!teleport.isEmpty())
            show(event.getPlayer(), teleport, snapshot(event.getLocation()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRejected(RTP_RejectedEvent event) {
        Player player = event.getPlayer();
        if (player == null) return; // A console-only command error has no action bar.
        String text = reasonMessage(event.getReason(), rejected, event.getDetail())
                .replace("%time%", String.valueOf(Math.max(0, event.getWaitSeconds())));
        if (event.getWorld() != null) text = text.replace("%world%", event.getWorld().getName());
        showCurrent(player, text);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCancelled(RTP_CancelledEvent event) {
        if (event.getReason() == RTP_CancelledEvent.Reason.DISCONNECTED) return;
        String text = reasonMessage(event.getReason(), cancelled, event.getDetail());
        if (!text.isEmpty())
            showCurrent(event.getPlayer(), text);
        else if (hasDelay())
            clear(event.getPlayer()); // Remove the last countdown frame if cancellation text is disabled.
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onFailed(RTP_FailedEvent event) {
        String text = withWorld(reasonMessage(event.getReason(), failed, null), event.getWorld())
                .replace("%attempts%", String.valueOf(event.getAttempts()));
        if (!text.isEmpty())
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
            // Setup/pre can be invoked by another player or plugin; do not assume
            // their calling thread owns the target on Folia.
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

