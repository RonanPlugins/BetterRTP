package me.SuperRonanCraft.BetterRTP.references.customEvents;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPPlayer;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;

/** Terminal failure of a started RTP; not an initial eligibility rejection. */
@Getter public class RTP_FailedEvent extends RTPEvent {

    Player p;
    RTPWorld world;
    int attempts;

    public enum Reason {
        UNKNOWN, NO_SAFE_LOCATION, INVALID_BOUNDS, PAYMENT_FAILED, ECONOMY_UNAVAILABLE,
        PRICE_HUNGER, CHUNK_LOAD_FAILED, TELEPORT_REJECTED, TELEPORT_ERROR, INTERNAL_ERROR
    }

    private final Reason reason;
    @Nullable private final Throwable cause;

    public RTP_FailedEvent(RTPPlayer rtpPlayer) { this(rtpPlayer, Reason.UNKNOWN, null); }
    public RTP_FailedEvent(RTPPlayer rtpPlayer, Reason reason) { this(rtpPlayer, reason, null); }
    public RTP_FailedEvent(RTPPlayer rtpPlayer, Reason reason, @Nullable Throwable cause) {
        this.reason = Objects.requireNonNull(reason);
        this.cause = cause;
        this.p = rtpPlayer.getPlayer();
        this.world = rtpPlayer.getWorldPlayer();
        this.attempts = rtpPlayer.getAttempts();
    }

    public Player getPlayer() { return p; }
}

