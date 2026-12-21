package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import com.griefdefender.api.GriefDefender;
import com.griefdefender.api.claim.Claim;
import org.bukkit.Location;

public class RTP_GriefDefender implements RegionPluginCheck {

    // NOT TESTED (3.1.0)
    // GriefDefender (v1.5.10)
    // https://www.spigotmc.org/resources/griefdefender.68900/
    public boolean check(Location loc) {
        for (Claim claim : GriefDefender.getCore().getAllClaims())
            if (claim.contains(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()))
                return false;
        return true;
    }
}
