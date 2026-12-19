package me.SuperRonanCraft.BetterRTP.player.rtp;

import java.util.concurrent.CompletableFuture;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_FailedEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_FindLocationEvent;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP_Check;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperDate;
import me.SuperRonanCraft.BetterRTP.references.messages.Message_RTP;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;
import me.SuperRonanCraft.BetterRTP.references.messages.placeholder.Placeholders;
import me.SuperRonanCraft.BetterRTP.references.database.SharedCooldownStore;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.CooldownHandler;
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
    private final SharedCooldownStore sharedStore;
    private final SharedCooldownStore.Request sharedRequest;
    private SharedCooldownStore.Lease sharedLease;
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
        this.sharedStore = getPl().getDatabaseHandler().getSharedCooldowns();
        CooldownHandler cooldowns = getPl().getCooldowns();
        boolean applicable = sharedStore != null && HelperRTP_Check.applyCooldown(player);
        boolean check = applicable && worldPlayer.getPlayerInfo().isCheckCooldown();
        boolean apply = applicable && worldPlayer.getPlayerInfo().isApplyCooldown();
        sharedRequest = check || apply ? new SharedCooldownStore.Request(player.getUniqueId(),
                worldPlayer.getWorld().getName(), cooldowns.isCooldownByWorld(), check, apply,
                worldPlayer.getCooldown(), cooldowns.getLockedAfter()) : null;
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
            try { operation.finish(); } finally { logError(error); }
        }
    }

    void afterPreEvent(boolean cancelled, Runnable continuation) {
        if (cancelled) operation.finish();
        else runSafely(continuation);
    }

    void awaitChunk(CompletableFuture<?> chunk, Runnable continuation) {
        chunk.whenComplete((result, error) -> runSafely(() -> {
            if (error != null) {
                try { operation.finish(); } finally { logError(error); }
            } else continuation.run();
        }));
    }

    void onPlayer(Runnable action) {
        runSafely(() -> AsyncHandler.syncAtEntity(player, () -> runSafely(action), operation::finish));
    }

    void checkSharedCooldown(CommandSender sendi, Runnable continuation) {
        if (sharedRequest == null) {
            continuation.run();
            return;
        }
        sharedStore.check(sharedRequest).whenComplete((decision, error) -> onPlayer(() -> {
            if (allowShared(sendi, decision, error)) continuation.run();
        }));
    }

    private boolean allowShared(CommandSender sendi, SharedCooldownStore.Decision decision, Throwable error) {
        if (error != null) {
            SharedCooldownStore.logAsync("Shared cooldown check failed.", error);
            MessagesCore.SHARED_COOLDOWN_UNAVAILABLE.send(player);
            if (sendi != player) MessagesCore.SHARED_COOLDOWN_UNAVAILABLE.send(sendi);
            operation.finish();
            return false;
        }
        getPl().getCooldowns().cacheShared(player, worldPlayer.getWorld(), decision.state);
        if (decision.allowed()) return true;
        if (decision.status == SharedCooldownStore.Status.BUSY) {
            MessagesCore.ALREADY.send(player);
            if (sendi != player) MessagesCore.ALREADY.send(sendi);
        } else {
            String time = HelperDate.total(decision.remainingMillis);
            String msg = MessagesCore.COOLDOWN.get(player, null)
                    .replace(Placeholders.COOLDOWN.name, time).replace(Placeholders.TIME.name, time);
            Message_RTP.sms(player, msg, worldPlayer);
            if (sendi != player) Message_RTP.sms(sendi, msg, worldPlayer);
        }
        operation.finish();
        return false;
    }

    private void prepareTeleport(CommandSender sendi, Location location) {
        if (sharedRequest == null) {
            chargeAndTeleport(sendi, location);
            return;
        }
        sharedStore.reserve(sharedRequest).whenComplete((decision, error) -> {
            // Register cleanup before scheduling the entity callback: a player may retire at any time.
            if (decision != null && decision.lease != null)
                operation.onFinish(decision.lease::cancelBeforeTeleport);
            onPlayer(() -> {
                if (!allowShared(sendi, decision, error)) return;
                sharedLease = decision.lease;
                chargeAndTeleport(sendi, location);
            });
        });
    }

    private void chargeAndTeleport(CommandSender sendi, Location location) {
        if (getPl().getEco().charge(player, worldPlayer)) {
            if (sharedStore == null && worldPlayer.getPlayerInfo().isApplyCooldown() && HelperRTP_Check.applyCooldown(player))
                getPl().getCooldowns().add(player, worldPlayer.getWorld());
            location.setYaw(player.getLocation().getYaw());
            location.setPitch(player.getLocation().getPitch());
            settings.teleport.sendPlayer(sendi, this, location);
        } else {
            if (sharedStore == null && worldPlayer.getPlayerInfo().applyCooldown)
                getPl().getCooldowns().removeCooldown(player, worldPlayer.getWorld());
            operation.finish();
        }
    }

    boolean beginSharedTeleport() {
        return sharedRequest == null || (sharedLease != null && sharedLease.beginTeleport());
    }

    CompletableFuture<SharedCooldownStore.State> completeSharedTeleport(boolean success) {
        return sharedLease == null ? CompletableFuture.completedFuture(null) : sharedLease.complete(success);
    }

    void randomlyTeleport(CommandSender sendi) {
        onPlayer(() -> search(sendi));
    }

    private void search(CommandSender sendi) {
        if (attempts >= settings.maxAttempts) //Cancel out, too many tries
            metMax(sendi, player);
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
                metMax(sendi, player);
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
            onPlayer(() -> prepareTeleport(sendi, tpLoc));
        } else {
            randomlyTeleport(sendi);
            QueueHandler.remove(loc);
        }
    }

    // Compressed code for MaxAttempts being met
    private void metMax(CommandSender sendi, Player p) {
        settings.teleport.failedTeleport(p, sendi);
        if (sharedStore == null) getPl().getCooldowns().removeCooldown(p, worldPlayer.getWorld());
        operation.finish();
        //RTP Failed Event
        Bukkit.getServer().getPluginManager().callEvent(new RTP_FailedEvent(this));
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