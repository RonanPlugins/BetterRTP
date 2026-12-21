package me.SuperRonanCraft.BetterRTP.references.customEvents;

import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_ERROR_REQUEST_REASON;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/** An RTP request was refused before an operation began. Observational, not cancellable. */
public class RTP_RejectedEvent extends RTPEvent {
    private static final HandlerList handlers = new HandlerList();
    private final CommandSender sender;
    private final Player player;
    private final World world;
    private final RTP_ERROR_REQUEST_REASON reason;
    private final long waitMillis;
    private final String detail;

    public RTP_RejectedEvent(CommandSender sender, @Nullable Player player, @Nullable World world,
                             RTP_ERROR_REQUEST_REASON reason, long waitMillis, @Nullable String detail) {
        this.sender = Objects.requireNonNull(sender);
        this.player = player;
        this.world = world;
        this.reason = Objects.requireNonNull(reason);
        this.waitMillis = waitMillis;
        this.detail = detail;
    }

    public CommandSender getSender() { return sender; }
    /** Recipient of the rejection; null for a console-only command error. */
    @Nullable public Player getPlayer() { return player; }
    @Nullable public World getWorld() { return world; }
    public RTP_ERROR_REQUEST_REASON getReason() { return reason; }
    /** Remaining wait in milliseconds, -1 for a lifetime lock, 0 when not applicable. */
    public long getWaitMillis() { return waitMillis; }
    /** Round a positive wait up to the next whole second. */
    public long getWaitSeconds() { return waitMillis <= 0 ? waitMillis : 1 + (waitMillis - 1) / 1000; }
    @Nullable public String getDetail() { return detail; }

    /** Command validation errors belong to the sender, not an unrelated target. */
    public static void command(CommandSender sender, RTP_ERROR_REQUEST_REASON reason, @Nullable String detail) {
        Player player = sender instanceof Player ? (Player) sender : null;
        RTPEvent.notifyPlayer(player, new RTP_RejectedEvent(sender, player, null, reason, 0, detail));
    }

    @Override public HandlerList getHandlers() { return handlers; }
    public static HandlerList getHandlerList() { return handlers; }
}
