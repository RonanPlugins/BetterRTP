package me.SuperRonanCraft.BetterRTP.player.rtp;

import java.util.HashMap;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_SettingUpEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CancelledEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_RejectedEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTPEvent;
import me.SuperRonanCraft.BetterRTP.references.file.FileOther;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP_Check;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.PermissionGroup;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.RTPWorld;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WORLD_TYPE;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldDefault;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;

public class RTP {

    @Getter final RTPTeleport teleport = new RTPTeleport();
    @Getter private final RTPOperationTracker operations = new RTPOperationTracker();
    //Cache
    public final HashMap<String, String> overriden = new HashMap<>();
    @Getter List<String> disabledWorlds, blockList;
    int maxAttempts, delayTime;
    boolean cancelOnMove, cancelOnDamage;
    public final HashMap<String, WORLD_TYPE> world_type = new HashMap<>();
    //Worlds
    @Getter private final WorldDefault RTPdefaultWorld = new WorldDefault();
    @Getter private final HashMap<String, RTPWorld> RTPcustomWorld = new HashMap<>();
    @Getter private final HashMap<String, RTPWorld> RTPworldLocations = new HashMap<>();
    @Getter private final HashMap<String, PermissionGroup> permissionGroups = new HashMap<>();

    public void load() {
        FileOther.FILETYPE config = FileOther.FILETYPE.CONFIG;
        disabledWorlds = config.getStringList("DisabledWorlds");
        maxAttempts = config.getInt("Settings.MaxAttempts");
        delayTime = config.getInt("Settings.Delay.Time");
        cancelOnMove = config.getBoolean("Settings.Delay.CancelOnMove");
        cancelOnDamage = config.getBoolean("Settings.Delay.CancelOnDamage");
        blockList = config.getStringList("BlacklistedBlocks");
        //Overrides
        RTPLoader.loadOverrides(overriden);
        //WorldType
        RTPLoader.loadWorldTypes(world_type);
        //Worlds & CustomWorlds
        loadWorlds();
        //Locations
        loadLocations();
        //Permissions
        loadPermissionGroups();
        teleport.load(); //Load teleporting stuff
    }

    public void loadWorlds() { //Keeping this here because of the edit command
        RTPLoader.loadWorlds(RTPdefaultWorld, RTPcustomWorld);
    }

    public void loadLocations() { //Keeping this here because of the edit command
        RTPLoader.loadLocations(RTPworldLocations);
    }

    public void loadPermissionGroups() { //Keeping this here because of the edit command
        RTPLoader.loadPermissionGroups(permissionGroups);
    }

    public void start(RTPSetupInformation setup_info) {
        start(HelperRTP.getPlayerWorld(setup_info));
    }

    public void start(WorldPlayer pWorld) {
        RTP_SettingUpEvent setup = new RTP_SettingUpEvent(pWorld.getPlayer());
        Bukkit.getPluginManager().callEvent(setup);
        if (setup.isCancelled()) {
            RTPEvent.notifyPlayer(pWorld.getPlayer(), new RTP_CancelledEvent(pWorld.getPlayer(),
                    RTP_CancelledEvent.Reason.SETUP_VETO, setup.getCancellationReason()));
            return;
        }
        rtp(pWorld.getSendi(), pWorld, pWorld.getRtp_type());
    }

    private void rtp(CommandSender sendi, WorldPlayer pWorld, RTP_TYPE type) {
        //Cooldown
        Player p = pWorld.getPlayer();
        if (!p.isOnline()) {
            Player recipient = sendi instanceof Player && sendi != p ? (Player) sendi : null;
            RTPEvent.notifyPlayer(recipient, new RTP_RejectedEvent(sendi, recipient, pWorld.getWorld(),
                    RTP_ERROR_REQUEST_REASON.PLAYER_OFFLINE, 0, p.getName()));
            return;
        }
        RTPOperationTracker.Operation operation = operations.start(p.getUniqueId(), p);
        if (operation == null) {
            RTPEvent.notifyPlayer(p, new RTP_RejectedEvent(sendi, p, pWorld.getWorld(),
                    RTP_ERROR_REQUEST_REASON.IS_RTPING, 0, null));
            return;
        }
        //Setup player rtp methods
        RTPPlayer rtpPlayer = new RTPPlayer(p, this, pWorld, type, operation);
        rtpPlayer.runSafely(() -> {
            if (pWorld.getPlayerInfo().applyDelay && HelperRTP_Check.applyDelay(p)) {
                new RTPDelay(sendi, rtpPlayer, delayTime, cancelOnMove, cancelOnDamage);
            } else {
                rtpPlayer.afterPreEvent(teleport.prepareTeleportInstant(sendi, p),
                        () -> rtpPlayer.randomlyTeleport(sendi));
            }
        });
    }

    private BetterRTP getPl() {
        return BetterRTP.getInstance();
    }
}
