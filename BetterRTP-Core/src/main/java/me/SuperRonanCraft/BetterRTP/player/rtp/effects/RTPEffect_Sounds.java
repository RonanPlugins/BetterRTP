package me.SuperRonanCraft.BetterRTP.player.rtp.effects;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import me.SuperRonanCraft.BetterRTP.BetterRTP;
import me.SuperRonanCraft.BetterRTP.player.rtp.packets.WrapperPlayServerNamedSoundEffect;
import me.SuperRonanCraft.BetterRTP.references.file.FileOther;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.lang.reflect.InvocationTargetException;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class RTPEffect_Sounds {

    private boolean enabled;
    private String soundTeleport, soundDelay;
    private final Set<String> warnedSounds = ConcurrentHashMap.newKeySet();

    void load() {
        warnedSounds.clear();
        FileOther.FILETYPE config = FileOther.FILETYPE.EFFECTS;
        enabled = config.getBoolean("Sounds.Enabled");
        if (enabled) {
            soundTeleport = config.getString("Sounds.Success");
            soundDelay = config.getString("Sounds.Delay");
        }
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
            Location loc = p.getLocation();
            if (BetterRTP.getInstance().getSettings().isProtocolLibSounds()) {
                try {
                    ProtocolManager pm = ProtocolLibrary.getProtocolManager();
                    WrapperPlayServerNamedSoundEffect packet = new WrapperPlayServerNamedSoundEffect(pm.createPacket(PacketType.Play.Server.NAMED_SOUND_EFFECT));
                    packet.setSoundName(sound);
                    packet.setEffectPositionX(loc.getBlockX());
                    packet.setEffectPositionY(loc.getBlockY());
                    packet.setEffectPositionZ(loc.getBlockZ());
                    packet.sendPacket(p);
                    return;
                } catch (Exception | LinkageError e) {
                    warnOnce("protocol:" + sound, "Could not play sound '" + sound
                            + "' through ProtocolLib; falling back to Bukkit.", e);
                }
            }

            // Resource keys (including custom sounds) can use Bukkit's string overload.
            if (sound.contains(".") || sound.contains(":")) {
                p.playSound(loc, sound, 1F, 1F);
            } else {
                Sound resolved = getSound(sound);
                if (resolved != null)
                    p.playSound(loc, resolved, 1F, 1F);
                else
                    warnOnce("bukkit:" + sound, "Sound '" + sound + "' is unavailable in effects.yml. Skipping sound.", null);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            // Sound effects are optional; neither lookup nor playback may abort an RTP.
            warnOnce("bukkit:" + sound, "Could not play sound '" + sound
                    + "' from effects.yml. Skipping sound.", e);
        }
    }

    private Sound getSound(String sound) throws ReflectiveOperationException {
        String name = sound.toUpperCase(Locale.ROOT);
        // Sound is an enum on older servers, but an interface on newer servers.
        // Resolving its public constants works with both API shapes and avoids
        // registry-backed valueOf failures for ordinary sound names.
        try {
            return (Sound) Sound.class.getField(name).get(null);
        } catch (NoSuchFieldException e) {
            // Preserve legacy aliases accepted by valueOf, if the server still exposes it.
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
