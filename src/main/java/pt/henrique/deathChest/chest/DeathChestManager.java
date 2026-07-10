package pt.henrique.deathchest.chest;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.api.DeathChestCreateEvent;
import pt.henrique.deathchest.api.DeathChestRemoveEvent;
import pt.henrique.deathchest.config.ConfigManager;
import pt.henrique.deathchest.i18n.LanguageManager;
import pt.henrique.deathchest.util.SafeLocationFinder;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;

public class DeathChestManager {

    private final DeathChest plugin;
    private final ConfigManager config;
    private final LanguageManager lang;
    private final Map<UUID, DeathChestData> chestsById;
    private final Map<Location, UUID> chestsByLocation;
    private final Map<UUID, List<UUID>> chestsByPlayer;
    private final Map<UUID, ArmorStand> hologramsByChest;
    private BukkitTask expiryTask;
    private BukkitTask particleTask;

    // === Per-chest occupancy tracking to prevent item duplication ===
    // Maps chestId -> playerUUID of the player currently viewing it.
    // Since Bukkit events run on the main thread, a simple Map is safe.
    private final Map<UUID, UUID> occupiedChests = new HashMap<>();

    public DeathChestManager(DeathChest plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfigManager();
        this.lang = plugin.getLanguageManager();
        this.chestsById = new ConcurrentHashMap<>();
        this.chestsByLocation = new ConcurrentHashMap<>();
        this.chestsByPlayer = new ConcurrentHashMap<>();
        this.hologramsByChest = new ConcurrentHashMap<>();

        startExpiryTask();
        if (config.isParticlesEnabled()) {
            startParticleTask();
        }
    }

    // =========================================================================
    // Occupancy management – prevents item duplication by allowing only one
    // player to have a chest open at a time.
    // =========================================================================

    /**
     * Try to occupy a chest for a player. Returns true if the chest was free
     * (or already occupied by the same player) and is now occupied.
     */
    public boolean tryOccupyChest(UUID chestId, UUID playerUuid) {
        UUID current = occupiedChests.get(chestId);
        if (current == null || current.equals(playerUuid)) {
            occupiedChests.put(chestId, playerUuid);
            return true;
        }
        return false; // already occupied by someone else
    }

    /**
     * Release occupancy of a chest. Only the occupying player (or removal logic) can release.
     */
    public void releaseChest(UUID chestId, UUID playerUuid) {
        UUID current = occupiedChests.get(chestId);
        if (current != null && current.equals(playerUuid)) {
            occupiedChests.remove(chestId);
        }
    }

    /**
     * Force-release occupancy (used when a chest is removed).
     */
    public void forceReleaseChest(UUID chestId) {
        occupiedChests.remove(chestId);
    }

    /**
     * Check if a chest is currently occupied by any player.
     */
    public boolean isChestOccupied(UUID chestId) {
        return occupiedChests.containsKey(chestId);
    }

    /**
     * Check if a chest is occupied by a specific player.
     */
    public boolean isChestOccupiedBy(UUID chestId, UUID playerUuid) {
        UUID current = occupiedChests.get(chestId);
        return current != null && current.equals(playerUuid);
    }

    // =========================================================================
    // Chest creation
    // =========================================================================

    public DeathChestData createDeathChest(Player player, ItemStack[] items, int xp, Location deathLocation) {
        // Find safe location
        Location safeLocation = SafeLocationFinder.findSafeLocation(plugin, deathLocation, player);

        if (safeLocation == null) {
            plugin.getLogger().warning("Could not find safe location for death chest for " + player.getName());
            return null;
        }

        // Check max chests per player
        List<UUID> playerChests = chestsByPlayer.getOrDefault(player.getUniqueId(), new ArrayList<>());
        int maxChests = config.getMaxChestsPerPlayer();

        if (maxChests > 0 && playerChests.size() >= maxChests) {
            if (config.isOverrideOldestOnMax()) {
                UUID oldestId = playerChests.get(0);
                removeChest(oldestId, true, DeathChestRemoveEvent.Reason.MAX_CHESTS_OVERRIDE);
            } else {
                lang.send(player, "death.max-chests-reached");
                return null;
            }
        }

        int xpToStore = config.isStoreXp() ? (int) (xp * config.getXpPercentage()) : 0;
        ItemStack[] guiItems = DeathChestGui.normalizeToGuiSize(items);

        UUID chestId = UUID.randomUUID();
        DeathChestData chestData = new DeathChestData(chestId, player.getUniqueId(), player.getName(), safeLocation, guiItems, xpToStore);

        long now = System.currentTimeMillis();
        chestData.setCreationTime(now);
        chestData.setProtectionEndTime(now + (config.getProtectionDurationSeconds() * 1000L));

        int expirySeconds = config.getExpirySeconds();
        chestData.setExpiryTime(expirySeconds > 0 ? now + (expirySeconds * 1000L) : 0);

        chestData.setDoubleChest(false);
        chestData.setSecondChestLocation(null);

        if (!placePhysicalChest(chestData, safeLocation)) {
            plugin.getLogger().warning("Failed to place physical chest for " + player.getName());
            return null;
        }

        registerChest(chestData);

        if (config.isHologramEnabled()) {
            createHologram(chestData);
        }

        plugin.getStorageManager().saveChest(chestData);

        // Fire API event
        Bukkit.getPluginManager().callEvent(new DeathChestCreateEvent(chestData));

        if (config.isLogCreations()) {
            plugin.getLogger().info(lang.getRaw("admin.chest-created-log",
                    LanguageManager.placeholders(
                            "player", player.getName(),
                            "location", chestData.getLocationString()
                    )));
        }

        return chestData;
    }

