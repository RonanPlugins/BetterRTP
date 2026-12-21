package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import cn.lunadeer.dominion.api.DominionAPI;
import org.bukkit.Location;

public class RTP_Dominion implements RegionPluginCheck {

    @Override
    public boolean check(Location loc) {
        DominionAPI api = DominionAPI.getInstance();
        if (api == null)
            throw new IllegalStateException("Dominion API is unavailable");
        return api.getDominion(loc) == null;
    }
}
