package me.SuperRonanCraft.BetterRTPRaids;

import me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins.REGIONPLUGINS;
import me.SuperRonanCraft.BetterRTP.references.settings.SoftDepends;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/** Optional adapters are loaded only after Core's Respect setting and the live dependency are confirmed. */
final class BaseClaimProviders {
    static final REGIONPLUGINS[] SUPPORTED = {
            REGIONPLUGINS.WORLDGUARD, REGIONPLUGINS.TOWNY, REGIONPLUGINS.DOMINION,
            REGIONPLUGINS.GRIEFPREVENTION, REGIONPLUGINS.GRIEFDEFENDER, REGIONPLUGINS.HUSKCLAIMS,
            REGIONPLUGINS.HUSKTOWNS, REGIONPLUGINS.LANDS, REGIONPLUGINS.PUEBLOS,
            REGIONPLUGINS.REDPROTECT, REGIONPLUGINS.RESIDENCE, REGIONPLUGINS.ULTIMATECLAIMS,
            REGIONPLUGINS.XCLAIM, REGIONPLUGINS.KINGDOMSX, REGIONPLUGINS.FACTIONSUUID,
            REGIONPLUGINS.SABERFACTIONS
    };
    private static final Set<REGIONPLUGINS> WARNED = ConcurrentHashMap.newKeySet();

    static boolean enabled(REGIONPLUGINS provider) {
        if (!provider.getPlugin().isRespecting() || !provider.isEnabled()) return false;
        Plugin dependency = SoftDepends.findDependency(provider);
        return dependency != null && dependency.isEnabled();
    }

    static List<ClaimGeometry.Claim> discover(Main plugin, BaseSettings settings, World world,
                                              UUID player, String name, double x, double z) {
        List<ClaimGeometry.Claim> result = new ArrayList<>();
        boolean factionsRead = false;
        for (REGIONPLUGINS provider : SUPPORTED) {
            if (provider == REGIONPLUGINS.KINGDOMSX || !enabled(provider)) continue;
            if (provider == REGIONPLUGINS.SABERFACTIONS && factionsRead) continue;
            try {
                switch (provider) {
                    case WORLDGUARD: result.addAll(WorldGuardClaims.read(settings, world, player, name, x, z)); break;
                    case TOWNY: result.addAll(TownyClaims.read(settings, world, player, x, z)); break;
                    default:
                        Plugin dependency = SoftDepends.findDependency(provider);
                        if (dependency == null || !dependency.isEnabled()) continue;
                        ClaimDiscovery d = new ClaimDiscovery(dependency, provider, settings, world, player, name, x, z);
                        switch (provider) {
                            case DOMINION: RectangularClaimProviders.dominion(d); break;
                            case GRIEFPREVENTION: RectangularClaimProviders.griefPrevention(d); break;
                            case GRIEFDEFENDER: RectangularClaimProviders.griefDefender(d); break;
                            case HUSKCLAIMS: RectangularClaimProviders.huskClaims(d); break;
                            case PUEBLOS: RectangularClaimProviders.pueblos(d); break;
                            case REDPROTECT: RectangularClaimProviders.redProtect(d); break;
                            case RESIDENCE: RectangularClaimProviders.residence(d); break;
                            case HUSKTOWNS: ChunkClaimProviders.huskTowns(d); break;
                            case LANDS: ChunkClaimProviders.lands(d); break;
                            case ULTIMATECLAIMS: ChunkClaimProviders.ultimateClaims(d); break;
                            case XCLAIM: ChunkClaimProviders.xClaim(d); break;
                            case FACTIONSUUID:
                            case SABERFACTIONS:
                                ChunkClaimProviders.factions(d); factionsRead = true; break;
                            default: break;
                        }
                        result.addAll(d.results);
                        break;
                }
                WARNED.remove(provider);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                // Skip the entire provider if its API is unavailable or incompatible. Do not
                // use a partial footprint or fall back to inspecting/loading arbitrary chunks.
                warn(plugin, provider, error);
            }
        }
        return result;
    }

    // Kingdoms may read uncached kingdom records from its database; its public API
    // recommends asynchronous enumeration. Capture the dependency/world on the global
    // scheduler, then read only UUIDs, names and coordinate records off-thread.
    static ClaimDiscovery prepareKingdoms(BaseSettings settings, World world, UUID player, String name, double x, double z) {
        REGIONPLUGINS provider = REGIONPLUGINS.KINGDOMSX;
        if (!enabled(provider)) return null;
        Plugin dependency = SoftDepends.findDependency(provider);
        return dependency == null || !dependency.isEnabled() ? null
                : new ClaimDiscovery(dependency, provider, settings, world, player, name, x, z);
    }

    static void discoverKingdoms(Main plugin, ClaimDiscovery discovery, List<ClaimGeometry.Claim> result) {
        if (discovery == null) return;
        try {
            ChunkClaimProviders.kingdoms(discovery);
            result.addAll(discovery.results);
            WARNED.remove(discovery.provider);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            warn(plugin, discovery.provider, error);
        }
    }

