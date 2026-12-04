package ru.mcrealworld.colorshuffle.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public class MessageManager {

    private final MCRWColorShuffle plugin;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private YamlConfiguration messagesConfig;
    private String prefix;

    public MessageManager(MCRWColorShuffle plugin) {
        this.plugin = plugin;
        saveDefaultLanguages();
        reload();
    }

    private void saveDefaultLanguages() {
        File folder = new File(plugin.getDataFolder(), "messages");
        if (!folder.exists()) {
            folder.mkdirs();
        }
        saveIfNotExists("messages/ru_RU.yml");
        saveIfNotExists("messages/en_US.yml");
    }

    private void saveIfNotExists(String path) {
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) {
            plugin.saveResource(path, false);
        }
    }

    public void reload() {
        String lang = plugin.getConfig().getString("language", "ru_RU");
        File file = new File(plugin.getDataFolder(), "messages/" + lang + ".yml");
        if (!file.exists()) {
            file = new File(plugin.getDataFolder(), "messages/ru_RU.yml");
        }
        this.messagesConfig = YamlConfiguration.loadConfiguration(file);
        this.prefix = messagesConfig.getString("prefix", "");
    }

    public String getRaw(String path) {
        return messagesConfig.getString(path, "<red>Missing message: " + path + "</red>");
    }

    public Component format(String path) {
        return format(path, Collections.emptyMap());
    }

    public Component format(String path, Map<String, String> placeholders) {
        String raw = getRaw(path);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            raw = raw.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return miniMessage.deserialize(raw);
    }

    public Component formatWithPrefix(String path) {
        return formatWithPrefix(path, Collections.emptyMap());
    }

    public Component formatWithPrefix(String path, Map<String, String> placeholders) {
        String raw = prefix + getRaw(path);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            raw = raw.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return miniMessage.deserialize(raw);
    }

    public Component parseRaw(String raw) {
        return miniMessage.deserialize(raw);
    }

    public void send(CommandSender sender, String path) {
        sender.sendMessage(formatWithPrefix(path));
    }

    public void send(CommandSender sender, String path, Map<String, String> placeholders) {
        sender.sendMessage(formatWithPrefix(path, placeholders));
    }

    public List<String> getStringList(String path) {
        return messagesConfig.getStringList(path);
    }
}
