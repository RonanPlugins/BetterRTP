package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import org.bukkit.Location;

import net.crashcraft.crashclaim.CrashClaim;

public class RTP_CrashClaim implements RegionPluginCheck {

    // NOT TESTED (3.6.9)
    // CrashClaim (1.0.39)
    // https://www.spigotmc.org/resources/crashclaim-claiming-plugin.94037/
    public boolean check(Location loc) {
        return CrashClaim.getPlugin().getApi().getClaim(loc) == null; // no claim = valid
    }
}
