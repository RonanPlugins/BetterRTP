package me.SuperRonanCraft.BetterRTPRaids;

import org.bukkit.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static me.SuperRonanCraft.BetterRTPRaids.ClaimApi.list;
import static me.SuperRonanCraft.BetterRTPRaids.ClaimApi.map;

/** Chunk-based providers expose coordinate records, not loaded Bukkit chunks. */
final class ChunkClaimProviders {
    private ChunkClaimProviders() { }

    static void factions(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object factions = a.staticCall("com.massivecraft.factions.Factions", "getInstance");
        Object board = a.staticCall("com.massivecraft.factions.Board", "getInstance");
        Class<?> factionType = a.type("com.massivecraft.factions.Faction");
        for (Object faction : list(a.get(factions, "getAllFactions"))) {
            if (!a.yes(faction, "isNormal") || a.yes(faction, "isPeaceful")
                    || a.get(faction, "getFPlayerAdmin") == null) continue;
            Object tag = a.get(faction, "getTag"), id = a.get(faction, "getId");
            // Both Core settings can point to the same plugin named Factions.
            if (d.blacklisted(tag, id) || d.settings.blacklisted("SaberFactions", tag.toString())
                    || d.settings.blacklisted("SaberFactions", id.toString())
                    || d.settings.blacklisted("FactionsUUID", tag.toString())
                    || d.settings.blacklisted("FactionsUUID", id.toString())) continue;
            boolean member = false;
            for (Object fp : list(a.get(faction, "getFPlayers"))) {
                if (d.player.toString().equalsIgnoreCase(String.valueOf(a.get(fp, "getId")))) {
                    member = true; break;
                }
            }
            if (member) continue;
            List<ClaimGeometry.Area> areas = new ArrayList<>();
            for (Object chunk : list(a.get(board, "getAllClaims", factionType, faction))) {
                if (d.inWorld(a.get(chunk, "getWorldName")))
                    d.nearby(areas, d.chunk(a.integer(chunk, "getX"), a.integer(chunk, "getZ")));
            }
            d.add(areas);
        }
    }

    static void lands(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object api = a.staticCall("me.angeschossen.lands.api.LandsIntegration", "of",
                org.bukkit.plugin.Plugin.class, me.SuperRonanCraft.BetterRTP.BetterRTP.getInstance());
        for (Object land : list(a.get(api, "getLands"))) {
            if (!"LAND".equals(((Enum<?>) a.get(land, "getLandType")).name())
                    || !d.otherOwner(a.get(land, "getOwnerUID"))
                    || a.get(land, "getTrustedPlayer", UUID.class, d.player) != null
                    || d.blacklisted(a.get(land, "getName"), a.get(land, "getId"))) continue;
            List<ClaimGeometry.Area> areas = new ArrayList<>();
            for (Object chunk : list(a.get(land, "getChunks", World.class, d.world)))
                d.nearby(areas, d.chunk(a.integer(chunk, "getX"), a.integer(chunk, "getZ")));
            d.add(areas);
        }
    }

    static void huskTowns(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object api = a.staticCall("net.william278.husktowns.api.BukkitHuskTownsAPI", "getInstance");
        Class<?> pluginType = a.type("net.william278.husktowns.HuskTowns");
        Map<Object, List<ClaimGeometry.Area>> grouped = new HashMap<>();
        Set<Object> excluded = new HashSet<>();
        for (Object target : list(a.get(api, "getClaims", World.class, d.world))) {
            if (a.yes(target, "isAdminClaim", pluginType, d.dependency)) continue;
            Object town = a.get(target, "town"), id = a.get(town, "getId");
            Object claim = a.get(target, "claim");
            Map<?, ?> members = map(a.get(town, "getMembers"));
            if (members.isEmpty() || members.containsKey(d.player)
                    || a.yes(claim, "isPlotMember", UUID.class, d.player)
                    || d.blacklisted(a.get(town, "getName"), id)) {
                excluded.add(id); continue;
            }
            Object chunk = a.get(claim, "getChunk");
            d.nearby(grouped.computeIfAbsent(id, key -> new ArrayList<>()),
                    d.chunk(a.integer(chunk, "getX"), a.integer(chunk, "getZ")));
        }
        for (Map.Entry<Object, List<ClaimGeometry.Area>> entry : grouped.entrySet())
            if (!excluded.contains(entry.getKey())) d.add(entry.getValue());
    }

