package me.SuperRonanCraft.BetterRTP.references.settings;

import lombok.Getter;
import lombok.Setter;
import me.SuperRonanCraft.BetterRTP.references.depends.DependencyGuard;
import me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins.REGIONPLUGINS;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.file.FileOther;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.util.logging.Level;

public class SoftDepends {

    void load() {
        for (REGIONPLUGINS plugin : REGIONPLUGINS.values())
            registerPlugin(plugin);
    }

    public void registerPlugin(REGIONPLUGINS pl) {
        FileOther.FILETYPE config = BetterRTP.getInstance().getFiles().getType(FileOther.FILETYPE.CONFIG);
        RegionPlugin state = pl.getPlugin();
        state.setRespecting(config.getBoolean("Settings.Respect." + pl.getSetting_name()));
        Plugin dependency = state.isRespecting() ? findDependency(pl) : null;
        state.setDetected(dependency != null);
        state.setEnabled(dependency != null && dependency.isEnabled());
        if (state.isRespecting()) {
            debug("Respecting `" + pl.getSetting_name() + "` was " + (state.isEnabled() ? "SUCCESSFULLY" : "NOT") + " registered");
            if (dependency == null)
                DependencyGuard.warnOnce(pl.getSetting_name() + " (not installed)",
                        "Protection is configured but the plugin is not installed; skipping this hook.", null);
            else if (!dependency.isEnabled())
                DependencyGuard.warnOnce(pl.getSetting_name(),
                        "Protection is configured but the plugin is disabled; rejecting destinations.", null);
        }
    }

    /** Prefer an enabled canonical name or alias; otherwise return the installed disabled plugin. */
    public static Plugin findDependency(REGIONPLUGINS pl) {
        Plugin found = Bukkit.getPluginManager().getPlugin(pl.getPluginyml_name());
        if (found != null && found.isEnabled())
            return found;
        for (String alias : pl.getPluginyml_aliases()) {
            Plugin candidate = Bukkit.getPluginManager().getPlugin(alias);
            if (candidate != null && candidate.isEnabled())
                return candidate;
            if (found == null)
                found = candidate;
        }
        return found;
    }

    @Setter
    @Getter
    static public class RegionPlugin {
        private volatile boolean respecting;
        private volatile boolean enabled;
        private volatile boolean detected;
    }

    private void debug(String str) {
        if (BetterRTP.getInstance().getSettings().isDebug())
            BetterRTP.getInstance().getLogger().log(Level.INFO, str);
    }
}
