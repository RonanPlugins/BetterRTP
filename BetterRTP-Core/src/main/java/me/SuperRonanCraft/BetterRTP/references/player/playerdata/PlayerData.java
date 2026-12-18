package me.SuperRonanCraft.BetterRTP.references.player.playerdata;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.World;
import org.bukkit.entity.Player;

import lombok.Getter;
import lombok.Setter;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.CooldownData;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.LimitUsage;

public class PlayerData {

    public volatile boolean cooldownsLoaded;
    public volatile boolean loading; //Is this players data loading?
    // Incremented under this session's lock before a quota mutation is queued.
    public long limitRevision;
    public final Player player;
    //Menus
    @Getter final PlayerData_Menus menu = new PlayerData_Menus();
    //Player Data
    @Getter final Map<World, CooldownData> cooldowns = new ConcurrentHashMap<>();
    @Getter final Map<String, LimitUsage> limitUsage = new ConcurrentHashMap<>();
    //@Getter @Setter CooldownData globalCooldown;
    @Getter @Setter boolean rtping;
    @Getter @Setter volatile int rtpCount;
    @Getter @Setter volatile long globalCooldown;
    @Getter @Setter long invincibleEndTime;

    PlayerData(Player player) {
        this.player = player;
    }

    public void load(boolean joined) {
        //Setup Defaults
        //new TaskDownloadPlayerData(this, joined).start();
    }
}
