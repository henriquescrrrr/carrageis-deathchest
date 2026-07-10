package pt.henrique.deathchest.hook;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Method;
import java.util.logging.Logger;

/**
 * Reflection-based hook for BuildersDream plugin.
 * Filters dream items so they are never stored in death chests.
 * Returns false for all checks if BuildersDream is not installed.
 */
public class BuildersDreamHook {

    private Object dreamProvider;
    private Method isDreamItemMethod;
    private boolean available;

    public void init(Logger logger) {
        try {
            if (Bukkit.getPluginManager().getPlugin("BuildersDream") == null) {
                available = false;
                logger.info("BuildersDream not found — dream item filtering disabled.");
                return;
            }

            Class<?> apiClass = Class.forName("pt.henrique.buildersdream.api.BuildersDreamApi");
            var reg = Bukkit.getServicesManager().getRegistration(apiClass);

            if (reg != null && reg.getProvider() != null) {
                dreamProvider = reg.getProvider();
                isDreamItemMethod = dreamProvider.getClass().getMethod("isDreamItem", ItemStack.class);
                available = true;
                logger.info("BuildersDream hook enabled — dream items will be filtered from death chests.");
            } else {
                available = false;
                logger.info("BuildersDream API not registered — dream item filtering disabled.");
            }
        } catch (Exception e) {
            available = false;
            logger.info("BuildersDream hook failed — dream item filtering disabled.");
        }
    }

    /**
     * Check if an item is a BuildersDream "dream item" that should not be persisted.
     *
     * @param item the item to check
     * @return true if the item is a dream item, false otherwise or if BuildersDream is unavailable
     */
    public boolean isDreamItem(ItemStack item) {
        if (!available || item == null) return false;
        try {
            Object result = isDreamItemMethod.invoke(dreamProvider, item);
            return result instanceof Boolean && (Boolean) result;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isAvailable() {
        return available;
    }
}

