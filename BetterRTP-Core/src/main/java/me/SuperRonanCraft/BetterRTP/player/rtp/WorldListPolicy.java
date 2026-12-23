package me.SuperRonanCraft.BetterRTP.player.rtp;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Immutable policy published as a single snapshot on reload, safe for asynchronous lookups. */
final class WorldListPolicy {
    private final boolean whitelist;
    private final List<String> names;
    private final Set<String> membership;

    WorldListPolicy(boolean whitelist, List<String> names) {
        this.whitelist = whitelist;
        this.names = new ArrayList<>(names);
        this.membership = new HashSet<>(names);
    }

    boolean isDisabled(String worldName) {
        return worldName == null || whitelist != membership.contains(worldName);
    }

    boolean isWhitelist() {
        return whitelist;
    }

    List<String> configuredNames() {
        return new ArrayList<>(names);
    }
}
