package me.SuperRonanCraft.BetterRTPRaids;

import org.bukkit.configuration.file.FileConfiguration;

final class NearSettings {
    final boolean enabled;
    final int minRadius, maxRadius;

    NearSettings(FileConfiguration config) {
        enabled = config.getBoolean("Near.Enabled", true);
        minRadius = config.getInt("Near.MinRadius", 100);
        maxRadius = config.getInt("Near.MaxRadius", 500);
    }

    boolean valid() {
        return minRadius >= 1 && minRadius < maxRadius && maxRadius <= 30_000_000;
    }
}
