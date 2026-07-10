package pt.henrique.deathchest.listener;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.chest.DeathChestData;
import pt.henrique.deathchest.chest.DeathChestManager;

public class ChunkListener implements Listener {

    private final DeathChest plugin;
    private final DeathChestManager chestManager;

    public ChunkListener(DeathChest plugin) {
        this.plugin = plugin;
        this.chestManager = plugin.getDeathChestManager();
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        Chunk chunk = event.getChunk();

        // Check if any death chests are in this chunk
        for (DeathChestData chest : chestManager.getAllChests()) {
            if (isInChunk(chest, chunk)) {
                // Verify the chest still exists
                Block block = chest.getLocation().getBlock();
                if (block.getType() != Material.CHEST) {
                    // Chest block disappeared while the chunk was unloaded (broken with
                    // prevent-breaking off, an explosion, world edit, etc.). The items are
                    // virtual, so drop them here (the chunk is now loaded) instead of
                    // deleting them silently -> avoids losing the owner's stored items.
                    if (plugin.getConfigManager().isDebug()) {
                        plugin.getLogger().info("Death chest at " + chest.getLocationString() +
                                " lost its block while unloaded. Dropping stored items.");
                    }
                    chestManager.removeChest(chest.getId(), true,
                            pt.henrique.deathchest.api.DeathChestRemoveEvent.Reason.BROKEN);
                } else {
                    chest.setLoaded(true);
                }
            }
        }
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        Chunk chunk = event.getChunk();

        // Mark death chests in this chunk as unloaded
        for (DeathChestData chest : chestManager.getAllChests()) {
            if (isInChunk(chest, chunk)) {
                chest.setLoaded(false);
            }
        }
    }

    private boolean isInChunk(DeathChestData chest, Chunk chunk) {
        if (chest.getLocation().getWorld() == null || !chest.getLocation().getWorld().equals(chunk.getWorld())) {
            return false;
        }

        int chestChunkX = chest.getLocation().getBlockX() >> 4;
        int chestChunkZ = chest.getLocation().getBlockZ() >> 4;

        return chestChunkX == chunk.getX() && chestChunkZ == chunk.getZ();
    }
}

