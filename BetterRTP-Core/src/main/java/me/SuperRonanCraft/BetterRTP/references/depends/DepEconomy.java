package me.SuperRonanCraft.BetterRTP.references.depends;

import me.SuperRonanCraft.BetterRTP.references.PermissionNode;
import me.SuperRonanCraft.BetterRTP.player.rtp.RTP_ERROR_REQUEST_REASON;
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

    public enum ChargeResult { SUCCESS, HUNGER, WITHDRAWAL_FAILED, ECONOMY_UNAVAILABLE }

    public boolean charge(CommandSender sendi, WorldPlayer pWorld) {
        return chargeWithReason(sendi, pWorld) == ChargeResult.SUCCESS;
    }

    public ChargeResult chargeWithReason(CommandSender sendi, WorldPlayer pWorld) {
        Player player = pWorld.getPlayer();
        int foodCost = hunger;
        boolean takeHunger = foodCost != 0
                && pWorld.getPlayerInfo().isTakeHunger()
                && !PermissionNode.BYPASS_HUNGER.check(player)
                && (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE);
        if (takeHunger && player.getFoodLevel() < foodCost) {
            MessagesCore.FAILED_HUNGER.send(sendi);
            return ChargeResult.HUNGER;
        }

        int price = pWorld.getPrice();
        if (pWorld.getPlayerInfo().isTakeMoney() && requiresPayment(player, price)) {
            ChargeResult paid = DependencyGuard.call(HOOK, FAILURE, ChargeResult.ECONOMY_UNAVAILABLE,
                    () -> {
                        requireVault();
                        return VaultEconomy.withdraw(player, price) ? ChargeResult.SUCCESS : ChargeResult.WITHDRAWAL_FAILED;
                    });
            if (paid != ChargeResult.SUCCESS) {
                MessagesCore.FAILED_PRICE.send(sendi, price);
                return paid;
            }
        }

        // Only take hunger after any required economy withdrawal has succeeded.
        if (takeHunger)
            player.setFoodLevel(player.getFoodLevel() - foodCost);
        return ChargeResult.SUCCESS;
    }

    public boolean hasBalance(WorldPlayer pWorld) {
        return checkBalance(pWorld) == null;
    }

    /** Null means no balance-related rejection. Provider failures remain fail-closed. */
    public RTP_ERROR_REQUEST_REASON checkBalance(WorldPlayer pWorld) {
        Player player = pWorld.getPlayer();
        int price = pWorld.getPrice();
        if (!requiresPayment(player, price)) return null;
        return DependencyGuard.call(HOOK, FAILURE, RTP_ERROR_REQUEST_REASON.ECONOMY_UNAVAILABLE,
                () -> {
                    requireVault();
                    return VaultEconomy.hasBalance(player, price) ? null : RTP_ERROR_REQUEST_REASON.PRICE_ECONOMY;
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

