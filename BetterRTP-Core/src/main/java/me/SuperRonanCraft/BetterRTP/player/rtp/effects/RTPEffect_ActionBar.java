package me.SuperRonanCraft.BetterRTP.player.rtp.effects;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.file.FileOther;
import me.SuperRonanCraft.BetterRTP.references.helpers.HelperDate;
import me.SuperRonanCraft.BetterRTP.references.messages.Message;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Location;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;

/** Internal display effect called at the actual Core decision points, not an event API. */
public final class RTPEffect_ActionBar {
    private static final String PATH = "ActionBar.";
    private static volatile RTPEffect_ActionBar current;
    private final ActionBarSender sender = new ActionBarSender();
    private final AtomicBoolean warned = new AtomicBoolean();
    private final String error, cooldown, success;
    private final Map<Integer, String> delay;

    private RTPEffect_ActionBar(YamlConfiguration config) {
        error = config.getString(PATH + "Error", "");
        cooldown = config.getString(PATH + "Cooldown", "");
        success = config.getString(PATH + "Success", "");
        Map<Integer, String> warnings = new TreeMap<>(Collections.reverseOrder());
        for (Map<?, ?> map : config.getMapList(PATH + "Delay")) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                try {
                    int seconds = Integer.parseInt(String.valueOf(entry.getKey()));
                    if (seconds <= 0 || !(entry.getValue() instanceof String))
                        throw new IllegalArgumentException("Expected positive seconds and a string message");
                    // If duplicated, the last entry wins; a blank entry disables that checkpoint.
                    String message = (String) entry.getValue();
                    if (message.isEmpty()) warnings.remove(seconds);
                    else warnings.put(seconds, message);
                } catch (IllegalArgumentException invalid) {
                    BetterRTP.getInstance().getLogger().warning("Ignoring invalid ActionBar.Delay entry: " + entry.getKey());
                }
            }
        }
        delay = Collections.unmodifiableMap(warnings);
    }

    static void load() {
        YamlConfiguration config = FileOther.FILETYPE.EFFECTS.getConfig();
        RTPEffect_ActionBar effect = config.getBoolean(PATH + "Enabled", true) ? new RTPEffect_ActionBar(config) : null;
        current = effect != null && effect.sender.isAvailable() ? effect : null;
        if (effect != null && current == null)
            BetterRTP.getInstance().getLogger().info("Action bars are not supported by this server API; skipping them.");
    }

    public static void error(CommandSender recipient) {
        errorIf(recipient, () -> true);
    }

    public static void errorIf(CommandSender recipient, BooleanSupplier guard) {
        RTPEffect_ActionBar effect = current;
        if (effect != null) effect.show(recipient, effect.error, null, guard, null, false);
    }

    public static void cooldown(Player player, long waitMillis) {
        RTPEffect_ActionBar effect = current;
        if (effect == null || effect.cooldown.isEmpty()) return;
        // Positive countdown values round up, so a still-active cooldown never displays zero.
        long seconds = waitMillis <= 0 ? 0 : 1 + (waitMillis - 1) / 1000;
        effect.show(player, effect.cooldown.replace("%time%", String.valueOf(seconds))
                .replace("%cooldown%", HelperDate.total(waitMillis)), null, () -> true, null, false);
    }

    public static void success(Player player, Location location) {
        RTPEffect_ActionBar effect = current;
        if (effect != null) effect.show(player, effect.success, location == null ? null : location.clone(),
                () -> true, null, false);
    }

    /** A read-only snapshot; only configured checkpoints inside the real delay are scheduled. */
    public static Map<Integer, String> delayWarnings() {
        RTPEffect_ActionBar effect = current;
        return effect == null || !effect.sender.isAvailable() ? Collections.emptyMap() : effect.delay;
    }

    public static void delay(Player player, int seconds, BooleanSupplier stillWaiting, Runnable displayed) {
        RTPEffect_ActionBar effect = current;
        if (effect == null) return;
        String message = effect.delay.get(seconds);
        if (message != null)
            effect.show(player, message.replace("%time%", String.valueOf(seconds)), null, stillWaiting, displayed, false);
    }

    public static void clearDelay(Player player, BooleanSupplier guard) {
        RTPEffect_ActionBar effect = current;
        if (effect != null) effect.show(player, "", null, guard, null, true);
    }

    private void show(CommandSender recipient, String message, Location location, BooleanSupplier guard,
                      Runnable displayed, boolean clear) {
        if (!(recipient instanceof Player) || (!clear && message.isEmpty()) || !sender.isAvailable()) return;
        Player player = (Player) recipient;
        Runnable display = () -> {
            try {
                if (current != this || !player.isOnline() || !guard.getAsBoolean()) return;
                String text = clear ? "" : Message.placeholder(player,
                        message.replace("%player%", player.getName()), location == null ? player.getLocation() : location);
                if (text != null && sender.send(player, text) && displayed != null) displayed.run();
            } catch (RuntimeException | LinkageError error) {
                warn(error);
            }
        };
        try {
            if (AsyncHandler.isOwnedByCurrentRegion(player)) display.run();
            else AsyncHandler.syncAtEntity(player, display, () -> {});
        } catch (RuntimeException | LinkageError error) {
            warn(error);
        }
    }

    private void warn(Throwable error) {
        if (warned.compareAndSet(false, true))
            BetterRTP.getInstance().getLogger().log(Level.WARNING, "Could not display RTP action bar", error);
    }
}
