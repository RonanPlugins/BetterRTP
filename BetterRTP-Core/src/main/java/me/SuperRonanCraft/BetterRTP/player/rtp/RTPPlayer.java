package me.SuperRonanCraft.BetterRTP.player.rtp;

import java.util.concurrent.CompletableFuture;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_FailedEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CancelledEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPreEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTPEvent;
import me.SuperRonanCraft.BetterRTP.references.depends.DepEconomy;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_FindLocationEvent;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.QueueData;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.QueueHandler;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.RTPBounds;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.RandomLocation;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;

public class RTPPlayer {

    @Getter private final Player player;
    @Getter private final RTPOperationTracker.Operation operation;
    private final RTP settings;
    @Getter WorldPlayer worldPlayer;
    @Getter RTP_TYPE type;
    @Getter int attempts;
    //List<Location> attemptedLocations = new ArrayList<>();

    RTPPlayer(Player player, RTP settings, WorldPlayer worldPlayer, RTP_TYPE type, RTPOperationTracker.Operation operation) {
        this.operation = operation;
        this.player = player;
        this.settings = settings;
        this.worldPlayer = worldPlayer;
        this.type = type;
    }

    boolean isActive() {
        if (!player.isOnline()) operation.finish();
        return operation.isActive();
    }

    void logError(Throwable error) {
        getPl().getLogger().log(java.util.logging.Level.WARNING, "RTP operation failed for " + player.getUniqueId(), error);
    }

    void runSafely(Runnable action) {
        try {
            if (isActive()) action.run();
        } catch (Throwable error) {
            fail(RTP_FailedEvent.Reason.INTERNAL_ERROR, error);
        }
    }

    void afterPreEvent(boolean cancelled, Runnable continuation) {
        afterPreEvent(cancelled, null, continuation);
    }

    void afterPreEvent(RTP_TeleportPreEvent event, Runnable continuation) {
        afterPreEvent(event.isCancelled(), event.getCancellationReason(), continuation);
    }

    private void afterPreEvent(boolean cancelled, String detail, Runnable continuation) {
        if (cancelled) cancel(RTP_CancelledEvent.Reason.PRE_TELEPORT_VETO, detail);
        else runSafely(continuation);
    }

    void cancel(RTP_CancelledEvent.Reason reason, String detail) {
        if (operation.finishIfActive())
            RTPEvent.notifyPlayer(player, new RTP_CancelledEvent(player, reason, detail));
    }

    void fail(RTP_FailedEvent.Reason reason, Throwable error) {
        if (error != null) logError(error);
        // Finalize immediately, even if an entity scheduler is retired or the server is reloading.
        // Never emit an old operation's failure after it has already been cancelled.
        if (operation.finishIfActive())
            RTPEvent.notifyPlayer(player, new RTP_FailedEvent(this, reason, error));
    }

    void awaitChunk(CompletableFuture<?> chunk, Runnable continuation) {
        chunk.whenComplete((result, error) -> runSafely(() -> {
            if (error != null) {
                fail(RTP_FailedEvent.Reason.CHUNK_LOAD_FAILED, error);
            } else continuation.run();
        }));
    }

    void onPlayer(Runnable action) {
        runSafely(() -> AsyncHandler.syncAtEntity(player, () -> runSafely(action), operation::finish));
    }

    void randomlyTeleport(CommandSender sendi) {
        randomlyTeleport(sendi, null);
    }

    void randomlyTeleport(CommandSender sendi, Runnable beforeSearch) {
        onPlayer(() -> {
            if (beforeSearch != null) {
                beforeSearch.run();
                if (!isActive()) return;
            }
            search(sendi);
        });
    }

    private void search(CommandSender sendi) {
        if (attempts >= settings.maxAttempts) //Cancel out, too many tries
            metMax(sendi, player, RTP_FailedEvent.Reason.NO_SAFE_LOCATION);
        else { //Try again to find a safe location
            //Find a location from another Plugin
            RTP_FindLocationEvent event = new RTP_FindLocationEvent(this); //Find an external plugin location
            Bukkit.getServer().getPluginManager().callEvent(event);
            //Async Location finder
            if (event.isCancelled()) {
                attempts++;
                randomlyTeleport(sendi);
                return;
            }
            RTPBounds bounds = RTPBounds.of(worldPlayer);
            if (!bounds.isValid()) {
                metMax(sendi, player, RTP_FailedEvent.Reason.INVALID_BOUNDS);
                return;
            }
            Location external = event.getLocation() == null ? null : event.getLocation().clone();
            AsyncHandler.async(() -> runSafely(() -> {
                Location loc;
                if (bounds.contains(external))
                    loc = external;
                else {
                    QueueData queueData = QueueHandler.getRandomAsync(worldPlayer);
                    //BetterRTP.getInstance().getLogger().warning("Center x " + worldPlayer.getCenterX());
                    if (queueData != null)
                        loc = queueData.getLocation();
                    else
                        loc = RandomLocation.generateLocation(bounds);
                }
                attempts++; //Add an attempt
                if (!bounds.contains(loc)) {
                    randomlyTeleport(sendi);
                    return;
                }
                // Both synchronous fallback loading and block inspection require region ownership.
                awaitChunk(AsyncHandler.atLoadedChunk(loc, () -> runSafely(() -> attempt(sendi, loc))), () -> {});
            }));
        }
    }

    private void attempt(CommandSender sendi, Location loc) {
        if (!isActive()) return;
        Location tpLoc;
        tpLoc = RandomLocation.getSafeLocation(worldPlayer.getWorldtype(), worldPlayer.getWorld(), loc, worldPlayer.getMinY(), worldPlayer.getMaxY(), worldPlayer.getBiomes());
        //attemptedLocations.add(loc);
        //Valid location?
        if (tpLoc != null && checkDepends(tpLoc)) {
            tpLoc.add(0.5, 0, 0.5); //Center location
            onPlayer(() -> {
                DepEconomy.ChargeResult charge = getPl().getEco().chargeWithReason(player, worldPlayer);
                if (charge == DepEconomy.ChargeResult.SUCCESS) {
                    //Successfully found a safe location. Record usage only on teleport completion.
                    tpLoc.setYaw(player.getLocation().getYaw());
                    tpLoc.setPitch(player.getLocation().getPitch());
                    settings.teleport.sendPlayer(sendi, this, tpLoc);
                } else {
                    RTP_FailedEvent.Reason reason;
                    switch (charge) {
                        case HUNGER: reason = RTP_FailedEvent.Reason.PRICE_HUNGER; break;
                        case ECONOMY_UNAVAILABLE: reason = RTP_FailedEvent.Reason.ECONOMY_UNAVAILABLE; break;
                        default: reason = RTP_FailedEvent.Reason.PAYMENT_FAILED;
                    }
                    fail(reason, null);
                }
            });
        } else {
            randomlyTeleport(sendi);
            QueueHandler.remove(loc);
        }
    }

    // Compressed code for MaxAttempts being met
    private void metMax(CommandSender sendi, Player p, RTP_FailedEvent.Reason reason) {
        try {
            settings.teleport.failedTeleport(p, sendi);
        } finally {
            fail(reason, null);
        }
    }

    /**
     * @param loc Location to check
     * @return True if the location is valid
     */
    public static boolean checkDepends(Location loc) {
        return RTPPluginValidation.checkLocation(loc);
    }

    private BetterRTP getPl() {
        return BetterRTP.getInstance();
    }
}
