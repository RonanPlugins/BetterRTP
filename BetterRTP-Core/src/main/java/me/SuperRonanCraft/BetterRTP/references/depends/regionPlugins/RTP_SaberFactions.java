package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import org.bukkit.Location;

import com.massivecraft.factions.Board;
import com.massivecraft.factions.FLocation;
import com.massivecraft.factions.Faction;

public class RTP_SaberFactions implements RegionPluginCheck {

    // NOT TESTED (3.4.5)
    // SaberFactions (v2.0.1)
    // https://www.spigotmc.org/resources/saberfactions.69771/
    public boolean check(Location loc) {
        Faction faction = Board.getInstance().getFactionAt(new FLocation(loc));
        return faction == null || faction.isWilderness() || faction.isSafeZone();
    }
}
