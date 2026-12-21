package me.SuperRonanCraft.BetterRTP.references.depends;

import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

public class DepEssentials {

    private static final AtomicBoolean warned = new AtomicBoolean();

    public static void setBackLocation(Player player, Location location) {
        Plugin plugin = Bukkit.getServer().getPluginManager().getPlugin("Essentials");
        if (plugin == null || !plugin.isEnabled())
            return;

        try {
            Hook.setBackLocation(plugin, player, location);
        } catch (LinkageError | ClassCastException e) {
            // Essentials is optional. An incompatible API must not break post-RTP handling.
            if (warned.compareAndSet(false, true))
                Bukkit.getLogger().log(Level.WARNING, "[BetterRTP] Unable to update Essentials /back location.", e);
        }
    }

    // Keep optional Essentials classes out of the entry point's bytecode until the
    // plugin is present and enabled, including on servers without EssentialsX.
    private static final class Hook {
        private static void setBackLocation(Plugin plugin, Player player, Location location) {
            if (!(plugin instanceof Essentials))
                return;
            User user = ((Essentials) plugin).getUser(player.getUniqueId());
            if (user != null)
                user.setLastLocation(location);
        }
    }
}