    static void ultimateClaims(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        // Both the legacy Songoda and newer Craftaro package expose the same public methods.
        Object manager = a.get(d.dependency, "getClaimManager");
        for (Object claim : list(a.get(manager, "getRegisteredClaims"))) {
            Object owner = a.get(claim, "getOwner");
            if (owner == null || !d.otherOwner(a.get(owner, "getUniqueId"))
                    || a.get(claim, "getMember", UUID.class, d.player) != null
                    || d.blacklisted(a.get(claim, "getName"))) continue;
            List<ClaimGeometry.Area> areas = new ArrayList<>();
            for (Object chunk : list(a.get(claim, "getClaimedChunks"))) {
                if (d.inWorld(a.get(chunk, "getWorld")))
                    d.nearby(areas, d.chunk(a.integer(chunk, "getX"), a.integer(chunk, "getZ")));
            }
            d.add(areas);
        }
    }

    static void xClaim(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        for (Object claim : list(a.staticCall("codes.wasabi.xclaim.api.Claim", "getAll"))) {
            Object owner = a.get(claim, "getOwner");
            if (owner == null || !d.otherOwner(a.get(owner, "getUniqueId"))
                    || d.blacklisted(a.get(claim, "getName"), a.get(claim, "getUniqueToken"))) continue;
            boolean trusted = false;
            for (Object key : map(a.get(claim, "getUserPermissions")).keySet()) {
                if (d.player.equals(a.get(key, "getUniqueId"))) { trusted = true; break; }
            }
            for (Object offline : list(a.get(owner, "getTrustedPlayersSet"))) {
                if (d.player.equals(a.get(offline, "getUniqueId"))) { trusted = true; break; }
            }
            if (trusted) continue;
            List<ClaimGeometry.Area> areas = new ArrayList<>();
            for (Object chunk : list(a.get(claim, "getChunks"))) {
                if (d.inWorld(a.field(chunk, "world")))
                    d.nearby(areas, d.chunk(((Number) a.field(chunk, "x")).intValue(),
                            ((Number) a.field(chunk, "z")).intValue()));
            }
            d.add(areas);
        }
    }

    static void kingdoms(ClaimDiscovery d) throws ReflectiveOperationException {
        ClaimApi a = d.api;
        Object root = a.staticCall("org.kingdoms.main.Kingdoms", "get");
        Object data;
        try { data = a.get(root, "getDataCenter"); }
        catch (NoSuchMethodException legacy) { data = a.get(root, "getDataHandlers"); }
        Object manager = a.get(data, "getKingdomManager");
        // Enumerate kingdoms and their own coordinate sets, not the (possibly disk-backed)
        // global land database or Bukkit chunks.
        for (Object kingdom : list(a.get(manager, "getKingdoms"))) {
            if (!d.otherOwner(a.get(kingdom, "getKingId")) || d.blacklisted(a.get(kingdom, "getName"), a.get(kingdom, "getId")))
                continue;
            Object members = a.get(kingdom, "getMembers");
            if (members instanceof Map ? map(members).containsKey(d.player) : list(members).contains(d.player)) continue;
            List<ClaimGeometry.Area> areas = new ArrayList<>();
            for (Object chunk : list(a.get(kingdom, "getLandLocations"))) {
                if (d.worldName.equals(a.get(chunk, "getWorld")))
                    d.nearby(areas, d.chunk(a.integer(chunk, "getX"), a.integer(chunk, "getZ")));
            }
            d.add(areas);
        }
    }
}
