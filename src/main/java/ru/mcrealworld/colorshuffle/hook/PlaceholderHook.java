package ru.mcrealworld.colorshuffle.hook;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.stats.PlayerStats;

import java.util.List;

public class PlaceholderHook extends PlaceholderExpansion {

    private final MCRWColorShuffle plugin;

    public PlaceholderHook(MCRWColorShuffle plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "mcrwcolorshuffle";
    }

    @Override
    public @NotNull String getAuthor() {
        return "novrom1982";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        if (params.startsWith("top_name_")) {
            int pos = parsePos(params.substring("top_name_".length()));
            List<PlayerStats> top = plugin.getStatsManager().getTopByWins(pos);
            return pos > 0 && top.size() >= pos ? top.get(pos - 1).getName() : "---";
        }
        if (params.startsWith("top_wins_")) {
            int pos = parsePos(params.substring("top_wins_".length()));
            List<PlayerStats> top = plugin.getStatsManager().getTopByWins(pos);
            return pos > 0 && top.size() >= pos ? String.valueOf(top.get(pos - 1).getWins()) : "0";
        }
        if (player == null) return "0";
        PlayerStats st = plugin.getStatsManager().getOrCreate(player.getUniqueId(), player.getName());
        return switch (params.toLowerCase()) {
            case "wins" -> String.valueOf(st.getWins());
            case "games" -> String.valueOf(st.getGames());
            case "rounds" -> String.valueOf(st.getRoundsSurvived());
            default -> null;
        };
    }

    private int parsePos(String str) {
        try {
            return Integer.parseInt(str);
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
