package me.SuperRonanCraft.BetterRTPAddons.addons.floorRipple;

import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPreEvent;
import me.SuperRonanCraft.BetterRTPAddons.Addon;
import me.SuperRonanCraft.BetterRTPAddons.Main;
import me.SuperRonanCraft.BetterRTPAddons.util.Files;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class AddonFloorRipple implements Addon, Listener {

    private FloorRipple ripple;

    @Override
    public boolean isEnabled() {
        if (!getFile(Files.FILETYPE.CONFIG).getBoolean("FloorRipple.Enabled"))
            return false;
        if (!Bukkit.getPluginManager().isPluginEnabled("ProtocolLib")) {
            Main.getInstance().getLogger().info("FloorRipple requires ProtocolLib; skipping this addon.");
            return false;
        }
        return true;
    }

    @Override
    public void load() {
        ConfigurationSection config = getFile(Files.FILETYPE.CONFIG).getConfigurationSection("FloorRipple");
        if (ripple == null)
            ripple = new FloorRipple();
        if (ripple.load(config))
            Bukkit.getPluginManager().registerEvents(this, Main.getInstance());
    }

    @Override
    public void unload() {
        HandlerList.unregisterAll(this);
        if (ripple != null)
            ripple.unload();
    }

    @Override
    public RTPCommand getCmd() {
        return null;
    }

    @EventHandler
    public void onTeleport(RTP_TeleportPostEvent event) {
        if (ripple == null)
            return;
        ripple.startArrival(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDeparture(RTP_TeleportPreEvent event) {
        if (ripple != null) {
            ripple.cancelArrival(event.getP());
            ripple.start(event.getP(), event.getP().getLocation(), false);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (ripple != null)
            ripple.forget(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        if (ripple != null)
            ripple.forget(event.getPlayer());
    }
}
