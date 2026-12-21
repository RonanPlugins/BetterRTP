package me.SuperRonanCraft.BetterRTP.references.customEvents;

import me.SuperRonanCraft.BetterRTP.player.rtp.RTPPlayer;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.jetbrains.annotations.Nullable;

//Called when an rtp is finding a valid location
public class RTP_FindLocationEvent extends RTPEvent implements Cancellable {

    Player p;
    RTPWorld world;
    Location loc; //Used to force a location into find event
    int attempts;
    boolean cancelled;

    public RTP_FindLocationEvent(RTPPlayer rtpPlayer) {
        this.p = rtpPlayer.getPlayer();
        this.world = rtpPlayer.getWorldPlayer();
        this.attempts = rtpPlayer.getAttempts();
    }

    //A location can be pushed in if a developer wants to inject a custom location
    //Safe block code will still be run!
    public void setLocation(Location loc) {
        this.loc = loc;
    }

    @Nullable
    public Location getLocation() {
        return loc;
    }

    public RTPWorld getWorld() {
        return world;
    }

    /** Number of previous attempts, before examining this candidate. */
    public int getAttempts() { return attempts; }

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

