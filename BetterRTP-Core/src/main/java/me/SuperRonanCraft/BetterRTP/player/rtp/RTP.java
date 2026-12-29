package me.SuperRonanCraft.BetterRTP.player.rtp;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import com.tcoded.folialib.wrapper.task.WrappedTask;
import lombok.Getter;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_SettingUpEvent;
import me.SuperRonanCraft.BetterRTP.player.rtp.effects.RTPEffect_ActionBar;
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
    private volatile WorldListPolicy worldList = new WorldListPolicy(false, Collections.emptyList());
    @Getter List<String> blockList;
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
        worldList = new WorldListPolicy(config.getBoolean("WorldFilter.Whitelist"), config.getStringList("WorldFilter.Worlds"));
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

    /** Check the actual destination world name; applies to worlds loaded after configuration. */
    public boolean isWorldDisabled(String worldName) {
        return worldList.isDisabled(worldName);
    }

    /**
     * Legacy API: disabled names, not the raw configured whitelist.
     * In whitelist mode this is a snapshot of currently loaded excluded worlds.
     * Use isWorldDisabled for arbitrary names, including worlds not yet loaded.
     */
    public List<String> getDisabledWorlds() {
        WorldListPolicy policy = worldList;
        if (!policy.isWhitelist()) return policy.configuredNames();
        List<String> disabled = new ArrayList<>();
        for (World world : Bukkit.getWorlds())
            if (policy.isDisabled(world.getName())) disabled.add(world.getName());
        return disabled;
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
        if (HelperRTP.rejectMounted(setup_info.getPlayer(), setup_info.getSender())) return;
        start(HelperRTP.getPlayerWorld(setup_info));
    }

    public void start(WorldPlayer pWorld) {
        if (HelperRTP.rejectMounted(pWorld.getPlayer(), pWorld.getSendi())) return;
        // Public API callers must also respect the destination policy.
        if (isWorldDisabled(pWorld.getWorld().getName())) {
            Player player = pWorld.getPlayer();
            String message = HelperRTP.getFailureMessage(player, pWorld, RTP_ERROR_REQUEST_REASON.WORLD_DISABLED);
            RTPEffect_ActionBar.sendMessage(RTPEffect_ActionBar.Category.ERROR, player, message, pWorld, true);
            if (pWorld.getSendi() != player)
                RTPEffect_ActionBar.sendMessage(RTPEffect_ActionBar.Category.ERROR, pWorld.getSendi(), message, pWorld, true);
            return;
        }
        RTP_SettingUpEvent setup = new RTP_SettingUpEvent(pWorld.getPlayer());
        Bukkit.getPluginManager().callEvent(setup);
        if (setup.isCancelled() || HelperRTP.rejectMounted(pWorld.getPlayer(), pWorld.getSendi()))
            return;
        rtp(pWorld.getSendi(), pWorld, pWorld.getRtp_type());
    }

    private void rtp(CommandSender sendi, WorldPlayer pWorld, RTP_TYPE type) {
        //Cooldown
        Player p = pWorld.getPlayer();
        if (!p.isOnline()) return;
        RTPOperationTracker.Operation operation = operations.start(p.getUniqueId(), p);
        if (operation == null) return;
        //Setup player rtp methods
        RTPPlayer rtpPlayer = new RTPPlayer(p, this, pWorld, type, operation);
        rtpPlayer.runSafely(() -> {
            boolean delayed = pWorld.getPlayerInfo().applyDelay && HelperRTP_Check.applyDelay(p);
            int timeoutSeconds = RTPOperationTracker.TIMEOUT_SECONDS + (delayed ? Math.max(0, delayTime) : 0);
            operation.setTimeout(timeoutSeconds);
            WrappedTask timeout = AsyncHandler.asyncLater(() -> timeOut(rtpPlayer), timeoutSeconds * 20L);
            operation.onFinish(timeout::cancel);
            if (delayed) {
                new RTPDelay(sendi, rtpPlayer, delayTime, cancelOnMove, cancelOnDamage);
            } else {
                rtpPlayer.afterPreEvent(teleport.beforeTeleportInstant(sendi, p),
                        () -> rtpPlayer.randomlyTeleport(sendi));
            }
        });
    }

    private void timeOut(RTPPlayer rtpPlayer) {
        RTPOperationTracker.Operation operation = rtpPlayer.getOperation();
        if (!operation.isActive()) return;
        Player p = rtpPlayer.getPlayer();
        int timeoutSeconds = operation.getTimeoutSeconds();
        getPl().getLogger().warning("RTP for " + p.getName() + " timed out after " + timeoutSeconds
                + "s while " + operation.getStage() + " (attempt " + rtpPlayer.getAttempts() + "), cancelling it");
        operation.finish();
        if (!p.isOnline()) return;
        AsyncHandler.syncAtEntity(p, () -> MessagesCore.TIMED_OUT.send(p, timeoutSeconds));
    }

    private BetterRTP getPl() {
        return BetterRTP.getInstance();
    }
}
