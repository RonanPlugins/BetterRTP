package me.SuperRonanCraft.BetterRTP.player.rtp;

import lombok.Getter;
import lombok.Setter;

public class RTP_PlayerInfo {

    @Getter @Setter boolean
            applyDelay,
            applyCooldown,
            checkCooldown,
            applyLimit,
            checkLimit,
            takeMoney,
            takeHunger;

    public RTP_PlayerInfo() {
        this(true, true, true, true, true);
    }

    public RTP_PlayerInfo(boolean applyDelay, boolean applyCooldown) {
        this(applyDelay, applyCooldown, true);
    }

    public RTP_PlayerInfo(boolean applyDelay, boolean applyCooldown, boolean checkCooldown) {
        this(applyDelay, applyCooldown, checkCooldown, true, true);
    }

    public RTP_PlayerInfo(boolean applyDelay,
                          boolean applyCooldown,
                          boolean checkCooldown,
                          boolean takeMoney,
                          boolean takeHunger) {
        // Legacy API calls treated LockAfter as a cooldown restriction.
        this(applyDelay, applyCooldown, checkCooldown, takeMoney, takeHunger,
                applyCooldown, checkCooldown);
    }

    public RTP_PlayerInfo(boolean applyDelay,
                          boolean applyCooldown,
                          boolean checkCooldown,
                          boolean takeMoney,
                          boolean takeHunger,
                          boolean applyLimit,
                          boolean checkLimit) {
        this.applyDelay = applyDelay;
        this.applyCooldown = applyCooldown;
        this.checkCooldown = checkCooldown;
        this.takeMoney = takeMoney;
        this.takeHunger = takeHunger;
        this.applyLimit = applyLimit;
        this.checkLimit = checkLimit;
    }

    public enum RTP_PLAYERINFO_FLAG {
        NODELAY, NOCOOLDOWN, IGNORECOOLDOWN, NOLIMIT, IGNORELIMIT, IGNOREMONEY, IGNOREHUNGER;
    }

}
