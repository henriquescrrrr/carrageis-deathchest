package pt.henrique.deathchest.api;

import org.bukkit.Location;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * Called when a death chest is removed (claimed, expired, broken, etc.).
 */
public class DeathChestRemoveEvent extends Event {

    public enum Reason {
        CLAIMED,
        EXPIRED,
        BROKEN,
        ADMIN,
        MAX_CHESTS_OVERRIDE
    }

    private static final HandlerList HANDLERS = new HandlerList();
    private final UUID chestId;
    private final UUID ownerUuid;
    private final Location location;
    private final Reason reason;

    public DeathChestRemoveEvent(UUID chestId, UUID ownerUuid, Location location, Reason reason) {
        this.chestId = chestId;
        this.ownerUuid = ownerUuid;
        this.location = location;
        this.reason = reason;
    }

    public UUID getChestId() {
        return chestId;
    }

    public UUID getOwnerUuid() {
        return ownerUuid;
    }

    public Location getLocation() {
        return location;
    }

    public Reason getReason() {
        return reason;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}

