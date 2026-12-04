package ru.mcrealworld.colorshuffle.command;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.arena.Arena;
import ru.mcrealworld.colorshuffle.arena.FloorMode;
import ru.mcrealworld.colorshuffle.game.GameSession;
import ru.mcrealworld.colorshuffle.stats.PlayerStats;

import java.util.*;
import java.util.stream.Collectors;

public class ColorShuffleCommand implements CommandExecutor, TabCompleter {

    private final MCRWColorShuffle plugin;

    public ColorShuffleCommand(MCRWColorShuffle plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            for (String line : plugin.getMessageManager().getStringList("help")) {
                sender.sendMessage(plugin.getMessageManager().parseRaw(line));
            }
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "join" -> handleJoin(sender, args);
            case "leave" -> handleLeave(sender);
            case "list" -> handleList(sender);
            case "top" -> handleTop(sender);
            case "create" -> handleCreate(sender, args);
            case "generate" -> handleGenerate(sender, args);
            case "setlobby" -> handleSetPoint(sender, args, "lobby");
            case "setspawn" -> handleSetPoint(sender, args, "spawn");
            case "setfloor1" -> handleSetPoint(sender, args, "floor1");
            case "setfloor2" -> handleSetPoint(sender, args, "floor2");
            case "setfall" -> handleSetPoint(sender, args, "fall");
            case "mode" -> handleMode(sender, args);
            case "toggle" -> handleToggle(sender, args);
            case "delete" -> handleDelete(sender, args);
            case "setholo" -> handleSetHolo(sender);
            case "delholo" -> handleDelHolo(sender);
            case "reload" -> handleReload(sender);
            case "undo" -> handleUndo(sender);
            default -> {
                for (String line : plugin.getMessageManager().getStringList("help")) {
                    sender.sendMessage(plugin.getMessageManager().parseRaw(line));
                }
            }
        }
        return true;
    }

    private void handleJoin(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageManager().send(sender, "general.player-only");
            return;
        }
        if (args.length < 2) {
            player.sendMessage(plugin.getMessageManager().parseRaw("<yellow>Использование: /csh join <арена></yellow>"));
            return;
        }
        if (plugin.getArenaManager().getPlayerSession(player.getUniqueId()) != null) {
            plugin.getMessageManager().send(player, "arena.already-in-game");
            return;
        }
        Arena arena = plugin.getArenaManager().getArena(args[1]);
        if (arena == null) {
            plugin.getMessageManager().send(player, "general.unknown-arena", Map.of("arena", args[1]));
            return;
        }
        if (!arena.isEnabled()) {
            plugin.getMessageManager().send(player, "arena.disabled", Map.of("arena", arena.getName()));
            return;
        }
        if (!arena.isConfigured()) {
            plugin.getMessageManager().send(player, "arena.not-ready", Map.of("arena", arena.getName()));
            return;
        }

        GameSession session = arena.getActiveSession();
        if (session == null) {
            session = new GameSession(plugin, arena);
            arena.setActiveSession(session);
        }
        session.addPlayer(player);
    }

    private void handleLeave(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageManager().send(sender, "general.player-only");
            return;
        }
        GameSession session = plugin.getArenaManager().getPlayerSession(player.getUniqueId());
        if (session == null) {
            plugin.getMessageManager().send(player, "arena.not-in-game");
            return;
        }
        session.removePlayer(player, false);
    }

    private void handleList(CommandSender sender) {
        Collection<Arena> arenas = plugin.getArenaManager().getArenas();
        sender.sendMessage(plugin.getMessageManager().parseRaw("<gold><bold>=== Арены ColorShuffle (" + arenas.size() + ") ===</bold></gold>"));
        for (Arena a : arenas) {
            int count = a.getActiveSession() != null ? a.getActiveSession().getTotalParticipants() : 0;
            String line = "<yellow>• " + a.getName() + "</yellow> <gray>[" + a.getState().name() + "] (" + count + "/" + a.getMaxPlayers() + ") — " + a.getFloorMode().name() + "</gray>";
            sender.sendMessage(plugin.getMessageManager().parseRaw(line));
        }
    }

    private void handleTop(CommandSender sender) {
        List<PlayerStats> top = plugin.getStatsManager().getTopByWins(10);
        sender.sendMessage(plugin.getMessageManager().parseRaw("<gold><bold>=== Топ-10 игроков ColorShuffle ===</bold></gold>"));
        if (top.isEmpty()) {
            sender.sendMessage(plugin.getMessageManager().parseRaw("<gray>Статистика пока пуста.</gray>"));
            return;
        }
        int rank = 1;
        for (PlayerStats st : top) {
            String line = "<gold>#" + rank + "</gold> <yellow>" + st.getName() + "</yellow> <gray>— Побед: <green>" + st.getWins() + "</green>, Раундов: <aqua>" + st.getRoundsSurvived() + "</aqua></gray>";
            sender.sendMessage(plugin.getMessageManager().parseRaw(line));
            rank++;
        }
    }
    private boolean canManageArena(Player player, Arena arena) {
        if (player.hasPermission("colorshuffle.admin")) return true;
        return plugin.getConfig().getBoolean("game.allow-player-arenas", true)
                && arena.getOwnerUuid() != null
                && arena.getOwnerUuid().equals(player.getUniqueId());
    }

    private void handleCreate(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageManager().send(sender, "general.player-only");
            return;
        }
        boolean allowPlayers = plugin.getConfig().getBoolean("game.allow-player-arenas", true)
                && player.hasPermission("colorshuffle.player.create");
        if (!player.hasPermission("colorshuffle.admin") && !allowPlayers) {
            plugin.getMessageManager().send(player, "general.no-permission");
            return;
        }
        if (args.length < 2) {
            player.sendMessage(plugin.getMessageManager().parseRaw("<yellow>Использование: /csh create <арена></yellow>"));
            return;
        }
        String name = args[1];
        if (plugin.getArenaManager().getArena(name) != null) {
            plugin.getMessageManager().send(player, "arena.already-exists", Map.of("arena", name));
            return;
        }
        plugin.getArenaManager().createArena(name, player.getUniqueId());
        plugin.getMessageManager().send(player, "arena.created", Map.of("arena", name));
    }

    private void handleGenerate(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageManager().send(sender, "general.player-only");
            return;
        }
        if (!player.hasPermission("colorshuffle.admin")) {
            plugin.getMessageManager().send(player, "general.no-permission");
            return;
        }
        if (args.length < 3) {
            player.sendMessage(plugin.getMessageManager().parseRaw("<yellow>Использование: /csh generate <арена> <размер> [ice|solid]</yellow>"));
            return;
        }
        String name = args[1];
        if (plugin.getArenaManager().getArena(name) != null) {
            plugin.getMessageManager().send(player, "arena.already-exists", Map.of("arena", name));
            return;
        }
        int size;
        try {
            size = Math.max(6, Math.min(64, Integer.parseInt(args[2])));
        } catch (NumberFormatException e) {
            player.sendMessage(plugin.getMessageManager().parseRaw("<red>Укажите корректный размер поля (например, 16 или 24).</red>"));
            return;
        }
        FloorMode mode = args.length >= 4
                ? FloorMode.fromString(args[3])
                : FloorMode.fromString(plugin.getConfig().getString("game.default-floor-mode", "CARPET_OVER_ICE"));

        plugin.getArenaManager().generateArena(name, player, size, mode);
        plugin.getMessageManager().send(player, "arena.generated", Map.of(
                "arena", name,
                "size", String.valueOf(size)
        ));
    }

    private void handleSetPoint(CommandSender sender, String[] args, String type) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageManager().send(sender, "general.player-only");
            return;
        }
        if (args.length < 2) {
            player.sendMessage(plugin.getMessageManager().parseRaw("<yellow>Использование: /csh set" + type + " <арена></yellow>"));
            return;
        }
        Arena arena = plugin.getArenaManager().getArena(args[1]);
        if (arena == null) {
            plugin.getMessageManager().send(player, "general.unknown-arena", Map.of("arena", args[1]));
            return;
        }
        if (!canManageArena(player, arena)) {
            plugin.getMessageManager().send(player, "general.no-permission");
            return;
        }

        switch (type) {
            case "lobby" -> {
                arena.setLobbyLocation(player.getLocation());
                plugin.getMessageManager().send(player, "arena.set-lobby", Map.of("arena", arena.getName()));
            }
            case "spawn" -> {
                arena.setSpawnLocation(player.getLocation());
                plugin.getMessageManager().send(player, "arena.set-spawn", Map.of("arena", arena.getName()));
            }
            case "floor1" -> {
                arena.setFloorPos1(player.getLocation().subtract(0, 1, 0).getBlock().getLocation());
                if (!checkPlayerAreaLimit(player, arena)) return;
                plugin.getMessageManager().send(player, "arena.set-floor1", Map.of("arena", arena.getName()));
            }
            case "floor2" -> {
                arena.setFloorPos2(player.getLocation().subtract(0, 1, 0).getBlock().getLocation());
                if (!checkPlayerAreaLimit(player, arena)) return;
                plugin.getMessageManager().send(player, "arena.set-floor2", Map.of("arena", arena.getName()));
            }
            case "fall" -> {
                double y = player.getLocation().getY();
                arena.setFallY(y);
                plugin.getMessageManager().send(player, "arena.set-fall", Map.of(
                        "arena", arena.getName(),
                        "y", String.format(Locale.US, "%.1f", y)
                ));
            }
        }
        plugin.getArenaManager().saveArenas();
        plugin.getArenaManager().updateSigns(arena);
    }

    private boolean checkPlayerAreaLimit(Player player, Arena arena) {
        if (player.hasPermission("colorshuffle.admin")) return true;
        int maxArea = plugin.getConfig().getInt("game.max-player-arena-area", 2500);
        if (arena.getFloorArea() > maxArea) {
            plugin.getMessageManager().send(player, "arena.area-too-large", Map.of("max", String.valueOf(maxArea)));
            return false;
        }
        return true;
    }
    private void handleMode(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageManager().send(sender, "general.player-only");
            return;
        }
        if (args.length < 3) {
            player.sendMessage(plugin.getMessageManager().parseRaw("<yellow>Использование: /csh mode <арена> <ice|solid></yellow>"));
            return;
        }
        Arena arena = plugin.getArenaManager().getArena(args[1]);
        if (arena == null) {
            plugin.getMessageManager().send(player, "general.unknown-arena", Map.of("arena", args[1]));
            return;
        }
        if (!canManageArena(player, arena)) {
            plugin.getMessageManager().send(player, "general.no-permission");
            return;
        }
        FloorMode mode = FloorMode.fromString(args[2]);
        arena.setFloorMode(mode);
        plugin.getArenaManager().saveArenas();
        plugin.getMessageManager().send(player, "arena.set-mode", Map.of(
                "arena", arena.getName(),
                "mode", mode.name()
        ));
    }

    private void handleToggle(CommandSender sender, String[] args) {
        if (!sender.hasPermission("colorshuffle.admin")) {
            plugin.getMessageManager().send(sender, "general.no-permission");
            return;
        }
        if (args.length < 2) return;
        Arena arena = plugin.getArenaManager().getArena(args[1]);
        if (arena == null) {
            plugin.getMessageManager().send(sender, "general.unknown-arena", Map.of("arena", args[1]));
            return;
        }
        arena.setEnabled(!arena.isEnabled());
        plugin.getArenaManager().saveArenas();
        plugin.getArenaManager().updateSigns(arena);
        String status = arena.isEnabled() ? "<green>ВКЛЮЧЕНА</green>" : "<red>ОТКЛЮЧЕНА</red>";
        plugin.getMessageManager().send(sender, "arena.toggled", Map.of(
                "arena", arena.getName(),
                "status", status
        ));
    }

    private void handleDelete(CommandSender sender, String[] args) {
        if (!sender.hasPermission("colorshuffle.admin")) {
            plugin.getMessageManager().send(sender, "general.no-permission");
            return;
        }
        if (args.length < 2) return;
        Arena arena = plugin.getArenaManager().getArena(args[1]);
        if (arena == null) {
            plugin.getMessageManager().send(sender, "general.unknown-arena", Map.of("arena", args[1]));
            return;
        }
        String arenaName = arena.getName();
        boolean restored = plugin.getArenaManager().deleteArena(arenaName);
        if (restored) {
            plugin.getMessageManager().send(sender, "arena.deleted-restored", Map.of("arena", arenaName));
        } else {
            plugin.getMessageManager().send(sender, "arena.deleted", Map.of("arena", arenaName));
        }
    }

    private void handleUndo(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageManager().send(sender, "general.player-only");
            return;
        }
        if (!player.hasPermission("colorshuffle.admin")) {
            plugin.getMessageManager().send(player, "general.no-permission");
            return;
        }
        String undoneArena = plugin.getArenaManager().undoLastGeneration(player.getUniqueId());
        if (undoneArena != null) {
            plugin.getMessageManager().send(player, "arena.undo-success", Map.of("arena", undoneArena));
        } else {
            plugin.getMessageManager().send(player, "arena.undo-nothing");
        }
    }

    private void handleReload(CommandSender sender) {
        if (!sender.hasPermission("colorshuffle.admin")) {
            plugin.getMessageManager().send(sender, "general.no-permission");
            return;
        }
        plugin.reloadPlugin();
        plugin.getMessageManager().send(sender, "general.reloaded");
    }

    private void handleSetHolo(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageManager().send(sender, "general.player-only");
            return;
        }
        if (!player.hasPermission("colorshuffle.admin")) {
            plugin.getMessageManager().send(player, "general.no-permission");
            return;
        }
        if (plugin.getHologramHook() == null || !plugin.getHologramHook().isAvailable()) {
            plugin.getMessageManager().send(player, "hologram.not-found");
            return;
        }
        // Ставим на уровне глаз игрока (+1.8 блока), чтобы голограмма не уходила в пол
        plugin.getHologramHook().setHologram(player.getLocation().add(0, 1.8, 0));
        plugin.getMessageManager().send(player, "hologram.set");
    }

    private void handleDelHolo(CommandSender sender) {
        if (!sender.hasPermission("colorshuffle.admin")) {
            plugin.getMessageManager().send(sender, "general.no-permission");
            return;
        }
        if (plugin.getHologramHook() != null && plugin.getHologramHook().removeHologram()) {
            plugin.getMessageManager().send(sender, "hologram.removed");
        } else {
            plugin.getMessageManager().send(sender, "hologram.not-found");
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("join", "leave", "list", "top", "help"));
            if (sender.hasPermission("colorshuffle.admin") || sender.hasPermission("colorshuffle.player.create")) {
                subs.addAll(List.of("generate", "undo", "toggle", "delete", "setholo", "delholo", "reload"));
            }
            if (sender.hasPermission("colorshuffle.admin")) {
                subs.addAll(List.of("generate", "toggle", "delete", "setholo", "delholo", "reload"));
            }
            return subs.stream().filter(s -> s.startsWith(args[0].toLowerCase())).collect(Collectors.toList());
        }
            if (args.length == 2 && List.of("join", "setlobby", "setspawn", "setfloor1", "setfloor2", "setfall", "mode", "toggle", "delete").contains(args[0].toLowerCase())) {
                return plugin.getArenaManager().getArenas().stream()
                        .map(Arena::getName)
                        .filter(n -> n.toLowerCase().startsWith(args[1].toLowerCase()))
                        .collect(Collectors.toList());
            }
        if (args.length == 3 && args[0].equalsIgnoreCase("mode")) {
            return List.of("ice", "solid");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("generate")) {
            return List.of("ice", "solid");
        }
        return Collections.emptyList();
    }
}
