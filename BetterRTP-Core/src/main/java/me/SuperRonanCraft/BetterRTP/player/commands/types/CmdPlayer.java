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
            return;
        }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            usage(sendi, label);
            return;
        }
        if (!target.isOnline()) {
            MessagesCore.NOTONLINE.send(sendi, args[1]);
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
            return;
        }
        RTPRequestOptions options;
        try {
            options = RTPRequestOptions.parse(args, 3);
        } catch (RTPRequestOptions.InvalidOptionsException invalid) {
            MessagesCore.INVALID_PLAYER_OPTIONS.sendReason(sendi, invalid.getMessage());
            usage(sendi, label);
            return;
        }
        RTP_PlayerInfo flags = getFlags(args);
        if (options == null) {
            HelperRTP.tp(target, sendi, world, null, RTP_TYPE.FORCED, null, flags);
            return;
        }
        if (!PermissionNode.RTP_PLAYER_OVERRIDE.check(sendi)) {
            MessagesCore.NOPERMISSION.send(sendi, PermissionNode.RTP_PLAYER_OVERRIDE);
            return;
        }
        // One-off options are bound to the named world instead of silently routing elsewhere.
        // The disabled-world, cooldown, economy and safety checks still run through HelperRTP.
        RTPSetupInformation setup = new RTPSetupInformation(world, sendi, target, true,
                null, RTP_TYPE.FORCED, null, flags);
        setup.setRequestOptions(options);
        AsyncHandler.syncAtEntity(target, () -> {
            if (target.isOnline()) HelperRTP.tp(target, sendi, setup);
        }, () -> {});
    }

    private RTP_PlayerInfo getFlags(String[] args) {
        boolean applyDelay = true;
        boolean applyCooldown = true;
        boolean checkCooldown = true;
        boolean applyLimit = true;
        boolean checkLimit = true;
        boolean takeMoney = true;
        boolean takeHunger = true;

        if (args.length > 3) {
            for (int i = 3; i < args.length; i++) {
                for (RTP_PlayerInfo.RTP_PLAYERINFO_FLAG flag : RTP_PlayerInfo.RTP_PLAYERINFO_FLAG.values()) {
                    if (flag.name().equalsIgnoreCase(args[i])) {
                        switch (flag) {
                            case NODELAY: applyDelay = false; break;
                            case NOCOOLDOWN: applyCooldown = false; break;
                            case IGNORECOOLDOWN: checkCooldown = false; break;
                            case NOLIMIT: applyLimit = false; break;
                            case IGNORELIMIT: checkLimit = false; break;
                            case IGNOREMONEY: takeMoney = false; break;
                            case IGNOREHUNGER: takeHunger = false; break;
                        }
                    }
                }
            }
        }
        return new RTP_PlayerInfo(applyDelay, applyCooldown, checkCooldown, takeMoney, takeHunger, applyLimit, checkLimit);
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
