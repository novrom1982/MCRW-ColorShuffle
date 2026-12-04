package ru.mcrealworld.colorshuffle;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;
import ru.mcrealworld.colorshuffle.arena.ArenaManager;
import ru.mcrealworld.colorshuffle.command.ColorShuffleCommand;
import ru.mcrealworld.colorshuffle.config.MessageManager;
import ru.mcrealworld.colorshuffle.hook.DecentHologramsHook;
import ru.mcrealworld.colorshuffle.hook.PlaceholderHook;
import ru.mcrealworld.colorshuffle.hook.VaultHook;
import ru.mcrealworld.colorshuffle.listener.ArenaProtectionListener;
import ru.mcrealworld.colorshuffle.listener.GameListener;
import ru.mcrealworld.colorshuffle.listener.SignListener;
import ru.mcrealworld.colorshuffle.stats.StatsManager;

public final class MCRWColorShuffle extends JavaPlugin {

    private static MCRWColorShuffle instance;

    private MessageManager messageManager;
    private StatsManager statsManager;
    private ArenaManager arenaManager;
    private VaultHook vaultHook;
    private DecentHologramsHook hologramHook;

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();

        this.messageManager = new MessageManager(this);
        this.statsManager = new StatsManager(this);
        this.vaultHook = new VaultHook(this);
        this.arenaManager = new ArenaManager(this);
        this.hologramHook = new DecentHologramsHook(this);

        // Регистрация команд
        ColorShuffleCommand commandExecutor = new ColorShuffleCommand(this);
        if (getCommand("colorshuffle") != null) {
            getCommand("colorshuffle").setExecutor(commandExecutor);
            getCommand("colorshuffle").setTabCompleter(commandExecutor);
        }

        // Регистрация слушателей
        Bukkit.getPluginManager().registerEvents(new GameListener(this), this);
        Bukkit.getPluginManager().registerEvents(new ArenaProtectionListener(this), this);
        Bukkit.getPluginManager().registerEvents(new SignListener(this), this);

        // Интеграция с PlaceholderAPI (если установлен)
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new PlaceholderHook(this).register();
            getLogger().info("PlaceholderAPI hooked successfully.");
        }

        getLogger().info("MCRW-ColorShuffle v" + getDescription().getVersion() + " enabled!");
    }

    @Override
    public void onDisable() {
        if (arenaManager != null) {
            arenaManager.shutdownAllArenas();
            arenaManager.saveArenas();
        }
        if (statsManager != null) {
            statsManager.saveStats();
        }
        getLogger().info("MCRW-ColorShuffle disabled.");
    }

    public void reloadPlugin() {
        reloadConfig();
        messageManager.reload();
        vaultHook.setup();
        arenaManager.reloadArenas();
        if (hologramHook != null) {
            hologramHook.updateHologram();
        }
    }

    public static MCRWColorShuffle getInstance() {
        return instance;
    }

    public MessageManager getMessageManager() {
        return messageManager;
    }

    public StatsManager getStatsManager() {
        return statsManager;
    }

    public ArenaManager getArenaManager() {
        return arenaManager;
    }

    public VaultHook getVaultHook() {
        return vaultHook;
    }

    public DecentHologramsHook getHologramHook() {
        return hologramHook;
    }
}
