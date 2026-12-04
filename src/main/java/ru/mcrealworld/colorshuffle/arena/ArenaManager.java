package ru.mcrealworld.colorshuffle.arena;

import net.kyori.adventure.text.Component;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.sign.Side;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.game.GameSession;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class ArenaManager {

    private final MCRWColorShuffle plugin;
    private final File file;
    private final Map<String, Arena> arenas = new LinkedHashMap<>();
    private final Map<UUID, String> lastGeneratedByPlayer = new HashMap<>();

    public ArenaManager(MCRWColorShuffle plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "arenas.yml");
        loadArenas();
    }

    public void reloadArenas() {
        shutdownAllArenas();
        loadArenas();
    }

    public void loadArenas() {
        arenas.clear();
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection section = cfg.getConfigurationSection("arenas");
        if (section == null) return;

        for (String name : section.getKeys(false)) {
            ConfigurationSection aSec = section.getConfigurationSection(name);
            if (aSec == null) continue;

            FloorMode mode = FloorMode.fromString(aSec.getString("floor-mode", "CARPET_OVER_ICE"));
            int minP = aSec.getInt("min-players", plugin.getConfig().getInt("game.default-min-players", 2));
            int maxP = aSec.getInt("max-players", plugin.getConfig().getInt("game.default-max-players", 16));

            Arena arena = new Arena(name, mode, minP, maxP);
            String ownerStr = aSec.getString("owner");
            if (ownerStr != null && !ownerStr.isEmpty()) {
                try {
                    arena.setOwnerUuid(UUID.fromString(ownerStr));
                } catch (IllegalArgumentException ignored) {}
            }
            arena.setEnabled(aSec.getBoolean("enabled", true));
            arena.setLobbyLocation(aSec.getLocation("lobby"));
            arena.setSpawnLocation(aSec.getLocation("spawn"));
            arena.setFloorPos1(aSec.getLocation("floor-pos1"));
            arena.setFloorPos2(aSec.getLocation("floor-pos2"));
            if (aSec.contains("fall-y")) {
                arena.setFallY(aSec.getDouble("fall-y"));
            }

            List<?> signs = aSec.getList("signs");
            if (signs != null) {
                for (Object obj : signs) {
                    if (obj instanceof Location loc) {
                        arena.getSignLocations().add(loc);
                    }
                }
            }
            arenas.put(name.toLowerCase(), arena);
            updateSigns(arena);
        }
    }

    public void saveArenas() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Arena arena : arenas.values()) {
            String path = "arenas." + arena.getName();
            cfg.set(path + ".owner", arena.getOwnerUuid() != null ? arena.getOwnerUuid().toString() : null);
            cfg.set(path + ".enabled", arena.isEnabled());
            cfg.set(path + ".floor-mode", arena.getFloorMode().name());
            cfg.set(path + ".min-players", arena.getMinPlayers());
            cfg.set(path + ".max-players", arena.getMaxPlayers());
            cfg.set(path + ".lobby", arena.getLobbyLocation());
            cfg.set(path + ".spawn", arena.getSpawnLocation());
            cfg.set(path + ".floor-pos1", arena.getFloorPos1());
            cfg.set(path + ".floor-pos2", arena.getFloorPos2());
            cfg.set(path + ".fall-y", arena.getFallY());
            cfg.set(path + ".signs", arena.getSignLocations());
        }
        try {
            cfg.save(file);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save arenas.yml: " + e.getMessage());
        }
    }

    public Arena createArena(String name, UUID owner) {
        FloorMode mode = FloorMode.fromString(plugin.getConfig().getString("game.default-floor-mode", "CARPET_OVER_ICE"));
        int minP = plugin.getConfig().getInt("game.default-min-players", 2);
        int maxP = plugin.getConfig().getInt("game.default-max-players", 16);
        Arena arena = new Arena(name, mode, minP, maxP);
        arena.setOwnerUuid(owner);
        arenas.put(name.toLowerCase(), arena);
        saveArenas();
        return arena;
    }

    public boolean deleteArena(String name) {
        Arena arena = arenas.remove(name.toLowerCase());
        boolean restored = false;
        if (arena != null) {
            if (arena.getActiveSession() != null) {
                arena.getActiveSession().forceStop();
            }
            restored = arena.restoreGeneratedBuilding();
        }
        saveArenas();
        return restored;
    }

    public String undoLastGeneration(UUID playerUuid) {
        String lastArenaName = lastGeneratedByPlayer.remove(playerUuid);
        if (lastArenaName == null) return null;
        Arena arena = getArena(lastArenaName);
        if (arena == null || !arena.hasGeneratedBackup()) return null;
        deleteArena(lastArenaName);
        return lastArenaName;
    }

    public Arena getArena(String name) {
        return arenas.get(name.toLowerCase());
    }

    public Collection<Arena> getArenas() {
        return Collections.unmodifiableCollection(arenas.values());
    }

    public GameSession getPlayerSession(UUID uuid) {
        for (Arena arena : arenas.values()) {
            if (arena.getActiveSession() != null && arena.getActiveSession().hasPlayer(uuid)) {
                return arena.getActiveSession();
            }
        }
        return null;
    }

    public Arena getArenaAtLocation(Location loc) {
        for (Arena arena : arenas.values()) {
            if (arena.isInsideArenaRegion(loc, 5) || isNearLobby(arena, loc, 6)) {
                return arena;
            }
        }
        return null;
    }

    private boolean isNearLobby(Arena arena, Location loc, double radius) {
        Location lobby = arena.getLobbyLocation();
        if (lobby == null || lobby.getWorld() == null || !lobby.getWorld().equals(loc.getWorld())) {
            return false;
        }
        return lobby.distanceSquared(loc) <= radius * radius;
    }

    public Arena generateArena(String name, Player creator, int size, FloorMode mode) {
        Location center = creator.getLocation().getBlock().getLocation();
        World world = center.getWorld();
        int half = size / 2;

        int minX = center.getBlockX() - half;
        int maxX = minX + size - 1;
        int minZ = center.getBlockZ() - half;
        int maxZ = minZ + size - 1;

        int floorY = center.getBlockY();
        int bottomY = Math.max(world.getMinHeight() + 1, floorY - 12);
        int galleryY = floorY + 5;
        int roofY = floorY + 11;

        int outerMinX = minX - 3;
        int outerMaxX = maxX + 3;
        int outerMinZ = minZ - 3;
        int outerMaxZ = maxZ + 3;

        Map<Location, BlockData> backup = new HashMap<>();

        for (int x = outerMinX; x <= outerMaxX; x++) {
            for (int z = outerMinZ; z <= outerMaxZ; z++) {
                boolean isOuterWall = (x == outerMinX || x == outerMaxX || z == outerMinZ || z == outerMaxZ);
                boolean isInnerPitWall = (x == minX - 1 || x == maxX + 1 || z == minZ - 1 || z == maxZ + 1)
                        && (x >= minX - 1 && x <= maxX + 1 && z >= minZ - 1 && z <= maxZ + 1);
                boolean isGalleryRing = !isOuterWall
                        && (x < minX - 1 || x > maxX + 1 || z < minZ - 1 || z > maxZ + 1);

                for (int y = bottomY; y <= roofY; y++) {
                    Block b = world.getBlockAt(x, y, z);
                    backup.putIfAbsent(b.getLocation(), b.getBlockData().clone());

                    if (y == roofY) {
                        boolean isLamp = !isOuterWall && ((x - minX) % 4 == 0) && ((z - minZ) % 4 == 0);
                        b.setType(isLamp ? Material.SEA_LANTERN : Material.SMOOTH_QUARTZ, false);
                        continue;
                    }

                    if (isOuterWall) {
                        if (y == galleryY + 2) {
                            b.setType(Material.TINTED_GLASS, false);
                        } else if (y >= galleryY) {
                            b.setType(Material.SMOOTH_QUARTZ, false);
                        } else {
                            b.setType(Material.BLACK_CONCRETE, false);
                        }
                        continue;
                    }

                    if (y < galleryY) {
                        if (y == bottomY) {
                            b.setType(Material.BLACK_CONCRETE, false);
                        } else if (isGalleryRing) {
                            b.setType(Material.BLACK_CONCRETE, false);
                        } else if (isInnerPitWall) {
                            b.setType(y <= floorY ? Material.BLACK_CONCRETE : Material.BARRIER, false);
                        } else {
                            b.setType(Material.AIR, false);
                        }
                        continue;
                    }

                    if (y == galleryY) {
                        b.setType(isGalleryRing ? Material.SMOOTH_QUARTZ : Material.AIR, false);
                    } else if (y == galleryY + 1) {
                        b.setType(isInnerPitWall ? Material.TINTED_GLASS : Material.AIR, false);
                    } else {
                        b.setType(isInnerPitWall ? Material.BARRIER : Material.AIR, false);
                    }
                }
            }
        }

        Arena arena = createArena(name, creator.getUniqueId());
        arena.setFloorMode(mode);
        arena.setFloorPos1(new Location(world, minX, floorY, minZ));
        arena.setFloorPos2(new Location(world, maxX, floorY, maxZ));
        arena.setFallY((double) (floorY - 6));
        arena.setSpawnLocation(new Location(world, center.getBlockX() + 0.5, floorY + (mode == FloorMode.CARPET_OVER_ICE ? 1.2 : 1.0), center.getBlockZ() + 0.5));
        arena.setLobbyLocation(new Location(world, center.getBlockX() + 0.5, galleryY + 1.0, outerMinZ + 1.5, 0f, 25f));

        arena.paintFloor(Arrays.asList(DyeColor.values()), plugin);
        arena.setGeneratedBackup(backup);
        lastGeneratedByPlayer.put(creator.getUniqueId(), arena.getName());
        saveArenas();
        return arena;
    }

    public void updateSigns(Arena arena) {
        Iterator<Location> it = arena.getSignLocations().iterator();
        while (it.hasNext()) {
            Location loc = it.next();
            if (loc == null || loc.getWorld() == null) {
                it.remove();
                continue;
            }
            Block block = loc.getBlock();
            if (!(block.getState() instanceof Sign sign)) {
                it.remove();
                continue;
            }

            ArenaState state = arena.getState();
            String stateKey = switch (state) {
                case WAITING -> "sign.line-3-waiting";
                case STARTING -> "sign.line-3-starting";
                case RUNNING, ENDING -> "sign.line-3-running";
                case DISABLED -> "sign.line-3-disabled";
            };
            int count = arena.getActiveSession() != null ? arena.getActiveSession().getTotalParticipants() : 0;

            Component l1 = plugin.getMessageManager().format("sign.line-1");
            Component l2 = plugin.getMessageManager().format("sign.line-2", Map.of("arena", arena.getName()));
            Component l3 = plugin.getMessageManager().format(stateKey);
            Component l4 = plugin.getMessageManager().format("sign.line-4", Map.of(
                    "count", String.valueOf(count),
                    "max", String.valueOf(arena.getMaxPlayers())
            ));

            sign.getSide(Side.FRONT).line(0, l1);
            sign.getSide(Side.FRONT).line(1, l2);
            sign.getSide(Side.FRONT).line(2, l3);
            sign.getSide(Side.FRONT).line(3, l4);
            sign.update(true, false);
        }
    }

    public void shutdownAllArenas() {
        for (Arena arena : arenas.values()) {
            if (arena.getActiveSession() != null) {
                arena.getActiveSession().forceStop();
            }
        }
    }
}
