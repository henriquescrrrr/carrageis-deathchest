package pt.henrique.deathchest.storage;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.chest.DeathChestData;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.sql.*;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

public class SQLiteStorage implements StorageManager {

    private final DeathChest plugin;
    private Connection connection;
    private final String databasePath;

    public SQLiteStorage(DeathChest plugin) {
        this.plugin = plugin;
        this.databasePath = new File(plugin.getDataFolder(), "deathchests.db").getAbsolutePath();
    }

    @Override
    public boolean initialize() {
        try {
            Class.forName("org.sqlite.JDBC");
            connection = DriverManager.getConnection("jdbc:sqlite:" + databasePath);
            createTables();
            return true;
        } catch (ClassNotFoundException | SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to initialize SQLite database", e);
            return false;
        }
    }

    private void createTables() throws SQLException {
        String sql = """
            CREATE TABLE IF NOT EXISTS death_chests (
                id TEXT PRIMARY KEY,
                owner_uuid TEXT NOT NULL,
                owner_name TEXT NOT NULL,
                killer_uuid TEXT,
                world TEXT NOT NULL,
                x INTEGER NOT NULL,
                y INTEGER NOT NULL,
                z INTEGER NOT NULL,
                is_double_chest INTEGER NOT NULL DEFAULT 0,
                second_x INTEGER,
                second_y INTEGER,
                second_z INTEGER,
                items TEXT NOT NULL,
                stored_xp INTEGER NOT NULL DEFAULT 0,
                xp_claimed INTEGER NOT NULL DEFAULT 0,
                creation_time INTEGER NOT NULL,
                protection_end_time INTEGER NOT NULL,
                expiry_time INTEGER NOT NULL,
                is_expired INTEGER NOT NULL DEFAULT 0
            )
            """;

        try (Statement stmt = connection.createStatement()) {
            stmt.execute(sql);
        }

        // Lightweight migration for older installs: add killer_uuid column if missing
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("ALTER TABLE death_chests ADD COLUMN killer_uuid TEXT");
        } catch (SQLException ignored) {
            // Column already exists
        }

