package ru.mcrealworld.colorshuffle.arena;

import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.game.GameSession;

import java.util.*;

public class Arena {

    private final String name;
    private UUID ownerUuid;
    private Location lobbyLocation;
    private Location spawnLocation;
    private Location floorPos1;
    private Location floorPos2;
    private Double fallY;
    private FloorMode floorMode;
    private int minPlayers;
    private int maxPlayers;
    private boolean enabled;

    private final List<Location> signLocations = new ArrayList<>();
    private final Map<Location, BlockData> originalBlocks = new HashMap<>();
    private GameSession activeSession;

    private final Map<Location, BlockData> generatedBackup = new HashMap<>();

    public void setGeneratedBackup(Map<Location, BlockData> backup) {
        this.generatedBackup.clear();
        this.generatedBackup.putAll(backup);
    }

    public boolean hasGeneratedBackup() {
        return !generatedBackup.isEmpty();
    }

    public boolean restoreGeneratedBuilding() {
        if (generatedBackup.isEmpty()) return false;
        for (Map.Entry<Location, BlockData> entry : generatedBackup.entrySet()) {
            Block block = entry.getKey().getBlock();
            block.setBlockData(entry.getValue(), false);
        }
        generatedBackup.clear();
        return true;
    }

    public Arena(String name, FloorMode defaultFloorMode, int minPlayers, int maxPlayers) {
        this.name = name;
        this.floorMode = defaultFloorMode;
        this.minPlayers = minPlayers;
        this.maxPlayers = maxPlayers;
        this.enabled = true;
    }

    public boolean isConfigured() {
        return lobbyLocation != null
                && spawnLocation != null
                && floorPos1 != null
                && floorPos2 != null
                && fallY != null
                && floorPos1.getWorld() != null
                && floorPos1.getWorld().equals(floorPos2.getWorld());
    }

    public ArenaState getState() {
        if (!enabled || !isConfigured()) return ArenaState.DISABLED;
        if (activeSession == null) return ArenaState.WAITING;
        return activeSession.getState();
    }

    public int getFloorArea() {
        if (floorPos1 == null || floorPos2 == null) return 0;
        int dx = Math.abs(floorPos1.getBlockX() - floorPos2.getBlockX()) + 1;
        int dz = Math.abs(floorPos1.getBlockZ() - floorPos2.getBlockZ()) + 1;
        return dx * dz;
    }

