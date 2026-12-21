package me.SuperRonanCraft.BetterRTP.references.customEvents;

import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

/**
 * The remaining seconds of an accepted RTP warmup, on the player's owning thread.
 * Positive values count down from the configured delay to one. Zero means the
 * warmup completed and the location search is starting, not teleport success.
 * Cancelled/abandoned operations do not emit further ticks.
 */
public class RTP_DelayTickEvent extends RTPEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final int remainingSeconds;

    public RTP_DelayTickEvent(Player player, int remainingSeconds) {
        this.player = player;
        this.remainingSeconds = remainingSeconds;
    }

    public Player getPlayer() {
        return player;
    }

    public int getRemainingSeconds() {
        return remainingSeconds;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
