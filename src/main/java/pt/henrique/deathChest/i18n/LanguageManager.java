package pt.henrique.deathchest.i18n;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.hook.PlayerSettingsHook;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Multi-locale language manager with per-player language support via PlayerSettings.
 * <p>
 * Fallback chain: player locale (PlayerSettings) → global locale (config) → pt_PT.
 * pt_PT is the project default and the final fallback locale.
 * All existing method signatures are preserved for backward compatibility.
 */
public class LanguageManager {

    private final DeathChest plugin;
    private final String globalLocale;
    private final LegacyComponentSerializer legacySerializer;
    private final Map<String, FileConfiguration> locales = new LinkedHashMap<>();
    private PlayerSettingsHook playerSettingsHook;

    /** Final fallback locale (project default). */
    private static final String FALLBACK_LOCALE = "pt_PT";

    /** Locale files bundled in the JAR that are saved as defaults. */
    private static final String[] DEFAULT_LOCALES = {"pt_PT", "en_US", "fr_FR"};

    public LanguageManager(DeathChest plugin) {
        this.plugin = plugin;
        this.globalLocale = plugin.getConfigManager().getLanguage();
        this.legacySerializer = LegacyComponentSerializer.legacyAmpersand();
        saveDefaults();
        loadAllLocales();
    }

    // =========================================================================
    // Loading
    // =========================================================================

    private void saveDefaults() {
        for (String locale : DEFAULT_LOCALES) {
            String resource = "lang/" + locale + ".yml";
            File file = new File(plugin.getDataFolder(), resource);
            if (!file.exists()) {
                try {
                    plugin.saveResource(resource, false);
                } catch (IllegalArgumentException e) {
                    // Resource doesn't exist in the JAR — skip
                }
            }
        }
    }

    private void loadAllLocales() {
        locales.clear();
        File langFolder = new File(plugin.getDataFolder(), "lang");
        if (!langFolder.exists()) {
            //noinspection ResultOfMethodCallIgnored
            langFolder.mkdirs();
        }

        File[] files = langFolder.listFiles((dir, name) -> name.endsWith(".yml"));
        if (files == null) return;

        for (File file : files) {
            String locale = file.getName().replace(".yml", "");
            FileConfiguration config = YamlConfiguration.loadConfiguration(file);

            // Merge JAR defaults (adds missing keys without overwriting existing)
            InputStream defaultStream = plugin.getResource("lang/" + file.getName());
            if (defaultStream != null) {
                YamlConfiguration defaultConfig = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(defaultStream, StandardCharsets.UTF_8));
                config.setDefaults(defaultConfig);
            }

            locales.put(locale, config);
        }

