package me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins;

import org.bukkit.Location;

import java.lang.reflect.Method;

public class RTP_hClaims implements RegionPluginCheck {

    // NOT TESTED (3.1.0)
    // hClaims (v1.1.1)
    // https://www.spigotmc.org/resources/hclaims.90540/ (Local Repo)
    public boolean check(Location loc) throws ReflectiveOperationException {
        Class<?> claimHandlerClass = Class.forName("com.hakan.claim.api.ClaimHandler");
        Method hasMethod = claimHandlerClass.getDeclaredMethod("has", Location.class);
        return Boolean.FALSE.equals(hasMethod.invoke(null, loc));
    }
}
