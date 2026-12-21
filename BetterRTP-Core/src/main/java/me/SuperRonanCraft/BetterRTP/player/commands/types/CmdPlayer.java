package me.SuperRonanCraft.BetterRTP.player.commands.types;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_ERROR_REQUEST_REASON;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_RejectedEvent;
import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommandHelpable;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_PlayerInfo;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPRequestOptions;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTPSetupInformation;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_TYPE;
import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesHelp;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesUsage;

public class CmdPlayer implements RTPCommand, RTPCommandHelpable {

    public String getName() {
        return "player";
    }

    //rtp player <player> [world] [key=value...] [flags...]
    public void execute(CommandSender sendi, String label, String[] args) {
        if (args.length < 2) {
            usage(sendi, label);
            RTP_RejectedEvent.command(sendi, RTP_ERROR_REQUEST_REASON.INVALID_ARGUMENTS, null);
            return;
        }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            usage(sendi, label);
            RTP_RejectedEvent.command(sendi, RTP_ERROR_REQUEST_REASON.INVALID_PLAYER, args[1]);
            return;
        }
        if (!target.isOnline()) {
            MessagesCore.NOTONLINE.send(sendi, args[1]);
            RTP_RejectedEvent.command(sendi, RTP_ERROR_REQUEST_REASON.PLAYER_OFFLINE, args[1]);
            return;
        }
        if (args.length == 2) {
            HelperRTP.tp(target, sendi, target.getWorld(), null, RTP_TYPE.FORCED, null, new RTP_PlayerInfo());
            return;
        }
        World world = Bukkit.getWorld(args[2]);
        if (world == null) world = Bukkit.getWorld(args[2].replace("_", " "));
        if (world == null) {
            MessagesCore.NOTEXIST.send(sendi, args[2]);
            RTP_RejectedEvent.command(sendi, RTP_ERROR_REQUEST_REASON.INVALID_WORLD, args[2]);
            return;
        }
        RTPRequestOptions options;
        try {
            options = RTPRequestOptions.parse(args, 3);
        } catch (RTPRequestOptions.InvalidOptionsException invalid) {
            MessagesCore.INVALID_PLAYER_OPTIONS.sendReason(sendi, invalid.getMessage());
            usage(sendi, label);
            RTP_RejectedEvent.command(sendi, RTP_ERROR_REQUEST_REASON.INVALID_OPTIONS, invalid.getMessage());
            return;
        }
        RTP_PlayerInfo flags = getFlags(args);
        if (options == null) {
            HelperRTP.tp(target, sendi, world, null, RTP_TYPE.FORCED, null, flags);
            return;
        }
        if (!PermissionNode.RTP_PLAYER_OVERRIDE.check(sendi)) {
            MessagesCore.NOPERMISSION.send(sendi, PermissionNode.RTP_PLAYER_OVERRIDE);
            RTP_RejectedEvent.command(sendi, RTP_ERROR_REQUEST_REASON.COMMAND_PERMISSION, null);
            return;
        }
        // One-off options are bound to the named world instead of silently routing elsewhere.
        // The disabled-world, cooldown, economy and safety checks still run through HelperRTP.
        RTPSetupInformation setup = new RTPSetupInformation(world, sendi, target, true,
                null, RTP_TYPE.FORCED, null, flags);
        setup.setRequestOptions(options);
        AsyncHandler.syncAtEntity(target, () -> {
            if (target.isOnline()) HelperRTP.tp(target, sendi, setup);
            else RTP_RejectedEvent.command(sendi, RTP_ERROR_REQUEST_REASON.PLAYER_OFFLINE, args[1]);
        }, () -> RTP_RejectedEvent.command(sendi, RTP_ERROR_REQUEST_REASON.PLAYER_OFFLINE, args[1]));
    }

    private RTP_PlayerInfo getFlags(String[] args) {
        RTP_PlayerInfo info = new RTP_PlayerInfo();
        for (int i = 3; i < args.length; i++) {
            for (RTP_PlayerInfo.RTP_PLAYERINFO_FLAG flag : RTP_PlayerInfo.RTP_PLAYERINFO_FLAG.values()) {
                if (!flag.name().equalsIgnoreCase(args[i])) continue;
                switch (flag) {
                    case NODELAY: info.setApplyDelay(false); break;
                    case NOCOOLDOWN: info.setApplyCooldown(false); break;
                    case IGNORECOOLDOWN: info.setCheckCooldown(false); break;
                    case NOLIMIT: info.setApplyLimit(false); break;
                    case IGNORELIMIT: info.setCheckLimit(false); break;
                    case IGNOREMONEY: info.setTakeMoney(false); break;
                    case IGNOREHUNGER: info.setTakeHunger(false); break;
                }
                break;
            }
        }
        return info;
    }

    public List<String> tabComplete(CommandSender sendi, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length == 2) {
            for (Player p : Bukkit.getOnlinePlayers())
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT)))
                    list.add(p.getName());
        } else if (args.length == 3) {
            for (World w : Bukkit.getWorlds()) {
                String name = w.getName().replace(" ", "_");
                if (name.toLowerCase(Locale.ROOT).startsWith(args[2].toLowerCase(Locale.ROOT))
                        && !BetterRTP.getInstance().getRTP().getDisabledWorlds().contains(w.getName()))
                    list.add(name);
            }
        } else if (args.length > 3) {
            return RTPRequestOptions.complete(args, 3, PermissionNode.RTP_PLAYER_OVERRIDE.check(sendi));
        }
        return list;
    }

    @NotNull public PermissionNode permission() {
        return PermissionNode.RTP_OTHER;
    }

    public void usage(CommandSender sendi, String label) {
        MessagesUsage.RTP_OTHER.send(sendi, label);
        if (PermissionNode.RTP_PLAYER_OVERRIDE.check(sendi))
            MessagesUsage.RTP_OTHER_OPTIONS.send(sendi, label);
    }

    @Override
    public String getHelp() {
        return MessagesHelp.PLAYER.get();
    }
}

