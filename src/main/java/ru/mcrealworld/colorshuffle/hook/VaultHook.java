package ru.mcrealworld.colorshuffle.hook;

import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;

public class VaultHook {

    private final MCRWColorShuffle plugin;
    private Economy economy;

    public VaultHook(MCRWColorShuffle plugin) {
        this.plugin = plugin;
        setup();
    }

    public void setup() {
        this.economy = null;
        if (!plugin.getConfig().getBoolean("economy.enabled", true)) {
            return;
        }
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            plugin.getLogger().info("Vault not found — economy rewards disabled.");
            return;
        }
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp != null) {
            this.economy = rsp.getProvider();
            plugin.getLogger().info("Vault economy hooked: " + economy.getName());
        }
    }

    public boolean isEnabled() {
        return economy != null && plugin.getConfig().getBoolean("economy.enabled", true);
    }

    public boolean has(OfflinePlayer player, double amount) {
        if (!isEnabled() || amount <= 0) return true;
        return economy.has(player, amount);
    }

    public boolean withdraw(OfflinePlayer player, double amount) {
        if (!isEnabled() || amount <= 0) return true;
        return economy.withdrawPlayer(player, amount).transactionSuccess();
    }

    public void deposit(OfflinePlayer player, double amount) {
        if (!isEnabled() || amount <= 0) return;
        economy.depositPlayer(player, amount);
    }

    public String formatAmount(double amount) {
        if (economy != null) {
            return economy.format(amount);
        }
        return String.format("%.0f", amount);
    }
}
