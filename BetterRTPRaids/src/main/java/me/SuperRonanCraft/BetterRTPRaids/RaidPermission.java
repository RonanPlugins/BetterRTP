package me.SuperRonanCraft.BetterRTPRaids;

import me.SuperRonanCraft.BetterRTP.references.PermissionCheck;

enum RaidPermission implements PermissionCheck {
    NEAR("raids.near"),
    NEAR_EXEMPT("raids.near.exempt"),
    NEAR_VIEW("raids.near.view");

    private final String node;

    RaidPermission(String node) {
        this.node = PermissionCheck.getPrefix() + node;
    }

    @Override public String getNode() { return node; }
    @Override public boolean isDev() { return false; }
}
