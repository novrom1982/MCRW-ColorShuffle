package ru.mcrealworld.colorshuffle.listener;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.arena.Arena;
import ru.mcrealworld.colorshuffle.arena.ArenaState;

public class ArenaProtectionListener implements Listener {

    private final MCRWColorShuffle plugin;

    public ArenaProtectionListener(MCRWColorShuffle plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (plugin.getArenaManager().getPlayerSession(player.getUniqueId()) != null) {
            event.setCancelled(true);
            return;
        }
        Arena arena = plugin.getArenaManager().getArenaAtLocation(event.getBlock().getLocation());
        if (arena != null && arena.getState() != ArenaState.WAITING && arena.getState() != ArenaState.DISABLED) {
            if (!player.hasPermission("colorshuffle.admin")) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (plugin.getArenaManager().getPlayerSession(player.getUniqueId()) != null) {
            event.setCancelled(true);
            return;
        }
        Arena arena = plugin.getArenaManager().getArenaAtLocation(event.getBlock().getLocation());
        if (arena != null && arena.getState() != ArenaState.WAITING && arena.getState() != ArenaState.DISABLED) {
            if (!player.hasPermission("colorshuffle.admin")) {
                event.setCancelled(true);
            }
        }
    }
}
