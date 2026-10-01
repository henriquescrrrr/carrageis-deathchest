package pt.henrique.deathchest.chest;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.config.ConfigManager;
import pt.henrique.deathchest.i18n.LanguageManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Virtual 5-row GUI (45 slots) for a death chest.
 *
 * Physical block: always a single chest.
 * Storage: persisted in DeathChestData.items as 45 slots.
 *
 * Layout (slots 0-44):
 * - 0..35: main inventory (player slots 0..35, preserved)
 * - 36..39: armor (boots, leggings, chestplate, helmet) (matches PlayerInventory#getArmorContents order)
 * - 40: offhand
 * - 41: reserved (currently unused)
 * - 42: reserved (currently unused)
 * - 43: "Collect All & Equip" button (owner only)
 * - 44: XP claim button (Experience Bottle)
 */
public final class DeathChestGui {

    public static final int GUI_SIZE = 45;
    public static final int SLOT_COLLECT_EQUIP = 43;
    public static final int SLOT_XP = 44;

    private DeathChestGui() {}

    public static Inventory createInventory(DeathChest plugin, Player viewer, DeathChestData chestData) {
        LanguageManager lang = plugin.getLanguageManager();

        String titleRaw = lang.getRaw(viewer, "gui.title",
                LanguageManager.placeholders("player", chestData.getOwnerName()));
        Component title = LegacyComponentSerializer.legacyAmpersand().deserialize(titleRaw);

        Inventory inv = Bukkit.createInventory(viewer, GUI_SIZE, title);

        // Fill from stored items
        ItemStack[] stored = normalizeToGuiSize(chestData.getItems());
        for (int i = 0; i < GUI_SIZE; i++) {
            inv.setItem(i, stored[i]);
        }

        // Place/refresh XP indicator
        inv.setItem(SLOT_XP, createXpIndicator(plugin, chestData, viewer));

        // Place "Collect All & Equip" button for the owner only
        if (chestData.isOwner(viewer.getUniqueId())) {
            inv.setItem(SLOT_COLLECT_EQUIP, createCollectEquipButton(plugin, viewer));
        }

        return inv;
    }

    /**
     * Chest data must own its stacks: {@code getItem} returns a live view of the GUI
     * inventory and the rows are written on an async task, so an un-cloned stack could
     * still change between the sync and the write.
     */
    public static void syncToData(DeathChestData chestData, Inventory guiInventory) {
        ItemStack[] items = new ItemStack[GUI_SIZE];
        for (int i = 0; i < GUI_SIZE; i++) {
            if (i == SLOT_XP || i == SLOT_COLLECT_EQUIP) {
                items[i] = null; // Never persist GUI buttons
                continue;
            }
            ItemStack item = guiInventory.getItem(i);
            items[i] = item == null ? null : item.clone();
        }
        chestData.setItems(items);
    }

    public static boolean isOurGui(Inventory inventory) {
        return inventory != null && inventory.getSize() == GUI_SIZE;
    }

    /**
     * Create the XP indicator item for the given viewer (per-player locale).
     */
    public static ItemStack createXpIndicator(DeathChest plugin, DeathChestData chestData, Player viewer) {
        ConfigManager config = plugin.getConfigManager();
        LanguageManager lang = plugin.getLanguageManager();

        if (!config.isStoreXp()) {
            return new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        }

        if (chestData.getStoredXp() <= 0) {
            ItemStack pane = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
            ItemMeta meta = pane.getItemMeta();
            if (meta != null) {
                String name = viewer != null ? lang.getRaw(viewer, "gui.xp-none-name") : lang.getRaw("gui.xp-none-name");
                meta.displayName(LegacyComponentSerializer.legacyAmpersand().deserialize(name));
                pane.setItemMeta(meta);
            }
            return pane;
        }

        ItemStack xpBottle = new ItemStack(Material.EXPERIENCE_BOTTLE);
        ItemMeta meta = xpBottle.getItemMeta();
        if (meta != null) {
            if (chestData.isXpClaimed()) {
                String name = viewer != null ? lang.getRaw(viewer, "gui.xp-bottle-claimed-name") : lang.getRaw("gui.xp-bottle-claimed-name");
                meta.displayName(LegacyComponentSerializer.legacyAmpersand().deserialize(name));
                List<Component> lore = new ArrayList<>();
                List<String> loreLines = viewer != null ? lang.getList(viewer, "gui.xp-bottle-claimed-lore") : lang.getList("gui.xp-bottle-claimed-lore");
                for (String line : loreLines) {
                    lore.add(LegacyComponentSerializer.legacyAmpersand().deserialize(line));
                }
                meta.lore(lore);
            } else {
                String name = viewer != null ? lang.getRaw(viewer, "gui.xp-bottle-name") : lang.getRaw("gui.xp-bottle-name");
                meta.displayName(LegacyComponentSerializer.legacyAmpersand().deserialize(name));
                List<Component> lore = new ArrayList<>();
                var placeholders = LanguageManager.placeholders("xp", String.valueOf(chestData.getStoredXp()));
                List<String> loreLines = viewer != null ? lang.getList(viewer, "gui.xp-bottle-lore", placeholders) : lang.getList("gui.xp-bottle-lore", placeholders);
                for (String line : loreLines) {
                    lore.add(LegacyComponentSerializer.legacyAmpersand().deserialize(line));
                }
                meta.lore(lore);
            }
            xpBottle.setItemMeta(meta);
        }
        return xpBottle;
    }

    /**
     * Backward-compatible overload (uses global locale).
     */
    public static ItemStack createXpIndicator(DeathChest plugin, DeathChestData chestData) {
        return createXpIndicator(plugin, chestData, null);
    }

    /**
     * Create the "Collect All & Equip" button for the given viewer.
     */
    public static ItemStack createCollectEquipButton(DeathChest plugin, Player viewer) {
        LanguageManager lang = plugin.getLanguageManager();
        LegacyComponentSerializer serializer = LegacyComponentSerializer.legacyAmpersand();

        ItemStack button = new ItemStack(Material.ENDER_CHEST);
        ItemMeta meta = button.getItemMeta();
        if (meta != null) {
            String name = viewer != null
                    ? lang.getRaw(viewer, "gui.collect-all-name")
                    : lang.getRaw("gui.collect-all-name");
            meta.displayName(serializer.deserialize(name));

            List<Component> lore = new ArrayList<>();
            List<String> loreLines = viewer != null
                    ? lang.getList(viewer, "gui.collect-all-lore")
                    : lang.getList("gui.collect-all-lore");
            for (String line : loreLines) {
                lore.add(serializer.deserialize(line));
            }
            meta.lore(lore);

            meta.getPersistentDataContainer().set(
                    new NamespacedKey(plugin, "collect_all_button"),
                    PersistentDataType.BYTE, (byte) 1);

            button.setItemMeta(meta);
        }
        return button;
    }

    /**
     * Check whether an ItemStack is the "Collect All & Equip" GUI button.
     */
    public static boolean isCollectEquipButton(DeathChest plugin, ItemStack item) {
        if (item == null || item.getType() != Material.ENDER_CHEST) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;
        return meta.getPersistentDataContainer().has(
                new NamespacedKey(plugin, "collect_all_button"), PersistentDataType.BYTE);
    }

    public static ItemStack[] normalizeToGuiSize(ItemStack[] items) {
        ItemStack[] out = new ItemStack[GUI_SIZE];
        if (items == null) return out;

        // New format expected (45)
        if (items.length == GUI_SIZE) {
            System.arraycopy(items, 0, out, 0, GUI_SIZE);
            return out;
        }

        // Legacy format: 41 (36 inv + 4 armor + offhand)
        if (items.length >= 41) {
            // 0..35 main
            System.arraycopy(items, 0, out, 0, 36);
            // armor 36..39
            System.arraycopy(items, 36, out, 36, 4);
            // offhand 40
            out[40] = items[40];
            return out;
        }

        // Fallback: copy as much as fits
        System.arraycopy(items, 0, out, 0, Math.min(items.length, GUI_SIZE));
        return out;
    }

    /**
     * Backwards-compatible alias for older internal naming.
     */
    public static ItemStack[] normalizeToGuiSizeLegacy(ItemStack[] items) {
        return normalizeToGuiSize(items);
    }
}
