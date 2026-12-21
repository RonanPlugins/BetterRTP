package me.SuperRonanCraft.BetterRTP.player.rtp;

import me.SuperRonanCraft.BetterRTP.references.depends.DependencyGuard;
import me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins.REGIONPLUGINS;
import me.SuperRonanCraft.BetterRTP.references.settings.SoftDepends;
import org.bukkit.Location;
import org.bukkit.plugin.Plugin;

public class RTPPluginValidation {

    /**
     * Runs on the destination's owning thread (main thread on Spigot, region thread on Folia).
     * A configured, installed protection plugin must confirm that a candidate is safe.
     */
    public static boolean checkLocation(Location loc) {
        for (REGIONPLUGINS validator : REGIONPLUGINS.values()) {
            SoftDepends.RegionPlugin state = validator.getPlugin();
            if (!state.isRespecting())
                continue;
            boolean safe = DependencyGuard.call(validator.getSetting_name(),
                    "Protection lookup failed; rejecting destinations. Check plugin availability and API compatibility.",
                    false, () -> {
                        Plugin dependency = SoftDepends.findDependency(validator);
                        if (dependency != null)
                            state.setDetected(true);
                        boolean enabled = dependency != null && dependency.isEnabled();
                        state.setEnabled(enabled);
                        if (!enabled) {
                            if (state.isDetected())
                                throw new IllegalStateException("Protection plugin is no longer enabled");
                            // A configured but never installed dependency is optional, as before.
                            return true;
                        }
                        return validator.getValidator().check(loc);
                    });
            if (!safe)
                return false;
        }
        return true;
    }
}
