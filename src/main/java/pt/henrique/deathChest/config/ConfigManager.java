package pt.henrique.deathchest.config;

import org.bukkit.Particle;
import org.bukkit.configuration.file.FileConfiguration;
import pt.henrique.deathchest.DeathChest;

import java.util.List;

public class ConfigManager {

    private final DeathChest plugin;
    private final FileConfiguration config;

    // General
    private final String language;
    private final boolean debug;

    // Worlds
    private final String worldMode;
    private final List<String> worldList;

    // Chest
    private final boolean createWithKeepInventory;
    private final boolean storeXp;
    private final double xpPercentage;
    private final int maxChestsPerPlayer;
    private final boolean overrideOldestOnMax;

    // Placement
    private final int safeSearchRadius;
    private final int voidPlacementRadius;
    private final int voidYThreshold;
    private final boolean waterSurfacePlacement;

    // Protection
    private final int protectionDurationSeconds;
    private final boolean allowPublicLoot;
    private final boolean allowKillerLootDuringProtection;
    private final boolean allowPublicLootAfterExpiry;
    private final int expirySeconds;
    private final String expiryAction;
    private final boolean preventBreaking;
    private final boolean allowOwnerBreak;
    private final boolean explosionProof;
    private final boolean hopperProof;
    private final boolean lavaSafe;
    private final boolean pistonProof;

    // Visuals
    private final boolean hologramEnabled;
    private final List<String> hologramLines;
    private final boolean particlesEnabled;
    private final Particle particleType;
    private final int particleCount;
    private final int particleInterval;

    // Messages
    private final boolean sendLocationOnDeath;
    private final boolean clickableCoordinates;
    private final String clickCommand;

    // Layout
    private final int armorRow;
    private final int armorStartSlot;
    private final int offhandSlot;
    private final int inventoryStartSlot;
    private final int hotbarStartSlot;
    private final int xpIndicatorSlot;

    // Admin
    private final String bypassPermission;
    private final String adminPermission;
    private final boolean logCreations;
    private final boolean logClaims;


    public ConfigManager(DeathChest plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfig();

        // General
        this.language = config.getString("general.language", "pt_PT");
        this.debug = config.getBoolean("general.debug", false);

        // Worlds
        this.worldMode = config.getString("worlds.mode", "blacklist");
        this.worldList = config.getStringList("worlds.list");

        // Chest
        this.createWithKeepInventory = config.getBoolean("chest.create-with-keep-inventory", false);
        this.storeXp = config.getBoolean("chest.store-xp", true);
        this.xpPercentage = config.getDouble("chest.xp-percentage", 1.0);
        this.maxChestsPerPlayer = config.getInt("chest.max-chests-per-player", 5);
        this.overrideOldestOnMax = config.getBoolean("chest.override-oldest-on-max", true);

        // Placement
        this.safeSearchRadius = config.getInt("placement.safe-search-radius", 10);
        this.voidPlacementRadius = config.getInt("placement.void-placement-radius", 16);
        this.voidYThreshold = config.getInt("placement.void-y-threshold", -64);
        this.waterSurfacePlacement = config.getBoolean("placement.water-surface-placement", true);

        // Protection
        this.protectionDurationSeconds = config.getInt("protection.duration-seconds", 300);
        this.allowPublicLoot = config.getBoolean("protection.allow-public-loot", false);
        this.allowKillerLootDuringProtection = config.getBoolean("protection.allow-killer-loot-during-protection", false);
        this.allowPublicLootAfterExpiry = config.getBoolean("protection.allow-public-loot-after-expiry", true);
        this.expirySeconds = config.getInt("protection.expiry-seconds", 3600);
        this.expiryAction = config.getString("protection.expiry-action", "DROP_ITEMS");
        this.preventBreaking = config.getBoolean("protection.prevent-breaking", true);
        this.allowOwnerBreak = config.getBoolean("protection.allow-owner-break", true);
        this.explosionProof = config.getBoolean("protection.explosion-proof", true);
        this.hopperProof = config.getBoolean("protection.hopper-proof", true);
        this.lavaSafe = config.getBoolean("protection.lava-safe", true);
        this.pistonProof = config.getBoolean("protection.piston-proof", true);

        // Visuals
        this.hologramEnabled = config.getBoolean("visuals.hologram-enabled", true);
        this.hologramLines = config.getStringList("visuals.hologram-lines");
        this.particlesEnabled = config.getBoolean("visuals.particles-enabled", true);
        this.particleType = parseParticle(config.getString("visuals.particle-type", "SOUL_FIRE_FLAME"));
        this.particleCount = config.getInt("visuals.particle-count", 5);
        this.particleInterval = config.getInt("visuals.particle-interval", 40);

        // Messages
        this.sendLocationOnDeath = config.getBoolean("messages.send-location-on-death", true);
        this.clickableCoordinates = config.getBoolean("messages.clickable-coordinates", true);
        this.clickCommand = config.getString("messages.click-command", "/tp {x} {y} {z}");

        // Layout
        this.armorRow = config.getInt("layout.armor-row", 0);
        this.armorStartSlot = config.getInt("layout.armor-start-slot", 0);
        this.offhandSlot = config.getInt("layout.offhand-slot", 4);
        this.inventoryStartSlot = config.getInt("layout.inventory-start-slot", 9);
        this.hotbarStartSlot = config.getInt("layout.hotbar-start-slot", 45);
        this.xpIndicatorSlot = config.getInt("layout.xp-indicator-slot", 8);

        // Admin
        this.bypassPermission = config.getString("admin.bypass-permission", "deathchest.bypass");
        this.adminPermission = config.getString("admin.admin-permission", "deathchest.admin");
        this.logCreations = config.getBoolean("admin.log-creations", true);
        this.logClaims = config.getBoolean("admin.log-claims", true);
    }

