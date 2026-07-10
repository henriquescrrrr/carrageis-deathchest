# DeathChest Plugin

A professional Death Chests plugin for Paper/Purpur 1.21.1 using Java 21.

## Features

### Core Functionality
- **Automatic Chest Creation**: When a player dies, a chest is automatically spawned containing all their items
- **Item Preservation**: Maintains inventory slot order, including armor, offhand, and hotbar items
- **XP Storage**: Stores the player's XP in the chest with configurable percentage
- **XP Claiming**: Click the XP bottle in the chest to reclaim your experience
- **Anti-Duplication**: Per-chest locking prevents item duplication from concurrent access

### Safe Placement
- **Void Death Protection**: If a player dies in the void, the chest is placed at their last known safe location
- **Lava/Fire Avoidance**: Chests are placed at safe locations away from lava and fire
- **Smart Placement Algorithm**: Uses BFS search to find the nearest valid chest location
- **Water Surface Placement**: For water deaths, places chest on the water surface

### Protection & Loot Access System
- **Owner-Only Access**: Only the chest owner can access it during the protection period
- **Killer Loot Access**: Optionally allow the player who killed the owner to loot the chest during protection (`allow-killer-loot-during-protection`)
- **Public Loot After Protection**: Optionally allow anyone to loot after protection expires (`allow-public-loot-after-expiry`)
- **Immediate Public Loot**: Optionally allow anyone to loot immediately (`allow-public-loot`)
- **Explosion Proof**: Chests cannot be destroyed by explosions
- **Hopper Proof**: Items cannot be extracted via hoppers
- **Fire/Lava Safe**: Chests cannot be destroyed by fire or lava
- **Piston Proof**: Chests cannot be moved by pistons
- **Break Protection**: Configurable chest breaking rules

### Loot Access Configuration Examples

**PvP Server (recommended)**:
```yaml
protection:
  allow-public-loot: false
  allow-killer-loot-during-protection: true
  allow-public-loot-after-expiry: true
```
Result: During protection → owner + killer can access. After protection → everyone can access.

**Strict Owner-Only**:
```yaml
protection:
  allow-public-loot: false
  allow-killer-loot-during-protection: false
  allow-public-loot-after-expiry: false
```
Result: Only the owner (and admins) can ever open the chest.

**Free-for-All**:
```yaml
protection:
  allow-public-loot: true
```
Result: Anyone can loot any death chest at any time.

### Visual Features
- **Floating Hologram**: Displays player name and item count above the chest
- **Hologram Cleanup**: Automatic orphan hologram removal on startup
- **Admin Cleanup Command**: `/deathchest cleanholograms` removes orphan or all holograms
- **Particle Effects**: Configurable particle effects around the chest
- **Clickable Coordinates**: Death location message with clickable teleport

### API & Integration
- **DeathChestAPI**: Programmatic access to chest data for other plugins
- **Custom Events**: `DeathChestCreateEvent` and `DeathChestRemoveEvent` for plugin integration
- **Designed for tphandler**: Exposes location data and events so your teleport plugin can read coordinates and handle teleportation itself

### Persistence
- **SQLite Storage**: All chests are persisted to a SQLite database
- **Server Restart Safe**: Chests survive server restarts
- **Hologram Reconciliation**: On startup, orphan holograms are automatically cleaned up
- **Chunk Loading**: Handles chunk load/unload gracefully

## Commands

| Command | Description | Permission |
|---------|-------------|------------|
| `/deathchest list` | List your death chests | `deathchest.use` |
| `/deathchest list <player>` | List another player's chests | `deathchest.admin` |
| `/deathchest locate` | Find your nearest death chest | `deathchest.locate` |
| `/deathchest remove <x> <y> <z> [world]` | Remove a death chest | `deathchest.admin` |
| `/deathchest cleanholograms` | Remove orphan holograms | `deathchest.admin.clean` |
| `/deathchest cleanholograms --all` | Remove ALL plugin holograms | `deathchest.admin.clean` |
| `/deathchest reload` | Reload the configuration | `deathchest.admin` |

