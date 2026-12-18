package me.SuperRonanCraft.BetterRTP.references.file;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class FileOther {

    List<FILETYPE> types = new ArrayList<>();

    void load() {
        types.clear();
        for (FILETYPE type : FILETYPE.values()) {
            type.load();
            types.add(type);
        }
    }

    public enum FILETYPE implements FileData {
        CONFIG("config"),
        ECO("economy"),
        SIGNS("signs"),
        EFFECTS("effects"),
        LOCATIONS("locations"),
        PLACEHOLDERS("placeholders")
        ;

        private final String fileName;
        private final YamlConfiguration config = new YamlConfiguration();
        private final File file;

        FILETYPE(String str) {
            this.fileName = str + ".yml";
            this.file = new File(plugin().getDataFolder(), fileName);
        }

        @Override
        public Plugin plugin() {
            return BetterRTP.getInstance();
        }

        //PUBLIC
        @Override
        public YamlConfiguration getConfig() {
            return config;
        }

        @Override
        public void migrateConfig() {
            if (this == EFFECTS)
                config.set("Sounds.ProtocolLibSound", null);
            if (this == CONFIG) {
                // Inspect actual stored values, not the resource defaults.
                boolean copyDefaults = config.options().copyDefaults();
                config.options().copyDefaults(false);
                try {
                    String cooldown = "Settings.Cooldown";
                    String old = cooldown + ".LockAfter";
                    String nested = cooldown + ".Limit";
                    String limit = "Settings.Limit";
                    boolean wasEnabled = !config.isSet(cooldown + ".Enabled")
                            || config.getBoolean(cooldown + ".Enabled");
                    if (!config.isSet(limit)) {
                        if (config.isSet(nested)) {
                            // Builds of PR #282 previously kept the quota inside Cooldown.
                            config.set(limit + ".Enabled", wasEnabled);
                            config.set(limit + ".Amount", config.isSet(nested + ".Amount")
                                    ? config.getLong(nested + ".Amount") : 0);
                            config.set(limit + ".Time", config.isSet(nested + ".Time")
                                    ? config.getLong(nested + ".Time") : 86400);
                            config.set(limit + ".PerWorld", config.getBoolean(nested + ".PerWorld"));
                        } else if (config.getInt(old) > 0) {
                            config.set(limit + ".Enabled", wasEnabled);
                            config.set(limit + ".Amount", config.getInt(old));
                            config.set(limit + ".Time", 0);
                            config.set(limit + ".PerWorld", false);
                        }
                    }
                    config.set(old, null);
                    config.set(nested, null);
                } finally {
                    config.options().copyDefaults(copyDefaults);
                }
            }
        }

        public File getFile() {
            return file;
        }

        @Override
        public String fileName() {
            return fileName;
        }
    }
}