    /**
     * Сохраняет оригинальные блоки пола (и подложки) перед началом матча,
     * чтобы после окончания игры арена игроков в Выживании вернулась в исходный вид.
     */
    public void backupFloor() {
        originalBlocks.clear();
        if (!isConfigured()) return;
        World world = floorPos1.getWorld();
        int minX = Math.min(floorPos1.getBlockX(), floorPos2.getBlockX());
        int maxX = Math.max(floorPos1.getBlockX(), floorPos2.getBlockX());
        int minZ = Math.min(floorPos1.getBlockZ(), floorPos2.getBlockZ());
        int maxZ = Math.max(floorPos1.getBlockZ(), floorPos2.getBlockZ());
        int y = floorPos1.getBlockY();

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                Block base = world.getBlockAt(x, y, z);
                originalBlocks.put(base.getLocation(), base.getBlockData().clone());
                Block above = world.getBlockAt(x, y + 1, z);
                originalBlocks.put(above.getLocation(), above.getBlockData().clone());
            }
        }
    }

    public void restoreFloor() {
        if (originalBlocks.isEmpty()) return;
        for (Map.Entry<Location, BlockData> entry : originalBlocks.entrySet()) {
            Block block = entry.getKey().getBlock();
            block.setBlockData(entry.getValue(), false);
        }
        originalBlocks.clear();
    }

    /**
     * Генерирует цветной пол для нового раунда из указанного списка доступных цветов.
     */
    public void paintFloor(List<DyeColor> palette, MCRWColorShuffle plugin) {
        if (!isConfigured() || palette.isEmpty()) return;
        World world = floorPos1.getWorld();
        int minX = Math.min(floorPos1.getBlockX(), floorPos2.getBlockX());
        int maxX = Math.max(floorPos1.getBlockX(), floorPos2.getBlockX());
        int minZ = Math.min(floorPos1.getBlockZ(), floorPos2.getBlockZ());
        int maxZ = Math.max(floorPos1.getBlockZ(), floorPos2.getBlockZ());
        int y = floorPos1.getBlockY();

        Random random = new Random();
        Material iceMat = Material.matchMaterial(plugin.getConfig().getString("game.slippery-ice-type", "PACKED_ICE"));
        if (iceMat == null || !iceMat.isBlock()) iceMat = Material.PACKED_ICE;

        String family = plugin.getConfig().getString("game.solid-block-family", "WOOL").toUpperCase();
        int tileSize = Math.max(1, Math.min(6, plugin.getConfig().getInt("game.tile-size", 2)));

        for (int x = minX; x <= maxX; x += tileSize) {
            for (int z = minZ; z <= maxZ; z += tileSize) {
                DyeColor chosen = palette.get(random.nextInt(palette.size()));

                for (int dx = 0; dx < tileSize && (x + dx) <= maxX; dx++) {
                    for (int dz = 0; dz < tileSize && (z + dz) <= maxZ; dz++) {
                        Block base = world.getBlockAt(x + dx, y, z + dz);
                        Block above = world.getBlockAt(x + dx, y + 1, z + dz);

                        if (floorMode == FloorMode.CARPET_OVER_ICE) {
                            base.setType(iceMat, false);
                            Material carpet = Material.matchMaterial(chosen.name() + "_CARPET");
                            above.setType(carpet != null ? carpet : Material.WHITE_CARPET, false);
                        } else {
                            Material blockMat = resolveSolidMaterial(chosen, family);
                            base.setType(blockMat, false);
                            if (!above.getType().isAir()) {
                                above.setType(Material.AIR, false);
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Удаляет все блоки, не совпадающие с целевым цветом.
     */
    public void dropWrongColors(DyeColor targetColor) {
        if (!isConfigured()) return;
        World world = floorPos1.getWorld();
        int minX = Math.min(floorPos1.getBlockX(), floorPos2.getBlockX());
        int maxX = Math.max(floorPos1.getBlockX(), floorPos2.getBlockX());
        int minZ = Math.min(floorPos1.getBlockZ(), floorPos2.getBlockZ());
        int maxZ = Math.max(floorPos1.getBlockZ(), floorPos2.getBlockZ());
        int y = floorPos1.getBlockY();

        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                Block base = world.getBlockAt(x, y, z);
                Block above = world.getBlockAt(x, y + 1, z);

                if (floorMode == FloorMode.CARPET_OVER_ICE) {
                    String expectedCarpet = targetColor.name() + "_CARPET";
                    if (!above.getType().name().equals(expectedCarpet)) {
                        above.setType(Material.AIR, false);
                        base.setType(Material.AIR, false);
                    }
                } else {
                    if (!base.getType().name().startsWith(targetColor.name() + "_")) {
                        base.setType(Material.AIR, false);
                    }
                }
            }
        }
    }

    public boolean isInsideArenaRegion(Location loc, int margin) {
        if (floorPos1 == null || floorPos2 == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().equals(floorPos1.getWorld())) return false;
        int minX = Math.min(floorPos1.getBlockX(), floorPos2.getBlockX()) - margin;
        int maxX = Math.max(floorPos1.getBlockX(), floorPos2.getBlockX()) + margin;
        int minZ = Math.min(floorPos1.getBlockZ(), floorPos2.getBlockZ()) - margin;
        int maxZ = Math.max(floorPos1.getBlockZ(), floorPos2.getBlockZ()) + margin;
        double minY = (fallY != null ? fallY : floorPos1.getBlockY() - 10) - margin;
        double maxY = floorPos1.getBlockY() + 15 + margin;

        return loc.getBlockX() >= minX && loc.getBlockX() <= maxX
                && loc.getBlockZ() >= minZ && loc.getBlockZ() <= maxZ
                && loc.getY() >= minY && loc.getY() <= maxY;
    }

    public Location getRandomFloorPoint() {
        if (!isConfigured()) return spawnLocation;
        World world = floorPos1.getWorld();
        int minX = Math.min(floorPos1.getBlockX(), floorPos2.getBlockX());
        int maxX = Math.max(floorPos1.getBlockX(), floorPos2.getBlockX());
        int minZ = Math.min(floorPos1.getBlockZ(), floorPos2.getBlockZ());
        int maxZ = Math.max(floorPos1.getBlockZ(), floorPos2.getBlockZ());
        Random random = new Random();
        int x = minX + random.nextInt(Math.max(1, maxX - minX + 1));
        int z = minZ + random.nextInt(Math.max(1, maxZ - minZ + 1));
        double y = floorPos1.getBlockY() + (floorMode == FloorMode.CARPET_OVER_ICE ? 1.2 : 1.0);
        return new Location(world, x + 0.5, y, z + 0.5);
    }

    private Material resolveSolidMaterial(DyeColor color, String family) {
        Material mat = Material.matchMaterial(color.name() + "_" + family);
        if (mat != null && mat.isBlock()) return mat;
        Material wool = Material.matchMaterial(color.name() + "_WOOL");
        return wool != null ? wool : Material.WHITE_WOOL;
    }

    public String getName() { return name; }
    public UUID getOwnerUuid() { return ownerUuid; }
    public void setOwnerUuid(UUID ownerUuid) { this.ownerUuid = ownerUuid; }

    public Location getLobbyLocation() { return lobbyLocation; }
    public void setLobbyLocation(Location lobbyLocation) { this.lobbyLocation = lobbyLocation; }

    public Location getSpawnLocation() { return spawnLocation; }
    public void setSpawnLocation(Location spawnLocation) { this.spawnLocation = spawnLocation; }

    public Location getFloorPos1() { return floorPos1; }
    public void setFloorPos1(Location floorPos1) { this.floorPos1 = floorPos1; }

    public Location getFloorPos2() { return floorPos2; }
    public void setFloorPos2(Location floorPos2) { this.floorPos2 = floorPos2; }

    public Double getFallY() { return fallY; }
    public void setFallY(Double fallY) { this.fallY = fallY; }

    public FloorMode getFloorMode() { return floorMode; }
    public void setFloorMode(FloorMode floorMode) { this.floorMode = floorMode; }

    public int getMinPlayers() { return minPlayers; }
    public void setMinPlayers(int minPlayers) { this.minPlayers = minPlayers; }

    public int getMaxPlayers() { return maxPlayers; }
    public void setMaxPlayers(int maxPlayers) { this.maxPlayers = maxPlayers; }
  
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
  
    public List getSignLocations() { return signLocations; }
    public GameSession getActiveSession() { return activeSession; }
    public void setActiveSession(GameSession activeSession) { this.activeSession = activeSession; }
}
