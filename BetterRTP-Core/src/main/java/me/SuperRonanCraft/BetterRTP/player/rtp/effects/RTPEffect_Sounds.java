package me.SuperRonanCraft.BetterRTP.player.rtp.effects;

import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.references.file.FileOther;
import me.SuperRonanCraft.BetterRTP.versions.AsyncHandler;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.lang.reflect.InvocationTargetException;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class RTPEffect_Sounds {

    private volatile boolean enabled;
    private volatile String soundTeleport, soundDelay;
    private final Set<String> warnedSounds = ConcurrentHashMap.newKeySet();

    void load() {
        warnedSounds.clear();
        FileOther.FILETYPE config = FileOther.FILETYPE.EFFECTS;
        soundTeleport = config.getConfig().getString("Sounds.Success");
        soundDelay = config.getConfig().getString("Sounds.Delay");
        enabled = config.getBoolean("Sounds.Enabled");
    }

    public void playTeleport(Player p) {
        if (enabled)
            playSound(p, soundTeleport);
    }

    public void playDelay(Player p) {
        if (enabled)
            playSound(p, soundDelay);
    }

    private void playSound(Player p, String configuredSound) {
        if (configuredSound == null || configuredSound.trim().isEmpty())
            return;
        String sound = configuredSound.trim();

        try {
            // Play immediately on the player's owning thread; otherwise use the
            // entity scheduler (the main thread on Bukkit/Spigot/Paper).
            boolean owned;
            try {
                owned = AsyncHandler.isOwnedByCurrentRegion(p);
            } catch (LinkageError | UnsupportedOperationException e) {
                // Older server builds may lack the ownership check; scheduling is still safe.
                owned = false;
            }
            if (owned)
                playAtPlayer(p, sound);
            else
                AsyncHandler.syncAtEntity(p, () -> playAtPlayer(p, sound), () -> {});
        } catch (RuntimeException | LinkageError e) {
            warnOnce(sound, "Could not schedule sound '" + sound + "' from effects.yml. Skipping sound.", e);
        }
    }

    private void playAtPlayer(Player p, String sound) {
        try {
            if (!enabled || !p.isOnline())
                return;
            Location loc = p.getLocation();
            // Native resource keys (including custom sounds) use Bukkit's string overload.
            if (sound.contains(".") || sound.contains(":")) {
                p.playSound(loc, sound, 1F, 1F);
            } else {
                Sound resolved = getSound(sound);
                if (resolved != null)
                    p.playSound(loc, resolved, 1F, 1F);
                else
                    warnOnce(sound, "Sound '" + sound + "' is unavailable in effects.yml. Skipping sound.", null);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // An optional sound effect must not interrupt the teleport operation.
            warnOnce(sound, "Could not play sound '" + sound + "' from effects.yml. Skipping sound.", e);
        }
    }

    private Sound getSound(String sound) throws ReflectiveOperationException {
        String name = sound.toUpperCase(Locale.ROOT);
        // Public constants work with both the legacy enum and the newer Sound interface.
        try {
            return (Sound) Sound.class.getField(name).get(null);
        } catch (NoSuchFieldException e) {
            // Keep the bundled sounds usable on 1.8 and accept their older names on upgrades.
            String alias;
            switch (name) {
                case "ENTITY_TNT_PRIMED": alias = "FUSE"; break;
                case "FUSE": alias = "ENTITY_TNT_PRIMED"; break;
                case "ENTITY_GENERIC_EXPLODE": alias = "EXPLODE"; break;
                case "EXPLODE": alias = "ENTITY_GENERIC_EXPLODE"; break;
                default: alias = null;
            }
            if (alias != null) {
                try {
                    return (Sound) Sound.class.getField(alias).get(null);
                } catch (NoSuchFieldException ignored) {
                    // Try the server's own legacy alias resolver below.
                }
            }
            // Preserve other aliases accepted by valueOf, if the server still exposes it.
            return (Sound) Sound.class.getMethod("valueOf", String.class).invoke(null, name);
        }
    }

    private void warnOnce(String key, String message, Throwable error) {
        if (!warnedSounds.add(key))
            return;
        if (error instanceof InvocationTargetException && error.getCause() != null)
            error = error.getCause();
        if (error != null)
            message += " (" + error.getClass().getSimpleName()
                    + (error.getMessage() == null ? "" : ": " + error.getMessage()) + ")";
        BetterRTP.getInstance().getLogger().warning(message);
    }
}
