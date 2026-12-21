package me.SuperRonanCraft.BetterRTP.player.rtp.effects;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.file.FileOther;
import me.SuperRonanCraft.BetterRTP.references.messages.Message;
import me.SuperRonanCraft.BetterRTP.references.messages.Message_RTP;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;

/** Routes existing translated RTP messages and displays optional delay checkpoints. */
public final class RTPEffect_ActionBar {
    private static final String PATH = "MessageDisplay.";
    private static volatile RTPEffect_ActionBar current;
    private final ActionBarSender sender = new ActionBarSender();
    private final AtomicBoolean warned = new AtomicBoolean();
    private final Map<Category, Mode> modes = new EnumMap<>(Category.class);
    private final Map<Integer, String> delay;

    public enum Category {
        SUCCESS("Success", Mode.BOTH), ERROR("Error", Mode.BOTH), COOLDOWN("Cooldown", Mode.BOTH),
        STATUS("Status", Mode.CHAT), DELAY("Delay", Mode.BOTH);

        private final String key;
        private final Mode defaultMode;

        Category(String key, Mode defaultMode) {
            this.key = key;
            this.defaultMode = defaultMode;
        }
    }

    private enum Mode {
        CHAT, ACTIONBAR, BOTH
    }

    private RTPEffect_ActionBar(YamlConfiguration config) {
        for (Category category : Category.values()) {
            String value = config.getString(PATH + category.key, category.defaultMode.name());
            try {
                String normalized = value.trim().toUpperCase(Locale.ROOT);
                modes.put(category, "DISABLED".equals(normalized) ? Mode.CHAT : Mode.valueOf(normalized));
            } catch (IllegalArgumentException invalid) {
                modes.put(category, Mode.CHAT);
                BetterRTP.getInstance().getLogger().warning("Invalid " + PATH + category.key
                        + ": " + value + "; using CHAT.");
            }
        }
        Map<Integer, String> warnings = new TreeMap<>(Collections.reverseOrder());
        for (Map<?, ?> map : config.getMapList(PATH + "DelayMessages")) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                try {
                    int seconds = Integer.parseInt(String.valueOf(entry.getKey()));
                    if (seconds <= 0 || !(entry.getValue() instanceof String))
                        throw new IllegalArgumentException("Expected positive seconds and a string message");
                    String message = (String) entry.getValue();
                    if (message.isEmpty()) warnings.remove(seconds);
                    else warnings.put(seconds, message);
                } catch (IllegalArgumentException invalid) {
                    BetterRTP.getInstance().getLogger().warning("Ignoring invalid MessageDisplay.DelayMessages entry: " + entry.getKey());
                }
            }
        }
        delay = Collections.unmodifiableMap(warnings);
    }

    static void load() {
        YamlConfiguration config = FileOther.FILETYPE.EFFECTS.getConfig();
        RTPEffect_ActionBar effect = config.getBoolean(PATH + "Enabled", true) ? new RTPEffect_ActionBar(config) : null;
        current = effect;
        if (effect != null && !effect.sender.isAvailable())
            BetterRTP.getInstance().getLogger().info("Action bars are not supported by this server API; using chat.");
    }

    public static void sendMessage(Category category, CommandSender recipient, String message, Object info,
                                   boolean chatAllowed) {
        deliver(category, recipient, message, info, chatAllowed, null, () -> true, null);
    }

    public static void sendDelayStart(CommandSender recipient, String message, int seconds, boolean chatAllowed,
                                      BooleanSupplier guard, Runnable displayed) {
        deliver(Category.DELAY, recipient, message, seconds, chatAllowed, seconds, guard, displayed);
    }

    private Mode mode(Category category) {
        return sender.isAvailable() ? modes.get(category) : Mode.CHAT;
    }

    private static void deliver(Category category, CommandSender recipient, String message, Object info,
                                boolean chatAllowed, Integer initialDelay, BooleanSupplier guard, Runnable displayed) {
        if (!(recipient instanceof Player)) {
            // Console and other non-player senders never lose their normal messages.
            if (chatAllowed && guard.getAsBoolean()) Message_RTP.sms(recipient, message, info);
            return;
        }
        Player player = (Player) recipient;
        onPlayer(player, () -> {
            if (!guard.getAsBoolean()) return;
            RTPEffect_ActionBar effect = current;
            Mode mode = effect == null ? Mode.CHAT : effect.mode(category);
            boolean barDelivered = false;
            if (mode != Mode.CHAT) {
                String warning = initialDelay == null ? null : effect.delay.get(initialDelay);
                String text = warning == null ? message : warning.replace("%player%", player.getName());
                if (!text.isEmpty()) {
                    barDelivered = effect.show(player, text, info);
                    if (barDelivered && displayed != null) displayed.run();
                } else {
                    // A blank language message is deliberately suppressed, not a failed delivery.
                    barDelivered = true;
                }
            }
            // If the optional API fails, ACTIONBAR falls back to the original translated chat message.
            if (chatAllowed && (mode != Mode.ACTIONBAR || !barDelivered) && !message.isEmpty()) {
                String chat = Message.placeholder(player, Message_RTP.getPrefix() + message, info);
                if (chat != null) player.sendMessage(chat);
            }
        });
    }

    /** Only later action-bar checkpoints (not extra chat messages) are scheduled. */
    public static Map<Integer, String> delayWarnings() {
        RTPEffect_ActionBar effect = current;
        return effect == null || effect.mode(Category.DELAY) == Mode.CHAT ? Collections.emptyMap() : effect.delay;
    }

    public static void delay(Player player, int seconds, BooleanSupplier stillWaiting, Runnable displayed) {
        RTPEffect_ActionBar effect = current;
        if (effect == null || effect.mode(Category.DELAY) == Mode.CHAT) return;
        String message = effect.delay.get(seconds);
        if (message != null)
            onPlayer(player, () -> {
                if (current == effect && stillWaiting.getAsBoolean()
                        && effect.show(player, message.replace("%player%", player.getName()), seconds))
                    displayed.run();
            });
    }

    public static void clearDelay(Player player, BooleanSupplier guard) {
        RTPEffect_ActionBar effect = current;
        if (effect != null)
            onPlayer(player, () -> {
                if (current == effect && guard.getAsBoolean()) effect.sender.send(player, "");
            });
    }

    private boolean show(Player player, String message, Object info) {
        try {
            String text = Message.placeholder(player, message, info);
            // The action bar is a single line; preserve all text without a chat prefix.
            return text != null && sender.send(player, text.replace('\n', ' ').replace('\r', ' '));
        } catch (RuntimeException | LinkageError error) {
            warn(error);
            return false;
        }
    }

    private static void onPlayer(Player player, Runnable task) {
        Runnable display = () -> {
            try {
                if (player.isOnline()) task.run();
            } catch (RuntimeException | LinkageError error) {
                warnDelivery(error);
            }
        };
        try {
            if (AsyncHandler.isOwnedByCurrentRegion(player)) display.run();
            else AsyncHandler.syncAtEntity(player, display, () -> {});
        } catch (RuntimeException | LinkageError error) {
            warnDelivery(error);
        }
    }

    private static void warnDelivery(Throwable error) {
        RTPEffect_ActionBar effect = current;
        if (effect != null) effect.warn(error);
        else BetterRTP.getInstance().getLogger().log(Level.WARNING, "Could not display RTP message", error);
    }

    private void warn(Throwable error) {
        if (warned.compareAndSet(false, true))
            BetterRTP.getInstance().getLogger().log(Level.WARNING, "Could not display RTP action bar", error);
    }
}
