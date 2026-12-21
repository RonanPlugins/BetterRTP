package me.SuperRonanCraft.BetterRTP.references.depends;

import net.milkbowl.vault.permission.Permission;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.RegisteredServiceProvider;

public class DepPerms {
    private static final String HOOK = "Vault permissions";
    private static final String FAILURE = "Permission provider unavailable or incompatible; using Bukkit permissions.";

    public boolean hasPerm(String perm, CommandSender sendi) {
        if (Bukkit.getPluginManager().isPluginEnabled("Vault")) {
            Boolean result = DependencyGuard.call(HOOK, FAILURE, null, () -> VaultPermissions.has(sendi, perm));
            if (result != null)
                return result;
        }
        return sendi.hasPermission(perm);
    }

    public void register() {
        // Check the optional API on load/reload, without caching a provider that might
        // be unregistered or replaced while the server is running.
        if (Bukkit.getPluginManager().isPluginEnabled("Vault"))
            DependencyGuard.call(HOOK, FAILURE, null, () -> {
                VaultPermissions.verifyProvider();
                return true;
            });
    }

    private static final class VaultPermissions {
        private static Permission provider() {
            RegisteredServiceProvider<Permission> registration = Bukkit.getServicesManager().getRegistration(Permission.class);
            if (registration == null)
                return null; // Vault without a permissions service is normal.
            if (!registration.getPlugin().isEnabled())
                throw new IllegalStateException("Vault permission provider is disabled");
            return registration.getProvider();
        }

        private static void verifyProvider() {
            provider();
        }

        private static Boolean has(CommandSender sender, String permission) {
            Permission provider = provider();
            return provider == null ? null : provider.has(sender, permission);
        }
    }
}
