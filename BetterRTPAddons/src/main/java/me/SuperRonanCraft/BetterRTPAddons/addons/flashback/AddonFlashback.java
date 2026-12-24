package me.SuperRonanCraft.BetterRTPAddons.addons.flashback;

import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_TYPE;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTPAddons.Addon;
import me.SuperRonanCraft.BetterRTPAddons.util.Files;
import me.SuperRonanCraft.BetterRTPAddons.Main;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

//When rtp'ing, a player will be teleported back to old location after a set amount of time
public class AddonFlashback implements Addon, Listener {

    private final String name = "Flashback";

    private Long time;
    public final FlashbackMessages msgs = new FlashbackMessages();
    public final FlashbackDatabase database = new FlashbackDatabase();
    final Map<UUID, FlashbackPlayer> players = new ConcurrentHashMap<>();
    HashMap<Long, String> warnings = new HashMap<>();

    public boolean isEnabled() {
        return getFile(Files.FILETYPE.CONFIG).getBoolean(name + ".Enabled");
    }

    @Override
    public void load() {
        Files.FILETYPE file = getFile(Files.FILETYPE.CONFIG);
        this.time = file.getConfig().getLong(name + ".Timer.Delay");
        this.database.load(FlashbackDatabase.Columns.values());

        warnings.clear();
        Bukkit.getPluginManager().registerEvents(this, Main.getInstance());
        List<Map<?, ?>> override_map = file.getConfig().getMapList(name + ".Timer.Warnings");
        for (Map<?, ?> m : override_map)
            for (Map.Entry<?, ?> entry : m.entrySet()) {
                try {
                    Long secs = getLong(entry.getKey().toString());
                    warnings.put(secs, entry.getValue().toString());
                    Main.getInstance().getLogger().info("- Warnings: Time: '" + entry.getKey() + "' Message: '" + entry.getValue() + "' added");
                } catch (NumberFormatException e) {
                    e.printStackTrace();
                    System.out.println("Warning value '" + entry.getKey().toString() + "' is " +
                            "invalid! Please make sure to format [- INTEGER: 'Message']");
                }
            }
        for (Player p : Bukkit.getOnlinePlayers())
            loadPlayer(p);
    }

    private Long getLong(String str) throws NumberFormatException {
        return Long.valueOf(str);
    }

    @Override
    public void unload() {
        for (FlashbackPlayer fbp : players.values())
            fbp.cancel();
        players.clear();
        HandlerList.unregisterAll(this);
    }

    @Override
    public RTPCommand getCmd() {
        return null;
    }

    @EventHandler
    void onTeleport(RTP_TeleportPostEvent e) { //Create a timer to teleport player back
        if (e.getType() != RTP_TYPE.ADDON_PORTAL &&
                e.getType() != RTP_TYPE.JOIN &&
                e.getType() != RTP_TYPE.TEST) {
            schedule(e.getPlayer(), e.getOldLocation(), time);
        }
    }

    @EventHandler
    void onJoin(PlayerJoinEvent e) {
        loadPlayer(e.getPlayer());
    }

    @EventHandler
    void onLeave(PlayerQuitEvent e) {
        cancelPlayer(e.getPlayer());
    }

    private void cancelPlayer(Player p) {
        FlashbackPlayer timer = players.get(p.getUniqueId());
        if (timer != null && timer.p == p && players.remove(p.getUniqueId(), timer))
            timer.cancel();
    }

    private void schedule(Player p, Location location, long seconds) {
        FlashbackPlayer timer = new FlashbackPlayer(this, p, location, seconds, warnings);
        FlashbackPlayer previous = players.put(p.getUniqueId(), timer);
        if (previous != null) previous.cancel();
    }

    void loadPlayer(Player p) {
        FlashbackPlayerInfo info = database.getPlayer(p);
        if (info != null) {
            schedule(p, info.getLocation(), Math.max(0L, (info.getTime() - System.currentTimeMillis()) / 1000));
        }
    }
}