**Aliases**: `/dc`, `/dchest`

## Permissions

| Permission | Description | Default |
|------------|-------------|---------|
| `deathchest.use` | Create death chests on death | `true` |
| `deathchest.locate` | Use the locate command | `true` |
| `deathchest.admin` | Admin commands (reload, remove, list others) | `op` |
| `deathchest.admin.clean` | Clean orphan holograms | `op` |
| `deathchest.bypass` | Bypass chest protection | `op` |
| `deathchest.break.others` | Break other players' death chests | `op` |

## Configuration

The plugin uses `config.yml` for all settings. Key options include:

### General
```yaml
general:
  language: en_US  # Language file to use (en_US, pt_PT, fr_FR)
  debug: false     # Enable debug logging
```

### World Settings
```yaml
worlds:
  mode: blacklist  # whitelist or blacklist
  list:
    - world_example_disabled
```

### Chest Settings
```yaml
chest:
  store-xp: true
  xp-percentage: 1.0  # 100% of XP stored
  max-chests-per-player: 5
```

### Protection & Loot Access Settings
```yaml
protection:
  duration-seconds: 300  # 5 minutes protection

  # === Loot Access Rules ===
  # allow-public-loot: Anyone can loot immediately (ignores protection entirely)
  allow-public-loot: false

  # allow-killer-loot-during-protection: The killer can open the victim's chest
  # while protection is still active. Does NOT affect access after protection.
  allow-killer-loot-during-protection: false

  # allow-public-loot-after-expiry: Once protection timer ends, anyone can loot.
  # Most common PvP setup: false / true / true
  allow-public-loot-after-expiry: true

  expiry-seconds: 3600   # 1 hour until expiry
  expiry-action: DROP_ITEMS

  explosion-proof: true
  hopper-proof: true
  lava-safe: true
```

### Visual Settings
```yaml
visuals:
  hologram-enabled: true
  particles-enabled: true
  particle-type: SOUL_FIRE_FLAME
```

## Chest Layout

Items are organized in the chest as follows:

| Slots | Contents |
|-------|----------|
| 0-35 | Main inventory |
| 36-39 | Armor (boots, leggings, chestplate, helmet) |
| 40 | Offhand item |
| 44 | XP Indicator (Click to claim) |

## API Usage (for other plugins like tphandler)

This plugin does **not** handle teleportation itself. Instead, it exposes a public API so that your other plugin (e.g. tphandler) can read death chest coordinates and handle teleportation on its own.

### Getting the API

```java
DeathChest plugin = (DeathChest) Bukkit.getPluginManager().getPlugin("DeathChest");
DeathChestAPI api = plugin.getApi();
```

### Available Methods

```java
UUID playerUuid = player.getUniqueId();

// Get location of the newest chest
Optional<Location> newest = api.getDeathChestLocation(playerUuid);

// Get all chest locations
List<Location> locations = api.getDeathChestLocations(playerUuid);

// List all chest data objects (includes ID, owner, location, items, XP, timestamps)
List<DeathChestData> chests = api.listDeathChests(playerUuid);

// Get a specific chest by its unique ID
Optional<DeathChestData> chest = api.getDeathChestById(chestId);

// Check if a specific chest is still valid (exists and not expired)
boolean valid = api.isChestValid(chestId);

// Check if a chest has expired
boolean expired = api.isChestExpired(chestId);

// Check if a chest exists at all (even if expired)
boolean exists = api.chestExists(chestId);

// Get all active chests (all players)
Collection<DeathChestData> all = api.getAllDeathChests();
```

### Listening for Events

