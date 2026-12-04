package ru.mcrealworld.colorshuffle.game;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.arena.Arena;
import ru.mcrealworld.colorshuffle.arena.ArenaState;
import ru.mcrealworld.colorshuffle.arena.FloorMode;
import ru.mcrealworld.colorshuffle.arena.PlayerSnapshot;
import ru.mcrealworld.colorshuffle.stats.PlayerStats;

import java.util.*;

public class GameSession {

    private final MCRWColorShuffle plugin;
    private final Arena arena;
    private final PowerupManager powerupManager;

    private ArenaState state = ArenaState.WAITING;
    private final Map<UUID, PlayerSnapshot> snapshots = new LinkedHashMap<>();
    private final Set<UUID> alivePlayers = new LinkedHashSet<>();
    private final Set<UUID> spectators = new LinkedHashSet<>();
    private final Map<UUID, Integer> playerRounds = new HashMap<>();

    private BossBar bossBar;
    private BukkitTask mainTask;

    private int countdownSeconds;
    private int roundNumber = 0;
    private DyeColor currentTargetColor;
    private List<DyeColor> currentPalette = new ArrayList<>();

    private int phaseTicksRemaining = 0;
    private int phaseTicksTotal = 1;
    private boolean waitingNextRound = false;

    private final Set<UUID> fullClearWinners = new HashSet<>();

