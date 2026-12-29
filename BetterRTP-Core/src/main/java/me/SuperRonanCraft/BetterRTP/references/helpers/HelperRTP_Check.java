package me.SuperRonanCraft.BetterRTP.references.helpers;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_ERROR_REQUEST_REASON;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPOperationTracker;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_PlayerInfo;
import me.SuperRonanCraft.BetterRTP.references.PermissionCheck;
import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.CooldownData;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.CooldownHandler;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;

public class HelperRTP_Check {

    public static boolean isMounted(Player player) {
        return player.isInsideVehicle() || player.getVehicle() != null;
    }

    public static RTP_ERROR_REQUEST_REASON canRTP(Player player, CommandSender sendi, WorldPlayer pWorld, RTP_PlayerInfo rtpInfo) {
        if (isMounted(player)) return RTP_ERROR_REQUEST_REASON.MOUNTED;
        if (isRTPing(player)) { //Is RTP'ing
            return RTP_ERROR_REQUEST_REASON.IS_RTPING;
        }
        // Not forced and has 'betterrtp.world.<world>'
        if (sendi == player && !PermissionCheck.getAWorld(sendi, pWorld.getWorld().getName())) {
            return RTP_ERROR_REQUEST_REASON.NO_PERMISSION;
        }
        // Check the final destination, after any world override.
        if (getPl().getRTP().isWorldDisabled(pWorld.getWorld().getName())) {
            return RTP_ERROR_REQUEST_REASON.WORLD_DISABLED;
        }
        long cooldownWait = rtpInfo.isCheckCooldown() ? getOrdinaryCooldown(player, pWorld) : 0L;
        long limitWait = rtpInfo.isCheckLimit() ? getLimitWait(player, pWorld) : 0L;
        if (limitWait < 0L) return RTP_ERROR_REQUEST_REASON.LIMIT_LOCKED;
        if (limitWait > 0L && limitWait >= cooldownWait) return RTP_ERROR_REQUEST_REASON.LIMIT;
        if (cooldownWait > 0L) return RTP_ERROR_REQUEST_REASON.COOLDOWN;
        if (rtpInfo.isTakeMoney() && !getPl().getEco().hasBalance(pWorld))
            return RTP_ERROR_REQUEST_REASON.PRICE_ECONOMY;
        if (rtpInfo.isTakeHunger() && !getPl().getEco().hasHunger(pWorld))
            return RTP_ERROR_REQUEST_REASON.PRICE_HUNGER;
        return null;
    }

    private static boolean isRTPing(Player player) {
        return getPl().getRTP().getOperations().contains(player.getUniqueId());
    }

    public static int timeoutLeft(Player player) {
        RTPOperationTracker.Operation operation = getPl().getRTP().getOperations().get(player.getUniqueId());
        return operation == null ? 0 : operation.secondsLeft();
    }

    public static boolean isCoolingDown(Player player, WorldPlayer pWorld) {
        // Legacy API: availability reflects both time-based restrictions.
        return getCooldown(player, pWorld) != 0L;
    }

    public static boolean isLocked(Player player) {
        return getPl().getCooldowns().locked(player);
    }

    /** Legacy combined availability wait, including old lifetime LockAfter behavior. */
    public static long getCooldown(Player player, WorldPlayer pWorld) {
        long limit = getLimitWait(player, pWorld);
        return limit < 0L ? -1L : Math.max(limit, getOrdinaryCooldown(player, pWorld));
    }

    public static long getOrdinaryCooldown(Player player, WorldPlayer pWorld) {
        if (!applyCooldown(player)) return 0L;
        CooldownHandler cooldownHandler = getPl().getCooldowns();
        if (!cooldownHandler.isLoaded() || !cooldownHandler.loadedPlayer(player)) return 1L;
        CooldownData cooldownData = cooldownHandler.get(player, pWorld.getWorld());
        return cooldownData == null || cooldownData.getTime() == 0
                ? 0L : Math.max(0L, cooldownHandler.timeLeft(player, cooldownData, pWorld));
    }

    public static long getLimitWait(Player player, WorldPlayer pWorld) {
        if (!applyLimit(player)) return 0L;
        CooldownHandler cooldownHandler = getPl().getCooldowns();
        if (!cooldownHandler.isLoaded() || !cooldownHandler.loadedPlayer(player)) return 1L;
        return cooldownHandler.limitWait(player, pWorld.getWorld());
    }

    public static boolean applyLimit(Player player) {
        return getPl().getCooldowns().isLimitEnabled()
                && !PermissionNode.BYPASS_LIMIT.check(player);
    }

    public static boolean applyCooldown(Player player) {
        return getPl().getCooldowns().isEnabled()
                && !PermissionNode.BYPASS_COOLDOWN.check(player);
    }

    public static boolean applyDelay(Player player) {
        return getPl().getSettings().isDelayEnabled()
                && getPl().getSettings().getDelayTime() > 0
                && !PermissionNode.BYPASS_DELAY.check(player);
    }

    private static BetterRTP getPl() {
        return BetterRTP.getInstance();
    }
}
