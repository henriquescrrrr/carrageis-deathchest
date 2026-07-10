package pt.henrique.deathchest.chest;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public class DeathChestData {

    private final UUID id;
    private final UUID ownerUuid;
    private final String ownerName;
    private Location location;
    private boolean isDoubleChest;
    private Location secondChestLocation;
    private ItemStack[] items;
    private int storedXp;
    private boolean xpClaimed;
    private long creationTime;
    private long protectionEndTime;
    private long expiryTime;
    private boolean isExpired;

    // Transient fields (not persisted)
    private transient UUID hologramId;
    private transient boolean isLoaded;
    private transient UUID killerUuid; // NEW

    public DeathChestData(UUID id, UUID ownerUuid, String ownerName, Location location, ItemStack[] items, int storedXp) {
        this.id = id;
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
        this.location = location;
        this.items = items;
        this.storedXp = storedXp;
        this.xpClaimed = false;
        this.creationTime = System.currentTimeMillis();
        this.isDoubleChest = false;
        this.isExpired = false;
        this.isLoaded = true;
    }

    // Getters
    public UUID getId() {
        return id;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public Location getLocation() {
        return location;
    }

    public boolean isDoubleChest() {
        return isDoubleChest;
    }

    public Location getSecondChestLocation() {
        return secondChestLocation;
    }

    public ItemStack[] getItems() {
        return items;
    }

    public int getStoredXp() {
        return storedXp;
    }

    public boolean isXpClaimed() {
        return xpClaimed;
    }

    public long getCreationTime() {
        return creationTime;
    }

    public long getProtectionEndTime() {
        return protectionEndTime;
    }

    public long getExpiryTime() {
        return expiryTime;
    }

    public boolean isExpired() {
        return isExpired;
    }

    public UUID getHologramId() {
        return hologramId;
    }

    public boolean isLoaded() {
        return isLoaded;
    }

    public UUID getKillerUuid() {
        return killerUuid;
    }

    // Setters
    public void setLocation(Location location) {
        this.location = location;
    }

    public void setDoubleChest(boolean doubleChest) {
        isDoubleChest = doubleChest;
    }

    public void setSecondChestLocation(Location secondChestLocation) {
        this.secondChestLocation = secondChestLocation;
    }

    public void setItems(ItemStack[] items) {
        this.items = items;
    }

    public void setStoredXp(int storedXp) {
        this.storedXp = storedXp;
    }

    public void setXpClaimed(boolean xpClaimed) {
        this.xpClaimed = xpClaimed;
    }

    public void setCreationTime(long creationTime) {
        this.creationTime = creationTime;
    }

    public void setProtectionEndTime(long protectionEndTime) {
        this.protectionEndTime = protectionEndTime;
    }

    public void setExpiryTime(long expiryTime) {
        this.expiryTime = expiryTime;
    }

    public void setExpired(boolean expired) {
        isExpired = expired;
    }

    public void setHologramId(UUID hologramId) {
        this.hologramId = hologramId;
    }

    public void setLoaded(boolean loaded) {
        isLoaded = loaded;
    }

    public void setKillerUuid(UUID killerUuid) {
        this.killerUuid = killerUuid;
    }

    // Utility methods
    public boolean isProtected() {
        return System.currentTimeMillis() < protectionEndTime;
    }

    public boolean hasExpired() {
        return expiryTime > 0 && System.currentTimeMillis() >= expiryTime;
    }

    public long getProtectionRemainingSeconds() {
        long remaining = (protectionEndTime - System.currentTimeMillis()) / 1000;
        return Math.max(0, remaining);
    }

    public long getExpiryRemainingSeconds() {
        if (expiryTime <= 0) return -1; // Never expires
        long remaining = (expiryTime - System.currentTimeMillis()) / 1000;
        return Math.max(0, remaining);
    }

    public boolean isOwner(UUID playerUuid) {
        return ownerUuid.equals(playerUuid);
    }

    public boolean isAtLocation(Location loc) {
        if (location.getWorld() == null || loc.getWorld() == null) return false;
        if (!location.getWorld().equals(loc.getWorld())) return false;

        if (location.getBlockX() == loc.getBlockX() &&
            location.getBlockY() == loc.getBlockY() &&
            location.getBlockZ() == loc.getBlockZ()) {
            return true;
        }

        if (isDoubleChest && secondChestLocation != null) {
            return secondChestLocation.getBlockX() == loc.getBlockX() &&
                   secondChestLocation.getBlockY() == loc.getBlockY() &&
                   secondChestLocation.getBlockZ() == loc.getBlockZ();
        }

        return false;
    }

    public int getItemCount() {
        int count = 0;
        ItemStack[] normalized = DeathChestGui.normalizeToGuiSize(items);
        for (int i = 0; i < normalized.length; i++) {
            if (i == DeathChestGui.SLOT_XP || i == DeathChestGui.SLOT_COLLECT_EQUIP) continue;
            ItemStack item = normalized[i];
            if (item != null && !item.getType().isAir()) {
                count++;
            }
        }
        return count;
    }

    public boolean isEmpty() {
        ItemStack[] normalized = DeathChestGui.normalizeToGuiSize(items);
        for (int i = 0; i < normalized.length; i++) {
            if (i == DeathChestGui.SLOT_XP || i == DeathChestGui.SLOT_COLLECT_EQUIP) continue;
            ItemStack item = normalized[i];
            if (item != null && !item.getType().isAir()) {
                return false;
            }
        }
        return true;
    }

    public String getLocationString() {
        if (location.getWorld() == null) return "Unknown";
        return String.format("%s at X: %d, Y: %d, Z: %d",
                location.getWorld().getName(),
                location.getBlockX(),
                location.getBlockY(),
                location.getBlockZ());
    }
}
