package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import cn.lunadeer.dominion.api.DominionAPI;
import org.bukkit.Location;

public class RTP_Dominion implements RegionPluginCheck {

    @Override
    public boolean check(Location loc) {
        if (!REGIONPLUGINS.DOMINION.isEnabled())
            return true;
        try {
            DominionAPI api = DominionAPI.getInstance();
            // An unavailable API cannot establish that a destination is unclaimed.
            return api != null && api.getDominion(loc) == null;
        } catch (Exception | LinkageError e) {
            e.printStackTrace();
            return false;
        }
    }
}
