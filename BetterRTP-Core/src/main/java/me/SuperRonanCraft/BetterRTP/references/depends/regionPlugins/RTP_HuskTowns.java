package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import net.william278.husktowns.api.BukkitHuskTownsAPI;
import org.bukkit.Location;

public class RTP_HuskTowns implements RegionPluginCheck {

    @Override
    public boolean check(Location loc) {
        return !BukkitHuskTownsAPI.getInstance().getClaimAt(loc).isPresent();
    }
}
