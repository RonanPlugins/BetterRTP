package me.SuperRonanCraft.BetterRTP.player.commands.types;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_ERROR_REQUEST_REASON;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_RejectedEvent;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_PlayerInfo;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_TYPE;
import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesUsage;

public class CmdPlayerSudo implements RTPCommand {

    public String getName() {
        return "player_sudo";
    }

    //rtp player_sudo <player> [world]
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
        World world = args.length == 2 ? target.getWorld() : Bukkit.getWorld(args[2]);
        if (world == null) {
            if (args.length > 2) MessagesCore.NOTEXIST.send(sendi, args[2]);
            else usage(sendi, label);
            RTP_RejectedEvent.command(sendi, RTP_ERROR_REQUEST_REASON.INVALID_WORLD, args.length > 2 ? args[2] : null);
            return;
        }
        RTP_PlayerInfo info = new RTP_PlayerInfo();
        info.setApplyDelay(false);
        info.setCheckCooldown(false);
        info.setCheckLimit(false);
        info.setTakeMoney(false);
        info.setTakeHunger(false);
        HelperRTP.tp(target, sendi, world, null, RTP_TYPE.FORCED, null, info);
    }

    public List<String> tabComplete(CommandSender sendi, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length == 2) {
            for (Player p : Bukkit.getOnlinePlayers())
                if (p.getDisplayName().toLowerCase().startsWith(args[1].toLowerCase()))
                    list.add(p.getName());
        } else if (args.length == 3) {
            for (World w : Bukkit.getWorlds())
                if (w.getName().startsWith(args[2]) && !BetterRTP.getInstance().getRTP().getDisabledWorlds().contains(w.getName()))
                    list.add(w.getName());
        }
        return list;
    }

    @NotNull public PermissionNode permission() {
        return PermissionNode.RTP_OTHER;
    }

    public void usage(CommandSender sendi, String label) {
        MessagesUsage.RTP_OTHER.send(sendi, label);
    }
}

