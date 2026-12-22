package me.SuperRonanCraft.BetterRTPRaids;

import org.bukkit.Location;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static me.SuperRonanCraft.BetterRTPRaids.ClaimApi.list;
import static me.SuperRonanCraft.BetterRTPRaids.ClaimApi.map;
import static me.SuperRonanCraft.BetterRTPRaids.ClaimApi.unwrap;

/** Read-only claim-list adapters. None of these methods load terrain or query online owners. */
final class RectangularClaimProviders {
    private RectangularClaimProviders() { }

    static void griefPrevention(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object store = a.field(d.dependency, "dataStore");
        for (Object c : list(a.get(store, "getClaims"))) {
            if (a.yes(c, "isAdminClaim") || !d.otherOwner(a.get(c, "getOwnerID"))
                    || d.blacklisted(a.get(c, "getID"))) continue;
            Location lo = (Location) a.get(c, "getLesserBoundaryCorner");
            Location hi = (Location) a.get(c, "getGreaterBoundaryCorner");
            if (!d.inWorld(lo.getWorld())) continue;
            // GP's explicit grants can be UUIDs, names, public or permission groups.
            // Avoid targeting any claim whose group membership we cannot prove.
            ArrayList<String> builders = new ArrayList<>(), containers = new ArrayList<>(),
                    accessors = new ArrayList<>(), managers = new ArrayList<>();
            a.get(c, "getPermissions", new Class<?>[]{ArrayList.class, ArrayList.class, ArrayList.class, ArrayList.class},
                    builders, containers, accessors, managers);
            builders.addAll(containers); builders.addAll(accessors); builders.addAll(managers);
            boolean trusted = false;
            for (String grant : builders) {
                if (grant.equalsIgnoreCase(d.player.toString()) || grant.equalsIgnoreCase(d.name)
                        || grant.equalsIgnoreCase("public") || grant.startsWith("[")) {
                    trusted = true; break;
                }
            }
            if (!trusted) d.add(d.corners(lo, hi));
        }
    }

    static void griefDefender(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object core = a.staticCall("com.griefdefender.api.GriefDefender", "getCore");
        Object manager = a.get(core, "getClaimManager", UUID.class, d.world.getUID());
        if (manager == null) return;
        for (Object c : list(a.get(manager, "getWorldClaims"))) {
            // Subdivisions share a parent footprint. Never target admin/wilderness claims.
            if (a.yes(c, "isAdminClaim") || a.yes(c, "isWilderness") || a.yes(c, "isSubdivision")
                    || unwrap(a.get(c, "getParent")) != null || !d.otherOwner(a.get(c, "getOwnerUniqueId")) || a.yes(c, "isTrusted", UUID.class, d.player)
                    || !list(a.get(c, "getGroupTrusts")).isEmpty() || d.blacklisted(a.get(c, "getUniqueId"))) continue;
            Object lo = a.get(c, "getLesserBoundaryCorner"), hi = a.get(c, "getGreaterBoundaryCorner");
            d.add(d.blocks(a.integer(lo, "getX"), a.integer(lo, "getZ"),
                    a.integer(hi, "getX"), a.integer(hi, "getZ")));
        }
    }

    static void dominion(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object api = a.staticCall("cn.lunadeer.dominion.api.DominionAPI", "getInstance");
        Class<?> dto = a.type("cn.lunadeer.dominion.api.dtos.DominionDTO");
        for (Object c : list(a.get(api, "getAllDominions"))) {
            if (!d.inWorld(a.get(c, "getWorld")) || !d.otherOwner(a.get(c, "getOwner"))
                    || a.integer(c, "getParentDomId") > 0 || d.blacklisted(a.get(c, "getName"), a.get(c, "getId"))
                    || a.get(api, "getMember", new Class<?>[]{dto, UUID.class}, c, d.player) != null) continue;
            Object box = a.get(c, "getCuboid");
            // Dominion's upper bounds are EXCLUSIVE (CuboidDTO#contain).
            int x1 = a.integer(box, "x1"), z1 = a.integer(box, "z1"), x2 = a.integer(box, "x2"), z2 = a.integer(box, "z2");
            if (x2 > x1 && z2 > z1) d.add(ClaimGeometry.Area.rectangle(x1, z1, x2, z2));
        }
    }

