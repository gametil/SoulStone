package com.roopkotha.soulstone.commands;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class SoulStoneCommand implements CommandExecutor, TabCompleter {

    private final SoulStonePlugin plugin;

    public SoulStoneCommand(SoulStonePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player) {
                Player player = (Player) sender;
                if (!plugin.getOwnershipManager().isOwner(player)) {
                    sendHelp(sender);
                    return true;
                }
                plugin.getArmyGUI().openGUI(player);
            } else {
                sendHelp(sender);
            }
            return true;
        }

        String sub = args[0].toLowerCase();

        switch (sub) {
            case "break":
            case "unfriend":
            case "war": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("§cOnly players can break alliances.");
                    return true;
                }
                Player player = (Player) sender;
                if (!plugin.getOwnershipManager().isOwner(player)) {
                    player.sendMessage("§c[Soul Stone] You are not the registered Soul Stone owner.");
                    return true;
                }
                if (args.length < 2) {
                    player.sendMessage("§cUsage: /soulstone break <player>");
                    return true;
                }
                String targetName = args[1];
                plugin.getFriendManager().removeFriend(player, targetName);
                return true;
            }

            case "ally":
            case "friend": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("§cOnly players can manage their friendly list.");
                    return true;
                }
                Player player = (Player) sender;
                if (!plugin.getOwnershipManager().isOwner(player)) {
                    player.sendMessage("§c[Soul Stone] You are not the registered Soul Stone owner.");
                    return true;
                }
                if (args.length < 2) {
                    player.sendMessage("§5§l━━━━━━━━━ [ FRIENDLY FIRE & ALLIES ] ━━━━━━━━━");
                    player.sendMessage("§d/soulstone friend add <player> §7- Add a player as a friendly ally");
                    player.sendMessage("§d/soulstone friend remove <player> §7- Remove ally & declare war");
                    player.sendMessage("§d/soulstone friend break <player> §7- Manually break alliance and start war!");
                    player.sendMessage("§d/soulstone friend list §7- View your current friendly allies");
                    player.sendMessage("§8Allies can spar/hit each other. The bot will never attack them until you manually break the alliance!");
                    return true;
                }

                String action = args[1].toLowerCase();
                if (action.equals("add")) {
                    if (args.length < 3) {
                        player.sendMessage("§cUsage: /soulstone friend add <player>");
                        return true;
                    }
                    String targetName = args[2];
                    Player target = Bukkit.getPlayer(targetName);
                    if (target != null) {
                        plugin.getFriendManager().addFriend(player, target);
                    } else {
                        java.util.UUID offlineUUID = java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + targetName).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        plugin.getFriendManager().addFriendOffline(player, offlineUUID, targetName);
                    }
                    return true;
                } else if (action.equals("remove") || action.equals("del") || action.equals("break") || action.equals("war")) {
                    if (args.length < 3) {
                        player.sendMessage("§cUsage: /soulstone friend break <player>");
                        return true;
                    }
                    String targetName = args[2];
                    plugin.getFriendManager().removeFriend(player, targetName);
                    return true;
                } else if (action.equals("list")) {
                    java.util.Map<java.util.UUID, String> friends = plugin.getFriendManager().getFriends(player.getUniqueId());
                    player.sendMessage("§5§l━━━━━━━━━ [ YOUR ALLIES (" + friends.size() + ") ] ━━━━━━━━━");
                    if (friends.isEmpty()) {
                        player.sendMessage("§7You have no players in your friendly list.");
                        player.sendMessage("§7Add an ally with: §b/soulstone friend add <player>");
                    } else {
                        for (String fName : friends.values()) {
                            player.sendMessage("§a✦ §f" + fName + " §7(Protected Ally)");
                        }
                    }
                    player.sendMessage("§5§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                    return true;
                } else {
                    player.sendMessage("§cUnknown friend action. Use: add, remove, or list.");
                    return true;
                }
            }

            case "give": {
                if (!sender.hasPermission("soulstone.admin")) {
                    sender.sendMessage("§cYou do not have permission to use this command.");
                    return true;
                }
                Player target = null;
                if (args.length > 1) {
                    target = Bukkit.getPlayer(args[1]);
                } else if (sender instanceof Player) {
                    target = (Player) sender;
                }

                if (target == null) {
                    sender.sendMessage("§cTarget player not found.");
                    return true;
                }

                // Purge unauthorized stones from other players
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (!p.getUniqueId().equals(target.getUniqueId())) {
                        plugin.getOwnershipManager().enforcePlayerIntegrity(p);
                    }
                }

                // Atomically assign global ownership to target
                plugin.getOwnershipManager().forceSetOwner(target, "ADMIN_GIVE");

                // Ensure target has exactly 1 stone
                if (!plugin.getOwnershipManager().hasSoulStoneInInventory(target)) {
                    ItemStack stone = plugin.getSoulStoneItem().createSoulStone();
                    target.getInventory().addItem(stone);
                }
                plugin.getOwnershipManager().enforcePlayerIntegrity(target);

                target.sendMessage("§6§l✦ You have obtained the legendary SOUL STONE! ✦");
                sender.sendMessage("§aAssigned global Soul Stone ownership and artifact to " + target.getName() + ".");
                return true;
            }

            case "owner": {
                if (plugin.getOwnershipManager().hasGlobalOwner()) {
                    sender.sendMessage("§5§l━━━━━━━━━ [ SOUL STONE OWNER ] ━━━━━━━━━");
                    sender.sendMessage("§dCurrent Monarch: §e" + plugin.getOwnershipManager().getGlobalOwnerName());
                    sender.sendMessage("§7UUID: §8" + plugin.getOwnershipManager().getGlobalOwnerUUID());
                    sender.sendMessage("§5§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                } else {
                    sender.sendMessage("§e[Soul Stone] No player currently owns the Soul Stone. Crafting is unreserved!");
                }
                return true;
            }

            case "resetowner": {
                if (!sender.hasPermission("soulstone.admin")) {
                    sender.sendMessage("§cYou do not have permission.");
                    return true;
                }
                plugin.getOwnershipManager().forceResetOwner("ADMIN_COMMAND");
                for (Player p : Bukkit.getOnlinePlayers()) {
                    plugin.getOwnershipManager().enforcePlayerIntegrity(p);
                }
                sender.sendMessage("§a[Soul Stone] Successfully reset global ownership. Crafting is now unlocked.");
                return true;
            }

            case "boss":
            case "spawnboss":
            case "trial": {
                if (!sender.hasPermission("soulstone.admin")) {
                    sender.sendMessage("§cYou do not have permission to summon the Shadow Guardian boss.");
                    return true;
                }
                Player target = null;
                if (args.length > 1) {
                    target = Bukkit.getPlayer(args[1]);
                } else if (sender instanceof Player) {
                    target = (Player) sender;
                }
                if (target == null) {
                    sender.sendMessage("§cUsage: /soulstone boss [online_player]");
                    return true;
                }
                if (plugin.getCraftTrialManager().hasActiveTrial()) {
                    sender.sendMessage("§c[Soul Stone] A Shadow Guardian boss trial is already active.");
                    return true;
                }
                boolean started = plugin.getCraftTrialManager().startCraftingTrial(target);
                if (started) {
                    sender.sendMessage("§5§l[SOUL STONE] §dSummoned the Shadow Guardian boss for §e" + target.getName() + "§d!");
                } else {
                    sender.sendMessage("§c[Soul Stone] Failed to start Shadow Guardian boss trial.");
                }
                return true;
            }

            case "menu": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("§cOnly players can open the Army Menu.");
                    return true;
                }
                Player player = (Player) sender;
                if (!plugin.getOwnershipManager().isOwner(player)) {
                    player.sendMessage("§c[Soul Stone] You are not the registered Soul Stone owner.");
                    return true;
                }
                if (!plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
                    player.sendMessage("§c[Soul Stone] You must possess the Soul Stone in your inventory to access the Army Menu.");
                    return true;
                }
                plugin.getArmyGUI().openGUI(player);
                return true;
            }

            case "summon": {
                Player player = null;
                if (sender instanceof Player) {
                    player = (Player) sender;
                } else {
                    if (args.length > 1 && Bukkit.getPlayer(args[1]) != null) {
                        player = Bukkit.getPlayer(args[1]);
                    } else if (plugin.getOwnershipManager().getGlobalOwnerUUID() != null) {
                        player = Bukkit.getPlayer(plugin.getOwnershipManager().getGlobalOwnerUUID());
                    }
                    if (player == null) {
                        sender.sendMessage("§cOnly players can summon soldiers, or specify online monarch: /soulstone summon <player> [soldier]");
                        return true;
                    }
                }

                if (sender instanceof Player) {
                    if (!plugin.getOwnershipManager().isOwner(player)) {
                        player.sendMessage("§c[Soul Stone] You are not the registered Soul Stone owner.");
                        return true;
                    }
                    if (!plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
                        player.sendMessage("§c[Soul Stone] You must possess the Soul Stone in your inventory to summon soldiers.");
                        return true;
                    }
                }

                if (args.length < 2 || args[1].equalsIgnoreCase("all") || (args.length >= 3 && args[2].equalsIgnoreCase("all"))) {
                    plugin.getSoldierManager().summonAll(player);
                    return true;
                }

                String targetName = (sender instanceof Player || args.length == 2) ? args[1] : args[2];
                List<ExtractedSoul> army = plugin.getDatabaseManager().getArmyForOwner(player.getUniqueId());
                ExtractedSoul targetSoul = null;
                for (ExtractedSoul s : army) {
                    if (s.getVictimName().equalsIgnoreCase(targetName)) {
                        targetSoul = s;
                        break;
                    }
                }

                if (targetSoul == null) {
                    player.sendMessage("§cNo shadow soldier named '" + targetName + "' was found in your army.");
                    return true;
                }

                plugin.getSoldierManager().summonSoldier(player, targetSoul);
                return true;
            }

            case "dismiss": {
                Player player = null;
                if (sender instanceof Player) {
                    player = (Player) sender;
                } else {
                    if (args.length > 1 && Bukkit.getPlayer(args[1]) != null) {
                        player = Bukkit.getPlayer(args[1]);
                    } else if (plugin.getOwnershipManager().getGlobalOwnerUUID() != null) {
                        player = Bukkit.getPlayer(plugin.getOwnershipManager().getGlobalOwnerUUID());
                    }
                    if (player == null) {
                        sender.sendMessage("§cOnly players can dismiss soldiers, or specify online monarch: /soulstone dismiss <player>");
                        return true;
                    }
                }

                if (sender instanceof Player) {
                    if (!plugin.getOwnershipManager().isOwner(player)) {
                        player.sendMessage("§c[Soul Stone] You are not the registered Soul Stone owner.");
                        return true;
                    }
                }
                if (args.length < 2 || args[1].equalsIgnoreCase("all") || (args.length >= 3 && args[2].equalsIgnoreCase("all"))) {
                    plugin.getSoldierManager().dismissAll(player);
                    return true;
                }

                String targetName = args[1];
                List<ExtractedSoul> army = plugin.getDatabaseManager().getArmyForOwner(player.getUniqueId());
                ExtractedSoul targetSoul = null;
                for (ExtractedSoul s : army) {
                    if (s.getVictimName().equalsIgnoreCase(targetName)) {
                        targetSoul = s;
                        break;
                    }
                }

                if (targetSoul == null) {
                    player.sendMessage("§cNo shadow soldier named '" + targetName + "' was found in your army.");
                    return true;
                }

                if (plugin.getSoldierManager().dismissSoldier(targetSoul.getVictimUUID())) {
                    player.sendMessage("§8§l[SOUL STONE] §d" + targetSoul.getVictimName() + " §7has retreated into the shadows.");
                } else {
                    player.sendMessage("§e§l[SOUL STONE] §7That soldier is not currently summoned.");
                }
                return true;
            }

            case "list": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("§cOnly players can list their army.");
                    return true;
                }
                Player player = (Player) sender;
                if (!plugin.getOwnershipManager().isOwner(player)) {
                    player.sendMessage("§c[Soul Stone] You are not the registered Soul Stone owner.");
                    return true;
                }
                com.roopkotha.soulstone.database.ArmyStats stats = plugin.getDatabaseManager().getArmyStatsForOwner(player.getUniqueId());
                List<ExtractedSoul> army = plugin.getDatabaseManager().getArmyForOwner(player.getUniqueId());

                player.sendMessage("§5§l━━━━━━━━━ [ SHADOW ARMY: " + stats.getTotal() + " / " + stats.getCapacity() + " ] ━━━━━━━━━");
                player.sendMessage("§7Total: §e" + stats.getTotal() + " §7| Summoned: §a" + stats.getSummoned() +
                        " §7| Stored: §e" + stats.getStored() + " §7| Recovering: §c" + stats.getRecovering() +
                        " §7| Available: §b" + stats.getAvailable());
                player.sendMessage("§8─────────────────────────────────────────");
                if (army.isEmpty()) {
                    player.sendMessage("§7Your legion has no shadow soldiers yet. Slay enemies in PvP to extract souls.");
                } else {
                    for (ExtractedSoul s : army) {
                        player.sendMessage("§d▸ §f" + s.getVictimName() + " " + s.getRank().getDisplayName() + " §7(Lvl " + s.getLevel() + ") " + s.getStatus().getBadge() + " §7(HP: " + s.getMaxHealth() + ", DMG: " + s.getAttackDamage() + ")");
                    }
                }
                player.sendMessage("§5§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                return true;
            }

            case "recipe":
            case "craft":
            case "making": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("§5§l━━━━━━━━━ [ SOUL STONE RECIPE ] ━━━━━━━━━");
                    sender.sendMessage("§7Row 1: Amethyst Shard | Soul Sand       | Amethyst Shard");
                    sender.sendMessage("§7Row 2: Soul Sand       | Nether Star     | Soul Sand");
                    sender.sendMessage("§7Row 3: Obsidian        | Crying Obsidian | Obsidian");
                    sender.sendMessage("§5§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                    return true;
                }
                plugin.getRecipeGUI().openGUI((Player) sender);
                return true;
            }

            case "pack": {
                if (!(sender instanceof Player)) {
                    sender.sendMessage("§cOnly players can load the resource pack.");
                    return true;
                }
                Player player = (Player) sender;
                player.sendMessage("§6[SoulStone] §eSending Soul Stone resource pack prompt...");
                plugin.getResourcePackManager().sendResourcePack(player);
                return true;
            }

            case "reload": {
                if (!sender.hasPermission("soulstone.admin")) {
                    sender.sendMessage("§cYou do not have permission to reload the plugin.");
                    return true;
                }
                plugin.reloadConfig();
                plugin.getDatabaseManager().loadDatabase();
                sender.sendMessage("§a[Soul Stone] Configuration and extracted soul database reloaded.");
                return true;
            }

            case "testextract": {
                if (!sender.hasPermission("soulstone.admin")) {
                    sender.sendMessage("§cYou do not have permission.");
                    return true;
                }
                if (!(sender instanceof Player)) {
                    sender.sendMessage("§cOnly players can run test extraction.");
                    return true;
                }
                Player admin = (Player) sender;
                String targetName = args.length > 1 ? args[1] : "ShadowTarget";
                Player targetPlayer = Bukkit.getPlayer(targetName);
                java.util.UUID targetUUID = (targetPlayer != null)
                        ? targetPlayer.getUniqueId()
                        : java.util.UUID.nameUUIDFromBytes(("OfflinePlayer:" + targetName).getBytes(java.nio.charset.StandardCharsets.UTF_8));

                if (plugin.getDatabaseManager().isSoulExtracted(targetUUID)) {
                    sender.sendMessage("§c[Soul Stone] Soul of " + targetName + " is already in the registry!");
                    return true;
                }

                ExtractedSoul testSoul = new ExtractedSoul(
                        targetUUID,
                        targetPlayer != null ? targetPlayer.getName() : targetName,
                        admin.getUniqueId(),
                        admin.getName(),
                        com.roopkotha.soulstone.database.ShadowRank.KNIGHT,
                        10,
                        50.0,
                        8.0,
                        0.30,
                        System.currentTimeMillis()
                );
                plugin.getDatabaseManager().registerSoulDirect(testSoul);
                sender.sendMessage("§a[Soul Stone] Successfully registered test soul: " + testSoul.getVictimName() + "! Right-click Soul Stone to view in GUI or use /soulstone summon.");
                return true;
            }

            default:
                sendHelp(sender);
                return true;
        }
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage("§5§l━━━━━━━━━ [ SOUL STONE SYSTEM ] ━━━━━━━━━");
        sender.sendMessage("§d/soulstone menu §7- Open your Shadow Army GUI");
        sender.sendMessage("§d/soulstone friend [add|remove|break|list] <player> §7- Friendly allies");
        sender.sendMessage("§d/soulstone break <player> §7- Manually break alliance & declare war!");
        sender.sendMessage("§d/soulstone summon [all|name] §7- Summon shadow soldiers");
        sender.sendMessage("§d/soulstone dismiss [all|name] §7- Recall shadow soldiers");
        sender.sendMessage("§d/soulstone list §7- View your captured souls");
        sender.sendMessage("§d/soulstone recipe §7- View making contents & crafting recipe");
        sender.sendMessage("§d/soulstone owner §7- View current registered global owner");
        sender.sendMessage("§d/soulstone pack §7- Load or reload the Soul Stone resource pack");
        if (sender.hasPermission("soulstone.admin")) {
            sender.sendMessage("§d/soulstone give [player] §7- Grant a Soul Stone artifact");
            sender.sendMessage("§d/soulstone boss [player] §7- Summon the Soul Stone Boss (Shadow Guardian)");
            sender.sendMessage("§d/soulstone resetowner §7- Reset global ownership & unlock crafting");
            sender.sendMessage("§d/soulstone testextract [name] §7- Instantly register a test soul");
            sender.sendMessage("§d/soulstone reload §7- Reload configuration");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> list = new ArrayList<>(Arrays.asList("menu", "recipe", "craft", "friend", "break", "summon", "dismiss", "list", "owner", "pack"));
            if (sender.hasPermission("soulstone.admin")) {
                list.add("give");
                list.add("boss");
                list.add("resetowner");
                list.add("testextract");
                list.add("reload");
            }
            return filter(list, args[0]);
        }

        if (args.length == 2 && sender instanceof Player) {
            Player p = (Player) sender;
            if (args[0].equalsIgnoreCase("break")) {
                return filter(new ArrayList<>(plugin.getFriendManager().getFriends(p.getUniqueId()).values()), args[1]);
            }
            if (args[0].equalsIgnoreCase("friend") || args[0].equalsIgnoreCase("ally")) {
                return filter(Arrays.asList("add", "remove", "break", "list"), args[1]);
            }
            if (args[0].equalsIgnoreCase("summon") || args[0].equalsIgnoreCase("dismiss")) {
                List<String> names = new ArrayList<>();
                names.add("all");
                for (ExtractedSoul s : plugin.getDatabaseManager().getArmyForOwner(p.getUniqueId())) {
                    names.add(s.getVictimName());
                }
                return filter(names, args[1]);
            }
        }

        if (args.length == 3 && sender instanceof Player) {
            Player p = (Player) sender;
            if (args[0].equalsIgnoreCase("friend") || args[0].equalsIgnoreCase("ally")) {
                if (args[1].equalsIgnoreCase("add")) {
                    List<String> online = new ArrayList<>();
                    for (Player o : Bukkit.getOnlinePlayers()) {
                        if (!o.getUniqueId().equals(p.getUniqueId())) {
                            online.add(o.getName());
                        }
                    }
                    return filter(online, args[2]);
                } else if (args[1].equalsIgnoreCase("remove") || args[1].equalsIgnoreCase("del") || args[1].equalsIgnoreCase("break")) {
                    return filter(new ArrayList<>(plugin.getFriendManager().getFriends(p.getUniqueId()).values()), args[2]);
                }
            }
        }

        return Collections.emptyList();
    }

    private List<String> filter(List<String> list, String prefix) {
        List<String> result = new ArrayList<>();
        for (String s : list) {
            if (s.toLowerCase().startsWith(prefix.toLowerCase())) {
                result.add(s);
            }
        }
        return result;
    }
}
