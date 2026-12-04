package ru.mcrealworld.colorshuffle.stats;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

public class StatsManager {

    private final MCRWColorShuffle plugin;
    private final File file;
    private final Map<UUID, PlayerStats> statsMap = new HashMap<>();

    public StatsManager(MCRWColorShuffle plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
        loadStats();
    }

    public void loadStats() {
        statsMap.clear();
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection players = cfg.getConfigurationSection("players");
        if (players == null) return;

        for (String key : players.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                String name = players.getString(key + ".name", "Unknown");
                int wins = players.getInt(key + ".wins", 0);
                int games = players.getInt(key + ".games", 0);
                int rounds = players.getInt(key + ".rounds", 0);
                statsMap.put(uuid, new PlayerStats(uuid, name, wins, games, rounds));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void saveStats() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (PlayerStats st : statsMap.values()) {
            String path = "players." + st.getUuid();
            cfg.set(path + ".name", st.getName());
            cfg.set(path + ".wins", st.getWins());
            cfg.set(path + ".games", st.getGames());
            cfg.set(path + ".rounds", st.getRoundsSurvived());
        }
        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save stats.yml: " + e.getMessage());
        }
    }

    public PlayerStats getOrCreate(UUID uuid, String name) {
        PlayerStats st = statsMap.computeIfAbsent(uuid, id -> new PlayerStats(id, name, 0, 0, 0));
        if (name != null && !name.isEmpty()) {
            st.setName(name);
        }
        return st;
    }

    public List<PlayerStats> getTopByWins(int limit) {
        return statsMap.values().stream()
                .sorted(Comparator.comparingInt(PlayerStats::getWins)
                        .thenComparingInt(PlayerStats::getRoundsSurvived).reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }
}
