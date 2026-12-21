package me.SuperRonanCraft.BetterRTPAddons.addons.countdown;

import me.SuperRonanCraft.BetterRTP.player.commands.RTPCommand;
import me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_DelayTickEvent;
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

public final class AddonCountdown implements Addon {
    private Listener delayListener;
    private ActionBarEvents actionBarEvents;

    @Override
    public boolean isEnabled() {
        Files.FILETYPE config = getFile(Files.FILETYPE.CONFIG);
        return config.getBoolean("Countdown.Enabled") || config.getBoolean("ActionBar.Enabled");
    }

    @Override
    public void load() {
        YamlConfiguration config = getFile(Files.FILETYPE.CONFIG).getConfig();
        if (config.getBoolean("ActionBar.Enabled")) {
            try {
                Class.forName("me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_RejectedEvent",
                        false, getClass().getClassLoader());
                ActionBarSender sender = new ActionBarSender();
                ActionBarEvents events = new ActionBarEvents(config, sender);
                if (events.hasMessages()) {
                    if (sender.isAvailable()) {
                        actionBarEvents = events;
                        Bukkit.getPluginManager().registerEvents(events, Main.getInstance());
                    } else
                        Main.getInstance().getLogger().info("Action bars are unavailable on this server; skipping them. Countdown titles/chat are unaffected.");
                }
            } catch (ClassNotFoundException | LinkageError unavailable) {
                if (actionBarEvents != null) {
                    actionBarEvents.unload();
                    HandlerList.unregisterAll(actionBarEvents);
                    actionBarEvents = null;
                }
                Main.getInstance().getLogger().warning("Event action bars require the matching BetterRTP Core; skipping them.");
            }
        }

        boolean countdown = config.getBoolean("Countdown.Enabled");
        String title = countdown ? config.getString("Countdown.Title", "") : "";
        String subtitle = countdown ? config.getString("Countdown.Subtitle", "") : "";
        String chat = countdown ? config.getString("Countdown.Chat", "") : "";
        ActionBarEvents delayBar = actionBarEvents != null && actionBarEvents.hasDelay() ? actionBarEvents : null;
        if (!title.isEmpty() || !subtitle.isEmpty() || !chat.isEmpty() || delayBar != null) {
            // Only resolve the new event when at least one delay channel is active.
            // Missing delay support must not prevent other Addons from loading.
            try {
                Class.forName("me.SuperRonanCraft.BetterRTP.references.customEvents.RTP_DelayTickEvent",
                        false, getClass().getClassLoader());
                delayListener = new DelayListener(title, subtitle, chat, delayBar);
                Bukkit.getPluginManager().registerEvents(delayListener, Main.getInstance());
            } catch (ClassNotFoundException | LinkageError unavailable) {
                if (delayListener != null) HandlerList.unregisterAll(delayListener);
                delayListener = null;
                Main.getInstance().getLogger().warning("Countdown and delay action bars require a newer BetterRTP Core; skipping them.");
            }
        }
    }

    @Override
    public void unload() {
        if (actionBarEvents != null) {
            actionBarEvents.unload();
            HandlerList.unregisterAll(actionBarEvents);
        }
        actionBarEvents = null;
        if (delayListener != null) HandlerList.unregisterAll(delayListener);
        delayListener = null;
    }

    @Override
    public RTPCommand getCmd() {
        return null;
    }

    static String render(Player player, String message, Location location) {
        return Message.placeholder(player, message.replace("%player%", player.getName()), location);
    }

    private static final class DelayListener implements Listener {
        private final String title, subtitle, chat;
        private final ActionBarEvents actionBar;
        private volatile Method timedTitle = findTimedTitle();

        private DelayListener(String title, String subtitle, String chat, ActionBarEvents actionBar) {
            this.title = title;
            this.subtitle = subtitle;
            this.chat = chat;
            this.actionBar = actionBar;
        }

        @EventHandler
        public void onTick(RTP_DelayTickEvent event) {
            Player player = event.getPlayer();
            int remaining = event.getRemainingSeconds();
            if (actionBar != null) actionBar.onDelay(player, remaining);
            if (remaining == 0) {
                // No "0 seconds" frame. Let the Core loading/success titles take over.
                if (!title.isEmpty() || !subtitle.isEmpty()) {
                    try { player.resetTitle(); } catch (LinkageError | RuntimeException unavailable) { /* expires normally */ }
                }
                return;
            }
            if (title.isEmpty() && subtitle.isEmpty() && chat.isEmpty()) return;

            Location location = player.getLocation();
            if (!title.isEmpty() || !subtitle.isEmpty())
                showTitle(player, delayText(player, title, location, remaining), delayText(player, subtitle, location, remaining));
            if (!chat.isEmpty())
                player.sendMessage(delayText(player, chat, location, remaining));
        }

        private static String delayText(Player player, String message, Location location, int remaining) {
            return render(player, message.replace("%time%", String.valueOf(remaining)), location);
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

