package pt.henrique.deathchest.util;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.config.ConfigManager;

import java.util.*;

public class SafeLocationFinder {

    private static final Set<Material> UNSAFE_MATERIALS = EnumSet.of(
            Material.LAVA,
            Material.FIRE,
            Material.SOUL_FIRE,
            Material.CAMPFIRE,
            Material.SOUL_CAMPFIRE,
            Material.MAGMA_BLOCK,
            Material.CACTUS,
            Material.SWEET_BERRY_BUSH,
            Material.WITHER_ROSE,
            Material.POWDER_SNOW
    );

    private static final Set<Material> LIQUID_MATERIALS = EnumSet.of(
            Material.WATER,
            Material.LAVA
    );

    /**
     * Find a safe location for placing a death chest
     */
    public static Location findSafeLocation(DeathChest plugin, Location deathLocation, Player player) {
        ConfigManager config = plugin.getConfigManager();
        World world = deathLocation.getWorld();

        if (world == null) return null;

        // Check if death was in the void
        int voidY = config.getVoidYThreshold();
        if (deathLocation.getY() < voidY) {
            return findSafeLocationFromVoid(plugin, deathLocation, player, config);
        }

        // Try the death location first
        Location normalized = normalizeLocation(deathLocation);
        if (isSafeForChest(normalized)) {
            return normalized;
        }

        // Search for safe location within radius
        int radius = config.getSafeSearchRadius();
        return findNearestSafeLocation(normalized, radius, config);
    }

    /**
     * Find safe location when player died in the void
     */
    private static Location findSafeLocationFromVoid(DeathChest plugin, Location deathLocation, Player player, ConfigManager config) {
        World world = deathLocation.getWorld();
        if (world == null) return null;

        // First, try to get the player's last known safe location
        Location lastSafe = PlayerTracker.getLastSafeLocation(player.getUniqueId());

        if (lastSafe != null && lastSafe.getWorld() != null && lastSafe.getWorld().equals(world)) {
            Location safeSpot = findNearestSafeLocation(lastSafe, config.getVoidPlacementRadius(), config);
            if (safeSpot != null) {
                return safeSpot;
            }
        }

        // If no tracked location, search upward from death location
        int startY = Math.max(world.getMinHeight(), config.getVoidYThreshold());
        Location searchLoc = new Location(world, deathLocation.getX(), startY, deathLocation.getZ());

        // Scan upward to find ground
        for (int y = startY; y <= world.getMaxHeight(); y++) {
            searchLoc.setY(y);
            if (isSafeForChest(searchLoc)) {
                return searchLoc;
            }
        }

        // Try spawn location as fallback
        Location spawn = world.getSpawnLocation();
        Location safeSpawn = findNearestSafeLocation(spawn, config.getVoidPlacementRadius(), config);
        if (safeSpawn != null) {
            return safeSpawn;
        }

        return null;
    }

    /**
     * Find the nearest safe location within a radius using BFS
     */
    public static Location findNearestSafeLocation(Location center, int radius, ConfigManager config) {
        World world = center.getWorld();
        if (world == null) return null;

        // Use BFS to find nearest safe location
        Queue<Location> queue = new LinkedList<>();
        Set<String> visited = new HashSet<>();

        queue.offer(normalizeLocation(center));
        visited.add(locationKey(center));

        int[] dx = {1, -1, 0, 0, 0, 0};
        int[] dy = {0, 0, 1, -1, 0, 0};
        int[] dz = {0, 0, 0, 0, 1, -1};

        while (!queue.isEmpty()) {
            Location current = queue.poll();

            // Check if within radius
            if (current.distance(center) > radius) {
                continue;
            }

            // Check if this location is safe
            if (isSafeForChest(current)) {
                return current;
            }

            // Add neighbors
            for (int i = 0; i < 6; i++) {
                Location neighbor = current.clone().add(dx[i], dy[i], dz[i]);
                String key = locationKey(neighbor);

                if (!visited.contains(key)) {
                    visited.add(key);
                    queue.offer(neighbor);
                }
            }
        }

        // If BFS failed, try surface scan
        return findSurfaceSafeLocation(center, radius, config);
    }

