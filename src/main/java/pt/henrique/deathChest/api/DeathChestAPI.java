package pt.henrique.deathchest.api;

import org.bukkit.Location;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.chest.DeathChestData;
import pt.henrique.deathchest.chest.DeathChestManager;

import java.util.*;

/**
 * Public API for the DeathChest plugin.
 * <p>
 * Usage example (from another plugin):
 * <pre>{@code
 * DeathChest plugin = (DeathChest) Bukkit.getPluginManager().getPlugin("DeathChest");
 * DeathChestAPI api = plugin.getApi();
 *
 * // Get all chests for a player
 * List<DeathChestData> chests = api.listDeathChests(playerUuid);
 *
 * // Get a specific chest's location
 * Optional<Location> loc = api.getDeathChestLocation(playerUuid);
 * }</pre>
 */
public class DeathChestAPI {

    private final DeathChest plugin;

    public DeathChestAPI(DeathChest plugin) {
        this.plugin = plugin;
    }

    /**
     * Get the location of the newest death chest for a player.
     *
     * @param playerUuid the player's UUID
     * @return Optional containing the location, or empty if none exist
     */
    public Optional<Location> getDeathChestLocation(UUID playerUuid) {
        DeathChestManager manager = plugin.getDeathChestManager();
        List<DeathChestData> chests = manager.getPlayerChests(playerUuid);
        if (chests.isEmpty()) return Optional.empty();
        // Return the most recent chest
        return chests.stream()
                .max(Comparator.comparingLong(DeathChestData::getCreationTime))
                .map(DeathChestData::getLocation);
    }

    /**
     * Get all death chest locations for a player.
     *
     * @param playerUuid the player's UUID
     * @return list of locations (may be empty)
     */
    public List<Location> getDeathChestLocations(UUID playerUuid) {
        DeathChestManager manager = plugin.getDeathChestManager();
        return manager.getPlayerChests(playerUuid).stream()
                .map(DeathChestData::getLocation)
                .toList();
    }

    /**
     * Get a specific death chest by its unique ID.
     *
     * @param chestId the unique chest ID
     * @return Optional containing the chest data, or empty if not found
     */
    public Optional<DeathChestData> getDeathChestById(UUID chestId) {
        return Optional.ofNullable(plugin.getDeathChestManager().getChestById(chestId));
    }

    /**
     * List all active death chests for a player.
     *
     * @param playerUuid the player's UUID
     * @return list of death chest data objects (may be empty)
     */
    public List<DeathChestData> listDeathChests(UUID playerUuid) {
        return plugin.getDeathChestManager().getPlayerChests(playerUuid);
    }

    /**
     * Get all active death chests across all players.
     *
     * @return unmodifiable collection of all active death chests
     */
    public Collection<DeathChestData> getAllDeathChests() {
        return Collections.unmodifiableCollection(plugin.getDeathChestManager().getAllChests());
    }

    /**
     * Check if a death chest still exists and is valid (not expired).
     *
     * @param chestId the unique chest ID
     * @return true if the chest exists and has not expired
     */
    public boolean isChestValid(UUID chestId) {
        DeathChestData chest = plugin.getDeathChestManager().getChestById(chestId);
        return chest != null && !chest.isExpired();
    }

    /**
     * Check if a death chest has expired.
     *
     * @param chestId the unique chest ID
     * @return true if the chest exists and has expired; false if not found or not expired
     */
    public boolean isChestExpired(UUID chestId) {
        DeathChestData chest = plugin.getDeathChestManager().getChestById(chestId);
        return chest != null && chest.isExpired();
    }

    /**
     * Check if a death chest still exists (even if expired).
     *
     * @param chestId the unique chest ID
     * @return true if the chest exists in the system
     */
    public boolean chestExists(UUID chestId) {
        return plugin.getDeathChestManager().getChestById(chestId) != null;
    }

    /**
     * Check if a block at the given location is a Death Chest.
     * <p>
     * Useful for other plugins (e.g. Market) that need to prevent
     * interactions with death chests.
     *
     * @param location the block location to check
     * @return true if a death chest exists at that location
     */
    public boolean isDeathChest(Location location) {
        return plugin.getDeathChestManager().getChestByLocation(location) != null;
    }
}