    private boolean placePhysicalChest(DeathChestData chestData, Location location) {
        Block block = location.getBlock();

        block.setType(Material.CHEST);

        if (block.getState() instanceof Chest chest) {
            if (block.getBlockData() instanceof Directional directional) {
                directional.setFacing(BlockFace.SOUTH);
                block.setBlockData(directional);
            }
            chest.getInventory().clear();
            return true;
        }

        return false;
    }

    // =========================================================================
    // Hologram management
    // =========================================================================

    private void createHologram(DeathChestData chestData) {
        Location loc = chestData.getLocation().clone().add(0.5, 1.5, 0.5);

        if (loc.getWorld() == null) return;

        ArmorStand hologram = (ArmorStand) loc.getWorld().spawnEntity(loc, EntityType.ARMOR_STAND);
        hologram.setVisible(false);
        hologram.setGravity(false);
        hologram.setMarker(true);
        hologram.setCustomNameVisible(true);
        hologram.setInvulnerable(true);

        // Tag so we can identify plugin armor stands during cleanup
        hologram.addScoreboardTag("DeathChest_Hologram");

        List<String> lines = config.getHologramLines();
        if (!lines.isEmpty()) {
            String text = lines.get(0)
                    .replace("{player}", chestData.getOwnerName())
                    .replace("{items_count}", String.valueOf(chestData.getItemCount()))
                    .replace("{time_remaining}", lang.formatTime(chestData.getExpiryRemainingSeconds()));

            hologram.customName(LegacyComponentSerializer.legacyAmpersand().deserialize(text));
        }

        hologramsByChest.put(chestData.getId(), hologram);
        chestData.setHologramId(hologram.getUniqueId());
    }

    private void removeHologram(DeathChestData chestData) {
        ArmorStand hologram = hologramsByChest.remove(chestData.getId());
        if (hologram != null && !hologram.isDead()) {
            hologram.remove();
        }

        // Safety net: also try to remove by stored hologram UUID
        if (chestData.getHologramId() != null && chestData.getLocation().getWorld() != null) {
            Entity entity = Bukkit.getEntity(chestData.getHologramId());
            if (entity instanceof ArmorStand stand && !stand.isDead()) {
                stand.remove();
            }
        }
    }

