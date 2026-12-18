package me.SuperRonanCraft.BetterRTP.player.commands.types;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommandHelpable;
import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.messages.Message;
import me.SuperRonanCraft.BetterRTP.references.messages.Message_RTP;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesHelp;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesUsage;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.CooldownHandler;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;

public class CmdResetLimit implements RTPCommand, RTPCommandHelpable {

    @Override
    public String getName() {
        return "resetlimit";
    }

    @Override
    public void execute(CommandSender sendi, String label, String[] args) {
        if (args.length < 2 || args.length > 3) {
            MessagesUsage.RESET_LIMIT.send(sendi, label);
            return;
        }
        CooldownHandler cooldowns = BetterRTP.getInstance().getCooldowns();
        String worldName = null;
        if (args.length == 3) {
            if (!cooldowns.isLimitPerWorld()) {
                reply(sendi, "ResetLimit.GlobalOnly", args[1], args[2]);
                return;
            }
            World world = Bukkit.getWorld(args[2]);
            if (world == null) world = Bukkit.getWorld(args[2].replace("_", " "));
            if (world == null) {
                reply(sendi, "NotExist", args[1], args[2]);
                return;
            }
            worldName = world.getName();
        }
        // Never perform an implicit Mojang profile/network lookup for an offline name.
        Player target = Bukkit.getPlayerExact(args[1]);
        UUID uuid;
        if (target != null && target.isOnline()) {
            uuid = target.getUniqueId();
        } else {
            try {
                uuid = UUID.fromString(args[1]);
                if (!uuid.toString().equalsIgnoreCase(args[1])) throw new IllegalArgumentException();
            } catch (IllegalArgumentException ex) {
                reply(sendi, "NotOnline", args[1], worldName);
                return;
            }
        }
        final String targetName = target == null ? args[1] : target.getName();
        final String scope = worldName;
        try {
            cooldowns.resetLimit(uuid, scope).whenComplete((stored, error) ->
                    reply(sendi, error != null ? "ResetLimit.Failed"
                                    : scope == null ? "ResetLimit.Success" : "ResetLimit.SuccessWorld",
                            targetName, scope));
        } catch (RuntimeException ex) {
            BetterRTP.getInstance().getLogger().log(java.util.logging.Level.SEVERE, "Could not reset RTP usage limit", ex);
            reply(sendi, "ResetLimit.Failed", targetName, scope);
        }
    }

    @Override
    public List<String> tabComplete(CommandSender sendi, String[] args) {
        List<String> choices = new ArrayList<>();
        if (args.length == 2) {
            for (Player player : Bukkit.getOnlinePlayers())
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))
                        && (!(sendi instanceof Player) || ((Player) sendi).canSee(player)))
                    choices.add(player.getName());
        } else if (args.length == 3 && BetterRTP.getInstance().getCooldowns().isLimitPerWorld()) {
            for (World world : Bukkit.getWorlds()) {
                String name = world.getName().replace(" ", "_");
                if (name.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT)))
                    choices.add(name);
            }
        }
        Collections.sort(choices, String.CASE_INSENSITIVE_ORDER);
        return choices;
    }

    // SQLite completion runs off-thread. Send the response on the issuer's region
    // (or the global scheduler for console/command block senders).
    private void reply(CommandSender sendi, String key, String target, String world) {
        Runnable message = () -> {
            String text = Message_RTP.getLang().getString("Messages." + key);
            if (text.isEmpty()) return;
            text = text.replace("%player%", target).replace("%world%", world == null ? "" : world);
            sendi.sendMessage(Message.placeholder(sendi, Message_RTP.getPrefix() + text));
        };
        if (sendi instanceof Player)
            AsyncHandler.syncAtEntity((Player) sendi, message, () -> {});
        else
            AsyncHandler.sync(message);
    }

    @Override
    @NotNull
    public PermissionNode permission() {
        return PermissionNode.RESET_LIMIT;
    }

    @Override
    public String getHelp() {
        return MessagesHelp.RESET_LIMIT.get();
    }
}