```java
@EventHandler
public void onChestCreate(DeathChestCreateEvent event) {
    DeathChestData chest = event.getChestData();
    Location loc = chest.getLocation();
    UUID owner = chest.getOwnerUuid();
    // Your tphandler can now register this location for teleport
}

@EventHandler
public void onChestRemove(DeathChestRemoveEvent event) {
    UUID chestId = event.getChestId();
    UUID owner = event.getOwnerUuid();
    Location loc = event.getLocation();
    DeathChestRemoveEvent.Reason reason = event.getReason();
    // Reasons: CLAIMED, EXPIRED, BROKEN, ADMIN, MAX_CHESTS_OVERRIDE
    // Your tphandler can now unregister this location
}
```

### Example: tphandler integration

In your tphandler plugin, you could do something like:

```java
// In tphandler's teleport command handler:
DeathChest dcPlugin = (DeathChest) Bukkit.getPluginManager().getPlugin("DeathChest");
if (dcPlugin != null) {
    DeathChestAPI api = dcPlugin.getApi();
    Optional<Location> chestLoc = api.getDeathChestLocation(player.getUniqueId());
    if (chestLoc.isPresent()) {
        // Handle economy check, cooldown, safe location, teleport, etc.
        player.teleport(chestLoc.get().clone().add(0.5, 1, 0.5));
    }
}
```

## Admin: Cleaning Holograms

If floating text/holograms become orphaned (e.g., due to a crash), you can clean them up:

```
/deathchest cleanholograms          # Remove only orphans
/deathchest cleanholograms --all    # Remove ALL plugin holograms (nuclear option)
```

The plugin also automatically cleans orphan holograms on startup.

## Localization

The plugin supports multiple languages via YAML files in the `lang/` folder:

- `lang/en_US.yml` - English (default)
- `lang/pt_PT.yml` - Portuguese
- `lang/fr_FR.yml` - French

To add a new language, copy an existing file and translate the messages.

## Installation

1. Download the latest JAR from releases
2. Place in your server's `plugins/` folder
3. Restart the server
4. Configure `config.yml` as needed
5. Use `/deathchest reload` to apply changes

## Building from Source

Requirements:
- Java 21+
- Maven 3.6+

```bash
mvn clean package
```

The compiled JAR will be in `target/DeathChest-1.0.0.jar`

## Technical Details

### Dependencies
- Paper API 1.21.1
- SQLite JDBC (shaded)

### Anti-Duplication System
The plugin uses a per-chest `ReentrantLock` to ensure only one player can actively withdraw items at a time:
- When a player opens a death chest, the lock is acquired via `tryLock()`
- If another player tries to open the same chest, they receive a "chest in use" message
- The lock is **always** released in the `InventoryCloseEvent` handler (in a `finally` block)
- All inventory click/drag events validate the lock is still held before allowing modifications
- No deadlocks are possible because locks are always released on inventory close

### Hologram Lifecycle
- Holograms are created when a chest is placed
- Holograms are removed when a chest is removed (claimed, expired, broken)
- On server shutdown, all holograms are removed
- On server startup, holograms are recreated for persisted chests, and orphans are cleaned up
- All plugin-created armor stands are tagged with `DeathChest_Hologram` for reliable identification

### Storage
- Uses SQLite database (`plugins/DeathChest/deathchests.db`)
- Async save/load operations
- Item serialization via Bukkit's built-in serialization

### Performance
- Efficient chunk-aware tracking
- Throttled player location tracking
- Concurrent data structures for thread safety
- Per-chest locking (not global) for minimal contention

## Troubleshooting

### Chest not created
- Check if the world is enabled in config
- Verify player has `deathchest.use` permission
- Check if keepInventory is enabled

### Items missing
- Check the console for storage errors
- Verify the database file is writable

### Hologram not showing
- Ensure `visuals.hologram-enabled: true`
- Check for armor stand conflicts
- Run `/deathchest cleanholograms` to clean up orphans

### Floating text won't disappear
- Run `/deathchest cleanholograms --all` to remove all plugin holograms
- The plugin now automatically cleans orphans on startup

## License

This project is provided as-is for educational and server use.

## Support

For issues or feature requests, please open an issue on GitHub.
