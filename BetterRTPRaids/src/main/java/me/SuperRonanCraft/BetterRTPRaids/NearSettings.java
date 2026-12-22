package me.SuperRonanCraft.BetterRTPRaids;

import org.bukkit.configuration.file.FileConfiguration;

final class NearSettings {
    final boolean enabled;
    final int minRadius, maxRadius;
    final boolean inventoryEnabled;
    final int inventoryDuration;

    NearSettings(FileConfiguration config) {
        enabled = config.getBoolean("Near.Enabled", true);
        minRadius = config.getInt("Near.MinRadius", 100);
        maxRadius = config.getInt("Near.MaxRadius", 500);
        inventoryEnabled = config.getBoolean("Near.InventoryView.Enabled", false);
        inventoryDuration = config.getInt("Near.InventoryView.Duration", 60);
    }

    boolean inventoryValid() {
        return inventoryDuration >= 1 && inventoryDuration <= 3600;
    }

    boolean valid() {
        return minRadius >= 1 && minRadius < maxRadius && maxRadius <= 30_000_000;
    }
}
