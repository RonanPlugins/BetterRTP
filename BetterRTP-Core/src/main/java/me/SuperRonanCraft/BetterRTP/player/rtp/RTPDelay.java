package me.SuperRonanCraft.BetterRTP.player.rtp;

import com.tcoded.folialib.wrapper.task.WrappedTask;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CancelledEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_DelayTickEvent;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;

class RTPDelay implements Listener {
    private volatile WrappedTask task, countdownTask;
    private volatile boolean waiting = true, countdownStarted;
    private volatile int countdownRemaining;
    private final boolean cancelOnMove, cancelOnDamage;
    private final RTPPlayer rtp;

    RTPDelay(CommandSender sendi, RTPPlayer rtp, int delay, boolean cancelOnMove, boolean cancelOnDamage) {
        this.cancelOnMove = cancelOnMove;
        this.cancelOnDamage = cancelOnDamage;
        this.rtp = rtp;
        rtp.getOperation().onFinish(this::dispose);
        delay(sendi, delay);
    }

    private void delay(CommandSender sendi, int delay) {
        rtp.afterPreEvent(getPl().getRTP().getTeleport().beforeTeleportDelay(rtp.getPlayer(), delay), () -> {
            task = AsyncHandler.syncLater(run(sendi, this), delay * 20L);
            if (cancelOnMove || cancelOnDamage)
                Bukkit.getPluginManager().registerEvents(this, BetterRTP.getInstance());
            if (delay > 0 && hasCountdownListeners()) countdown(delay);
            if (!rtp.isActive()) dispose();
        });
    }

    // Keep the original delay deadline. The display timer is only scheduled when observed.
    private void countdown(int remaining) {
        if (!waiting || !rtp.getOperation().isActive() || !hasCountdownListeners()) return;
        countdownRemaining = remaining;
        rtp.onPlayer(() -> {
            // If an entity region was stalled, only display the most recent tick.
            if (waiting && countdownRemaining == remaining && hasCountdownListeners()) {
                countdownStarted = true;
                notifyCountdown(remaining);
            }
        });
        if (remaining > 1 && waiting && rtp.getOperation().isActive()) {
            try {
                WrappedTask next = AsyncHandler.syncLater(() -> countdown(remaining - 1), 20L);
                countdownTask = next;
                // The operation may have finished while the task was being registered.
                if (!waiting || !rtp.getOperation().isActive()) next.cancel();
            } catch (RuntimeException | LinkageError error) {
                rtp.logError(error); // Cosmetic scheduling must not prevent an RTP.
            }
        }
    }

    private boolean hasCountdownListeners() {
        return RTP_DelayTickEvent.getHandlerList().getRegisteredListeners().length != 0;
    }

    private void notifyCountdown(int remaining) {
        if (hasCountdownListeners()) {
            try {
                Bukkit.getPluginManager().callEvent(new RTP_DelayTickEvent(rtp.getPlayer(), remaining));
            } catch (RuntimeException | LinkageError error) {
                rtp.logError(error);
            }
        }
    }

    private void stopCountdown() {
        waiting = false;
        WrappedTask current = countdownTask;
        countdownTask = null;
        if (current != null) {
            try {
                current.cancel();
            } catch (RuntimeException | LinkageError error) {
                rtp.logError(error);
            }
        }
    }

    @EventHandler
    @SuppressWarnings("unused")
    private void event(PlayerMoveEvent e) {
        if (cancelOnMove)
            if (e.getPlayer().equals(rtp.getPlayer()) &&
                (e.getTo() != null &&
                        (e.getTo().getBlockX() != e.getFrom().getBlockX() ||
                        e.getTo().getBlockY() != e.getFrom().getBlockY() ||
                        e.getTo().getBlockZ() != e.getFrom().getBlockZ()))
            ) {
                cancel();
            }
    }

    @EventHandler
    @SuppressWarnings("unused")
    private void event(EntityDamageEvent e) {
        if (cancelOnDamage)
            if (e.getEntity() instanceof Player){
                if (e.getEntity().equals(rtp.getPlayer()))
                    cancel();
            }
    }

    private void dispose() {
        stopCountdown();
        dispose(task, this);
    }

    static void dispose(WrappedTask task, Listener listener) {
        try {
            if (task != null) task.cancel();
        } finally {
            HandlerList.unregisterAll(listener);
        }
    }

    private void cancel() {
        if (!waiting) return;
        stopCountdown();
        rtp.runSafely(() -> {
            try {
                getPl().getRTP().getTeleport().cancelledTeleport(rtp.getPlayer());
            } finally {
                rtp.getOperation().finish();
            }
            Bukkit.getServer().getPluginManager().callEvent(new RTP_CancelledEvent(rtp.getPlayer()));
        });
    }

    private Runnable run(final CommandSender sendi, final RTPDelay cls) {
        return () -> {
            stopCountdown();
            rtp.runSafely(() -> {
                HandlerList.unregisterAll(cls);
                // Zero is the end of the warmup (not teleport success). Notify on the
                // player's owning thread immediately before starting the location search.
                if (countdownStarted)
                    rtp.randomlyTeleport(sendi, () -> notifyCountdown(0));
                else
                    rtp.randomlyTeleport(sendi);
            });
        };
    }

    private BetterRTP getPl() {
        return BetterRTP.getInstance();
    }
}
