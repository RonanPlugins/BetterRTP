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
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Level;

/** Select a random eligible player, then let Core handle the entire RTP request. */
final class NearCommand implements RTPCommand, RTPCommandHelpable {
    private final Main plugin;
    private final ConcurrentMap<UUID, Selection> pending = new ConcurrentHashMap<>();

    NearCommand(Main plugin) { this.plugin = plugin; }

    @Override public String getName() { return "near"; }
    @Override public PermissionCheck permission() { return RaidPermission.NEAR; }
    @Override public String getHelp() {
        return plugin.text("Help.Near") + (plugin.inventoryViews().enabled() ? "\n" + plugin.text("Help.NearView") : "");
    }
    @Override public List<String> tabComplete(CommandSender sender, String[] args) {
        if (!(sender instanceof Player) || !plugin.inventoryViews().enabled()
                || !RaidPermission.NEAR_VIEW.check(sender)) return Collections.emptyList();
        if (args.length == 2 && "view".startsWith(args[1].toLowerCase(java.util.Locale.ROOT)))
            return Collections.singletonList("view");
        if (args.length == 3 && args[1].equalsIgnoreCase("view"))
            return plugin.inventoryViews().tokens((Player) sender, args[2]);
        return Collections.emptyList();
    }
    @Override public boolean enabled() {
        NearSettings settings = plugin.settings();
        return settings != null && settings.enabled && settings.valid();
    }

