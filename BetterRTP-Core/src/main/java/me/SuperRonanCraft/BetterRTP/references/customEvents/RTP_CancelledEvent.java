package me.SuperRonanCraft.BetterRTP.references.customEvents;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** A teleport request was vetoed or an active operation was cancelled. */
public class RTP_CancelledEvent extends RTPEvent {
    public enum Reason { UNKNOWN, MOVED, DAMAGED, SETUP_VETO, PRE_TELEPORT_VETO, DISCONNECTED }

    Player p;
    private final Reason reason;
    private final String detail;

    public RTP_CancelledEvent(Player p) { this(p, Reason.UNKNOWN, null); }
    public RTP_CancelledEvent(Player p, Reason reason) { this(p, reason, null); }
    public RTP_CancelledEvent(Player p, Reason reason, @Nullable String detail) {
        this.p = p;
        this.reason = Objects.requireNonNull(reason);
        this.detail = detail;
    }

    public Player getPlayer() { return p; }
    public Reason getReason() { return reason; }
    /** Optional explanation supplied by a vetoing plugin. */
    @Nullable public String getDetail() { return detail; }
}
