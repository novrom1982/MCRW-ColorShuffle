package ru.mcrealworld.colorshuffle.listener;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.block.Sign;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import ru.mcrealworld.colorshuffle.MCRWColorShuffle;
import ru.mcrealworld.colorshuffle.arena.Arena;

import java.util.Map;

public class SignListener implements Listener {

    private final MCRWColorShuffle plugin;

    public SignListener(MCRWColorShuffle plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onSignChange(SignChangeEvent event) {
        String line0 = PlainTextComponentSerializer.plainText().serialize(event.line(0)).trim();
        if (!line0.equalsIgnoreCase("[ColorShuffle]") && !line0.equalsIgnoreCase("[CSH]")) return;

        Player player = event.getPlayer();
        if (!player.hasPermission("colorshuffle.sign.create") && !player.hasPermission("colorshuffle.admin")) {
            plugin.getMessageManager().send(player, "general.no-permission");
            event.setCancelled(true);
            return;
        }

        String arenaName = PlainTextComponentSerializer.plainText().serialize(event.line(1)).trim();
        Arena arena = plugin.getArenaManager().getArena(arenaName);
        if (arena == null) {
            plugin.getMessageManager().send(player, "general.unknown-arena", Map.of("arena", arenaName));
            event.setCancelled(true);
            return;
        }

        if (!arena.getSignLocations().contains(event.getBlock().getLocation())) {
            arena.getSignLocations().add(event.getBlock().getLocation());
            plugin.getArenaManager().saveArenas();
        }

        plugin.getMessageManager().send(player, "sign.created", Map.of("arena", arena.getName()));
        Bukkit.getScheduler().runTaskLater(plugin, () -> plugin.getArenaManager().updateSigns(arena), 1L);
    }

    @EventHandler
    public void onSignClick(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null) return;
        if (!(event.getClickedBlock().getState() instanceof Sign sign)) return;

        String line0 = PlainTextComponentSerializer.plainText().serialize(sign.getSide(Side.FRONT).line(0)).trim();
        if (!line0.contains("[ColorShuffle]")) return;

        String arenaName = PlainTextComponentSerializer.plainText().serialize(sign.getSide(Side.FRONT).line(1)).trim();
        Arena arena = plugin.getArenaManager().getArena(arenaName);
        if (arena == null) return;

        event.setCancelled(true);
        event.getPlayer().performCommand("colorshuffle join " + arena.getName());
    }
}
