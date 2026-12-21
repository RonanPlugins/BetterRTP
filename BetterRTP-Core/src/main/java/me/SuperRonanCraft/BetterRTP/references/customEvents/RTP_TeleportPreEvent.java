package me.SuperRonanCraft.BetterRTP.references.customEvents;

import lombok.Getter;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;

public class RTP_TeleportPreEvent extends RTPEvent implements Cancellable { //Called upon every rtp call, does not mean player will be teleported

    @Getter Player p;
    boolean cancelled;

    public RTP_TeleportPreEvent(Player p) {
        this.p = p;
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

