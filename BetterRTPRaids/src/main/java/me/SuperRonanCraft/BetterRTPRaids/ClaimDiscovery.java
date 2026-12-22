package me.SuperRonanCraft.BetterRTPRaids;

import me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins.REGIONPLUGINS;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** A provider-specific discovery request; the accumulator stores only immutable geometry. */
final class ClaimDiscovery {
    final ClaimApi api;
    final Plugin dependency;
    final REGIONPLUGINS provider;
    final BaseSettings settings;
    final World world;
    final String worldName;
    final UUID worldId;
    final UUID player;
    final String name;
    final double x, z;
    private static final UUID ZERO_UUID = new UUID(0, 0);
    final List<ClaimGeometry.Claim> results = new ArrayList<>();

    ClaimDiscovery(Plugin dependency, REGIONPLUGINS provider, BaseSettings settings, World world,
                   UUID player, String name, double x, double z) {
        this.api = new ClaimApi(dependency);
        this.dependency = dependency; this.provider = provider; this.settings = settings; this.world = world;
        this.worldName = world.getName(); this.worldId = world.getUID();
        this.player = player; this.name = name; this.x = x; this.z = z;
    }

    boolean otherOwner(Object owner) {
        return owner instanceof UUID && !player.equals(owner) && !ZERO_UUID.equals(owner);
    }

    boolean blacklisted(Object... ids) {
        for (Object id : ids) if (id != null && settings.blacklisted(provider.getSetting_name(), id.toString())) return true;
        return false;
    }

    boolean inWorld(Object value) {
        return worldName.equals(value) || worldId.equals(value) || world.equals(value);
    }

    // All corners expressed in inclusive BLOCK coordinates.
    ClaimGeometry.Area blocks(double x1, double z1, double x2, double z2) {
        return ClaimGeometry.Area.rectangle(Math.min(x1, x2), Math.min(z1, z2),
                Math.max(x1, x2) + 1, Math.max(z1, z2) + 1);
    }

    ClaimGeometry.Area corners(Location lo, Location hi) {
        if (lo == null || hi == null || !inWorld(lo.getWorld()) || !inWorld(hi.getWorld())) return null;
        return blocks(lo.getBlockX(), lo.getBlockZ(), hi.getBlockX(), hi.getBlockZ());
    }

    ClaimGeometry.Area chunk(int cx, int cz) {
        double bx = cx * 16.0, bz = cz * 16.0;
        return ClaimGeometry.Area.rectangle(bx, bz, bx + 16, bz + 16);
    }

    void nearby(List<ClaimGeometry.Area> areas, ClaimGeometry.Area area) {
        if (area != null && area.boxDistance(x, z) <= (double) settings.searchRadius + settings.maxDistance)
            areas.add(area);
    }

    void add(ClaimGeometry.Area area) {
        if (area != null) add(Collections.singletonList(area));
    }

    void add(List<ClaimGeometry.Area> areas) {
        if (areas.isEmpty()) return;
        // The exact polygon/union distance is checked later off-thread.
        for (ClaimGeometry.Area area : areas) {
            if (area.boxDistance(x, z) <= settings.searchRadius) {
                results.add(new ClaimGeometry.Claim(provider, areas));
                return;
            }
        }
    }
}
