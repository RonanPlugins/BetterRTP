package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import org.bukkit.Location;

public class RTP_KingdomsX implements RegionPluginCheck {

    // NOT TESTED (3.6.12)
    // KingdomsX (v1.16.8.1.1)
    // https://www.spigotmc.org/resources/kingdomsx.77670/
    public boolean check(Location loc) {
        org.kingdoms.constants.land.Land land = org.kingdoms.constants.land.Land.getLand(loc);
        return land == null || !land.isClaimed();
    }
}