        if (locales.isEmpty()) {
            plugin.getLogger().warning("No language files found in lang/ folder!");
        } else {
            plugin.getLogger().info("Loaded " + locales.size() + " language file(s): " + String.join(", ", locales.keySet()));
        }
    }

    /** Reload all language files from disk. */
    public void reload() {
        saveDefaults();
        loadAllLocales();
    }

    // =========================================================================
    // Hook
    // =========================================================================

    public void setPlayerSettingsHook(PlayerSettingsHook hook) {
        this.playerSettingsHook = hook;
    }

    // =========================================================================
    // Locale resolution
    // =========================================================================

    private String resolveLocale(Player player) {
        if (player != null && playerSettingsHook != null && playerSettingsHook.isAvailable()) {
            String lang = playerSettingsHook.getLanguage(player);
            if (lang != null && locales.containsKey(lang)) {
                return lang;
            }
        }
        return globalLocale;
    }

    // =========================================================================
    // Internal lookups with fallback chain
    // =========================================================================

    /**
     * Get a string for the given locale with fallback: locale → globalLocale → pt_PT.
     *
     * @return the resolved string or null if not found in any locale
     */
    private String getString(String locale, String key) {
        // 1. Try the requested locale
        FileConfiguration cfg = locales.get(locale);
        if (cfg != null) {
            String value = cfg.getString(key);
            if (value != null) return value;
        }

        // 2. Fallback to global locale
        if (!locale.equals(globalLocale)) {
            cfg = locales.get(globalLocale);
            if (cfg != null) {
                String value = cfg.getString(key);
                if (value != null) return value;
            }
        }

        // 3. Fallback to the project default locale (pt_PT)
        if (!FALLBACK_LOCALE.equals(locale) && !FALLBACK_LOCALE.equals(globalLocale)) {
            cfg = locales.get(FALLBACK_LOCALE);
            if (cfg != null) {
                String value = cfg.getString(key);
                if (value != null) return value;
            }
        }

        return null;
    }

    /**
     * Get a string list for the given locale with fallback chain.
     */
    private List<String> getStringListInternal(String locale, String key) {
        FileConfiguration cfg = locales.get(locale);
        if (cfg != null && cfg.contains(key)) {
            return cfg.getStringList(key);
        }

        if (!locale.equals(globalLocale)) {
            cfg = locales.get(globalLocale);
            if (cfg != null && cfg.contains(key)) {
                return cfg.getStringList(key);
            }
        }

        if (!FALLBACK_LOCALE.equals(locale) && !FALLBACK_LOCALE.equals(globalLocale)) {
            cfg = locales.get(FALLBACK_LOCALE);
            if (cfg != null && cfg.contains(key)) {
                return cfg.getStringList(key);
            }
        }

        return Collections.emptyList();
    }

    private String getPrefix(String locale) {
        String prefix = getString(locale, "prefix");
        return prefix != null ? prefix : "";
    }

    private String applyPlaceholders(String message, Map<String, String> placeholders) {
        if (placeholders == null || placeholders.isEmpty()) return message;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            message = message.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return message;
    }

    private List<String> applyPlaceholders(List<String> list, Map<String, String> placeholders) {
        if (placeholders == null || placeholders.isEmpty()) return list;
        return list.stream()
                .map(line -> applyPlaceholders(line, placeholders))
                .toList();
    }

    // =========================================================================
    // EXISTING methods (global locale) — full backward compatibility
    // =========================================================================

    public String getRaw(String path) {
        String value = getString(globalLocale, path);
        return value != null ? value : "Missing: " + path;
    }

    public String getRaw(String path, Map<String, String> placeholders) {
        return applyPlaceholders(getRaw(path), placeholders);
    }

    public Component get(String path) {
        String prefix = getPrefix(globalLocale);
        String message = getRaw(path);
        return legacySerializer.deserialize(prefix + message);
    }

    public Component get(String path, Map<String, String> placeholders) {
        String prefix = getPrefix(globalLocale);
        String message = getRaw(path, placeholders);
        return legacySerializer.deserialize(prefix + message);
    }

    public Component getNoPrefix(String path) {
        return legacySerializer.deserialize(getRaw(path));
    }

    public Component getNoPrefix(String path, Map<String, String> placeholders) {
        return legacySerializer.deserialize(getRaw(path, placeholders));
    }

    public List<String> getList(String path) {
        return getStringListInternal(globalLocale, path);
    }

    public List<String> getList(String path, Map<String, String> placeholders) {
        return applyPlaceholders(getList(path), placeholders);
    }

    public Component getClickable(String path, Map<String, String> placeholders, String command, String hoverText) {
        String prefix = getPrefix(globalLocale);
        String message = getRaw(path, placeholders);
        return legacySerializer.deserialize(prefix + message)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(legacySerializer.deserialize(hoverText)));
    }

    public String formatTime(long seconds) {
        return formatTimeInternal(globalLocale, seconds);
    }

    // =========================================================================
    // NEW — per-player locale methods
    // =========================================================================

    public String getRaw(Player player, String key) {
        String locale = resolveLocale(player);
        String value = getString(locale, key);
        return value != null ? value : "Missing: " + key;
    }

    public String getRaw(Player player, String key, Map<String, String> placeholders) {
        return applyPlaceholders(getRaw(player, key), placeholders);
    }

    public Component get(Player player, String key) {
        String locale = resolveLocale(player);
        String prefix = getPrefix(locale);
        String message = getRaw(player, key);
        return legacySerializer.deserialize(prefix + message);
    }

    public Component get(Player player, String key, Map<String, String> placeholders) {
        String locale = resolveLocale(player);
        String prefix = getPrefix(locale);
        String message = getRaw(player, key, placeholders);
        return legacySerializer.deserialize(prefix + message);
    }

    public Component getNoPrefix(Player player, String key) {
        return legacySerializer.deserialize(getRaw(player, key));
    }

    public Component getNoPrefix(Player player, String key, Map<String, String> placeholders) {
        return legacySerializer.deserialize(getRaw(player, key, placeholders));
    }

    public List<String> getList(Player player, String key) {
        return getStringListInternal(resolveLocale(player), key);
    }

    public List<String> getList(Player player, String key, Map<String, String> placeholders) {
        return applyPlaceholders(getList(player, key), placeholders);
    }

    public Component getClickable(Player player, String key, Map<String, String> placeholders,
                                   String command, String hoverText) {
        String locale = resolveLocale(player);
        String prefix = getPrefix(locale);
        String message = getRaw(player, key, placeholders);
        return legacySerializer.deserialize(prefix + message)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(legacySerializer.deserialize(hoverText)));
    }

    public String formatTime(Player player, long seconds) {
        return formatTimeInternal(resolveLocale(player), seconds);
    }

    // =========================================================================
    // Send convenience methods — Player
    // =========================================================================

    public void send(Player player, String key) {
        player.sendMessage(get(player, key));
    }

    public void send(Player player, String key, Map<String, String> placeholders) {
        player.sendMessage(get(player, key, placeholders));
    }

    public void sendNoPrefix(Player player, String key) {
        player.sendMessage(getNoPrefix(player, key));
    }

    public void sendNoPrefix(Player player, String key, Map<String, String> placeholders) {
        player.sendMessage(getNoPrefix(player, key, placeholders));
    }

    // =========================================================================
    // Send convenience methods — CommandSender (delegates to Player if possible)
    // =========================================================================

    public void send(CommandSender sender, String key) {
        if (sender instanceof Player player) {
            send(player, key);
        } else {
            sender.sendMessage(get(key));
        }
    }

    public void send(CommandSender sender, String key, Map<String, String> placeholders) {
        if (sender instanceof Player player) {
            send(player, key, placeholders);
        } else {
            sender.sendMessage(get(key, placeholders));
        }
    }

    public void sendNoPrefix(CommandSender sender, String key) {
        if (sender instanceof Player player) {
            sendNoPrefix(player, key);
        } else {
            sender.sendMessage(getNoPrefix(key));
        }
    }

    public void sendNoPrefix(CommandSender sender, String key, Map<String, String> placeholders) {
        if (sender instanceof Player player) {
            sendNoPrefix(player, key, placeholders);
        } else {
            sender.sendMessage(getNoPrefix(key, placeholders));
        }
    }

    // =========================================================================
    // Internal helpers
    // =========================================================================

    private String formatTimeInternal(String locale, long seconds) {
        if (seconds <= 0) {
            String value = getString(locale, "time.expired");
            return value != null ? value : "expired";
        }

        if (seconds < 60) {
            String template = getString(locale, "time.seconds");
            return template != null ? template.replace("{value}", String.valueOf(seconds)) : seconds + "s";
        } else if (seconds < 3600) {
            String template = getString(locale, "time.minutes");
            return template != null ? template.replace("{value}", String.valueOf(seconds / 60)) : (seconds / 60) + "m";
        } else if (seconds < 86400) {
            String template = getString(locale, "time.hours");
            return template != null ? template.replace("{value}", String.valueOf(seconds / 3600)) : (seconds / 3600) + "h";
        } else {
            String template = getString(locale, "time.days");
            return template != null ? template.replace("{value}", String.valueOf(seconds / 86400)) : (seconds / 86400) + "d";
        }
    }

    public static Map<String, String> placeholders(String... keyValues) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < keyValues.length - 1; i += 2) {
            map.put(keyValues[i], keyValues[i + 1]);
        }
        return map;
    }
}

