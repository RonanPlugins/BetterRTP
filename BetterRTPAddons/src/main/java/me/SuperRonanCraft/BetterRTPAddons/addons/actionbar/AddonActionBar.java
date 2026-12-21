package me.SuperRonanCraft.BetterRTPAddons.addons.actionbar;

import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.references.messages.Message;
import me.SuperRonanCraft.BetterRTPAddons.Addon;
import me.SuperRonanCraft.BetterRTPAddons.Main;
import me.SuperRonanCraft.BetterRTPAddons.util.Files;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;

public final class AddonActionBar implements Addon {
    private ActionBarEvents events;

    @Override
    public boolean isEnabled() {
        return getFile(Files.FILETYPE.CONFIG).getBoolean("ActionBar.Enabled");
    }

    @Override
    public void load() {
        YamlConfiguration config = getFile(Files.FILETYPE.CONFIG).getConfig();
        ActionBarSender sender = new ActionBarSender();
        ActionBarEvents listener = new ActionBarEvents(config, sender);
        if (!listener.hasMessages()) return;
        if (!sender.isAvailable()) {
            Main.getInstance().getLogger().info("Action bars are unavailable on this server; skipping them.");
            return;
        }
        events = listener;
        Bukkit.getPluginManager().registerEvents(events, Main.getInstance());
    }

    @Override
    public void unload() {
        if (events != null) {
            events.unload();
            HandlerList.unregisterAll(events);
            events = null;
        }
    }

    @Override
    public RTPCommand getCmd() { return null; }

    static String render(Player player, String message, Location location) {
        return Message.placeholder(player, message.replace("%player%", player.getName()), location);
    }
}