    private static void warn(Main plugin, REGIONPLUGINS provider, Throwable error) {
        if (WARNED.add(provider))
            plugin.getLogger().log(Level.WARNING, "Could not discover " + provider.getSetting_name()
                    + " claims; skipping this provider for RTP Base.", error);
    }

    private static final class WorldGuardClaims {
        static List<ClaimGeometry.Claim> read(BaseSettings settings, World world, UUID player, String name,
                                              double x, double z) {
            com.sk89q.worldguard.protection.managers.RegionManager manager =
                    com.sk89q.worldguard.WorldGuard.getInstance().getPlatform().getRegionContainer()
                            .get(com.sk89q.worldedit.bukkit.BukkitAdapter.adapt(world));
            if (manager == null) return Collections.emptyList();
            List<ClaimGeometry.Claim> result = new ArrayList<>();
            for (com.sk89q.worldguard.protection.regions.ProtectedRegion region : manager.getRegions().values()) {
                if (region.getId().equalsIgnoreCase("__global__") || settings.blacklisted("WorldGuard", region.getId())) continue;
                // Only explicitly player-owned claims. Group-based ownership/membership is not
                // reliably resolvable from an offline UUID on every WorldGuard/permission version.
                com.sk89q.worldguard.domains.DefaultDomain owners = region.getOwners();
                if (owners.getUniqueIds().isEmpty() && owners.getPlayers().isEmpty()) continue;
                boolean excluded = false;
                for (com.sk89q.worldguard.protection.regions.ProtectedRegion r = region; r != null; r = r.getParent()) {
                    if (r.getOwners().contains(player) || r.getOwners().contains(name)
                            || r.getMembers().contains(player) || r.getMembers().contains(name)
                            || !r.getOwners().getGroups().isEmpty() || !r.getMembers().getGroups().isEmpty()
                            || settings.blacklisted("WorldGuard", r.getId())) {
                        excluded = true; break;
                    }
                }
                if (excluded) continue;
                ClaimGeometry.Area area;
                if (region instanceof com.sk89q.worldguard.protection.regions.ProtectedCuboidRegion) {
                    com.sk89q.worldedit.math.BlockVector3 min = region.getMinimumPoint(), max = region.getMaximumPoint();
                    area = ClaimGeometry.Area.rectangle(min.getBlockX(), min.getBlockZ(),
                            max.getBlockX() + 1.0, max.getBlockZ() + 1.0);
                } else if (region instanceof com.sk89q.worldguard.protection.regions.ProtectedPolygonalRegion) {
                    List<com.sk89q.worldedit.math.BlockVector2> points = region.getPoints();
                    if (points.size() < 3) continue;
                    double[] px = new double[points.size()], pz = new double[points.size()];
                    // Polygon vertices are integer block coordinates. Margin in patch validation
                    // accounts for their block-center representation.
                    for (int i = 0; i < points.size(); i++) {
                        px[i] = points.get(i).getBlockX() + 0.5;
                        pz[i] = points.get(i).getBlockZ() + 0.5;
                    }
                    area = new ClaimGeometry.Area(px, pz);
                } else continue;
                if (area.boxDistance(x, z) <= settings.searchRadius)
                    result.add(new ClaimGeometry.Claim(REGIONPLUGINS.WORLDGUARD, Collections.singletonList(area)));
            }
            return result;
        }
    }

    private static final class TownyClaims {
        static List<ClaimGeometry.Claim> read(BaseSettings settings, World world, UUID player, double x, double z) {
            com.palmergames.bukkit.towny.object.TownyWorld townyWorld =
                    com.palmergames.bukkit.towny.TownyAPI.getInstance().getTownyWorld(world.getName());
            if (townyWorld == null) return Collections.emptyList();
            int size = com.palmergames.bukkit.towny.TownySettings.getTownBlockSize();
            if (size <= 0) return Collections.emptyList();
            Map<com.palmergames.bukkit.towny.object.Town, List<ClaimGeometry.Area>> grouped = new HashMap<>();
            Map<com.palmergames.bukkit.towny.object.Town, Boolean> allowed = new HashMap<>();
            double reach = (double) settings.searchRadius + settings.maxDistance;
            for (com.palmergames.bukkit.towny.object.TownBlock block : townyWorld.getTownBlocks()) {
                com.palmergames.bukkit.towny.object.Town town = block.getTownOrNull();
                if (town == null) continue;
                double bx = (double) block.getX() * size, bz = (double) block.getZ() * size;
                ClaimGeometry.Area area = ClaimGeometry.Area.rectangle(bx, bz, bx + size, bz + size);
                if (area.boxDistance(x, z) > reach) continue;
                if (!allowed.computeIfAbsent(town, t -> !t.hasResident(player) && !t.isRuined()
                        && t.getMayor() != null && !t.getMayor().isNPC()
                        && !settings.blacklisted("Towny", t.getName()))) continue;
                grouped.computeIfAbsent(town, t -> new ArrayList<>()).add(area);
            }
            List<ClaimGeometry.Claim> result = new ArrayList<>();
            // Group chunks by town, not by chunk: big towns should not get more target lottery entries.
            for (List<ClaimGeometry.Area> areas : grouped.values())
                result.add(new ClaimGeometry.Claim(REGIONPLUGINS.TOWNY, areas));
            return result;
        }
    }
}
