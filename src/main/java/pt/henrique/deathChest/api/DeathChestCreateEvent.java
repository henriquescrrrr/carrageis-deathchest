package pt.henrique.deathchest.api;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import pt.henrique.deathchest.chest.DeathChestData;

/**
 * Called when a death chest is created.
 */
public class DeathChestCreateEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();
    private final DeathChestData chestData;

    public DeathChestCreateEvent(DeathChestData chestData) {
        this.chestData = chestData;
    }

    public DeathChestData getChestData() {
        return chestData;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}

