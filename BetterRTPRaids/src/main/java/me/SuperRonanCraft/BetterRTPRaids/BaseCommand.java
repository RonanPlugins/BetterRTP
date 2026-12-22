package me.SuperRonanCraft.BetterRTPRaids;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommandHelpable;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPRequestOptions;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPSetupInformation;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_PlayerInfo;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_TYPE;
import me.SuperRonanCraft.BetterRTP.references.PermissionCheck;
import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.depends.regionPlugins.REGIONPLUGINS;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;

/** Discover protected territories but ask Core to teleport only to a bounded, outside landing area. */
final class BaseCommand implements RTPCommand, RTPCommandHelpable {
    private final Main plugin;
    private final ConcurrentMap<UUID, Search> pending = new ConcurrentHashMap<>();

    BaseCommand(Main plugin) { this.plugin = plugin; }

    @Override public String getName() { return "base"; }
    @Override public PermissionCheck permission() { return RaidPermission.BASE; }
    @Override public String getHelp() { return plugin.text("Help.Base"); }
    @Override public List<String> tabComplete(CommandSender sender, String[] args) { return Collections.emptyList(); }
    @Override public boolean enabled() {
        BaseSettings settings = plugin.baseSettings();
        return settings != null && settings.enabled && settings.valid();
    }

    @Override public void execute(CommandSender sender, String label, String[] args) {
        if (args.length != 1) {
            plugin.send(sender, "Usage.Base", label);
            return;
        }
        if (!(sender instanceof Player)) {
            plugin.send(sender, "Messages.PlayerOnly", label);
            return;
        }
        Player player = (Player) sender;
        if (AsyncHandler.isOwnedByCurrentRegion(player)) begin(player, label);
        else AsyncHandler.syncAtEntity(player, () -> begin(player, label), () -> {});
    }

    private void begin(Player player, String label) {
        if (!plugin.isEnabled() || !player.isOnline()) return;
        if (!enabled()) { plugin.send(player, "Base.Disabled", label); return; }
        if (!PermissionNode.USE.check(player) || !permission().check(player)) {
            MessagesCore.NOPERMISSION.send(player, this);
            return;
        }
        if (BetterRTP.getInstance().getRTP().getOperations().contains(player.getUniqueId())) {
            MessagesCore.ALREADY.send(player);
            return;
        }
        try {
            Search search = new Search(player, label, plugin.baseSettings());
            if (pending.putIfAbsent(search.id, search) != null) {
                plugin.send(player, "Base.Already", label);
                return;
            }
            try { AsyncHandler.sync(search::discover); }
            catch (RuntimeException | LinkageError error) { search.fail(error); }
        } catch (RuntimeException | LinkageError error) {
            plugin.getLogger().log(Level.WARNING, "Could not initialize RTP Base.", error);
            plugin.send(player, "Base.Failed", label);
        }
    }

    void clear() { pending.clear(); }
    void quit(Player player) { pending.remove(player.getUniqueId()); }

    private final class Search {
        final Player player;
        final UUID id;
        final String name, label;
        final World world;
        final BaseSettings settings;
        final double x, z, borderMinX, borderMinZ, borderMaxX, borderMaxZ;

        Search(Player player, String label, BaseSettings settings) {
            this.player = player; this.label = label; this.settings = settings;
            id = player.getUniqueId(); name = player.getName();
            world = player.getWorld();
            Location origin = player.getLocation();
            x = origin.getX(); z = origin.getZ();
            WorldBorder border = world.getWorldBorder();
            Location center = border.getCenter();
            double half = border.getSize() / 2.0;
            borderMinX = center.getX() - half; borderMinZ = center.getZ() - half;
            borderMaxX = center.getX() + half; borderMaxZ = center.getZ() + half;
        }

        boolean active() { return pending.get(id) == this && settings == plugin.baseSettings() && plugin.isEnabled(); }

        void discover() {
            if (!active()) return;
            try {
                boolean providerAvailable = false;
                for (REGIONPLUGINS provider : BaseClaimProviders.SUPPORTED)
                    if (BaseClaimProviders.enabled(provider)) { providerAvailable = true; break; }
                if (!providerAvailable) { finish("Base.NoProviders"); return; }
                List<ClaimGeometry.Claim> claims = BaseClaimProviders.discover(plugin, settings, world, id, name, x, z);
                ClaimDiscovery kingdoms = BaseClaimProviders.prepareKingdoms(settings, world, id, name, x, z);
                // Kingdoms provides a thread-safe data API and recommends off-thread enumeration.
                // Apart from that API, only pure immutable geometry is used here.
                AsyncHandler.async(() -> {
                    if (!active()) return;
                    try {
                        BaseClaimProviders.discoverKingdoms(plugin, kingdoms, claims);
                        if (!active()) return;
                        if (claims.isEmpty()) { finish("Base.NoClaims"); return; }
                        ClaimGeometry.Patch patch = ClaimGeometry.find(claims, settings, x, z,
                                borderMinX, borderMinZ, borderMaxX, borderMaxZ, ThreadLocalRandom.current());
                        if (patch == null) finish("Base.NoClaims");
                        else AsyncHandler.syncAtEntity(player, () -> dispatch(patch), () -> pending.remove(id, this));
                    } catch (RuntimeException | LinkageError error) { fail(error); }
                });
            } catch (RuntimeException | LinkageError error) { fail(error); }
        }

        void dispatch(ClaimGeometry.Patch patch) {
            if (!active() || !pending.remove(id, this)) return;
            if (!player.isOnline() || !plugin.isEnabled() || settings != plugin.baseSettings()) return;
            try {
                if (!world.equals(player.getWorld())) { plugin.send(player, "Messages.WorldChanged", label); return; }
                if (!PermissionNode.USE.check(player) || !permission().check(player)) {
                    MessagesCore.NOPERMISSION.send(player, BaseCommand.this);
                    return;
                }
                if (!BaseClaimProviders.enabled(patch.provider)) { plugin.send(player, "Base.NoProviders", label); return; }
                if (BetterRTP.getInstance().getRTP().getOperations().contains(id)) {
                    MessagesCore.ALREADY.send(player);
                    return;
                }
                // Entire patch is outside the claim and inside the original search circle.
                // Even Core's own random generation/final in-bounds event adjustment cannot escape it.
                RTPRequestOptions options = RTPRequestOptions.parse(new String[]{
                        "rad=" + patch.radius, "minrad=0", "center=" + patch.x + "," + patch.z, "shape=circle"
                }, 0);
                RTPSetupInformation setup = new RTPSetupInformation(world, player, player, true,
                        null, RTP_TYPE.COMMAND, null, new RTP_PlayerInfo());
                setup.setRequestOptions(options);
                HelperRTP.tp(player, player, setup);
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.WARNING, "Could not start RTP Base.", error);
                plugin.send(player, "Base.Failed", label);
            }
        }

        void finish(String key) {
            try {
                AsyncHandler.syncAtEntity(player, () -> {
                    if (pending.remove(id, this) && settings == plugin.baseSettings() && plugin.isEnabled())
                        plugin.send(player, key, label);
                }, () -> pending.remove(id, this));
            } catch (RuntimeException | LinkageError error) {
                pending.remove(id, this);
                plugin.getLogger().log(Level.WARNING, "Could not complete RTP Base selection.", error);
            }
        }

        void fail(Throwable error) {
            if (!active()) return;
            plugin.getLogger().log(Level.WARNING, "Could not find an RTP Base target.", error);
            finish("Base.Failed");
        }
    }
}
