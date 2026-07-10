package pt.henrique.deathchest.listener;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.util.PlayerTracker;

public class PlayerTrackingListener implements Listener {

    private final DeathChest plugin;

    public PlayerTrackingListener(DeathChest plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        // Only update if the player actually moved to a new block
        if (event.getFrom().getBlockX() == event.getTo().getBlockX() &&
            event.getFrom().getBlockY() == event.getTo().getBlockY() &&
            event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }

        Player player = event.getPlayer();
        PlayerTracker.updateLocation(player);
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        PlayerTracker.updateLocation(player);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        // Free the per-player tracking data. A player cannot die while offline, and the
        // location is re-tracked on the next join/move, so nothing useful is lost. The maps
        // are static, so without this they grow unbounded (and survive reloads) -> slow leak.
        PlayerTracker.removePlayer(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        // Update location after respawn
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                PlayerTracker.updateLocation(player);
            }
        }, 5L);
    }
}

