package me.SuperRonanCraft.BetterRTP.player.rtp.effects;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/** Detect the available API rather than assuming a Minecraft or server version. */
final class ActionBarSender {
    private interface Sender {
        void send(Player player, String message) throws ReflectiveOperationException;
    }

    private volatile Sender paper = findPaper();
    private volatile Sender spigot = findSpigot();
    private final AtomicBoolean warned = new AtomicBoolean();

    boolean isAvailable() {
        return paper != null || spigot != null;
    }

    boolean send(Player player, String message) {
        Sender nativeSender = paper;
        if (nativeSender != null) {
            if (trySend(nativeSender, player, message)) return true;
            paper = null;
        }
        Sender spigotSender = spigot;
        if (spigotSender != null) {
            if (trySend(spigotSender, player, message)) return true;
            spigot = null;
        }
        if ((nativeSender != null || spigotSender != null) && warned.compareAndSet(false, true))
            BetterRTP.getInstance().getLogger().warning("Action-bar APIs could not send a message; action bars are disabled until reload.");
        return false;
    }

    private static boolean trySend(Sender sender, Player player, String message) {
        try {
            sender.send(player, message);
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // An incompatible optional API must never interrupt a teleport.
            return false;
        }
    }

    private static Sender findPaper() {
        try {
            Method method = Player.class.getMethod("sendActionBar", String.class);
            return (player, message) -> method.invoke(player, message);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    private static Sender findSpigot() {
        try {
            ClassLoader loader = Player.class.getClassLoader();
            Class<?> messageType = Class.forName("net.md_5.bungee.api.ChatMessageType", false, loader);
            Object actionBar = messageType.getField("ACTION_BAR").get(null);
            Class<?> textComponent = Class.forName("net.md_5.bungee.api.chat.TextComponent", false, loader);
            Method legacyText = textComponent.getMethod("fromLegacyText", String.class);
            Method playerSpigot = Player.class.getMethod("spigot");
            Method send = playerSpigot.getReturnType().getMethod("sendMessage", messageType, legacyText.getReturnType());
            return (player, message) ->
                    send.invoke(playerSpigot.invoke(player), actionBar, legacyText.invoke(null, message));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            // Older Bukkit/Spigot APIs do not expose the action-bar overload.
            return null;
        }
    }
}