        // Create index for faster player lookups
        String indexSql = "CREATE INDEX IF NOT EXISTS idx_owner_uuid ON death_chests(owner_uuid)";
        try (Statement stmt = connection.createStatement()) {
            stmt.execute(indexSql);
        }
    }

    @Override
    public void shutdown() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.WARNING, "Error closing database connection", e);
            }
        }
    }

    @Override
    public void saveChest(DeathChestData chest) {
        String sql = """
            INSERT OR REPLACE INTO death_chests 
            (id, owner_uuid, owner_name, killer_uuid, world, x, y, z, is_double_chest, second_x, second_y, second_z,
             items, stored_xp, xp_claimed, creation_time, protection_end_time, expiry_time, is_expired)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                Location loc = chest.getLocation();
                Location secondLoc = chest.getSecondChestLocation();

                stmt.setString(1, chest.getId().toString());
                stmt.setString(2, chest.getOwnerUuid().toString());
                stmt.setString(3, chest.getOwnerName());
                if (chest.getKillerUuid() != null) {
                    stmt.setString(4, chest.getKillerUuid().toString());
                } else {
                    stmt.setNull(4, Types.VARCHAR);
                }
                stmt.setString(5, loc.getWorld().getName());
                stmt.setInt(6, loc.getBlockX());
                stmt.setInt(7, loc.getBlockY());
                stmt.setInt(8, loc.getBlockZ());
                stmt.setInt(9, chest.isDoubleChest() ? 1 : 0);

                if (secondLoc != null) {
                    stmt.setInt(10, secondLoc.getBlockX());
                    stmt.setInt(11, secondLoc.getBlockY());
                    stmt.setInt(12, secondLoc.getBlockZ());
                } else {
                    stmt.setNull(10, Types.INTEGER);
                    stmt.setNull(11, Types.INTEGER);
                    stmt.setNull(12, Types.INTEGER);
                }

                stmt.setString(13, serializeItems(chest.getItems()));
                stmt.setInt(14, chest.getStoredXp());
                stmt.setInt(15, chest.isXpClaimed() ? 1 : 0);
                stmt.setLong(16, chest.getCreationTime());
                stmt.setLong(17, chest.getProtectionEndTime());
                stmt.setLong(18, chest.getExpiryTime());
                stmt.setInt(19, chest.isExpired() ? 1 : 0);

                stmt.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to save death chest", e);
            }
        });
    }

    @Override
    public void deleteChest(UUID chestId) {
        String sql = "DELETE FROM death_chests WHERE id = ?";

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                stmt.setString(1, chestId.toString());
                stmt.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to delete death chest", e);
            }
        });
    }

    @Override
    public List<DeathChestData> loadAllChests() {
        List<DeathChestData> chests = new ArrayList<>();
        String sql = "SELECT * FROM death_chests";

        try (Statement stmt = connection.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            while (rs.next()) {
                DeathChestData chest = parseChestFromResultSet(rs);
                if (chest != null) {
                    chests.add(chest);
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load death chests", e);
        }

        return chests;
    }

    @Override
    public List<DeathChestData> loadChestsForPlayer(UUID playerUuid) {
        List<DeathChestData> chests = new ArrayList<>();
        String sql = "SELECT * FROM death_chests WHERE owner_uuid = ?";

        try (PreparedStatement stmt = connection.prepareStatement(sql)) {
            stmt.setString(1, playerUuid.toString());

            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    DeathChestData chest = parseChestFromResultSet(rs);
                    if (chest != null) {
                        chests.add(chest);
                    }
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load player's death chests", e);
        }

        return chests;
    }

    @Override
    public void updateChest(DeathChestData chest) {
        saveChest(chest); // SQLite uses INSERT OR REPLACE
    }

    @Override
    public boolean isAvailable() {
        try {
            return connection != null && !connection.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    private DeathChestData parseChestFromResultSet(ResultSet rs) throws SQLException {
        String worldName = rs.getString("world");
        World world = Bukkit.getWorld(worldName);

        if (world == null) {
            plugin.getLogger().warning("World '" + worldName + "' not found, skipping chest");
            return null;
        }

        UUID id = UUID.fromString(rs.getString("id"));
        UUID ownerUuid = UUID.fromString(rs.getString("owner_uuid"));
        String ownerName = rs.getString("owner_name");

        Location location = new Location(world, rs.getInt("x"), rs.getInt("y"), rs.getInt("z"));

        boolean isDoubleChest = rs.getInt("is_double_chest") == 1;
        Location secondLocation = null;
        if (isDoubleChest) {
            Integer secondX = rs.getObject("second_x", Integer.class);
            Integer secondY = rs.getObject("second_y", Integer.class);
            Integer secondZ = rs.getObject("second_z", Integer.class);
            if (secondX != null && secondY != null && secondZ != null) {
                secondLocation = new Location(world, secondX, secondY, secondZ);
            }
        }

        ItemStack[] items = deserializeItems(rs.getString("items"));
        int storedXp = rs.getInt("stored_xp");
        boolean xpClaimed = rs.getInt("xp_claimed") == 1;
        long creationTime = rs.getLong("creation_time");
        long protectionEndTime = rs.getLong("protection_end_time");
        long expiryTime = rs.getLong("expiry_time");
        boolean isExpired = rs.getInt("is_expired") == 1;

        DeathChestData chest = new DeathChestData(id, ownerUuid, ownerName, location, items, storedXp);
        chest.setDoubleChest(isDoubleChest);
        chest.setSecondChestLocation(secondLocation);
        chest.setXpClaimed(xpClaimed);
        chest.setCreationTime(creationTime);
        chest.setProtectionEndTime(protectionEndTime);
        chest.setExpiryTime(expiryTime);
        chest.setExpired(isExpired);

        // Restore killer (if present)
        String killerUuid = rs.getString("killer_uuid");
        if (killerUuid != null && !killerUuid.isBlank()) {
            try {
                chest.setKillerUuid(UUID.fromString(killerUuid));
            } catch (IllegalArgumentException ignored) {
                // ignore invalid stored data
            }
        }

        return chest;
    }

    private String serializeItems(ItemStack[] items) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             BukkitObjectOutputStream oos = new BukkitObjectOutputStream(baos)) {

            oos.writeInt(items.length);
            for (ItemStack item : items) {
                oos.writeObject(item);
            }

            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to serialize items", e);
            return "";
        }
    }

    private ItemStack[] deserializeItems(String data) {
        if (data == null || data.isEmpty()) {
            return new ItemStack[0];
        }

        try (ByteArrayInputStream bais = new ByteArrayInputStream(Base64.getDecoder().decode(data));
             BukkitObjectInputStream ois = new BukkitObjectInputStream(bais)) {

            int length = ois.readInt();
            ItemStack[] items = new ItemStack[length];
            for (int i = 0; i < length; i++) {
                items[i] = (ItemStack) ois.readObject();
            }
            return items;
        } catch (IOException | ClassNotFoundException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to deserialize items", e);
            return new ItemStack[0];
        }
    }
}

