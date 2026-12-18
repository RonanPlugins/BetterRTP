package me.SuperRonanCraft.BetterRTP.references;

import lombok.Getter;

@Getter
public enum PermissionNode implements PermissionCheck {

    ADMIN("admin"),
    USE("use"),
    BYPASS_ECONOMY("bypass.economy"),
    BYPASS_HUNGER("bypass.hunger"),
    BYPASS_COOLDOWN("bypass.cooldown"),
    BYPASS_LIMIT("bypass.limit"),
    BYPASS_DELAY("bypass.delay"),
    BYPASS_LOCATION("bypass.location"), //Ability to bypass `UseLocationsInSameWorld` if enabled in location.yml
    RELOAD("reload"),
    RESET_LIMIT("resetlimit"),
    SETTINGS("settings"),
    INFO("info"),
    UPDATER("updater"),
    RTP_OTHER("player"),
    RTP_PLAYER_OVERRIDE("player.override"),
    BIOME("biome"),
    WORLD("world"),
    SIGN_CREATE("sign"),
    VERSION("version"),
    EDIT("edit"),
    EDITOR("editor"),
    LOCATION("location"),
    DEVELOPER("DEVELOPER_PERM"),
    ;

    private final String node;

    PermissionNode(String node) {
        this.node = PermissionCheck.getPrefix() + node;
    }

    @Override public boolean isDev() {
        return this == DEVELOPER;
    }
}