    /**
     * Find safe location on the surface
     */
    private static Location findSurfaceSafeLocation(Location center, int radius, ConfigManager config) {
        World world = center.getWorld();
        if (world == null) return null;

        int centerX = center.getBlockX();
        int centerZ = center.getBlockZ();

        // Spiral search pattern
        for (int r = 0; r <= radius; r++) {
            for (int x = -r; x <= r; x++) {
                for (int z = -r; z <= r; z++) {
                    if (Math.abs(x) != r && Math.abs(z) != r) continue; // Only check perimeter

                    int checkX = centerX + x;
                    int checkZ = centerZ + z;

                    // Get highest block
                    int highestY = world.getHighestBlockYAt(checkX, checkZ);
                    Location checkLoc = new Location(world, checkX, highestY + 1, checkZ);

                    if (isSafeForChest(checkLoc)) {
                        return checkLoc;
                    }
                }
            }
        }

        return null;
    }

    /**
     * Check if a location is safe for placing a chest
     */
    public static boolean isSafeForChest(Location location) {
        if (location == null || location.getWorld() == null) return false;

        Block block = location.getBlock();
        Block below = block.getRelative(BlockFace.DOWN);
        Block above = block.getRelative(BlockFace.UP);

        // Block must be replaceable (air or non-solid)
        if (!canReplace(block)) {
            return false;
        }

        // Block below must be solid (to place chest on)
        if (!below.getType().isSolid() || UNSAFE_MATERIALS.contains(below.getType())) {
            return false;
        }

        // Block above should be replaceable (for potential double chest or hologram)
        // This is optional, so we don't strictly require it

        // Check for nearby lava
        if (hasNearbyLava(location, 1)) {
            return false;
        }

        // Check Y bounds
        World world = location.getWorld();
        int y = location.getBlockY();
        if (y < world.getMinHeight() || y >= world.getMaxHeight() - 1) {
            return false;
        }

        return true;
    }

    /**
     * Check if a block can be replaced by a chest
     */
    private static boolean canReplace(Block block) {
        Material type = block.getType();

        if (type.isAir()) return true;
        if (LIQUID_MATERIALS.contains(type)) return true;
        // 26.4 ice crystals are not flagged solid, unlike amethyst clusters. The chest
        // would delete the crystal without a drop, so search for another cell.
        if (type == Material.ICE_CRYSTAL) return false;
        if (!type.isSolid()) return true;

        // Some replaceable blocks
        return switch (type) {
            case SNOW, TALL_GRASS, SHORT_GRASS, FERN, LARGE_FERN,
                 DEAD_BUSH, SEAGRASS, TALL_SEAGRASS, KELP, KELP_PLANT,
                 VINE, GLOW_LICHEN -> true;
            default -> false;
        };
    }

    /**
     * Check if there's lava nearby
     */
    private static boolean hasNearbyLava(Location location, int radius) {
        World world = location.getWorld();
        if (world == null) return false;

        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();

        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    Block check = world.getBlockAt(x + dx, y + dy, z + dz);
                    if (check.getType() == Material.LAVA) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    /**
     * Check if location is in water
     */
    public static boolean isInWater(Location location) {
        if (location == null || location.getWorld() == null) return false;
        Material type = location.getBlock().getType();
        return type == Material.WATER;
    }

    /**
     * Check if location is in lava
     */
    public static boolean isInLava(Location location) {
        if (location == null || location.getWorld() == null) return false;
        Material type = location.getBlock().getType();
        return type == Material.LAVA;
    }

    /**
     * Find the water surface above a location
     */
    public static Location findWaterSurface(Location underwater) {
        if (underwater == null || underwater.getWorld() == null) return null;

        World world = underwater.getWorld();
        int x = underwater.getBlockX();
        int z = underwater.getBlockZ();

        for (int y = underwater.getBlockY(); y <= world.getMaxHeight(); y++) {
            Block block = world.getBlockAt(x, y, z);
            Block above = block.getRelative(BlockFace.UP);

            if (block.getType() == Material.WATER && above.getType().isAir()) {
                // Found water surface, place chest above
                return new Location(world, x, y + 1, z);
            }

            if (block.getType() != Material.WATER) {
                break;
            }
        }

        return null;
    }

    private static Location normalizeLocation(Location loc) {
        return new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    private static String locationKey(Location loc) {
        return loc.getBlockX() + "," + loc.getBlockY() + "," + loc.getBlockZ();
    }
}

