package pt.henrique.deathchest.util;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks player locations to provide safe locations for void deaths
 */
public class PlayerTracker {

    private static final Map<UUID, Location> lastSafeLocations = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> lastUpdateTimes = new ConcurrentHashMap<>();

    // Minimum time between location updates (milliseconds)
    private static final long UPDATE_INTERVAL = 1000;

    /**
     * Update a player's last known safe location
     */
    public static void updateLocation(Player player) {
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        // Throttle updates
        Long lastUpdate = lastUpdateTimes.get(uuid);
        if (lastUpdate != null && now - lastUpdate < UPDATE_INTERVAL) {
            return;
        }

        Location loc = player.getLocation();

        // Only save if the location is safe
        if (isSafeLocation(loc)) {
            lastSafeLocations.put(uuid, loc.clone());
            lastUpdateTimes.put(uuid, now);
        }
    }

    /**
     * Get the last known safe location for a player
     */
    public static Location getLastSafeLocation(UUID playerUuid) {
        return lastSafeLocations.get(playerUuid);
    }

    /**
     * Remove tracking data for a player
     */
    public static void removePlayer(UUID playerUuid) {
        lastSafeLocations.remove(playerUuid);
        lastUpdateTimes.remove(playerUuid);
    }

    /**
     * Check if a location is considered safe (on solid ground, not in danger)
     */
    private static boolean isSafeLocation(Location location) {
        if (location == null || location.getWorld() == null) return false;

        Block block = location.getBlock();
        Block below = block.getRelative(0, -1, 0);

        // Must be on solid ground
        if (!below.getType().isSolid()) {
            return false;
        }

        // Not in lava or fire
        Material blockType = block.getType();
        if (blockType == Material.LAVA || blockType == Material.FIRE || blockType == Material.SOUL_FIRE) {
            return false;
        }

        // Not in the void
        if (location.getY() < location.getWorld().getMinHeight() + 5) {
            return false;
        }

        return true;
    }

    /**
     * Clear all tracking data
     */
    public static void clearAll() {
        lastSafeLocations.clear();
        lastUpdateTimes.clear();
    }
}

