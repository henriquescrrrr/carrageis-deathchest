package pt.henrique.deathchest;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import pt.henrique.deathchest.api.DeathChestAPI;
import pt.henrique.deathchest.chest.DeathChestManager;
import pt.henrique.deathchest.command.DeathChestCommand;
import pt.henrique.deathchest.config.ConfigManager;
import pt.henrique.deathchest.i18n.LanguageManager;
import pt.henrique.deathchest.listener.ChestProtectionListener;
import pt.henrique.deathchest.listener.ChunkListener;
import pt.henrique.deathchest.listener.DeathListener;
import pt.henrique.deathchest.listener.PlayerTrackingListener;
import pt.henrique.deathchest.hook.PlayerSettingsHook;
import pt.henrique.deathchest.hook.BuildersDreamHook;
import pt.henrique.deathchest.storage.SQLiteStorage;
import pt.henrique.deathchest.storage.StorageManager;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.logging.Level;

public final class DeathChest extends JavaPlugin {

    private static DeathChest instance;
    private ConfigManager configManager;
    private LanguageManager languageManager;
    private PlayerSettingsHook playerSettingsHook;
    private BuildersDreamHook buildersDreamHook;
    private StorageManager storageManager;
    private DeathChestManager deathChestManager;
    private DeathChestAPI api;

    @Override
    public void onEnable() {
        instance = this;

        // Initialize configuration (regenerate if invalid)
        saveDefaultConfig();
        ensureConfigIsValidOrRegenerate();
        configManager = new ConfigManager(this);

        // Initialize language manager
        languageManager = new LanguageManager(this);

        // Hook PlayerSettings for per-player language
        playerSettingsHook = new PlayerSettingsHook();
        playerSettingsHook.init(getLogger());
        languageManager.setPlayerSettingsHook(playerSettingsHook);

        // Hook BuildersDream for dream item filtering
        buildersDreamHook = new BuildersDreamHook();
        buildersDreamHook.init(getLogger());

        // Initialize storage
        storageManager = new SQLiteStorage(this);
        if (!storageManager.initialize()) {
            getLogger().log(Level.SEVERE, "Failed to initialize storage! Disabling plugin.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Initialize death chest manager
        deathChestManager = new DeathChestManager(this);

        // Load existing chests from storage
        deathChestManager.loadChestsFromStorage();

        // Initialize API and register with ServicesManager for cross-plugin discovery
        api = new DeathChestAPI(this);
        getServer().getServicesManager().register(DeathChestAPI.class, api, this, ServicePriority.Normal);

        // Register listeners
        getServer().getPluginManager().registerEvents(new DeathListener(this), this);
        getServer().getPluginManager().registerEvents(new ChestProtectionListener(this), this);
        getServer().getPluginManager().registerEvents(new ChunkListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerTrackingListener(this), this);

        // Register commands
        DeathChestCommand cmdExecutor = new DeathChestCommand(this);
        Objects.requireNonNull(getCommand("deathchest")).setExecutor(cmdExecutor);
        Objects.requireNonNull(getCommand("deathchest")).setTabCompleter(cmdExecutor);

        getLogger().info("DeathChest plugin enabled successfully!");
    }

    private void ensureConfigIsValidOrRegenerate() {
        File configFile = new File(getDataFolder(), "config.yml");
        if (!configFile.exists()) {
            return;
        }

        try {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(configFile);
        } catch (InvalidConfigurationException | IOException ex) {
            getLogger().log(Level.SEVERE, "Your config.yml is invalid YAML. Backing it up and regenerating a fresh default one.", ex);

            try {
                String backupName = "config.yml.broken-" + System.currentTimeMillis();
                File backupFile = new File(getDataFolder(), backupName);
                Files.copy(configFile.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception backupEx) {
                getLogger().log(Level.SEVERE, "Failed to back up broken config.yml", backupEx);
            }

            //noinspection ResultOfMethodCallIgnored
            configFile.delete();
            saveDefaultConfig();
            reloadConfig();
        }
    }

    @Override
    public void onDisable() {
        // Unregister API from ServicesManager
        getServer().getServicesManager().unregisterAll(this);

        // Save all active chests
        if (deathChestManager != null) {
            deathChestManager.saveAllChests();
            deathChestManager.shutdown();
        }

        // Close storage connection
        if (storageManager != null) {
            storageManager.shutdown();
        }

        getLogger().info("DeathChest plugin disabled.");
    }

    public static DeathChest getInstance() {
        return instance;
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public LanguageManager getLanguageManager() {
        return languageManager;
    }

    public StorageManager getStorageManager() {
        return storageManager;
    }

    public DeathChestManager getDeathChestManager() {
        return deathChestManager;
    }

    /**
     * Returns the public API for integration with other plugins (e.g. tphandler).
     */
    public DeathChestAPI getApi() {
        return api;
    }

    public BuildersDreamHook getBuildersDreamHook() {
        return buildersDreamHook;
    }

    public void reload() {
        reloadConfig();
        ensureConfigIsValidOrRegenerate();
        configManager = new ConfigManager(this);
        languageManager = new LanguageManager(this);
        languageManager.setPlayerSettingsHook(playerSettingsHook);
        getLogger().info("DeathChest configuration reloaded.");
    }
}
