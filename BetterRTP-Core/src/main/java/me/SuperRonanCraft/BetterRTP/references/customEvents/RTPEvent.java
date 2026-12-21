package me.SuperRonanCraft.BetterRTP.references.customEvents;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public class RTPEvent extends Event {

    private static final HandlerList handler = new HandlerList();

    /** Dispatch a result notification on its recipient's owning thread. Never affects RTP eligibility. */
    public static void notifyPlayer(Player player, RTPEvent event) {
        if (Bukkit.getServer() == null) return;
        Runnable notify = () -> {
            try {
                Bukkit.getPluginManager().callEvent(event);
            } catch (RuntimeException | LinkageError error) {
                BetterRTP.getInstance().getLogger().log(java.util.logging.Level.WARNING, "Could not dispatch RTP result event", error);
            }
        };
        try {
            if (player == null) {
                if (Bukkit.isPrimaryThread()) notify.run();
                else AsyncHandler.sync(notify);
            } else if (AsyncHandler.isOwnedByCurrentRegion(player)) notify.run();
            else AsyncHandler.syncAtEntity(player, notify, () -> {});
        } catch (RuntimeException | LinkageError error) {
            BetterRTP.getInstance().getLogger().log(java.util.logging.Level.WARNING, "Could not schedule RTP result event", error);
        }
    }

    @Override
    public HandlerList getHandlers() {
        return handler;
    }

    public static HandlerList getHandlerList() {
        return handler;
    }
}

