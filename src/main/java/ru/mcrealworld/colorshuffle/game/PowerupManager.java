package ru.mcrealworld.colorshuffle.game;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.arena.Arena;

import java.util.*;

public class PowerupManager {

    public enum PowerupType {
        SPEED(Material.SUGAR, "speed"),
        JUMP(Material.RABBIT_FOOT, "jump"),
        KNOCKBACK(Material.SNOWBALL, "knockback"),
        BLINDNESS(Material.ENDER_EYE, "blindness"),
        SAFE_PLATFORM(Material.FEATHER, "safe-platform");

        private final Material icon;
        private final String configKey;

        PowerupType(Material icon, String configKey) {
            this.icon = icon;
            this.configKey = configKey;
        }

        public Material getIcon() { return icon; }
        public String getConfigKey() { return configKey; }
    }

    private final MCRWColorShuffle plugin;
    private final NamespacedKey powerupKey;
    private final NamespacedKey gadgetKey;
    private final List<Item> spawnedEntities = new ArrayList<>();
    private final Random random = new Random();

    public PowerupManager(MCRWColorShuffle plugin) {
        this.plugin = plugin;
        this.powerupKey = new NamespacedKey(plugin, "cs_powerup");
        this.gadgetKey = new NamespacedKey(plugin, "cs_gadget");
    }

    public NamespacedKey getPowerupKey() { return powerupKey; }
    public NamespacedKey getGadgetKey() { return gadgetKey; }

    public void trySpawnForRound(Arena arena, GameSession session) {
        if (!plugin.getConfig().getBoolean("powerups.enabled", true)) return;
        double chance = plugin.getConfig().getDouble("powerups.spawn-chance", 0.65);
        int maxPerRound = plugin.getConfig().getInt("powerups.max-per-round", 2);

        List<PowerupType> enabledTypes = getEnabledTypes();
        if (enabledTypes.isEmpty()) return;

        boolean spawnedAny = false;
        for (int i = 0; i < maxPerRound; i++) {
            if (random.nextDouble() <= chance) {
                PowerupType type = enabledTypes.get(random.nextInt(enabledTypes.size()));
                Location loc = arena.getRandomFloorPoint().add(0, 0.5, 0);
                spawnPowerupEntity(loc, type);
                spawnedAny = true;
            }
        }

        if (spawnedAny) {
            session.broadcast("powerup.spawned");
        }
    }

    private void spawnPowerupEntity(Location loc, PowerupType type) {
        if (loc.getWorld() == null) return;
        ItemStack stack = new ItemStack(type.getIcon());
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(powerupKey, PersistentDataType.STRING, type.name());
            stack.setItemMeta(meta);
        }

