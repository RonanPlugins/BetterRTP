package me.SuperRonanCraft.BetterRTP.references.depends;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPSetupInformation;
import me.SuperRonanCraft.BetterRTP.references.PermissionCheck;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperDate;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP_Check;
import me.SuperRonanCraft.BetterRTP.references.player.HelperPlayer;
import me.SuperRonanCraft.BetterRTP.references.player.playerdata.PlayerData;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;

public class DepPlaceholderAPI extends PlaceholderExpansion {

    @NotNull
    @Override
    public String getIdentifier() {
        return BetterRTP.getInstance().getDescription().getName().toLowerCase();
    }

    @NotNull
    @Override
    public String getAuthor() {
        return BetterRTP.getInstance().getDescription().getAuthors().get(0);
    }

    @NotNull
    @Override
    public String getVersion() {
        return BetterRTP.getInstance().getDescription().getVersion();
    }

    @Override
    public String onPlaceholderRequest(Player player, String request) {
        PlayerData data = HelperPlayer.getData(player);
        if (data == null) return null;
        if (request.equalsIgnoreCase("count")) return String.valueOf(data.getRtpCount());

        int separator = request.indexOf('_');
        String key = (separator < 0 ? request : request.substring(0, separator)).toLowerCase(Locale.ROOT);
        World world = separator < 0 ? player.getWorld() : getWorld(request.substring(separator + 1));
        switch (key) {
            case "cooldown": return cooldown(data, world);
            case "cooldowntime": return cooldownTime(data, world);
            case "limitwait": return limitWait(data, world);
            case "canrtp": return canRTPALL(player, world);
            case "canrtpcooldown": return canRTP_cooldown(player, world);
            case "canrtplimit": return canRTP_limit(player, world);
            case "canrtpprice": return canRTP_price(player, world);
            case "canrtphunger": return canRTP_hunger(player, world);
            case "price": return price(player, world);
            default: return null;
        }
    }

    private WorldPlayer playerWorld(Player player, World world) {
        return HelperRTP.getPlayerWorld(new RTPSetupInformation(world, player, player, true));
    }

    private WorldPlayer effectivePlayerWorld(Player player, World world) {
        return playerWorld(player, HelperRTP.getActualWorld(player, world));
    }

    private String cooldown(PlayerData data, World world) {
        if (world == null) return "Invalid World";
        long lng = HelperRTP_Check.getCooldown(data.player, playerWorld(data.player, world));
        return HelperDate.total(lng);
    }

    private String cooldownTime(PlayerData data, World world) {
        if (world == null) return "Invalid World";
        WorldPlayer pWorld = effectivePlayerWorld(data.player, world);
        long quotaWait = HelperRTP_Check.getLimitWait(data.player, pWorld);
        long configuredCooldown = HelperRTP_Check.applyCooldown(data.player) ? pWorld.getCooldown() * 1000L : 0L;
        long cooldownTime = quotaWait < 0 ? -1L : Math.max(quotaWait, configuredCooldown);
        return HelperDate.total(cooldownTime);
    }

    private String canRTPALL(Player player, World world) {
        if (world == null) return "Invalid World";
        world = HelperRTP.getActualWorld(player, world);
        // A disabled destination is not available, even if the player has world permission.
        if (world == null || BetterRTP.getInstance().getRTP().isWorldDisabled(world.getName())
                || !PermissionCheck.getAWorld(player, world.getName()))
            return BetterRTP.getInstance().getSettings().getPlaceholder_nopermission();
        WorldPlayer pWorld = playerWorld(player, world);
        //Cooldown
        if (HelperRTP_Check.isCoolingDown(player, pWorld))
            return BetterRTP.getInstance().getSettings().getPlaceholder_cooldown();
        //Price
        if (!BetterRTP.getInstance().getEco().hasBalance(pWorld))
            return BetterRTP.getInstance().getSettings().getPlaceholder_balance();
        //Hunger
        if (!BetterRTP.getInstance().getEco().hasHunger(pWorld))
            return BetterRTP.getInstance().getSettings().getPlaceholder_hunger();
        //True
        return BetterRTP.getInstance().getSettings().getPlaceholder_true();
    }

    private String canRTP_cooldown(Player player, World world) {
        if (world == null) return "Invalid World";
        WorldPlayer pWorld = effectivePlayerWorld(player, world);
        //Cooldown
        if (HelperRTP_Check.isCoolingDown(player, pWorld))
            return BetterRTP.getInstance().getSettings().getPlaceholder_cooldown();
        //True
        return BetterRTP.getInstance().getSettings().getPlaceholder_true();
    }

    private String limitWait(PlayerData data, World world) {
        if (world == null) return "Invalid World";
        WorldPlayer pWorld = effectivePlayerWorld(data.player, world);
        return HelperDate.total(HelperRTP_Check.getLimitWait(data.player, pWorld));
    }

    private String canRTP_limit(Player player, World world) {
        if (world == null) return "Invalid World";
        WorldPlayer pWorld = effectivePlayerWorld(player, world);
        return HelperRTP_Check.getLimitWait(player, pWorld) != 0L
                ? BetterRTP.getInstance().getSettings().getPlaceholder_cooldown()
                : BetterRTP.getInstance().getSettings().getPlaceholder_true();
    }

    private String canRTP_price(Player player, World world) {
        if (world == null) return "Invalid World";
        WorldPlayer pWorld = effectivePlayerWorld(player, world);
        //Price
        if (!BetterRTP.getInstance().getEco().hasBalance(pWorld))
            return BetterRTP.getInstance().getSettings().getPlaceholder_balance();
        //True
        return BetterRTP.getInstance().getSettings().getPlaceholder_true();
    }

    private String canRTP_hunger(Player player, World world) {
        if (world == null) return "Invalid World";
        WorldPlayer pWorld = effectivePlayerWorld(player, world);
        //Hunger
        if (!BetterRTP.getInstance().getEco().hasHunger(pWorld))
            return BetterRTP.getInstance().getSettings().getPlaceholder_hunger();
        //True
        return BetterRTP.getInstance().getSettings().getPlaceholder_true();
    }

    private String price(Player player, World world) {
        if (world == null) return "Invalid World";
        WorldPlayer pWorld = effectivePlayerWorld(player, world);
        return String.valueOf(pWorld.getPrice());
    }

    private World getWorld(String world_name) {
        World world = null;
        if (world_name.length() > 0)
            for (World _world : Bukkit.getWorlds())
                if (world_name.equalsIgnoreCase(_world.getName())) {
                    world = _world;
                    break;
                }
        return world;
    }
}
