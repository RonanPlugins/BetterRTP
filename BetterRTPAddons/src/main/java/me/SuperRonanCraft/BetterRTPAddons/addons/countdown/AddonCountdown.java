package me.SuperRonanCraft.BetterRTPAddons.addons.countdown;

import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_CancelledEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_DelayTickEvent;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_TeleportPostEvent;
import me.SuperRonanCraft.BetterRTP.references.messages.Message;
import me.SuperRonanCraft.BetterRTPAddons.Addon;
import me.SuperRonanCraft.BetterRTPAddons.Main;
import me.SuperRonanCraft.BetterRTPAddons.util.Files;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;

import java.lang.reflect.Method;

public final class AddonCountdown implements Addon, Listener {
    private Listener delayListener;
    private volatile ActionBarSender actionBars;
    private volatile String success = "";

    @Override
    public boolean isEnabled() {
        Files.FILETYPE config = getFile(Files.FILETYPE.CONFIG);
        return config.getBoolean("Countdown.Enabled") || config.getBoolean("ActionBar.Enabled");
    }

    @Override
    public void load() {
        YamlConfiguration config = getFile(Files.FILETYPE.CONFIG).getConfig();
        actionBars = new ActionBarSender();
        success = config.getBoolean("ActionBar.Enabled") ? config.getString("ActionBar.Teleport", "") : "";
        String title = config.getString("Countdown.Title", "");
        String subtitle = config.getString("Countdown.Subtitle", "");
        String bar = config.getString("Countdown.ActionBar", "");
        String chat = config.getString("Countdown.Chat", "");
        boolean countdown = config.getBoolean("Countdown.Enabled");

        if (!actionBars.isAvailable() && (!success.isEmpty() || (countdown && !bar.isEmpty())))
            Main.getInstance().getLogger().info("Action bars are unavailable on this server; skipping them. Countdown titles/chat are unaffected.");
        if (!success.isEmpty() && actionBars.isAvailable())
            Bukkit.getPluginManager().registerEvents(this, Main.getInstance());

        if (countdown && (!title.isEmpty() || !subtitle.isEmpty() || !chat.isEmpty()
                || (!bar.isEmpty() && actionBars.isAvailable()))) {
            // Only resolve the new event when the feature is enabled. An older Core
            // remains usable for all other Addons features, including success messages.
            try {
                Class.forName("me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_DelayTickEvent",
                        false, getClass().getClassLoader());
                delayListener = new DelayListener(title, subtitle, bar, chat, actionBars);
                Bukkit.getPluginManager().registerEvents(delayListener, Main.getInstance());
            } catch (ClassNotFoundException | LinkageError unavailable) {
                if (delayListener != null) HandlerList.unregisterAll(delayListener);
                delayListener = null;
                Main.getInstance().getLogger().warning("Countdown requires a newer BetterRTP Core; skipping it.");
            }
        }
    }

    @Override
    public void unload() {
        HandlerList.unregisterAll(this);
        if (delayListener != null) HandlerList.unregisterAll(delayListener);
        delayListener = null;
        success = "";
        actionBars = null;
    }

    @Override
    public RTPCommand getCmd() {
        return null;
    }

    @EventHandler
    public void onTeleport(RTP_TeleportPostEvent event) {
        ActionBarSender sender = actionBars;
        String message = success;
        if (sender != null && !message.isEmpty())
            sender.send(event.getPlayer(), render(event.getPlayer(), message, event.getLocation(), 0));
    }

    private static String render(Player player, String message, Location location, int seconds) {
        String expanded = message.replace("%time%", String.valueOf(seconds)).replace("%player%", player.getName());
        return Message.placeholder(player, expanded, location);
    }

    private static final class DelayListener implements Listener {
        private final String title, subtitle, bar, chat;
        private final ActionBarSender actionBars;
        private volatile Method timedTitle = findTimedTitle();

        private DelayListener(String title, String subtitle, String bar, String chat, ActionBarSender actionBars) {
            this.title = title;
            this.subtitle = subtitle;
            this.bar = bar;
            this.chat = chat;
            this.actionBars = actionBars;
        }

        @EventHandler
        public void onTick(RTP_DelayTickEvent event) {
            Player player = event.getPlayer();
            int remaining = event.getRemainingSeconds();
            if (remaining == 0) {
                // No "0 seconds" frame. Let the Core loading/success titles take over.
                if (!title.isEmpty() || !subtitle.isEmpty()) {
                    try { player.resetTitle(); } catch (LinkageError | RuntimeException unavailable) { /* expires normally */ }
                }
                clearBar(player);
                return;
            }

            Location location = player.getLocation();
            if (!title.isEmpty() || !subtitle.isEmpty())
                showTitle(player, render(player, title, location, remaining), render(player, subtitle, location, remaining));
            if (!bar.isEmpty() && actionBars.isAvailable())
                actionBars.send(player, render(player, bar, location, remaining));
            if (!chat.isEmpty())
                player.sendMessage(render(player, chat, location, remaining));
        }

        @EventHandler
        public void onCancelled(RTP_CancelledEvent event) {
            // Core has already shown its cancellation title; do not erase it.
            clearBar(event.getPlayer());
        }

        private void clearBar(Player player) {
            if (!bar.isEmpty()) actionBars.send(player, "");
        }

        private void showTitle(Player player, String heading, String subheading) {
            Method method = timedTitle;
            if (method != null) {
                try {
                    method.invoke(player, heading, subheading, 0, 20, 0);
                    return;
                } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                    timedTitle = null;
                }
            }
            try {
                // The two-argument overload is available on legacy Spigot servers.
                player.sendTitle(heading, subheading);
            } catch (RuntimeException | LinkageError unavailable) {
                // Titles are cosmetic; continue with the other enabled channels.
            }
        }

        private static Method findTimedTitle() {
            try {
                return Player.class.getMethod("sendTitle", String.class, String.class, int.class, int.class, int.class);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                return null;
            }
        }
    }
}
