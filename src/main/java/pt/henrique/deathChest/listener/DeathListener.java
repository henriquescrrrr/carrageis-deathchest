package pt.henrique.deathchest.listener;

import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.chest.DeathChestData;
import pt.henrique.deathchest.chest.DeathChestManager;
import pt.henrique.deathchest.config.ConfigManager;
import pt.henrique.deathchest.hook.BuildersDreamHook;
import pt.henrique.deathchest.i18n.LanguageManager;
import pt.henrique.deathchest.util.ContainerItemUtil;
import pt.henrique.deathchest.util.SafeLocationFinder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class DeathListener implements Listener {

    private final DeathChest plugin;
    private final ConfigManager config;
    private final LanguageManager lang;
    private final DeathChestManager chestManager;
    private final BuildersDreamHook buildersDreamHook;

    public DeathListener(DeathChest plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfigManager();
        this.lang = plugin.getLanguageManager();
        this.chestManager = plugin.getDeathChestManager();
        this.buildersDreamHook = plugin.getBuildersDreamHook();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        Location deathLocation = player.getLocation();

        // Check if player has permission
        if (!player.hasPermission("deathchest.use")) {
            return;
        }

        // Check if world is enabled
        if (!config.isWorldEnabled(deathLocation.getWorld().getName())) {
            return;
        }

        // Check keepInventory. Read BOTH the world gamerule AND the event-level flag
        // (event.getKeepInventory()): another plugin (or a per-player mechanic) can set
        // keepInventory on the event independently of the gamerule. If we ignored the
        // event flag we would copy the player's inventory into the chest while the player
        // ALSO keeps it on respawn -> item duplication.
        @SuppressWarnings("deprecation")
        Boolean gameRuleKeep = deathLocation.getWorld().getGameRuleValue(GameRule.KEEP_INVENTORY);
        boolean keepInventory = (gameRuleKeep != null && gameRuleKeep) || event.getKeepInventory();
        if (keepInventory) {
            if (!config.isCreateWithKeepInventory()) {
                if (config.isDebug()) {
                    plugin.getLogger().info("KeepInventory is enabled, skipping death chest for " + player.getName());
                }
                return;
            }
        }

        // Get dropped items
        List<ItemStack> drops = new ArrayList<>(event.getDrops());

        // Check if there are any items to store
        if (drops.isEmpty()) {
            if (config.isDebug()) {
                plugin.getLogger().info("No drops for " + player.getName() + ", skipping death chest");
            }
            return;
        }

        // Get XP
        int droppedXp = event.getDroppedExp();

        // Create the complete inventory array (41 slots: 0-35 inventory, 36-39 armor, 40 offhand)
        ItemStack[] fullInventory = new ItemStack[41];

        // Clone, never alias. getStorageContents()/getArmorContents() hand back live views of
        // the player's stacks and the chest rows are written on an async task, so a stack kept
        // by reference can still be rewritten after the snapshot — a hand-shulker write-back
        // later in the death flow does exactly that to a container's payload.
        ItemStack[] playerInventory = player.getInventory().getStorageContents();
        for (int i = 0; i < playerInventory.length && i < 36; i++) {
            fullInventory[i] = playerInventory[i] == null ? null : playerInventory[i].clone();
        }

        // Copy armor
        ItemStack[] armor = player.getInventory().getArmorContents();
        for (int i = 0; i < armor.length && i < 4; i++) {
            fullInventory[36 + i] = armor[i] == null ? null : armor[i].clone();
        }

        // Copy offhand
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (offhand.getType().isAir()) {
            fullInventory[40] = null;
        } else {
            fullInventory[40] = offhand.clone();
        }

        // Filter dream items (safety net for BuildersDream).
        // BuildersDream's own listener removes dream items from the drops list,
        // but DeathChest reads armor/offhand directly from player.getInventory()
        // which may still contain them at this point.
        if (buildersDreamHook != null && buildersDreamHook.isAvailable()) {
            for (int i = 0; i < fullInventory.length; i++) {
                ItemStack stored = fullInventory[i];
                if (stored == null) continue;
                if (buildersDreamHook.isDreamItem(stored)) {
                    fullInventory[i] = null;
                    continue;
                }
                // A dream item inside a shulker box, a bundle or a loaded SULFUR_CUBE_BUCKET
                // passes the check above and then outlives the creative service, because a
                // death chest persists across restarts. Only the payload entry is removed;
                // the container and the player's real items stay.
                ContainerItemUtil.stripMatching(stored, buildersDreamHook::isDreamItem);
            }
        }

        // The chest is now the SOLE copy of these items/XP: force the event to actually
        // consume them from the player. Without this, if keepInventory/keepLevel were set
        // (by the gamerule via create-with-keep-inventory, or by another plugin on the
        // event) the player would respawn WITH their inventory/levels AND find a full copy
        // in the death chest -> duplication. Setting these false makes the chest authoritative.
        event.setKeepInventory(false);
        event.setKeepLevel(false);

        // Clear the drops - items will be in the chest
        event.getDrops().clear();
        event.setDroppedExp(0);

        // Create the death chest
        DeathChestData chest = chestManager.createDeathChest(player, fullInventory, droppedXp, deathLocation);

        if (chest == null) {
            // Failed to create chest, drop items at death location or safe location
            Location safeDrop = SafeLocationFinder.findNearestSafeLocation(deathLocation, config.getSafeSearchRadius(), config);
            if (safeDrop == null) {
                safeDrop = deathLocation;
            }

            for (ItemStack item : drops) {
                if (item != null && safeDrop.getWorld() != null) {
                    safeDrop.getWorld().dropItemNaturally(safeDrop, item);
                }
            }

            lang.send(player, "death.placement-failed");
            return;
        }

        // Track killer (if any) for optional access rules
        Player killer = player.getKiller();
        if (killer != null) {
            chest.setKillerUuid(killer.getUniqueId());
        }

        // Send location message
        if (config.isSendLocationOnDeath()) {
            sendLocationMessage(player, chest);
        }

        // Send additional messages based on death type
        if (deathLocation.getY() < config.getVoidYThreshold()) {
            lang.send(player, "death.void-death-relocated");
        } else if (SafeLocationFinder.isInLava(deathLocation)) {
            lang.send(player, "death.lava-death-relocated");
        }
    }

    private void sendLocationMessage(Player player, DeathChestData chest) {
        Location loc = chest.getLocation();
        String worldName = loc.getWorld() != null ? loc.getWorld().getName() : "Unknown";

        lang.send(player, "death.chest-created");

        Map<String, String> placeholders = LanguageManager.placeholders(
                "world", worldName,
                "x", String.valueOf(loc.getBlockX()),
                "y", String.valueOf(loc.getBlockY()),
                "z", String.valueOf(loc.getBlockZ()));

        if (config.isClickableCoordinates()) {
            // Create clickable message
            String command = config.getClickCommand()
                    .replace("{x}", String.valueOf(loc.getBlockX()))
                    .replace("{y}", String.valueOf(loc.getBlockY()))
                    .replace("{z}", String.valueOf(loc.getBlockZ()))
                    .replace("{world}", worldName);

            player.sendMessage(lang.getClickable(player, "death.chest-location-clickable",
                    placeholders, command, "Click to teleport"));
        } else {
            lang.send(player, "death.chest-location", placeholders);
        }
    }
}
