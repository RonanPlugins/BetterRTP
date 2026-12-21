package me.SuperRonanCraft.BetterRTP.player.rtp;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;

public enum RTP_ERROR_REQUEST_REASON {
    IS_RTPING(MessagesCore.ALREADY),
    NO_PERMISSION(MessagesCore.NOPERMISSION_WORLD),
    WORLD_DISABLED(MessagesCore.DISABLED_WORLD),
    COOLDOWN(MessagesCore.COOLDOWN),
    LIMIT(MessagesCore.LIMIT),
    LIMIT_LOCKED(MessagesCore.LOCKED),
    PRICE_ECONOMY(MessagesCore.FAILED_PRICE),
    PRICE_HUNGER(MessagesCore.FAILED_HUNGER),
    ECONOMY_UNAVAILABLE(MessagesCore.FAILED_PRICE),
    COOLDOWN_DATA_NOT_READY(MessagesCore.COOLDOWN),
    LIMIT_DATA_NOT_READY(MessagesCore.LIMIT),
    COMMAND_PERMISSION(MessagesCore.NOPERMISSION),
    INVALID_ARGUMENTS(MessagesCore.INVALID),
    INVALID_OPTIONS(MessagesCore.INVALID_PLAYER_OPTIONS),
    INVALID_WORLD(MessagesCore.NOTEXIST),
    INVALID_PLAYER(MessagesCore.NOTONLINE),
    PLAYER_OFFLINE(MessagesCore.NOTONLINE),
    INVALID_LOCATION(MessagesCore.INVALID),
    COMMAND_CANCELLED(MessagesCore.INVALID);

    @Getter private final MessagesCore msg;

    RTP_ERROR_REQUEST_REASON(MessagesCore msg) {
        this.msg = msg;
    }
}

