package me.SuperRonanCraft.BetterRTP.references.customEvents;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;

public class RTP_SettingUpEvent extends RTPEvent implements Cancellable {

    Player p;
    boolean cancelled = false;

    public RTP_SettingUpEvent(Player p) {
        this.p = p;
    }

    public Player getPlayer() {
        return p;
    }

    private String cancellationReason;

    /** Optional detail for a veto; does not itself cancel the event. */
    public String getCancellationReason() { return cancellationReason; }

    public void setCancellationReason(String reason) { this.cancellationReason = reason; }

    public void setCancelled(boolean cancelled, String reason) {
        setCancelled(cancelled);
        setCancellationReason(cancelled ? reason : null);
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean b) {
        cancelled = b;
        if (!b) cancellationReason = null;
    }
}

