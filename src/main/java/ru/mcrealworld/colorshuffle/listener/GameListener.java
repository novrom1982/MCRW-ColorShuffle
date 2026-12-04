package ru.mcrealworld.colorshuffle.listener;

import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.arena.ArenaState;
import ru.mcrealworld.colorshuffle.game.GameSession;

public class GameListener implements Listener {

    private final MCRWColorShuffle plugin;

    public GameListener(MCRWColorShuffle plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        GameSession session = plugin.getArenaManager().getPlayerSession(player.getUniqueId());
        if (session == null || event.getTo() == null) return;

        // Ограничиваем полёт зрителей (SPECTATOR), чтобы они не улетали за пределы арены
        if (!session.isAlive(player.getUniqueId())) {
            if (!session.getArena().isInsideArenaRegion(event.getTo(), 4)) {
                player.teleport(session.getArena().getSpawnLocation().clone().add(0, 7, 0));
            }
            return;
        }

        if (session.getState() != ArenaState.RUNNING) return;

        Double fallY = session.getArena().getFallY();
        if (fallY != null && event.getTo().getY() <= fallY) {
            session.eliminatePlayer(player);
        }
    }


    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        GameSession session = plugin.getArenaManager().getPlayerSession(player.getUniqueId());
        if (session == null) return;

        // Полностью отменяем любой урон (падение, удушье, пустота, PvP)
        event.setCancelled(true);
        player.setFallDistance(0f);

        // Если это попадание снежка от другого живого игрока в активной игре — отталкиваем
        if (event instanceof EntityDamageByEntityEvent byEntity
                && byEntity.getDamager() instanceof Snowball snowball
                && snowball.getShooter() instanceof Player shooter
                && session.getState() == ArenaState.RUNNING
                && session.isAlive(player.getUniqueId())
                && session.isAlive(shooter.getUniqueId())
                && !player.equals(shooter)) {

            Vector knock = snowball.getVelocity().normalize().multiply(0.95);
            knock.setY(0.38);
            player.setVelocity(knock);
        }
    }

    @EventHandler
    public void onFoodLevelChange(FoodLevelChangeEvent event) {
        if (event.getEntity() instanceof Player player
                && plugin.getArenaManager().getPlayerSession(player.getUniqueId()) != null) {
            event.setCancelled(true);
            player.setFoodLevel(20);
        }
    }

    @EventHandler
    public void onPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        GameSession session = plugin.getArenaManager().getPlayerSession(player.getUniqueId());
        if (session == null) return;

        Item itemEntity = event.getItem();
        if (session.getState() == ArenaState.RUNNING && session.isAlive(player.getUniqueId())) {
            if (session.getPowerupManager().handlePickup(player, itemEntity, session)) {
                event.setCancelled(true);
                return;
            }
        }
        event.setCancelled(true);
    }

    @EventHandler
    public void onDropItem(PlayerDropItemEvent event) {
        if (plugin.getArenaManager().getPlayerSession(event.getPlayer().getUniqueId()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player player = event.getPlayer();
        GameSession session = plugin.getArenaManager().getPlayerSession(player.getUniqueId());
        if (session == null || session.getState() != ArenaState.RUNNING || !session.isAlive(player.getUniqueId())) return;

        ItemStack item = event.getItem();
        if (item != null && session.getPowerupManager().tryActivatePlatform(player, item, session.getArena())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onProjectileLaunch(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Snowball snowball)) return;
        if (!(snowball.getShooter() instanceof Player player)) return;
        GameSession session = plugin.getArenaManager().getPlayerSession(player.getUniqueId());
        if (session == null) return;

        ItemStack mainHand = player.getInventory().getItemInMainHand();
        if (!mainHand.hasItemMeta() || !mainHand.getItemMeta().getPersistentDataContainer()
                .has(session.getPowerupManager().getGadgetKey(), PersistentDataType.STRING)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        GameSession session = plugin.getArenaManager().getPlayerSession(event.getPlayer().getUniqueId());
        if (session != null) {
            session.removePlayer(event.getPlayer(), false);
        }
    }
}