    @Override
    public void execute(CommandSender sender, String label, String[] args) {
        if (args.length > 1 && args[1].equalsIgnoreCase("view")) {
            if (!(sender instanceof Player)) plugin.send(sender, "Messages.PlayerOnly", label);
            else if (args.length == 2) plugin.inventoryViews().menu((Player) sender, label);
            else if (args.length != 3) plugin.send(sender, "Usage.NearView", label);
            else plugin.inventoryViews().view((Player) sender, label, args[2]);
            return;
        }
        if (args.length != 1) {
            plugin.send(sender, "Usage.Near", label);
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
        if (!player.isOnline() || !plugin.isEnabled()) return;
        NearSettings settings = plugin.settings();
        if (settings == null || !settings.enabled || !settings.valid()) {
            plugin.send(player, "Messages.Disabled", label);
            return;
        }
        if (!PermissionNode.USE.check(player) || !permission().check(player)) {
            MessagesCore.NOPERMISSION.send(player, this);
            return;
        }
        if (BetterRTP.getInstance().getRTP().getOperations().contains(player.getUniqueId())) {
            MessagesCore.ALREADY.send(player);
            return;
        }
        Selection selection = new Selection(player, label, settings);
        if (pending.putIfAbsent(selection.id, selection) != null) {
            plugin.send(player, "Messages.Already", label);
            return;
        }
        try {
            // Snapshot the server's online player list on the global/main scheduler.
            AsyncHandler.sync(selection::start);
        } catch (RuntimeException | LinkageError error) {
            selection.fail(error);
        }
    }

    void clear() { pending.clear(); }
    void quit(Player player) { pending.remove(player.getUniqueId()); }

    private final class Selection {
        final Player requester;
        final UUID id;
        final String label;
        final World world;
        final NearSettings settings;

        Selection(Player requester, String label, NearSettings settings) {
            this.requester = requester;
            this.id = requester.getUniqueId();
            this.label = label;
            this.world = requester.getWorld();
            this.settings = settings;
        }

        boolean active() {
            return pending.get(id) == this;
        }

        void start() {
            if (!active()) return;
            try {
                List<Player> candidates = new ArrayList<>(Bukkit.getOnlinePlayers());
                candidates.removeIf(player -> id.equals(player.getUniqueId()));
                Collections.shuffle(candidates);
                next(candidates.iterator());
            } catch (RuntimeException | LinkageError error) {
                fail(error);
            }
        }

        void next(Iterator<Player> candidates) {
            if (!active()) return;
            if (!candidates.hasNext()) {
                finish("Messages.NoTargets");
                return;
            }
            Player candidate = candidates.next();
            try {
                // Read a candidate's location, game mode, permissions and metadata only on its owning thread.
                AsyncHandler.syncAtEntity(candidate, () -> inspect(candidate, candidates),
                        () -> {
                            // Do not recurse inline through a long list of retired entities.
                            if (active()) {
                                try { AsyncHandler.sync(() -> next(candidates)); }
                                catch (RuntimeException | LinkageError error) { fail(error); }
                            }
                        });
            } catch (RuntimeException | LinkageError error) {
                fail(error);
            }
        }

        void inspect(Player candidate, Iterator<Player> candidates) {
            if (!active()) return;
            try {
                if (!eligible(candidate, world)) {
                    next(candidates);
                    return;
                }
                Location center = candidate.getLocation();
                int x = center.getBlockX(), z = center.getBlockZ();
                // Return to the requester's owner before checking visibility and starting Core RTP.
                AsyncHandler.syncAtEntity(requester, () -> accept(candidate, x, z, candidates),
                        () -> pending.remove(id, this));
            } catch (RuntimeException | LinkageError error) {
                fail(error);
            }
        }

        void accept(Player candidate, int x, int z, Iterator<Player> candidates) {
            if (!active()) return;
            boolean claimed = false;
            try {
                if (!requester.isOnline() || !plugin.isEnabled()) {
                    pending.remove(id, this);
                    return;
                }
                if (!world.equals(requester.getWorld())) {
                    finish("Messages.WorldChanged");
                    return;
                }
                if (!requester.canSee(candidate)) {
                    next(candidates);
                    return;
                }
                if (!pending.remove(id, this)) return;
                claimed = true;
                if (!PermissionNode.USE.check(requester) || !permission().check(requester)) {
                    MessagesCore.NOPERMISSION.send(requester, NearCommand.this);
                    return;
                }
                // Trusted addon supplies only configured one-off bounds; no admin override permission or bypass flags.
                RTPRequestOptions options = RTPRequestOptions.parse(new String[] {
                        "rad=" + settings.maxRadius, "minrad=" + settings.minRadius,
                        "center=" + x + "," + z, "shape=circle"
                }, 0);
                RTPSetupInformation setup = new RTPSetupInformation(world, requester, requester, true,
                        null, RTP_TYPE.COMMAND, null, new RTP_PlayerInfo());
                setup.setRequestOptions(options);
                plugin.inventoryViews().arm(requester, options, settings, label);
                try {
                    HelperRTP.tp(requester, requester, setup);
                } finally {
                    plugin.inventoryViews().discardIfNotStarted(requester, options);
                }
            } catch (RuntimeException | LinkageError error) {
                if (!claimed) fail(error);
                else {
                    plugin.getLogger().log(Level.WARNING, "Could not start RTP Near.", error);
                    if (plugin.isEnabled()) plugin.send(requester, "Messages.Failed", label);
                }
            }
        }

        void finish(String key) {
            try {
                AsyncHandler.syncAtEntity(requester, () -> {
                    if (pending.remove(id, this)) plugin.send(requester, key, label);
                }, () -> pending.remove(id, this));
            } catch (RuntimeException | LinkageError error) {
                pending.remove(id, this);
                plugin.getLogger().log(Level.WARNING, "Could not complete RTP Near selection.", error);
            }
        }

        void fail(Throwable error) {
            if (!active()) return;
            plugin.getLogger().log(Level.WARNING, "Could not select an RTP Near target.", error);
            finish("Messages.Failed");
        }
    }

    static boolean eligible(Player candidate, World world) {
        return candidate.isOnline() && world.equals(candidate.getWorld())
                && candidate.getGameMode() != GameMode.SPECTATOR
                && !RaidPermission.NEAR_EXEMPT.check(candidate) && !vanished(candidate);
    }

    private static boolean vanished(Player candidate) {
        // Many vanish plugins publish this metadata. canSee() also filters Bukkit-hidden players.
        for (MetadataValue value : candidate.getMetadata("vanished"))
            if (value.asBoolean()) return true;
        return false;
    }
}