        Item item = loc.getWorld().dropItem(loc, stack, dropped -> {
            dropped.setVelocity(new Vector(0, 0, 0));
            dropped.setGravity(false);
            dropped.setGlowing(true);
            dropped.setUnlimitedLifetime(true);
            dropped.setPickupDelay(0);
            dropped.customName(plugin.getMessageManager().parseRaw("<light_purple><bold>✦ БОНУС ✦</bold></light_purple>"));
            dropped.setCustomNameVisible(true);
        });
        spawnedEntities.add(item);
    }

    public boolean handlePickup(Player player, Item itemEntity, GameSession session) {
        ItemMeta meta = itemEntity.getItemStack().getItemMeta();
        if (meta == null) return false;
        String rawType = meta.getPersistentDataContainer().get(powerupKey, PersistentDataType.STRING);
        if (rawType == null) return false;

        itemEntity.remove();
        spawnedEntities.remove(itemEntity);

        PowerupType type;
        try {
            type = PowerupType.valueOf(rawType);
        } catch (IllegalArgumentException e) {
            return true;
        }

        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.5f);
        applyPowerup(player, type, session);
        return true;
    }

    private void applyPowerup(Player player, PowerupType type, GameSession session) {
        switch (type) {
            case SPEED -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1, false, true));
                plugin.getMessageManager().send(player, "powerup.picked-speed");
            }
            case JUMP -> {
                player.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 100, 2, false, true));
                plugin.getMessageManager().send(player, "powerup.picked-jump");
            }
            case KNOCKBACK -> {
                ItemStack snowballs = new ItemStack(Material.SNOWBALL, 3);
                ItemMeta meta = snowballs.getItemMeta();
                if (meta != null) {
                    meta.displayName(plugin.getMessageManager().parseRaw("<aqua><bold>Снежок отталкивания</bold></aqua>"));
                    meta.getPersistentDataContainer().set(gadgetKey, PersistentDataType.STRING, "KNOCKBACK");
                    snowballs.setItemMeta(meta);
                }
                player.getInventory().setItem(8, snowballs);
                plugin.getMessageManager().send(player, "powerup.picked-knockback");
            }
            case BLINDNESS -> {
                Player nearest = session.findNearestAliveOpponent(player);
                if (nearest != null) {
                    nearest.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 50, 0, false, true));
                    nearest.playSound(nearest.getLocation(), Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.8f, 1.2f);
                    plugin.getMessageManager().send(nearest, "powerup.blinded-by", Map.of("player", player.getName()));
                }
                plugin.getMessageManager().send(player, "powerup.picked-blindness");
            }
            case SAFE_PLATFORM -> {
                ItemStack feather = new ItemStack(Material.FEATHER, 1);
                ItemMeta meta = feather.getItemMeta();
                if (meta != null) {
                    meta.displayName(plugin.getMessageManager().parseRaw("<gold><bold>Спасительная платформа (ПКМ)</bold></gold>"));
                    meta.getPersistentDataContainer().set(gadgetKey, PersistentDataType.STRING, "SAFE_PLATFORM");
                    feather.setItemMeta(meta);
                }
                player.getInventory().setItem(8, feather);
                plugin.getMessageManager().send(player, "powerup.picked-platform");
            }
        }
    }

    public boolean tryActivatePlatform(Player player, ItemStack item, Arena arena) {
        if (item == null || !item.hasItemMeta()) return false;
        String gadget = item.getItemMeta().getPersistentDataContainer().get(gadgetKey, PersistentDataType.STRING);
        if (!"SAFE_PLATFORM".equals(gadget)) return false;

        item.setAmount(item.getAmount() - 1);
        Location base = player.getLocation().subtract(0, 1, 0).getBlock().getLocation();
        World world = base.getWorld();
        if (world == null) return true;

        List<Block> placed = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Block b = world.getBlockAt(base.getBlockX() + dx, base.getBlockY(), base.getBlockZ() + dz);
                if (b.getType().isAir() && arena.isInsideArenaRegion(b.getLocation(), 0)) {
                    b.setType(Material.TINTED_GLASS, false);
                    placed.add(b);
                }
            }
        }

        player.setFallDistance(0f);
        player.playSound(player.getLocation(), Sound.BLOCK_GLASS_PLACE, 1.0f, 1.3f);
        plugin.getMessageManager().send(player, "powerup.platform-used");

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Block b : placed) {
                if (b.getType() == Material.TINTED_GLASS) {
                    b.setType(Material.AIR, false);
                }
            }
        }, 60L); // 3 секунды жизни платформы
        return true;
    }

    public void clearAll() {
        for (Item item : spawnedEntities) {
            if (item != null && !item.isDead()) {
                item.remove();
            }
        }
        spawnedEntities.clear();
    }

    private List<PowerupType> getEnabledTypes() {
        List<PowerupType> list = new ArrayList<>();
        for (PowerupType t : PowerupType.values()) {
            if (plugin.getConfig().getBoolean("powerups.types." + t.getConfigKey(), true)) {
                list.add(t);
            }
        }
        return list;
    }
}