    static void huskClaims(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object api = a.staticCall("net.william278.huskclaims.api.BukkitHuskClaimsAPI", "getInstance");
        Object claimWorld = unwrap(a.get(api, "getClaimWorld", String.class, d.world.getName()));
        if (claimWorld == null) return;
        for (Object c : list(a.get(claimWorld, "getClaims"))) {
            Object owner = unwrap(a.get(c, "getOwner"));
            if (a.yes(c, "isAdminClaim") || a.yes(c, "isChildClaim") || !d.otherOwner(owner)
                    || d.blacklisted(owner) || map(a.get(c, "getTrustedUsers")).containsKey(d.player)
                    || !map(a.get(c, "getTrustedGroups")).isEmpty() || !map(a.get(c, "getTrustedTags")).isEmpty()) continue;
            Object region = a.get(c, "getRegion");
            Object lo = a.get(region, "getNearCorner"), hi = a.get(region, "getFarCorner");
            d.add(d.blocks(a.integer(lo, "getBlockX"), a.integer(lo, "getBlockZ"),
                    a.integer(hi, "getBlockX"), a.integer(hi, "getBlockZ")));
        }
    }

    static void pueblos(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object manager = a.get(d.dependency, "getClaimHandler");
        for (Object c : list(a.get(manager, "getClaimsMain"))) {
            if (!d.inWorld(a.get(c, "getWorld")) || a.yes(c, "isAdminClaim") || !d.otherOwner(a.get(c, "getOwnerID"))
                    || d.blacklisted(a.get(c, "getClaimName"), a.field(c, "claimId"))) continue;
            boolean trusted = false;
            for (Object member : list(a.get(c, "getMembers"))) {
                if (d.player.equals(a.get(member, "getId"))) { trusted = true; break; }
            }
            if (!trusted) d.add(d.corners((Location) a.get(c, "getLesserBoundaryCorner"),
                    (Location) a.get(c, "getGreaterBoundaryCorner")));
        }
    }

    static void redProtect(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object manager = a.get(d.dependency, "getRegionManager");
        for (Object c : list(a.get(manager, "getRegionsByWorld", String.class, d.world.getName()))) {
            if (d.blacklisted(a.get(c, "getName"))) continue;
            // Legacy RedProtect stores names/UUIDs as strings; newer versions use PlayerRegion.
            boolean owned = false, trusted = false;
            for (Object leader : list(a.get(c, "getLeaders"))) {
                String id = leader instanceof String ? (String) leader : String.valueOf(a.get(leader, "getUUID"));
                if (id.equalsIgnoreCase("server") || id.equalsIgnoreCase("console") || id.equalsIgnoreCase("admin")
                        || id.isEmpty() || id.equals("null")) continue;
                owned = true;
            }
            for (String role : new String[]{"isLeader", "isAdmin", "isMember"}) {
                if (a.yes(c, role, String.class, d.player.toString()) || a.yes(c, role, String.class, d.name)) {
                    trusted = true; break;
                }
            }
            if (!owned || trusted) continue;
            d.add(d.blocks(a.integer(c, "getMinMbrX"), a.integer(c, "getMinMbrZ"),
                    a.integer(c, "getMaxMbrX"), a.integer(c, "getMaxMbrZ")));
        }
    }

    static void residence(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object manager = a.get(d.dependency, "getResidenceManager");
        for (Object c : list(a.get(manager, "getResidences"))) {
            if (!d.inWorld(a.get(c, "getWorld")) || a.yes(c, "isServerLand") || !d.otherOwner(a.get(c, "getOwnerUUID"))
                    || d.blacklisted(a.get(c, "getName"))) continue;
            Object perms = a.get(c, "getPermissions");
            Map<?, ?> grants = map(a.get(perms, "getPlayerFlags"));
            if (grants.containsKey(d.player) || grants.containsKey(d.player.toString()) || grants.containsKey(d.name) || grants.containsKey(d.name.toLowerCase(java.util.Locale.ROOT)))
                continue;
            List<ClaimGeometry.Area> areas = new ArrayList<>();
            for (Object box : list(a.get(c, "getAreaArray"))) {
                d.nearby(areas, d.corners((Location) a.get(box, "getLowLoc"), (Location) a.get(box, "getHighLoc")));
            }
            d.add(areas);
        }
    }
}
