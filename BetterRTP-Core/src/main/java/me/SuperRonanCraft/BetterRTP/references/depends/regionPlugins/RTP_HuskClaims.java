package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import net.william278.huskclaims.BukkitHuskClaims;
import net.william278.huskclaims.api.BukkitHuskClaimsAPI;
import org.bukkit.Location;

public class RTP_HuskClaims implements RegionPluginCheck {

    @Override
    public boolean check(Location loc) {
        return !BukkitHuskClaimsAPI.getInstance().getClaimAt(BukkitHuskClaims.Adapter.adapt(loc)).isPresent();
    }
}
