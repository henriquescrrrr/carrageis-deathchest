package pt.henrique.deathchest.storage;

import pt.henrique.deathchest.chest.DeathChestData;

import java.util.List;
import java.util.UUID;

public interface StorageManager {

    /**
     * Initialize the storage system
     * @return true if successful
     */
    boolean initialize();

    /**
     * Shutdown the storage system
     */
    void shutdown();

    /**
     * Save a death chest to storage
     * @param chest the chest data to save
     */
    void saveChest(DeathChestData chest);

    /**
     * Delete a death chest from storage
     * @param chestId the unique ID of the chest
     */
    void deleteChest(UUID chestId);

    /**
     * Load all death chests from storage
     * @return list of all stored death chests
     */
    List<DeathChestData> loadAllChests();

    /**
     * Load death chests for a specific player
     * @param playerUuid the player's UUID
     * @return list of the player's death chests
     */
    List<DeathChestData> loadChestsForPlayer(UUID playerUuid);

    /**
     * Update a death chest's data
     * @param chest the updated chest data
     */
    void updateChest(DeathChestData chest);

    /**
     * Check if storage is available
     * @return true if storage is operational
     */
    boolean isAvailable();
}

