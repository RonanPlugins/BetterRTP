package me.SuperRonanCraft.BetterRTP.references.file;

import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Temporary, one-time configuration upgrades. Each method only changes legacy fields,
 * before the configuration is saved. Remove individual migrations after their upgrade
 * window, or remove this class and the FileOther.migrateConfig override when none remain.
 * Normal runtime configuration readers must only read the current schema.
 */
final class ConfigMigrations {

    private ConfigMigrations() {}

    static void apply(FileOther.FILETYPE type, YamlConfiguration config) {
        if (type != FileOther.FILETYPE.CONFIG && type != FileOther.FILETYPE.EFFECTS) return;

        // The loader merges resource defaults; deliberately test only explicitly stored keys.
        boolean copyDefaults = config.options().copyDefaults();
        config.options().copyDefaults(false);
        try {
            if (type == FileOther.FILETYPE.CONFIG) {
                migrateLockAfter(config);
                migrateWorldFilter(config);
            } else {
                removeProtocolLibSound(config);
            }
        } finally {
            config.options().copyDefaults(copyDefaults);
        }
    }

    private static void migrateLockAfter(YamlConfiguration config) {
        String cooldown = "Settings.Cooldown";
        String old = cooldown + ".LockAfter";
        String limit = "Settings.Limit";
        if (!config.isSet(old)) return;
        boolean wasEnabled = !config.isSet(cooldown + ".Enabled")
                || config.getBoolean(cooldown + ".Enabled");
        if (!config.isSet(limit) && config.getInt(old) > 0) {
            config.set(limit + ".Enabled", wasEnabled);
            config.set(limit + ".Amount", config.getInt(old));
            config.set(limit + ".Time", 0);
            config.set(limit + ".PerWorld", false);
        }
        config.set(old, null);
    }

    private static void migrateWorldFilter(YamlConfiguration config) {
        String old = "DisabledWorlds";
        // Also recognize the unreleased whitelist toggle from the initial feature PR.
        String oldToggle = "DisabledWorldsIsWhitelist";
        if (config.isSet(old) && !config.isSet("WorldFilter")) {
            config.set("WorldFilter.Whitelist", config.getBoolean(oldToggle));
            config.set("WorldFilter.Worlds", config.getStringList(old));
        }
        config.set(old, null);
        config.set(oldToggle, null);
    }

    private static void removeProtocolLibSound(YamlConfiguration config) {
        config.set("Sounds.ProtocolLibSound", null);
    }
}
