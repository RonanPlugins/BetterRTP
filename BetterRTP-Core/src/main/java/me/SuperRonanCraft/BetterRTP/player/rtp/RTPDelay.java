package me.SuperRonanCraft.BetterRTP.player.rtp;

import com.tcoded.folialib.wrapper.task.WrappedTask;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.effects.RTPEffect_ActionBar;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CancelledEvent;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

class RTPDelay implements Listener {
    private volatile WrappedTask task;
    private final Queue<WrappedTask> warnings = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean waiting = new AtomicBoolean(true);
    private final AtomicBoolean displayed = new AtomicBoolean();
    private final AtomicInteger latestWarning = new AtomicInteger(Integer.MAX_VALUE);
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
        rtp.afterPreEvent(getPl().getRTP().getTeleport().beforeTeleportDelay(rtp.getPlayer(), delay,
                () -> waiting.get() && rtp.getOperation().isActive() && latestWarning.get() == Integer.MAX_VALUE,
                () -> displayed.set(true)), () -> {
            rtp.getOperation().setStage("waiting for the teleport delay");
            task = AsyncHandler.syncLater(run(sendi, this), delay * 20L);
            if (cancelOnMove || cancelOnDamage)
                Bukkit.getPluginManager().registerEvents(this, BetterRTP.getInstance());
            scheduleWarnings(delay);
            if (!rtp.isActive()) dispose();
        });
    }

    private void scheduleWarnings(int delay) {
        if (delay <= 0 || !waiting.get() || !rtp.getOperation().isActive()) return;
        for (int remaining : RTPEffect_ActionBar.delayWarnings().keySet()) {
            if (remaining >= delay || !waiting.get()) continue;
            try {
                WrappedTask warning = AsyncHandler.syncLater(() -> showWarning(remaining), (delay - remaining) * 20L);
                warnings.add(warning);
                // Cleanup may have run while the scheduler registered the task.
                if (!waiting.get() || !rtp.getOperation().isActive()) {
                    warnings.remove(warning);
                    warning.cancel();
                }
            } catch (RuntimeException | LinkageError error) {
                rtp.logError(error); // A cosmetic timer must not abort a teleport.
            }
        }
    }

    private void showWarning(int remaining) {
        if (!waiting.get() || !rtp.getOperation().isActive()) return;
        latestWarning.accumulateAndGet(remaining, Math::min);
        RTPEffect_ActionBar.delay(rtp.getPlayer(), remaining,
                () -> waiting.get() && rtp.getOperation().isActive() && latestWarning.get() == remaining,
                () -> displayed.set(true));
    }

    private void stopWarnings() {
        waiting.set(false);
        WrappedTask warning;
        while ((warning = warnings.poll()) != null) {
            try { warning.cancel(); }
            catch (RuntimeException | LinkageError error) { rtp.logError(error); }
        }
    }

    private void clearWarning() {
        if (displayed.getAndSet(false))
            RTPEffect_ActionBar.clearDelay(rtp.getPlayer(), () -> rtp.getOperation().isActive());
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
        stopWarnings();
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
        if (!waiting.compareAndSet(true, false)) return;
        stopWarnings();
        rtp.runSafely(() -> {
            try {
                clearWarning();
                getPl().getRTP().getTeleport().cancelledTeleport(rtp.getPlayer());
            } finally {
                rtp.getOperation().finish();
            }
            Bukkit.getServer().getPluginManager().callEvent(new RTP_CancelledEvent(rtp.getPlayer()));
        });
    }

    private Runnable run(final CommandSender sendi, final RTPDelay cls) {
        return () -> {
            if (!waiting.compareAndSet(true, false)) return;
            stopWarnings();
            rtp.runSafely(() -> {
                HandlerList.unregisterAll(cls);
                // Clear only a frame this operation actually displayed, immediately before search.
                rtp.randomlyTeleport(sendi, this::clearWarning);
            });
        };
    }

    private BetterRTP getPl() {
        return BetterRTP.getInstance();
    }
}

