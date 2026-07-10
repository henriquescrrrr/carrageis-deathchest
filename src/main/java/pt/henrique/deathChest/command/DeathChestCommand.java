package pt.henrique.deathchest.command;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pt.henrique.deathchest.DeathChest;
import pt.henrique.deathchest.chest.DeathChestData;
import pt.henrique.deathchest.chest.DeathChestManager;
import pt.henrique.deathchest.config.ConfigManager;
import pt.henrique.deathchest.i18n.LanguageManager;

import java.util.*;

public class DeathChestCommand implements CommandExecutor, TabCompleter {

    private final DeathChest plugin;
    private final ConfigManager config;
    private final LanguageManager lang;
    private final DeathChestManager chestManager;

    public DeathChestCommand(DeathChest plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfigManager();
        this.lang = plugin.getLanguageManager();
        this.chestManager = plugin.getDeathChestManager();
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                            @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            lang.send(sender, "command.usage");
            return true;
        }

        String subCommand = args[0].toLowerCase();

        return switch (subCommand) {
            case "reload" -> handleReload(sender);
            case "list" -> handleList(sender, args);
            case "remove" -> handleRemove(sender, args);
            case "locate" -> handleLocate(sender);
            case "cleanholograms" -> handleCleanHolograms(sender, args);
            default -> {
                lang.send(sender, "command.usage");
                yield true;
            }
        };
    }

    private boolean handleReload(CommandSender sender) {
        if (!sender.hasPermission(config.getAdminPermission())) {
            lang.send(sender, "command.no-permission");
            return true;
        }

        try {
            plugin.reload();
            lang.send(sender, "command.reload-success");
        } catch (Exception e) {
            lang.send(sender, "command.reload-failed");
            plugin.getLogger().severe("Failed to reload config: " + e.getMessage());
        }

        return true;
    }

    private boolean handleList(CommandSender sender, String[] args) {
        UUID targetPlayer;
        String targetName;

        if (args.length >= 2 && sender.hasPermission(config.getAdminPermission())) {
            // Admin viewing another player's chests
            Player target = Bukkit.getPlayer(args[1]);
            if (target != null) {
                targetPlayer = target.getUniqueId();
                targetName = target.getName();
            } else {
                // Try to find offline player
                @SuppressWarnings("deprecation")
                var offlinePlayer = Bukkit.getOfflinePlayer(args[1]);
                if (offlinePlayer.hasPlayedBefore()) {
                    targetPlayer = offlinePlayer.getUniqueId();
                    targetName = offlinePlayer.getName() != null ? offlinePlayer.getName() : args[1];
                } else {
                    lang.send(sender, "command.list.no-chests");
                    return true;
                }
            }
        } else if (sender instanceof Player player) {
            targetPlayer = player.getUniqueId();
            targetName = player.getName();
        } else {
            lang.send(sender, "command.player-only");
            return true;
        }

        List<DeathChestData> chests = chestManager.getPlayerChests(targetPlayer);

        if (chests.isEmpty()) {
            lang.send(sender, "command.list.no-chests");
            return true;
        }

        // Show header
        if (sender instanceof Player player && player.getUniqueId().equals(targetPlayer)) {
            lang.sendNoPrefix(sender, "command.list.header");
        } else {
            lang.sendNoPrefix(sender, "command.list.admin-header",
                    LanguageManager.placeholders("player", targetName));
        }

        // Show each chest
        for (DeathChestData chest : chests) {
            Location loc = chest.getLocation();
            String worldName = loc.getWorld() != null ? loc.getWorld().getName() : "Unknown";

            if (chest.isExpired()) {
                lang.sendNoPrefix(sender, "command.list.entry-expired",
                        LanguageManager.placeholders(
                                "world", worldName,
                                "x", String.valueOf(loc.getBlockX()),
                                "y", String.valueOf(loc.getBlockY()),
                                "z", String.valueOf(loc.getBlockZ())
                        ));
            } else {
                // Use player-aware formatTime if sender is a player
                String formattedTime;
                if (sender instanceof Player player) {
                    formattedTime = lang.formatTime(player, chest.getExpiryRemainingSeconds());
                } else {
                    formattedTime = lang.formatTime(chest.getExpiryRemainingSeconds());
                }

                lang.sendNoPrefix(sender, "command.list.entry",
                        LanguageManager.placeholders(
                                "world", worldName,
                                "x", String.valueOf(loc.getBlockX()),
                                "y", String.valueOf(loc.getBlockY()),
                                "z", String.valueOf(loc.getBlockZ()),
                                "time", formattedTime
                        ));
            }
        }

        return true;
    }

    private boolean handleRemove(CommandSender sender, String[] args) {
        if (!sender.hasPermission(config.getAdminPermission())) {
            lang.send(sender, "command.no-permission");
            return true;
        }

        if (args.length < 4) {
            lang.send(sender, "command.remove.usage");
            return true;
        }

        try {
            int x = Integer.parseInt(args[1]);
            int y = Integer.parseInt(args[2]);
            int z = Integer.parseInt(args[3]);

            World world;
            if (args.length >= 5) {
                world = Bukkit.getWorld(args[4]);
                if (world == null) {
                    lang.send(sender, "command.remove.not-found");
                    return true;
                }
            } else if (sender instanceof Player player) {
                world = player.getWorld();
            } else {
                lang.send(sender, "command.remove.usage");
                return true;
            }

            Location loc = new Location(world, x, y, z);
            DeathChestData chest = chestManager.getChestByLocation(loc);

            if (chest == null) {
                lang.send(sender, "command.remove.not-found");
                return true;
            }

            chestManager.removeChest(chest.getId(), true, pt.henrique.deathchest.api.DeathChestRemoveEvent.Reason.ADMIN);
            lang.send(sender, "command.remove.success",
                    LanguageManager.placeholders("location", chest.getLocationString()));

        } catch (NumberFormatException e) {
            lang.send(sender, "command.remove.usage");
        }

        return true;
    }

    private boolean handleLocate(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            lang.send(sender, "command.player-only");
            return true;
        }

        if (!player.hasPermission("deathchest.locate")) {
            lang.send(sender, "command.no-permission");
            return true;
        }

        List<DeathChestData> chests = chestManager.getPlayerChests(player.getUniqueId());

        if (chests.isEmpty()) {
            lang.send(player, "command.locate.no-chests");
            return true;
        }

        lang.sendNoPrefix(player, "command.locate.header");

        // Find nearest chest
        DeathChestData nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        Location playerLoc = player.getLocation();

        for (DeathChestData chest : chests) {
            if (chest.getLocation().getWorld() != null &&
                chest.getLocation().getWorld().equals(playerLoc.getWorld())) {
                double distance = chest.getLocation().distance(playerLoc);
                if (distance < nearestDistance) {
                    nearestDistance = distance;
                    nearest = chest;
                }
            }
        }

        if (nearest != null) {
            Location loc = nearest.getLocation();
            String worldName = loc.getWorld() != null ? loc.getWorld().getName() : "Unknown";

            lang.sendNoPrefix(player, "command.locate.nearest",
                    LanguageManager.placeholders(
                            "world", worldName,
                            "x", String.valueOf(loc.getBlockX()),
                            "y", String.valueOf(loc.getBlockY()),
                            "z", String.valueOf(loc.getBlockZ()),
                            "distance", String.valueOf((int) nearestDistance)
                    ));
        }

        return true;
    }

    // =========================================================================
    // /deathchest cleanholograms [--all]
    // =========================================================================

    private boolean handleCleanHolograms(CommandSender sender, String[] args) {
        if (!sender.hasPermission("deathchest.admin.clean")) {
            lang.send(sender, "command.no-permission");
            return true;
        }

        boolean removeAll = args.length >= 2 && args[1].equalsIgnoreCase("--all");

        int removed = chestManager.cleanOrphanHolograms(removeAll);

        lang.send(sender, "command.cleanholograms.success",
                LanguageManager.placeholders("count", String.valueOf(removed)));

        return true;
    }

    // =========================================================================
    // Tab completion
    // =========================================================================

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                                 @NotNull String alias, @NotNull String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            completions.add("list");
            completions.add("locate");
            if (sender.hasPermission(config.getAdminPermission())) {
                completions.add("reload");
                completions.add("remove");
            }
            if (sender.hasPermission("deathchest.admin.clean")) {
                completions.add("cleanholograms");
            }
        } else if (args.length == 2) {
            if (args[0].equalsIgnoreCase("list") && sender.hasPermission(config.getAdminPermission())) {
                // Suggest online players
                for (Player player : Bukkit.getOnlinePlayers()) {
                    completions.add(player.getName());
                }
            } else if (args[0].equalsIgnoreCase("remove") && sender.hasPermission(config.getAdminPermission())) {
                // Suggest X coordinate
                if (sender instanceof Player player) {
                    completions.add(String.valueOf(player.getLocation().getBlockX()));
                }
            } else if (args[0].equalsIgnoreCase("cleanholograms") && sender.hasPermission("deathchest.admin.clean")) {
                completions.add("--all");
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("remove")) {
            if (sender instanceof Player player) {
                completions.add(String.valueOf(player.getLocation().getBlockY()));
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("remove")) {
            if (sender instanceof Player player) {
                completions.add(String.valueOf(player.getLocation().getBlockZ()));
            }
        } else if (args.length == 5 && args[0].equalsIgnoreCase("remove")) {
            // Suggest worlds
            for (World world : Bukkit.getWorlds()) {
                completions.add(world.getName());
            }
        }

        // Filter by what the user has typed
        String lastArg = args[args.length - 1].toLowerCase();
        completions.removeIf(s -> !s.toLowerCase().startsWith(lastArg));

        return completions;
    }
}