    private Particle parseParticle(String name) {
        try {
            return Particle.valueOf(name.toUpperCase());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid particle type: " + name + ", using SOUL_FIRE_FLAME");
            return Particle.SOUL_FIRE_FLAME;
        }
    }

    public boolean isWorldEnabled(String worldName) {
        if (worldMode.equalsIgnoreCase("whitelist")) {
            return worldList.contains(worldName);
        } else {
            return !worldList.contains(worldName);
        }
    }

    // Getters
    public String getLanguage() { return language; }
    public boolean isDebug() { return debug; }
    public String getWorldMode() { return worldMode; }
    public List<String> getWorldList() { return worldList; }
    public boolean isCreateWithKeepInventory() { return createWithKeepInventory; }
    public boolean isStoreXp() { return storeXp; }
    public double getXpPercentage() { return xpPercentage; }
    public int getMaxChestsPerPlayer() { return maxChestsPerPlayer; }
    public boolean isOverrideOldestOnMax() { return overrideOldestOnMax; }
    public int getSafeSearchRadius() { return safeSearchRadius; }
    public int getVoidPlacementRadius() { return voidPlacementRadius; }
    public int getVoidYThreshold() { return voidYThreshold; }
    public boolean isWaterSurfacePlacement() { return waterSurfacePlacement; }
    public int getProtectionDurationSeconds() { return protectionDurationSeconds; }
    public boolean isAllowPublicLoot() { return allowPublicLoot; }
    public boolean isAllowKillerLootDuringProtection() { return allowKillerLootDuringProtection; }
    public boolean isAllowPublicLootAfterExpiry() { return allowPublicLootAfterExpiry; }
    public int getExpirySeconds() { return expirySeconds; }
    public String getExpiryAction() { return expiryAction; }
    public boolean isPreventBreaking() { return preventBreaking; }
    public boolean isAllowOwnerBreak() { return allowOwnerBreak; }
    public boolean isExplosionProof() { return explosionProof; }
    public boolean isHopperProof() { return hopperProof; }
    public boolean isLavaSafe() { return lavaSafe; }
    public boolean isPistonProof() { return pistonProof; }
    public boolean isHologramEnabled() { return hologramEnabled; }
    public List<String> getHologramLines() { return hologramLines; }
    public boolean isParticlesEnabled() { return particlesEnabled; }
    public Particle getParticleType() { return particleType; }
    public int getParticleCount() { return particleCount; }
    public int getParticleInterval() { return particleInterval; }
    public boolean isSendLocationOnDeath() { return sendLocationOnDeath; }
    public boolean isClickableCoordinates() { return clickableCoordinates; }
    public String getClickCommand() { return clickCommand; }
    public int getArmorRow() { return armorRow; }
    public int getArmorStartSlot() { return armorStartSlot; }
    public int getOffhandSlot() { return offhandSlot; }
    public int getInventoryStartSlot() { return inventoryStartSlot; }
    public int getHotbarStartSlot() { return hotbarStartSlot; }
    public int getXpIndicatorSlot() { return xpIndicatorSlot; }
    public String getBypassPermission() { return bypassPermission; }
    public String getAdminPermission() { return adminPermission; }
    public boolean isLogCreations() { return logCreations; }
    public boolean isLogClaims() { return logClaims; }
}
