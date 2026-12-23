package me.SuperRonanCraft.BetterRTP.references.depends;

import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public class DepEssentials {

    public static void setBackLocation(Player player, Location location) {
        Plugin plugin = Bukkit.getServer().getPluginManager().getPlugin("Essentials");
        if (plugin == null || !plugin.isEnabled() || !isEssentialsX(plugin))
            return;

        DependencyGuard.call("EssentialsX /back",
                "Unable to update the previous location. Check EssentialsX API compatibility.", null, () -> {
                    Hook.setBackLocation(plugin, player, location);
                    return null;
                });
    }

    // Other plugins also register as "Essentials". Inspect the loaded class hierarchy
    // without resolving optional EssentialsX types until we know it is the intended API.
    private static boolean isEssentialsX(Plugin plugin) {
        for (Class<?> type = plugin.getClass(); type != null; type = type.getSuperclass())
            if ("com.earth2me.essentials.Essentials".equals(type.getName()))
                return true;
        return false;
    }

    private static final class Hook {
        private static void setBackLocation(Plugin plugin, Player player, Location location) {
            User user = ((Essentials) plugin).getUser(player.getUniqueId());
            if (user != null)
                user.setLastLocation(location);
        }
    }
}
