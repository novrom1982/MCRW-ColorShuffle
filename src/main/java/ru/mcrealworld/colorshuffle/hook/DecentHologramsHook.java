package ru.mcrealworld.colorshuffle.hook;

import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.stats.PlayerStats;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class DecentHologramsHook {

    private static final String HOLO_ID = "mcrw_colorshuffle_top";
    private final MCRWColorShuffle plugin;
    private final File file;
    private Location holoLocation;

    public DecentHologramsHook(MCRWColorShuffle plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "hologram.yml");
        loadLocation();
        if (isAvailable() && holoLocation != null) {
            Bukkit.getScheduler().runTaskLater(plugin, this::updateHologram, 20L);
        }
    }

    public boolean isAvailable() {
        return Bukkit.getPluginManager().isPluginEnabled("DecentHolograms");
    }

    public void setHologram(Location location) {
        this.holoLocation = location.clone();
        saveLocation();
        updateHologram();
    }

    public boolean removeHologram() {
        boolean existed = holoLocation != null;
        this.holoLocation = null;
        if (file.exists()) {
            file.delete();
        }
        if (isAvailable()) {
            Hologram existing = DHAPI.getHologram(HOLO_ID);
            if (existing != null) {
                DHAPI.removeHologram(HOLO_ID);
                existed = true;
            }
        }
        return existed;
    }

    public void updateHologram() {
        if (!isAvailable() || holoLocation == null || holoLocation.getWorld() == null) return;

        List<String> lines = buildLines();
        Hologram existing = DHAPI.getHologram(HOLO_ID);
        if (existing != null) {
            DHAPI.setHologramLines(existing, lines);
        } else {
            DHAPI.createHologram(HOLO_ID, holoLocation, false, lines);
        }
    }

    private List<String> buildLines() {
        List<String> result = new ArrayList<>();
        result.add(toLegacy(plugin.getMessageManager().format("hologram.header")));

        List<PlayerStats> top = plugin.getStatsManager().getTopByWins(10);
        if (top.isEmpty()) {
            result.add(toLegacy(plugin.getMessageManager().format("hologram.empty")));
        } else {
            int rank = 1;
            for (PlayerStats st : top) {
                Component line = plugin.getMessageManager().format("hologram.entry", Map.of(
                        "rank", String.valueOf(rank),
                        "player", st.getName(),
                        "wins", String.valueOf(st.getWins()),
                        "rounds", String.valueOf(st.getRoundsSurvived())
                ));
                result.add(toLegacy(line));
                rank++;
            }
        }
        result.add(toLegacy(plugin.getMessageManager().format("hologram.footer")));
        return result;
    }

    private String toLegacy(Component component) {
        return LegacyComponentSerializer.legacySection().serialize(component);
    }

    private void loadLocation() {
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        this.holoLocation = cfg.getLocation("location");
    }

    private void saveLocation() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("location", holoLocation);
        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save hologram.yml: " + e.getMessage());
        }
    }
}
