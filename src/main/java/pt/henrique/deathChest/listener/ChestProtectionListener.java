package pt.henrique.deathchest.listener;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.chest.DeathChestData;
import pt.henrique.deathchest.chest.DeathChestGui;
import pt.henrique.deathchest.chest.DeathChestManager;
import pt.henrique.deathchest.config.ConfigManager;
import pt.henrique.deathchest.i18n.LanguageManager;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class ChestProtectionListener implements Listener {

    private final DeathChest plugin;
    private final ConfigManager config;
    private final LanguageManager lang;
    private final DeathChestManager chestManager;

    /**
     * Tracks which chest a player currently has open in the virtual GUI.
     */
    private final Map<UUID, UUID> openChestByPlayer = new ConcurrentHashMap<>();

    public ChestProtectionListener(DeathChest plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfigManager();
        this.lang = plugin.getLanguageManager();
        this.chestManager = plugin.getDeathChestManager();
    }

    // =========================================================================
    // Player interact – open virtual GUI with per-chest lock
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) {
            return;
        }

        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.CHEST) {
            return;
        }

        DeathChestData chest = chestManager.getChestByLocation(block.getLocation());
        if (chest == null) {
            return;
        }

        Player player = event.getPlayer();

        // Check if player can access
        if (!canAccess(player, chest)) {
            event.setCancelled(true);
            lang.send(player, "chest.not-owner",
                    LanguageManager.placeholders("owner", chest.getOwnerName()));
            return;
        }

        // Try to occupy the chest (prevents duplication – only one viewer at a time)
        if (!chestManager.tryOccupyChest(chest.getId(), player.getUniqueId())) {
            event.setCancelled(true);
            lang.send(player, "chest.in-use");
            return;
        }

        // Cancel vanilla opening and open our GUI
        event.setCancelled(true);
        openChestByPlayer.put(player.getUniqueId(), chest.getId());
        Inventory gui = DeathChestGui.createInventory(plugin, player, chest);
        player.openInventory(gui);

        // Show protection status to owner
        if (chest.isOwner(player.getUniqueId())) {
            if (chest.isProtected()) {
                lang.send(player, "chest.protection-remaining",
                        LanguageManager.placeholders("time", lang.formatTime(player, chest.getProtectionRemainingSeconds())));
            }
        } else if (player.hasPermission(config.getBypassPermission())) {
            lang.send(player, "admin.bypass-message");
        }
    }

    // =========================================================================
    // Inventory click – with lock validation
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        Inventory top = event.getView().getTopInventory();
        if (!DeathChestGui.isOurGui(top)) {
            return;
        }

        UUID chestId = openChestByPlayer.get(player.getUniqueId());
        DeathChestData chest = chestId != null ? chestManager.getChestById(chestId) : null;
        if (chest == null) {
            event.setCancelled(true);
            return;
        }

        // Verify this player still occupies the chest
        if (!chestManager.isChestOccupiedBy(chestId, player.getUniqueId())) {
            event.setCancelled(true);
            lang.send(player, "chest.in-use");
            player.closeInventory();
            return;
        }

        // Re-verify access
        if (!canAccess(player, chest)) {
            event.setCancelled(true);
            lang.send(player, "chest.not-owner",
                    LanguageManager.placeholders("owner", chest.getOwnerName()));
            player.closeInventory();
            return;
        }

        // Only handle clicks in the top inventory
        if (event.getRawSlot() < 0 || event.getRawSlot() >= top.getSize()) {
            return;
        }

        // XP claim button
        if (event.getRawSlot() == DeathChestGui.SLOT_XP) {
            event.setCancelled(true);

            ItemStack clicked = event.getCurrentItem();
            if (clicked != null && clicked.getType() == Material.EXPERIENCE_BOTTLE) {
                if (chest.isXpClaimed()) {
                    lang.send(player, "chest.xp-already-claimed");
                } else if (chest.getStoredXp() <= 0) {
                    lang.send(player, "chest.no-xp-stored");
                } else {
                    chestManager.claimXp(player, chest);
                    top.setItem(DeathChestGui.SLOT_XP, DeathChestGui.createXpIndicator(plugin, chest, player));
                }
            }
            return;
        }

        // Collect All & Equip button
        if (event.getRawSlot() == DeathChestGui.SLOT_COLLECT_EQUIP) {
            event.setCancelled(true);

            ItemStack clicked = event.getCurrentItem();
            if (DeathChestGui.isCollectEquipButton(plugin, clicked)
                    && chest.isOwner(player.getUniqueId())) {
                collectAllAndEquip(player, chest, top);
            }
            return;
        }
    }

    // =========================================================================
    // Inventory drag – block drags into the XP slot & validate lock
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        Inventory top = event.getView().getTopInventory();
        if (!DeathChestGui.isOurGui(top)) {
            return;
        }

        UUID chestId = openChestByPlayer.get(player.getUniqueId());
        DeathChestData chest = chestId != null ? chestManager.getChestById(chestId) : null;
        if (chest == null) {
            event.setCancelled(true);
            return;
        }

        // Verify this player still occupies the chest
        if (!chestManager.isChestOccupiedBy(chestId, player.getUniqueId())) {
            event.setCancelled(true);
            player.closeInventory();
            return;
        }

        // Block drags that touch the XP indicator slot or Collect All button
        for (int rawSlot : event.getRawSlots()) {
            if (rawSlot == DeathChestGui.SLOT_XP || rawSlot == DeathChestGui.SLOT_COLLECT_EQUIP) {
                event.setCancelled(true);
                return;
            }
        }
    }

    // =========================================================================
    // Inventory close – sync data & release lock
    // =========================================================================

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) {
            return;
        }

        Inventory top = event.getView().getTopInventory();
        if (!DeathChestGui.isOurGui(top)) {
            return;
        }

        UUID chestId = openChestByPlayer.remove(player.getUniqueId());
        if (chestId == null) return;

        DeathChestData chest = chestManager.getChestById(chestId);

        try {
            if (chest != null && canAccess(player, chest)) {
                chestManager.updateChestInventory(chest, top);

                if (chest.isEmpty() && (chest.isXpClaimed() || chest.getStoredXp() <= 0)) {
                    lang.send(player, "chest.chest-empty");
                }
            }
        } finally {
            // ALWAYS release occupancy so another player can open the chest
            chestManager.releaseChest(chestId, player.getUniqueId());
        }
    }

    // =========================================================================
    // Player quit – safety net so occupancy is never stuck
    // =========================================================================

    /**
     * On a hard disconnect the InventoryCloseEvent is not always delivered, which would
     * leave the chest flagged as occupied forever (nobody else could open it until a
     * restart). Release any occupancy the leaving player still holds. This is idempotent
     * with onInventoryClose: if the close already fired, openChestByPlayer is empty here.
     */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID chestId = openChestByPlayer.remove(player.getUniqueId());
        if (chestId != null) {
            chestManager.releaseChest(chestId, player.getUniqueId());
        }
    }

    // =========================================================================
    // Block protection events (unchanged logic)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.CHEST) {
            return;
        }

        DeathChestData chest = chestManager.getChestByLocation(block.getLocation());
        if (chest == null) {
            return;
        }

        Player player = event.getPlayer();

        // Prevent breaking while someone has the chest open
        if (chestManager.isChestOccupied(chest.getId())) {
            event.setCancelled(true);
            lang.send(player, "chest.in-use");
            return;
        }

        if (!config.isPreventBreaking()) {
            // Breaking is allowed for everyone. The physical block is only a marker with an
            // EMPTY vanilla inventory (items are virtual), so letting the block break without
            // removing the DeathChestData would orphan the stored items -> the ChunkListener
            // later deletes them with drop=false (silent item loss / griefing). Always route
            // the break through removeChest(drop=true) so the virtual items actually drop.
            boolean privileged = chest.isOwner(player.getUniqueId())
                    || player.hasPermission(config.getBypassPermission());
            chestManager.removeChest(chest.getId(), true, pt.henrique.deathchest.api.DeathChestRemoveEvent.Reason.BROKEN);
            if (privileged) {
                lang.send(player, "chest.owner-break");
            }
            return;
        }

        if (config.isAllowOwnerBreak() && chest.isOwner(player.getUniqueId())) {
            chestManager.removeChest(chest.getId(), true, pt.henrique.deathchest.api.DeathChestRemoveEvent.Reason.BROKEN);
            lang.send(player, "chest.owner-break");
            return;
        }

        if (player.hasPermission("deathchest.break.others")) {
            chestManager.removeChest(chest.getId(), true, pt.henrique.deathchest.api.DeathChestRemoveEvent.Reason.ADMIN);
            return;
        }

        event.setCancelled(true);
        lang.send(player, "chest.cannot-break");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryMoveItem(InventoryMoveItemEvent event) {
        if (!config.isHopperProof()) {
            return;
        }

        Location sourceLocation = event.getSource().getLocation();
        if (sourceLocation == null) {
            return;
        }

        DeathChestData chest = chestManager.getChestByLocation(sourceLocation);
        if (chest != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEntityExplode(EntityExplodeEvent event) {
        if (!config.isExplosionProof()) {
            return;
        }

        Iterator<Block> iterator = event.blockList().iterator();
        while (iterator.hasNext()) {
            Block block = iterator.next();
            if (block.getType() == Material.CHEST) {
                DeathChestData chest = chestManager.getChestByLocation(block.getLocation());
                if (chest != null) {
                    iterator.remove();
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockExplode(BlockExplodeEvent event) {
        if (!config.isExplosionProof()) {
            return;
        }

        Iterator<Block> iterator = event.blockList().iterator();
        while (iterator.hasNext()) {
            Block block = iterator.next();
            if (block.getType() == Material.CHEST) {
                DeathChestData chest = chestManager.getChestByLocation(block.getLocation());
                if (chest != null) {
                    iterator.remove();
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        if (!config.isPistonProof()) {
            return;
        }

        for (Block block : event.getBlocks()) {
            if (block.getType() == Material.CHEST) {
                DeathChestData chest = chestManager.getChestByLocation(block.getLocation());
                if (chest != null) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        if (!config.isPistonProof()) {
            return;
        }

        for (Block block : event.getBlocks()) {
            if (block.getType() == Material.CHEST) {
                DeathChestData chest = chestManager.getChestByLocation(block.getLocation());
                if (chest != null) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockBurn(BlockBurnEvent event) {
        if (!config.isLavaSafe()) {
            return;
        }

        Block block = event.getBlock();
        if (block.getType() == Material.CHEST) {
            DeathChestData chest = chestManager.getChestByLocation(block.getLocation());
            if (chest != null) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlockFromTo(BlockFromToEvent event) {
        if (!config.isLavaSafe()) {
            return;
        }

        Block toBlock = event.getToBlock();
        if (toBlock.getType() == Material.CHEST) {
            DeathChestData chest = chestManager.getChestByLocation(toBlock.getLocation());
            if (chest != null) {
                event.setCancelled(true);
            }
        }
    }

    // =========================================================================
    // Collect All & Equip
    // =========================================================================

    private void collectAllAndEquip(Player player, DeathChestData chestData, Inventory guiInventory) {
        boolean armorWasOccupied = false;
        PlayerInventory playerInv = player.getInventory();

        // Step 1: Try to equip armor from death chest
        // Slot 36 = boots (ArmorContents index 0)
        ItemStack chestBoots = guiInventory.getItem(36);
        if (chestBoots != null && !chestBoots.getType().isAir()) {
            if (isSlotEmpty(playerInv.getBoots())) {
                playerInv.setBoots(chestBoots);
                guiInventory.setItem(36, null);
            } else {
                armorWasOccupied = true;
            }
        }

        // Slot 37 = leggings (ArmorContents index 1)
        ItemStack chestLeggings = guiInventory.getItem(37);
        if (chestLeggings != null && !chestLeggings.getType().isAir()) {
            if (isSlotEmpty(playerInv.getLeggings())) {
                playerInv.setLeggings(chestLeggings);
                guiInventory.setItem(37, null);
            } else {
                armorWasOccupied = true;
            }
        }

        // Slot 38 = chestplate (ArmorContents index 2)
        ItemStack chestChestplate = guiInventory.getItem(38);
        if (chestChestplate != null && !chestChestplate.getType().isAir()) {
            if (isSlotEmpty(playerInv.getChestplate())) {
                playerInv.setChestplate(chestChestplate);
                guiInventory.setItem(38, null);
            } else {
                armorWasOccupied = true;
            }
        }

        // Slot 39 = helmet (ArmorContents index 3)
        ItemStack chestHelmet = guiInventory.getItem(39);
        if (chestHelmet != null && !chestHelmet.getType().isAir()) {
            if (isSlotEmpty(playerInv.getHelmet())) {
                playerInv.setHelmet(chestHelmet);
                guiInventory.setItem(39, null);
            } else {
                armorWasOccupied = true;
            }
        }

        // Step 2: Try to equip offhand (slot 40)
        ItemStack chestOffhand = guiInventory.getItem(40);
        if (chestOffhand != null && !chestOffhand.getType().isAir()) {
            if (playerInv.getItemInOffHand().getType().isAir()) {
                playerInv.setItemInOffHand(chestOffhand);
                guiInventory.setItem(40, null);
            } else {
                armorWasOccupied = true;
            }
        }

        // Step 3: Collect all remaining items from the chest
        List<ItemStack> toTransfer = new ArrayList<>();
        for (int i = 0; i < DeathChestGui.GUI_SIZE; i++) {
            if (i == DeathChestGui.SLOT_XP || i == DeathChestGui.SLOT_COLLECT_EQUIP) continue;
            ItemStack item = guiInventory.getItem(i);
            if (item == null || item.getType().isAir()) continue;
            if (item.getType() == Material.GRAY_STAINED_GLASS_PANE) continue; // skip fillers
            toTransfer.add(item);
            guiInventory.setItem(i, null);
        }

        boolean hadOverflow = false;
        if (!toTransfer.isEmpty()) {
            HashMap<Integer, ItemStack> overflow = playerInv.addItem(
                    toTransfer.toArray(new ItemStack[0]));
            if (!overflow.isEmpty()) {
                hadOverflow = true;
                // Put overflow items back into the chest
                for (ItemStack item : overflow.values()) {
                    guiInventory.addItem(item);
                }
            }
        }

        // Step 4: Claim XP if available
        if (config.isStoreXp() && !chestData.isXpClaimed() && chestData.getStoredXp() > 0) {
            chestManager.claimXp(player, chestData);
            guiInventory.setItem(DeathChestGui.SLOT_XP,
                    DeathChestGui.createXpIndicator(plugin, chestData, player));
        }

        // Step 5: Sync GUI state to data and check if chest is now empty
        DeathChestGui.syncToData(chestData, guiInventory);

        boolean chestEmpty = chestData.isEmpty()
                && (chestData.isXpClaimed() || chestData.getStoredXp() <= 0);

        if (chestEmpty) {
            // Remove from tracking before closing to prevent onInventoryClose double-processing
            openChestByPlayer.remove(player.getUniqueId());
            chestManager.forceReleaseChest(chestData.getId());
            chestManager.removeChest(chestData.getId(), false,
                    pt.henrique.deathchest.api.DeathChestRemoveEvent.Reason.CLAIMED);
            player.closeInventory();
        } else {
            plugin.getStorageManager().updateChest(chestData);
        }

        // Send appropriate message
        if (hadOverflow) {
            lang.send(player, "chest.collect-partial");
        } else if (chestEmpty) {
            lang.send(player, "chest.chest-empty");
        }

        // Play equip sound
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_DIAMOND, 1.0f, 1.0f);
    }

    private boolean isSlotEmpty(ItemStack item) {
        return item == null || item.getType().isAir();
    }

    // =========================================================================
    // Access check
    // =========================================================================

    private boolean canAccess(Player player, DeathChestData chest) {
        // Owner can always access
        if (chest.isOwner(player.getUniqueId())) {
            return true;
        }

        // Admin bypass
        if (player.hasPermission(config.getBypassPermission())) {
            return true;
        }

        // Immediate public loot (ignores protection)
        if (config.isAllowPublicLoot()) {
            return true;
        }

        // Allow the killer to loot during the protection window
        if (config.isAllowKillerLootDuringProtection() && chest.isProtected()) {
            UUID killerUuid = chest.getKillerUuid();
            if (killerUuid != null && killerUuid.equals(player.getUniqueId())) {
                return true;
            }
        }

        // After protection ends, allow public loot if enabled
        if (!chest.isProtected() && config.isAllowPublicLootAfterExpiry()) {
            return true;
        }

        // If the chest expired and the configured action keeps it public
        if (chest.isExpired() && "KEEP_PUBLIC".equals(config.getExpiryAction())) {
            return true;
        }

        return false;
    }
}
