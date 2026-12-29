package me.SuperRonanCraft.BetterRTP.player.rtp;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import java.util.concurrent.CompletableFuture;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.effects.RTPEffect_Titles;
import me.SuperRonanCraft.BetterRTP.player.rtp.effects.RTPEffects;
import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP_Check;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPreEvent;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;

//---
//Credit to @PaperMC for PaperLib - https://github.com/PaperMC/PaperLib
//
//Use of asyncronous chunk loading and teleporting
//---

public class RTPTeleport {

    private final RTPEffects effects = new RTPEffects();

    void load() {
        effects.load();
    }

//    void cancel(Player p) { //Cancel loading chunks/teleporting
//        if (!playerLoads.containsKey(p)) return;
//        List<CompletableFuture<Chunk>> asyncChunks = playerLoads.get(p);
//        CompletableFuture.allOf(asyncChunks.toArray(new CompletableFuture[] {})).cancel(true);
//    }

    void sendPlayer(CommandSender sendi, RTPPlayer request, Location location) {
        Player p = request.getPlayer();
        WorldPlayer wPlayer = request.getWorldPlayer();
        int attempts = request.getAttempts();
        RTP_TYPE type = request.getType();
        Location oldLoc = p.getLocation();
        loadingTeleport(p, sendi);
        // Events can mutate the supplied Location in place. Preserve the validated original
        // for one-off bounds, but keep the existing trusted event behavior for normal RTP.
        Location validated = wPlayer.getRequestOptions() == null ? null : location.clone();
        RTP_TeleportEvent event = new RTP_TeleportEvent(p, location, wPlayer.getWorldtype());
        getPl().getServer().getPluginManager().callEvent(event);
        if (!request.isActive() || request.stopIfMounted()) return;
        Location eventLocation = event.getLocation();
        Location loc = validated != null && !wPlayer.getBounds().contains(eventLocation) ? validated : eventLocation;
        request.getOperation().setStage("teleporting");
        boolean recordCooldown = wPlayer.getPlayerInfo().isApplyCooldown() && HelperRTP_Check.applyCooldown(p);
        boolean recordLimit = wPlayer.getPlayerInfo().isApplyLimit() && HelperRTP_Check.applyLimit(p);
        java.util.UUID uuid = p.getUniqueId();
        AsyncHandler.teleportAsync(p, loc).whenComplete((success, error) -> {
            if ((recordCooldown || recordLimit) && error == null && Boolean.TRUE.equals(success)) {
                try {
                    getPl().getCooldowns().recordSuccessful(uuid, wPlayer.getWorld(), recordCooldown, recordLimit);
                } catch (RuntimeException ex) {
                    request.logError(ex);
                }
            }
            request.onPlayer(() -> {
                CompletableFuture<Boolean> outcome = new CompletableFuture<>();
                if (error != null) outcome.completeExceptionally(error);
                else outcome.complete(success);
                request.getOperation().complete(outcome, () -> {
                    if (!request.isActive()) return;
                    afterTeleport(p, loc, wPlayer, attempts, oldLoc, type);
                    if (sendi != p)
                        sendSuccessMsg(sendi, p.getName(), loc, wPlayer, false, attempts, true);
                    if (type == RTP_TYPE.JOIN && getPl().getSettings().isRtpOnFirstJoin_SetAsRespawn())
                        p.setBedSpawnLocation(loc, true);
                }, () -> failedTeleport(p, sendi), request::logError);
            });
        });
    }

    //Effects

    public void afterTeleport(Player p, Location loc, WorldPlayer wPlayer, int attempts, Location oldLoc, RTP_TYPE type) {
        //Only a successful rtp should run this OR '/rtp test'
        effects.getSounds().playTeleport(p);
        effects.getParticles().display(p);
        effects.getPotions().giveEffects(p);
        effects.getTitles().showTitle(RTPEffect_Titles.RTP_TITLE_TYPE.TELEPORT, p, loc, attempts, 0);
        sendSuccessMsg(p, p.getName(), loc, wPlayer, true, attempts,
                effects.getTitles().sendMsg(RTPEffect_Titles.RTP_TITLE_TYPE.TELEPORT));
        getPl().getServer().getPluginManager().callEvent(new RTP_TeleportPostEvent(p, loc, oldLoc, wPlayer, type));
    }

    public boolean beforeTeleportInstant(CommandSender sendi, Player p) {
        RTP_TeleportPreEvent event = new RTP_TeleportPreEvent(p);
        getPl().getServer().getPluginManager().callEvent(event);
        if (!event.isCancelled()) {
            effects.getSounds().playDelay(p);
            effects.getTitles().showTitle(RTPEffect_Titles.RTP_TITLE_TYPE.NODELAY, p, p.getLocation(), 0, 0);
            MessagesCore.SUCCESS_TELEPORT.sendDisplayed(sendi, null,
                    effects.getTitles().sendMsg(RTPEffect_Titles.RTP_TITLE_TYPE.NODELAY));
        }
        return event.isCancelled();
    }