    /**
     * Remove orphan hologram armor stands that no longer correspond to any active chest.
     * If removeAll is true, removes ALL plugin holograms regardless.
     *
     * @return number of holograms removed
     */
    public int cleanOrphanHolograms(boolean removeAll) {
        int removed = 0;
        Set<UUID> activeHologramEntityIds = new HashSet<>();

        for (ArmorStand stand : hologramsByChest.values()) {
            if (stand != null && !stand.isDead()) {
                activeHologramEntityIds.add(stand.getUniqueId());
            }
        }
        for (DeathChestData chest : chestsById.values()) {
            if (chest.getHologramId() != null) {
                activeHologramEntityIds.add(chest.getHologramId());
            }
        }

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                if (entity instanceof ArmorStand stand && stand.getScoreboardTags().contains("DeathChest_Hologram")) {
                    if (removeAll || !activeHologramEntityIds.contains(stand.getUniqueId())) {
                        stand.remove();
                        removed++;
                    }
                }
            }
        }

        return removed;
    }

    // =========================================================================
    // Chest registration / removal
    // =========================================================================

    public void registerChest(DeathChestData chest) {
        chestsById.put(chest.getId(), chest);
        chestsByLocation.put(normalizeLocation(chest.getLocation()), chest.getId());

        if (chest.isDoubleChest() && chest.getSecondChestLocation() != null) {
            chestsByLocation.put(normalizeLocation(chest.getSecondChestLocation()), chest.getId());
        }

        chestsByPlayer.computeIfAbsent(chest.getOwnerUuid(), k -> new ArrayList<>()).add(chest.getId());
    }

    /**
     * Remove a chest with a reason (fires the remove event).
     */
    public void removeChest(UUID chestId, boolean dropItems, DeathChestRemoveEvent.Reason reason) {
        DeathChestData chest = chestsById.remove(chestId);
        if (chest == null) return;

        chestsByLocation.remove(normalizeLocation(chest.getLocation()));

        List<UUID> playerChests = chestsByPlayer.get(chest.getOwnerUuid());
        if (playerChests != null) {
            playerChests.remove(chestId);
        }

        removeHologram(chest);

        if (chest.getLocation().getWorld() != null) {
            Location loc = chest.getLocation();

            if (dropItems) {
                for (ItemStack item : DeathChestGui.normalizeToGuiSize(chest.getItems())) {
                    if (item != null && item.getType() != Material.AIR) {
                        loc.getWorld().dropItemNaturally(loc, item);
                    }
                }
            }

            Block block = loc.getBlock();
            if (block.getType() == Material.CHEST) {
                block.setType(Material.AIR);
            }
        }

        plugin.getStorageManager().deleteChest(chestId);


        // Fire API event
        Bukkit.getPluginManager().callEvent(new DeathChestRemoveEvent(
                chestId, chest.getOwnerUuid(), chest.getLocation(), reason));
    }

    /**
     * Backwards-compatible overload (defaults to CLAIMED reason).
     */
    public void removeChest(UUID chestId, boolean dropItems) {
        removeChest(chestId, dropItems, DeathChestRemoveEvent.Reason.CLAIMED);
    }

    // =========================================================================
    // Lookups
    // =========================================================================

    public DeathChestData getChestByLocation(Location location) {
        UUID chestId = chestsByLocation.get(normalizeLocation(location));
        return chestId != null ? chestsById.get(chestId) : null;
    }

    public DeathChestData getChestById(UUID id) {
        return chestsById.get(id);
    }

    public List<DeathChestData> getPlayerChests(UUID playerUuid) {
        List<UUID> chestIds = chestsByPlayer.get(playerUuid);
        if (chestIds == null) return Collections.emptyList();

        return chestIds.stream()
                .map(chestsById::get)
                .filter(Objects::nonNull)
                .toList();
    }

    public Collection<DeathChestData> getAllChests() {
        return chestsById.values();
    }

    // =========================================================================
    // XP claiming
    // =========================================================================

    public void claimXp(Player player, DeathChestData chest) {
        if (chest.isXpClaimed() || chest.getStoredXp() <= 0) return;

        player.giveExp(chest.getStoredXp());
        chest.setXpClaimed(true);

        plugin.getStorageManager().updateChest(chest);

        lang.send(player, "chest.xp-claimed",
                LanguageManager.placeholders("xp", String.valueOf(chest.getStoredXp())));
    }

    // =========================================================================
    // Inventory sync
    // =========================================================================

    public void updateChestInventory(DeathChestData chestData, Inventory inventory) {
        DeathChestGui.syncToData(chestData, inventory);

        if (chestData.isEmpty() && (chestData.isXpClaimed() || chestData.getStoredXp() <= 0)) {
            removeChest(chestData.getId(), false, DeathChestRemoveEvent.Reason.CLAIMED);
        } else {
            plugin.getStorageManager().updateChest(chestData);
        }
    }

    // =========================================================================
    // Storage loading
    // =========================================================================

    public void loadChestsFromStorage() {
        List<DeathChestData> storedChests = plugin.getStorageManager().loadAllChests();

        for (DeathChestData chest : storedChests) {
            chest.setItems(DeathChestGui.normalizeToGuiSize(chest.getItems()));

            Location loc = chest.getLocation();
            if (loc.getWorld() != null) {
                if (loc.getBlock().getType() == Material.CHEST) {
                    chest.setDoubleChest(false);
                    chest.setSecondChestLocation(null);

                    registerChest(chest);

                    if (config.isHologramEnabled()) {
                        createHologram(chest);
                    }
                } else {
                    plugin.getStorageManager().deleteChest(chest.getId());
                }
            }
        }

        plugin.getLogger().info("Loaded " + chestsById.size() + " death chests from storage.");

        // Cleanup orphan holograms from previous runs (delayed to let chunks load)
        if (config.isHologramEnabled()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                int cleaned = cleanOrphanHolograms(false);
                if (cleaned > 0) {
                    plugin.getLogger().info("Cleaned up " + cleaned + " orphan hologram armor stands.");
                }
            }, 40L);
        }
    }

    /**
     * Save all currently tracked chests to storage (used during shutdown).
     */
    public void saveAllChests() {
        for (DeathChestData chest : chestsById.values()) {
            plugin.getStorageManager().updateChest(chest);
        }
    }

    // =========================================================================
    // Expiry
    // =========================================================================

    private void startExpiryTask() {
        expiryTask = new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                List<UUID> toExpire = new ArrayList<>();

                for (DeathChestData chest : chestsById.values()) {
                    if (chest.getExpiryTime() > 0 && now >= chest.getExpiryTime() && !chest.isExpired()) {
                        toExpire.add(chest.getId());
                    }
                }

                for (UUID chestId : toExpire) {
                    handleChestExpiry(chestId);
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void handleChestExpiry(UUID chestId) {
        DeathChestData chest = chestsById.get(chestId);
        if (chest == null) return;

        // Do NOT expire a chest while a player currently has it open in the GUI.
        // GUI contents are only synced back into chest data on close, so expiring
        // now (e.g. DROP_ITEMS) would drop/delete a STALE copy of items the viewer
        // may have already taken into their inventory -> item duplication.
        // Leave isExpired=false so the expiry scan retries on a later tick, once
        // the viewer closes the chest and occupancy is released.
        if (isChestOccupied(chestId)) {
            return;
        }

        chest.setExpired(true);

        String action = config.getExpiryAction();

        switch (action) {
            case "DROP_ITEMS" -> {
                Player owner = Bukkit.getPlayer(chest.getOwnerUuid());
                if (owner != null) {
                    lang.send(owner, "expiry.expired-items-dropped",
                            LanguageManager.placeholders("location", chest.getLocationString()));
                }
                removeChest(chestId, true, DeathChestRemoveEvent.Reason.EXPIRED);
            }
            case "DELETE_ITEMS" -> {
                Player owner = Bukkit.getPlayer(chest.getOwnerUuid());
                if (owner != null) {
                    lang.send(owner, "expiry.expired-items-deleted");
                }
                removeChest(chestId, false, DeathChestRemoveEvent.Reason.EXPIRED);
            }
            case "KEEP_PUBLIC" -> {
                Player owner = Bukkit.getPlayer(chest.getOwnerUuid());
                if (owner != null) {
                    lang.send(owner, "expiry.expired-now-public");
                }
                plugin.getStorageManager().updateChest(chest);
            }
        }
    }

    // =========================================================================
    // Particles
    // =========================================================================

    private void startParticleTask() {
        particleTask = new BukkitRunnable() {
            @Override
            public void run() {
                Particle particle = config.getParticleType();
                int count = config.getParticleCount();

                for (DeathChestData chest : chestsById.values()) {
                    Location loc = chest.getLocation();
                    if (loc.getWorld() != null && loc.getChunk().isLoaded()) {
                        loc.getWorld().spawnParticle(particle,
                                loc.clone().add(0.5, 1.0, 0.5),
                                count, 0.3, 0.3, 0.3, 0);
                    }
                }
            }
        }.runTaskTimer(plugin, config.getParticleInterval(), config.getParticleInterval());
    }

    // =========================================================================
    // Shutdown
    // =========================================================================

    public void shutdown() {
        if (expiryTask != null) {
            expiryTask.cancel();
        }
        if (particleTask != null) {
            particleTask.cancel();
        }

        // Remove all holograms
        for (ArmorStand hologram : hologramsByChest.values()) {
            if (!hologram.isDead()) {
                hologram.remove();
            }
        }
        hologramsByChest.clear();

        occupiedChests.clear();
    }

    private Location normalizeLocation(Location loc) {
        return new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    private int countItems(ItemStack[] items) {
        int count = 0;
        for (ItemStack item : items) {
            if (item != null) count++;
        }
        return count;
    }
}
