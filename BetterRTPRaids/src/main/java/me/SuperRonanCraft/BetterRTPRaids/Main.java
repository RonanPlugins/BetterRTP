package me.SuperRonanCraft.BetterRTPRaids;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.player.commands.types.CmdReload;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CommandEvent_After;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperRTP_Command;
import me.SuperRonanCraft.BetterRTP.references.messages.Message;
import me.SuperRonanCraft.BetterRTP.references.messages.Message_RTP;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class Main extends JavaPlugin implements Listener {
    private final NearCommand near = new NearCommand(this);
    private final BaseCommand base = new BaseCommand(this);
    private volatile NearSettings settings;
    private volatile BaseSettings baseSettings;
    private RaidInventoryViews inventoryViews;
    private volatile YamlConfiguration lang;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "lang/en.yml").isFile())
            saveResource("lang/en.yml", false);
        inventoryViews = new RaidInventoryViews(this);
        getServer().getPluginManager().registerEvents(this, this);
        load();
    }

    @Override
    public void onDisable() {
        near.clear();
        base.clear();
        if (inventoryViews != null) inventoryViews.stop();
        unregister();
    }

    @EventHandler
    public void onReload(RTP_CommandEvent_After event) {
        // Core rebuilds its command list on /rtp reload, just as with BetterRTP Addons.
        if (event.getCmd() instanceof CmdReload) load();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        near.quit(event.getPlayer());
        base.quit(event.getPlayer());
        inventoryViews.quit(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTeleport(RTP_TeleportPostEvent event) {
        inventoryViews.onSuccess(event);
    }

    private void load() {
        near.clear();
        base.clear();
        inventoryViews.clear();
        unregister();
        reloadConfig();
        lang = loadLanguage();
        NearSettings next = new NearSettings(getConfig());
        settings = next;
        if (next.inventoryEnabled && !next.inventoryValid())
            getLogger().warning("Invalid Near.InventoryView.Duration; inventory viewing disabled (require 1-3600 seconds).");
        if (!next.valid()) {
            getLogger().warning("Invalid Near radii; /rtp near disabled. Require 1 <= MinRadius < MaxRadius <= 30000000.");
        } else if (next.enabled) register(near);
        BaseSettings nextBase = new BaseSettings(getConfig());
        baseSettings = nextBase;
        if (!nextBase.valid()) {
            getLogger().warning("Invalid Base distances; /rtp base disabled. Require 3 <= SearchRadius <= 30000000, MinDistance >= 0, and MaxDistance at least 5 greater than MinDistance (max 30000000).");
        } else if (nextBase.enabled) register(base);
    }

    private void register(RTPCommand command) {
        for (RTPCommand existing : BetterRTP.getInstance().getCmd().commands) {
            if (existing.getName().equalsIgnoreCase(command.getName())) {
                getLogger().warning("/rtp " + command.getName() + " is already registered; not replacing another plugin's command.");
                return;
            }
        }
        HelperRTP_Command.registerCommand(command, false);
    }

    private void unregister() {
        BetterRTP core = BetterRTP.getInstance();
        if (core != null && core.getCmd() != null) {
            core.getCmd().commands.remove(near);
            core.getCmd().commands.remove(base);
        }
    }

    private YamlConfiguration loadLanguage() {
        YamlConfiguration defaults;
        try (InputStream stream = getResource("lang/en.yml")) {
            defaults = stream == null ? new YamlConfiguration()
                    : YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            getLogger().warning("Could not read bundled language: " + e.getMessage());
            defaults = new YamlConfiguration();
        }
        String name = getConfig().getString("Language-File", "en.yml");
        // Language selections are filenames, not arbitrary filesystem paths.
        if (!name.matches("[A-Za-z0-9_-]+\\.yml")) name = "en.yml";
        File file = new File(getDataFolder(), "lang/" + name);
        if (!file.isFile()) {
            getLogger().warning("Language file " + name + " not found; using en.yml.");
            file = new File(getDataFolder(), "lang/en.yml");
        }
        YamlConfiguration selected = YamlConfiguration.loadConfiguration(file);
        selected.setDefaults(defaults);
        return selected;
    }

    NearSettings settings() { return settings; }
    BaseSettings baseSettings() { return baseSettings; }
    RaidInventoryViews inventoryViews() { return inventoryViews; }

    String text(String key) {
        YamlConfiguration current = lang;
        return current == null ? "" : current.getString(key, "");
    }

    void send(CommandSender sender, String key, String label) {
        send(sender, key, label, new String[0]);
    }

    void send(CommandSender sender, String key, String label, String... replacements) {
        String raw = text(key);
        for (int i = 0; i + 1 < replacements.length; i += 2)
            raw = raw.replace(replacements[i], replacements[i + 1]);
        final String message = raw;
        if (message.isEmpty()) return;
        Runnable display = () -> {
            if (sender instanceof Player && !((Player) sender).isOnline()) return;
            String formatted = Message.placeholder(sender, Message_RTP.getPrefix() + message, label);
            if (formatted != null) sender.sendMessage(formatted);
        };
        if (sender instanceof Player && !AsyncHandler.isOwnedByCurrentRegion((Player) sender))
            AsyncHandler.syncAtEntity((Player) sender, display, () -> {});
        else display.run();
    }
}