    public boolean beforeTeleportDelay(Player p, int delay) {
        return beforeTeleportDelay(p, delay, () -> true, () -> {});
    }

    boolean beforeTeleportDelay(Player p, int delay, BooleanSupplier guard, Runnable displayed) {
        RTP_TeleportPreEvent event = new RTP_TeleportPreEvent(p);
        getPl().getServer().getPluginManager().callEvent(event);
        if (!event.isCancelled()) {
            effects.getSounds().playDelay(p);
            effects.getTitles().showTitle(RTPEffect_Titles.RTP_TITLE_TYPE.DELAY, p, p.getLocation(), 0, delay);
            MessagesCore.DELAY.sendDelayStart(p, delay,
                    effects.getTitles().sendMsg(RTPEffect_Titles.RTP_TITLE_TYPE.DELAY), guard, displayed);
        }
        return event.isCancelled();
    }

    public void cancelledTeleport(Player p) { //Only Delays should call this
        effects.getTitles().showTitle(RTPEffect_Titles.RTP_TITLE_TYPE.CANCEL, p, p.getLocation(), 0, 0);
        MessagesCore.MOVED.sendDisplayed(p, null,
                effects.getTitles().sendMsg(RTPEffect_Titles.RTP_TITLE_TYPE.CANCEL));
    }

    private void loadingTeleport(Player p, CommandSender sendi) {
        effects.getTitles().showTitle(RTPEffect_Titles.RTP_TITLE_TYPE.LOADING, p, p.getLocation(), 0, 0);
        if (sendStatusMessage()) {
            boolean chat = effects.getTitles().sendMsg(RTPEffect_Titles.RTP_TITLE_TYPE.LOADING);
            if (p != sendi)
                MessagesCore.SUCCESS_LOADING.sendDisplayed(sendi, null, chat);
            MessagesCore.SUCCESS_LOADING.sendDisplayed(p, null, chat);
        }
    }

    public void failedTeleport(Player p, CommandSender sendi) {
        effects.getTitles().showTitle(RTPEffect_Titles.RTP_TITLE_TYPE.FAILED, p, p.getLocation(), 0, 0);
        boolean chat = effects.getTitles().sendMsg(RTPEffect_Titles.RTP_TITLE_TYPE.FAILED);
        if (p == sendi)
            MessagesCore.FAILED_NOTSAFE.sendDisplayed(p, BetterRTP.getInstance().getRTP().maxAttempts, chat);
        else
            MessagesCore.OTHER_NOTSAFE.sendDisplayed(sendi, Arrays.asList(
                    BetterRTP.getInstance().getRTP().maxAttempts, p.getName()), chat);
    }

    //Processing

    /*private List<CompletableFuture<Chunk>> getChunks(Location loc) { //List all chunks in range to load
        List<CompletableFuture<Chunk>> asyncChunks = new ArrayList<>();
        int range = Math.round(Math.max(0, Math.min(16, getPl().getSettings().getPreloadRadius())));
        for (int x = -range; x <= range; x++)
            for (int z = -range; z <= range; z++) {
                Location locLoad = new Location(loc.getWorld(), loc.getX() + (x * 16), loc.getY(), loc.getZ() + (z * 16));
                CompletableFuture<Chunk> chunk = PaperLib.getChunkAtAsync(locLoad, true);
                asyncChunks.add(chunk);
            }
        return asyncChunks;
    }*/

    private void sendSuccessMsg(CommandSender sendi, String player, Location loc, WorldPlayer wPlayer, boolean sameAsPlayer, int attempts, boolean chat) {
        if (sameAsPlayer) {
            if (wPlayer.getPrice() == 0 || PermissionNode.BYPASS_ECONOMY.check(sendi))
                MessagesCore.SUCCESS_BYPASS.sendDisplayed(sendi, Arrays.asList(loc, attempts), chat);
            else
                MessagesCore.SUCCESS_PAID.sendDisplayed(sendi, Arrays.asList(loc, wPlayer, attempts), chat);
        } else
            MessagesCore.OTHER_SUCCESS.sendDisplayed(sendi, Arrays.asList(loc, player, attempts), chat);
    }

    private boolean sendStatusMessage() {
        return getPl().getSettings().isStatusMessages();
    }

    private BetterRTP getPl() {
        return BetterRTP.getInstance();
    }
}

