package me.SuperRonanCraft.BetterRTP.references.depends;

import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.references.file.FileOther;
import me.SuperRonanCraft.BetterRTP.references.messages.MessagesCore;
import me.SuperRonanCraft.BetterRTP.references.rtpinfo.worlds.WorldPlayer;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

public class DepEconomy {
    private static final String HOOK = "Vault economy";
    private static final String FAILURE = "Economy lookup or transaction failed; refusing paid RTP. Check Vault and its economy provider.";
    private volatile boolean economyEnabled;
    private volatile int hunger;

    public boolean charge(CommandSender sendi, WorldPlayer pWorld) {
        Player player = pWorld.getPlayer();
        int foodCost = hunger;
        boolean takeHunger = foodCost != 0
                && pWorld.getPlayerInfo().isTakeHunger()
                && !PermissionNode.BYPASS_HUNGER.check(player)
                && (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE);
        if (takeHunger && player.getFoodLevel() < foodCost) {
            MessagesCore.FAILED_HUNGER.send(sendi);
            return false;
        }

        int price = pWorld.getPrice();
        if (pWorld.getPlayerInfo().isTakeMoney() && requiresPayment(player, price)) {
            boolean paid = DependencyGuard.call(HOOK, FAILURE, false,
                    () -> {
                        requireVault();
                        return VaultEconomy.withdraw(player, price);
                    });
            if (!paid) {
                MessagesCore.FAILED_PRICE.send(sendi, price);
                return false;
            }
        }

        // Only take hunger after any required economy withdrawal has succeeded.
        if (takeHunger)
            player.setFoodLevel(player.getFoodLevel() - foodCost);
        return true;
    }

    public boolean hasBalance(WorldPlayer pWorld) {
        Player player = pWorld.getPlayer();
        int price = pWorld.getPrice();
        return !requiresPayment(player, price) || DependencyGuard.call(HOOK, FAILURE, false,
                () -> {
                    requireVault();
                    return VaultEconomy.hasBalance(player, price);
                });
    }

    private boolean requiresPayment(Player player, int price) {
        return economyEnabled && price != 0 && !PermissionNode.BYPASS_ECONOMY.check(player);
    }

    public boolean hasHunger(WorldPlayer pWorld) {
        Player player = pWorld.getPlayer();
        int foodCost = hunger;
        if (foodCost != 0
                && !PermissionNode.BYPASS_HUNGER.check(player)
                && (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE)) {
            return player.getFoodLevel() >= foodCost;
        }
        return true;
    }

    public void load() {
        FileOther.FILETYPE config = FileOther.FILETYPE.ECO;
        economyEnabled = config.getBoolean("Economy.Enabled");
        hunger = config.getBoolean("Hunger.Enabled") ? config.getInt("Hunger.Honches") : 0;
        if (economyEnabled)
            DependencyGuard.call(HOOK, FAILURE, false, () -> {
                requireVault();
                VaultEconomy.verifyProvider();
                return true;
            });
    }

    private static void requireVault() {
        if (!Bukkit.getPluginManager().isPluginEnabled("Vault"))
            throw new IllegalStateException("Vault is not enabled");
    }

    // Vault-specific types are confined to this class. Do not load it on a server without Vault.
    private static final class VaultEconomy {
        private static Economy provider() {
            RegisteredServiceProvider<Economy> registration = Bukkit.getServicesManager().getRegistration(Economy.class);
            if (registration == null || !registration.getPlugin().isEnabled())
                throw new IllegalStateException("No enabled Vault economy provider is registered");
            return registration.getProvider();
        }

        private static void verifyProvider() {
            provider();
        }

        private static boolean hasBalance(Player player, int price) {
            return provider().getBalance(player) >= price;
        }

        private static boolean withdraw(Player player, int price) {
            return provider().withdrawPlayer(player, price).transactionSuccess();
        }
    }
}