    public GameSession(MCRWColorShuffle plugin, Arena arena) {
        this.plugin = plugin;
        this.arena = arena;
        this.powerupManager = new PowerupManager(plugin);
        this.bossBar = BossBar.bossBar(Component.empty(), 1.0f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
    }

    public boolean addPlayer(Player player) {
        if (state != ArenaState.WAITING && state != ArenaState.STARTING) {
            plugin.getMessageManager().send(player, "arena.in-progress", Map.of("arena", arena.getName()));
            return false;
        }
        if (alivePlayers.size() >= arena.getMaxPlayers()) {
            plugin.getMessageManager().send(player, "arena.full", Map.of("arena", arena.getName()));
            return false;
        }

        double fee = plugin.getConfig().getDouble("economy.entry-fee", 0.0);
        if (fee > 0 && plugin.getVaultHook().isEnabled()) {
            if (!plugin.getVaultHook().has(player, fee)) {
                plugin.getMessageManager().send(player, "game.not-enough-money",
                        Map.of("amount", plugin.getVaultHook().formatAmount(fee)));
                return false;
            }
            plugin.getVaultHook().withdraw(player, fee);
            plugin.getMessageManager().send(player, "game.fee-paid",
                    Map.of("amount", plugin.getVaultHook().formatAmount(fee)));
        }

        PlayerSnapshot snapshot = new PlayerSnapshot(player);
        snapshots.put(player.getUniqueId(), snapshot);
        alivePlayers.add(player.getUniqueId());
        playerRounds.put(player.getUniqueId(), 0);

        snapshot.prepareForGame(player);
        player.teleport(arena.getLobbyLocation());
        player.showBossBar(bossBar);

        broadcast("game.joined", Map.of(
                "player", player.getName(),
                "count", String.valueOf(alivePlayers.size()),
                "max", String.valueOf(arena.getMaxPlayers())
        ));

        updateWaitingBossBar();
        plugin.getArenaManager().updateSigns(arena);

        if (state == ArenaState.WAITING && alivePlayers.size() >= arena.getMinPlayers()) {
            startLobbyCountdown();
        }
        return true;
    }

    public void removePlayer(Player player, boolean silent) {
        UUID uuid = player.getUniqueId();
        boolean wasAlive = alivePlayers.remove(uuid);
        spectators.remove(uuid);
        player.hideBossBar(bossBar);

        PlayerSnapshot snapshot = snapshots.remove(uuid);
        if (snapshot != null) {
            snapshot.restore(player, null);
        }

        if (!silent && wasAlive) {
            broadcast("game.left", Map.of(
                    "player", player.getName(),
                    "count", String.valueOf(alivePlayers.size()),
                    "max", String.valueOf(arena.getMaxPlayers())
            ));
        }

        plugin.getArenaManager().updateSigns(arena);

        if (state == ArenaState.STARTING && alivePlayers.size() < arena.getMinPlayers()) {
            cancelTask();
            state = ArenaState.WAITING;
            broadcast("game.countdown-cancelled");
            updateWaitingBossBar();
            plugin.getArenaManager().updateSigns(arena);
        } else if (state == ArenaState.RUNNING) {
            checkWinCondition();
        } else if (alivePlayers.isEmpty() && spectators.isEmpty()) {
            cleanupSession();
        }
    }

    private void startLobbyCountdown() {
        state = ArenaState.STARTING;
        countdownSeconds = plugin.getConfig().getInt("game.lobby-countdown", 15);
        plugin.getArenaManager().updateSigns(arena);

        cancelTask();
        mainTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (alivePlayers.size() < arena.getMinPlayers()) {
                cancelTask();
                state = ArenaState.WAITING;
                broadcast("game.countdown-cancelled");
                updateWaitingBossBar();
                plugin.getArenaManager().updateSigns(arena);
                return;
            }

            if (countdownSeconds <= 0) {
                cancelTask();
                startGame();
                return;
            }

            bossBar.name(plugin.getMessageManager().format("bossbar.starting",
                    Map.of("seconds", String.valueOf(countdownSeconds))));
            bossBar.color(BossBar.Color.GREEN);
            int maxSec = Math.max(1, plugin.getConfig().getInt("game.lobby-countdown", 15));
            bossBar.progress(Math.max(0f, Math.min(1f, (float) countdownSeconds / maxSec)));

            if (countdownSeconds <= 5 || countdownSeconds == 10 || countdownSeconds == 15) {
                broadcast("game.countdown", Map.of("seconds", String.valueOf(countdownSeconds)));
                playSoundToAll(Sound.BLOCK_NOTE_BLOCK_HAT, 1.0f);
            }
            countdownSeconds--;
        }, 0L, 20L);
    }
    private boolean soloMode = false;

    private void startGame() {
        state = ArenaState.RUNNING;
        roundNumber = 0;
        this.soloMode = (alivePlayers.size() == 1);
        arena.backupFloor();
        plugin.getArenaManager().updateSigns(arena);

        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.teleport(arena.getSpawnLocation());
                p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7f, 1.2f);
                PlayerStats st = plugin.getStatsManager().getOrCreate(uuid, p.getName());
                st.addGame();
            }
        }
        broadcast("game.started");
        beginNextRound();

        mainTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickGame, 1L, 1L);
    }

    private void beginNextRound() {
        roundNumber++;
        waitingNextRound = false;
        powerupManager.clearAll();

        int maxRounds = plugin.getConfig().getInt("game.max-rounds", 20);
        int scaleSpan = maxRounds > 1 ? (maxRounds - 1) : 24;
        double progress = Math.min(1.0, Math.max(0.0, (double) (roundNumber - 1) / scaleSpan));

        // Берём все цвета КРОМЕ БЕЛОГО (белый выступает как фоновый цвет-ловушка, который всегда проваливается)
        List<DyeColor> activeColors = new ArrayList<>();
        for (DyeColor color : DyeColor.values()) {
            if (color != DyeColor.WHITE) {
                activeColors.add(color);
            }
        }
        Collections.shuffle(activeColors);

        // Пропорционально распределяем сужение палитры на все раунды (от 15 до 2 активных цветов)
        int maxActive = activeColors.size(); // 15
        int minActive = 2;
        int activeCount = (int) Math.round(maxActive - (maxActive - minActive) * progress);
        activeCount = Math.max(minActive, Math.min(maxActive, activeCount));

        List<DyeColor> chosenActive = new ArrayList<>(activeColors.subList(0, activeCount));

        currentPalette = new ArrayList<>(maxActive);
        for (int i = 0; i < maxActive; i++) {
            if (i < chosenActive.size()) {
                currentPalette.add(chosenActive.get(i));
            } else {
                currentPalette.add(DyeColor.WHITE);
            }
        }

        arena.paintFloor(currentPalette, plugin);
        currentTargetColor = chosenActive.get(new Random().nextInt(chosenActive.size()));

        giveTargetColorToHotbar(currentTargetColor);
        powerupManager.trySpawnForRound(arena, this);

        // Пропорционально распределяем уменьшение времени от initial-round-time до min-round-time
        double initialTime = plugin.getConfig().getDouble("game.initial-round-time", 6.0);
        double minTime = plugin.getConfig().getDouble("game.min-round-time", 1.8);
        double roundSeconds = initialTime - (initialTime - minTime) * progress;
        roundSeconds = Math.max(minTime, roundSeconds);

        phaseTicksTotal = Math.max(10, (int) Math.round(roundSeconds * 20.0));
        phaseTicksRemaining = phaseTicksTotal;

        String colorLabel = plugin.getMessageManager().getRaw("colors." + currentTargetColor.name());
        broadcast("game.round-announce", Map.of(
                "round", String.valueOf(roundNumber),
                "color", colorLabel
        ));
        playSoundToAll(Sound.BLOCK_NOTE_BLOCK_PLING, 1.3f);
    }


    private void tickGame() {
        if (state != ArenaState.RUNNING) return;

        phaseTicksRemaining--;
        double secLeft = Math.max(0.0, phaseTicksRemaining / 20.0);
        String formattedTime = String.format(Locale.US, "%.1f", secLeft);
        float progress = Math.max(0f, Math.min(1f, (float) phaseTicksRemaining / phaseTicksTotal));

        if (!waitingNextRound) {
            String colorLabel = plugin.getMessageManager().getRaw("colors." + currentTargetColor.name());
            bossBar.name(plugin.getMessageManager().format("bossbar.find-color", Map.of(
                    "color", colorLabel,
                    "time", formattedTime
            )));
            bossBar.color(mapBossBarColor(currentTargetColor));
            bossBar.progress(progress);

            if (phaseTicksRemaining > 0 && phaseTicksRemaining <= 40 && phaseTicksRemaining % 10 == 0) {
                playSoundToAll(Sound.BLOCK_NOTE_BLOCK_HAT, 1.6f);
            }

            if (phaseTicksRemaining <= 0) {
                arena.dropWrongColors(currentTargetColor);
                clearColorHotbar();
                broadcast("game.floor-dropped");
                playSoundToAll(Sound.ENTITY_ITEM_BREAK, 0.8f);

                for (UUID uuid : alivePlayers) {
                    playerRounds.merge(uuid, 1, Integer::sum);
                }

                waitingNextRound = true;
                double pauseSec = plugin.getConfig().getDouble("game.pause-between-rounds", 3.0);
                phaseTicksTotal = Math.max(10, (int) Math.round(pauseSec * 20.0));
                phaseTicksRemaining = phaseTicksTotal;
            }
        } else {
            bossBar.name(plugin.getMessageManager().format("bossbar.pause", Map.of("time", formattedTime)));
            bossBar.color(BossBar.Color.BLUE);
            bossBar.progress(progress);

            if (phaseTicksRemaining <= 0) {
                int maxRounds = plugin.getConfig().getInt("game.max-rounds", 20);
                if (maxRounds > 0 && roundNumber >= maxRounds && !alivePlayers.isEmpty()) {
                    completeMaxRoundsVictory(maxRounds);
                } else if (!checkWinCondition()) {
                    beginNextRound();
                }
            }
        }
    }

    public void eliminatePlayer(Player player) {
        UUID uuid = player.getUniqueId();
        if (!alivePlayers.remove(uuid)) return;

        player.setFallDistance(0f);
        player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 0.9f);

        int survived = playerRounds.getOrDefault(uuid, 0);
        PlayerStats st = plugin.getStatsManager().getOrCreate(uuid, player.getName());
        st.addRounds(survived);

        double perRound = plugin.getConfig().getDouble("economy.per-round-reward", 5.0);
        if (survived > 0 && perRound > 0 && plugin.getVaultHook().isEnabled()) {
            double totalBonus = survived * perRound;
            plugin.getVaultHook().deposit(player, totalBonus);
            plugin.getMessageManager().send(player, "game.reward-rounds", Map.of(
                    "rounds", String.valueOf(survived),
                    "amount", plugin.getVaultHook().formatAmount(totalBonus)
            ));
        }

        broadcast("game.eliminated", Map.of(
                "player", player.getName(),
                "alive", String.valueOf(alivePlayers.size())
        ));

        String mode = plugin.getConfig().getString("game.elimination-mode", "SPECTATOR").toUpperCase();
        if ("LOBBY".equals(mode)) {
            player.hideBossBar(bossBar);
            PlayerSnapshot snap = snapshots.remove(uuid);
            if (snap != null) {
                snap.restore(player, null);
            }
        } else {
            spectators.add(uuid);
            player.getInventory().clear();
            player.setGameMode(GameMode.SPECTATOR);
            player.teleport(arena.getSpawnLocation().clone().add(0, 7, 0));
        }

        checkWinCondition();
    }
    private boolean checkWinCondition() {
        if (state != ArenaState.RUNNING) return true;
        if (soloMode && alivePlayers.size() == 1) return false;
        if (!soloMode && alivePlayers.size() > 1) return false;

        state = ArenaState.ENDING;
        cancelTask();
        powerupManager.clearAll();

        if (alivePlayers.size() == 1) {
            UUID winnerId = alivePlayers.iterator().next();
            Player winner = Bukkit.getPlayer(winnerId);
            int rounds = playerRounds.getOrDefault(winnerId, roundNumber);

            if (winner != null) {
                rewardAndCelebrateWinner(winner, rounds);
                broadcast("game.winner", Map.of(
                        "player", winner.getName(),
                        "arena", arena.getName(),
                        "rounds", String.valueOf(rounds)
                ));
            }
        } else {
            broadcast("game.draw");
        }

        plugin.getStatsManager().saveStats();
        if (plugin.getHologramHook() != null) {
            plugin.getHologramHook().updateHologram();
        }
        Bukkit.getScheduler().runTaskLater(plugin, this::finishAndReset, 80L);
        return true;
    }

    private void completeMaxRoundsVictory(int maxRounds) {
        state = ArenaState.ENDING;
        cancelTask();
        powerupManager.clearAll();

        List<String> winnerNames = new ArrayList<>();
        for (UUID winnerId : alivePlayers) {
            Player winner = Bukkit.getPlayer(winnerId);
            fullClearWinners.add(winnerId);
            int rounds = playerRounds.getOrDefault(winnerId, maxRounds);
            if (winner != null) {
                winnerNames.add(winner.getName());
                rewardAndCelebrateWinner(winner, rounds);
            }
        }

        if (winnerNames.size() == 1) {
            Bukkit.broadcast(plugin.getMessageManager().formatWithPrefix("game.champion-global", Map.of(
                    "player", winnerNames.get(0),
                    "arena", arena.getName(),
                    "max_rounds", String.valueOf(maxRounds)
            )));
        } else {
            Bukkit.broadcast(plugin.getMessageManager().formatWithPrefix("game.winners-multiple", Map.of(
                    "max_rounds", String.valueOf(maxRounds),
                    "players", String.join(", ", winnerNames)
            )));
        }

        plugin.getStatsManager().saveStats();
        if (plugin.getHologramHook() != null) {
            plugin.getHologramHook().updateHologram();
        }
        Bukkit.getScheduler().runTaskLater(plugin, this::finishAndReset, 80L);
    }

    private void rewardAndCelebrateWinner(Player winner, int rounds) {
        PlayerStats st = plugin.getStatsManager().getOrCreate(winner.getUniqueId(), winner.getName());
        st.addWin();
        st.addRounds(rounds);

        double winReward = plugin.getConfig().getDouble("economy.win-reward", 150.0);
        double perRound = plugin.getConfig().getDouble("economy.per-round-reward", 5.0);
        double total = winReward + (rounds * perRound);
        if (total > 0 && plugin.getVaultHook().isEnabled()) {
            plugin.getVaultHook().deposit(winner, total);
            plugin.getMessageManager().send(winner, "game.reward-win",
                    Map.of("amount", plugin.getVaultHook().formatAmount(total)));
        }
        spawnVictoryFireworks(winner.getLocation());
    }

    private void finishAndReset() {
        Set<UUID> all = new HashSet<>(snapshots.keySet());
        for (UUID uuid : all) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.hideBossBar(bossBar);
                PlayerSnapshot snap = snapshots.get(uuid);
                if (snap != null) {
                    snap.restore(p, null);
                    if (fullClearWinners.contains(uuid)) {
                        giveCompletionItemReward(p);
                    }
                }
            }
        }
        cleanupSession();
    }

    public void forceStop() {
        cancelTask();
        powerupManager.clearAll();
        finishAndReset();
    }

    private void cleanupSession() {
        snapshots.clear();
        alivePlayers.clear();
        spectators.clear();
        playerRounds.clear();
        arena.restoreFloor();
        arena.setActiveSession(null);
        state = ArenaState.WAITING;
        plugin.getArenaManager().updateSigns(arena);
        fullClearWinners.clear();
    }

    private void giveTargetColorToHotbar(DyeColor color) {
        Material mat = arena.getFloorMode() == FloorMode.CARPET_OVER_ICE
                ? Material.matchMaterial(color.name() + "_CARPET")
                : Material.matchMaterial(color.name() + "_WOOL");
        if (mat == null) mat = Material.WHITE_WOOL;

        ItemStack stack = new ItemStack(mat);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(plugin.getMessageManager().format("colors." + color.name()));
            stack.setItemMeta(meta);
        }

        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            for (int slot = 0; slot < 8; slot++) {
                p.getInventory().setItem(slot, stack.clone());
            }
        }
    }

    private void clearColorHotbar() {
        for (UUID uuid : alivePlayers) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null) continue;
            for (int slot = 0; slot < 8; slot++) {
                p.getInventory().setItem(slot, null);
            }
        }
    }

    private void updateWaitingBossBar() {
        bossBar.name(plugin.getMessageManager().format("bossbar.waiting", Map.of(
                "count", String.valueOf(alivePlayers.size()),
                "min", String.valueOf(arena.getMinPlayers())
        )));
        bossBar.color(BossBar.Color.YELLOW);
        bossBar.progress(Math.min(1f, (float) alivePlayers.size() / Math.max(1, arena.getMinPlayers())));
    }

    private void spawnVictoryFireworks(Location loc) {
        if (loc.getWorld() == null) return;
        for (int i = 0; i < 3; i++) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                Firework fw = loc.getWorld().spawn(loc.clone().add(0, 1, 0), Firework.class);
                FireworkMeta meta = fw.getFireworkMeta();
                meta.addEffect(FireworkEffect.builder()
                        .with(FireworkEffect.Type.BALL_LARGE)
                        .withColor(Color.FUCHSIA, Color.AQUA, Color.YELLOW)
                        .withFade(Color.WHITE)
                        .trail(true)
                        .build());
                meta.setPower(1);
                fw.setFireworkMeta(meta);
            }, i * 15L);
        }
    }

    public Player findNearestAliveOpponent(Player source) {
        Player nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (UUID uuid : alivePlayers) {
            if (uuid.equals(source.getUniqueId())) continue;
            Player candidate = Bukkit.getPlayer(uuid);
            if (candidate != null && candidate.getWorld().equals(source.getWorld())) {
                double d = candidate.getLocation().distanceSquared(source.getLocation());
                if (d < bestDistSq) {
                    bestDistSq = d;
                    nearest = candidate;
                }
            }
        }
        return nearest;
    }

    public void broadcast(String messagePath) {
        broadcast(messagePath, Collections.emptyMap());
    }

    public void broadcast(String messagePath, Map<String, String> placeholders) {
        Component msg = plugin.getMessageManager().formatWithPrefix(messagePath, placeholders);
        for (UUID uuid : snapshots.keySet()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.sendMessage(msg);
            }
        }
    }

    private void playSoundToAll(Sound sound, float pitch) {
        for (UUID uuid : snapshots.keySet()) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) {
                p.playSound(p.getLocation(), sound, 1.0f, pitch);
            }
        }
    }

    private BossBar.Color mapBossBarColor(DyeColor dye) {
        return switch (dye) {
            case RED, BROWN -> BossBar.Color.RED;
            case ORANGE, YELLOW -> BossBar.Color.YELLOW;
            case LIME, GREEN -> BossBar.Color.GREEN;
            case LIGHT_BLUE, CYAN, BLUE -> BossBar.Color.BLUE;
            case MAGENTA, PURPLE -> BossBar.Color.PURPLE;
            case PINK -> BossBar.Color.PINK;
            default -> BossBar.Color.WHITE;
        };
    }

    private void cancelTask() {
        if (mainTask != null) {
            mainTask.cancel();
            mainTask = null;
        }
    }

    private void giveCompletionItemReward(Player player) {
        if (!plugin.getConfig().getBoolean("item-reward.enabled", true)) return;
        String matName = plugin.getConfig().getString("item-reward.material", "DIAMOND");
        int amount = Math.max(1, plugin.getConfig().getInt("item-reward.amount", 3));

        Material mat = Material.matchMaterial(matName.toUpperCase());
        if (mat == null || mat.isAir()) mat = Material.DIAMOND;

        ItemStack reward = new ItemStack(mat, amount);
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(reward);
        for (ItemStack drop : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }

        plugin.getMessageManager().send(player, "game.item-reward", Map.of(
                "amount", String.valueOf(amount),
                "item", mat.name()
        ));
    }

    public Arena getArena() { return arena; }
    public ArenaState getState() { return state; }
    public PowerupManager getPowerupManager() { return powerupManager; }
    public boolean hasPlayer(UUID uuid) { return snapshots.containsKey(uuid); }
    public boolean isAlive(UUID uuid) { return alivePlayers.contains(uuid); }
    public int getTotalParticipants() { return snapshots.size(); }
}
