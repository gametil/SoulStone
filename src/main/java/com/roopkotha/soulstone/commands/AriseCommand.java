package com.roopkotha.soulstone.commands;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class AriseCommand implements CommandExecutor, TabCompleter {

    private final SoulStonePlugin plugin;

    public AriseCommand(SoulStonePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        Player player = null;
        if (sender instanceof Player) {
            player = (Player) sender;
        } else {
            // Console / Admin execution support
            if (args.length > 1 && org.bukkit.Bukkit.getPlayer(args[1]) != null) {
                player = org.bukkit.Bukkit.getPlayer(args[1]);
            } else if (plugin.getOwnershipManager().getGlobalOwnerUUID() != null) {
                player = org.bukkit.Bukkit.getPlayer(plugin.getOwnershipManager().getGlobalOwnerUUID());
            }
            if (player == null) {
                sender.sendMessage("§cOnly players can invoke ARISE, or specify online monarch: /arise all <player>");
                return true;
            }
        }

        if (sender instanceof Player) {
            if (!player.hasPermission("soulstone.use") || !plugin.getOwnershipManager().isOwner(player)) {
                player.sendMessage("§c[Soul Stone] You lack the power of the Shadow Monarch. Only the registered Soul Stone owner can invoke ARISE.");
                return true;
            }
            if (!plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
                player.sendMessage("§c[Soul Stone] You must possess the Soul Stone in your inventory to invoke ARISE.");
                return true;
            }
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("all")) {
            plugin.getSoldierManager().summonAll(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("dismiss")) {
            plugin.getSoldierManager().dismissAll(player);
            return true;
        }

        if (args[0].equalsIgnoreCase("break") || args[0].equalsIgnoreCase("war")) {
            if (args.length < 2) {
                player.sendMessage("§cUsage: /arise break <player>");
                return true;
            }
            plugin.getFriendManager().removeFriend(player, args[1]);
            return true;
        }

        if (args[0].equalsIgnoreCase("friend") || args[0].equalsIgnoreCase("ally")) {
            // Forward to soulstone friend command
            String[] forwarded = new String[args.length];
            System.arraycopy(args, 0, forwarded, 0, args.length);
            plugin.getCommand("soulstone").execute(sender, "soulstone", forwarded);
            return true;
        }

        String targetName = args[0];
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

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender instanceof Player) {
            Player p = (Player) sender;
            List<String> names = new ArrayList<>();
            names.add("all");
            names.add("dismiss");
            names.add("friend");
            names.add("break");
            for (ExtractedSoul s : plugin.getDatabaseManager().getArmyForOwner(p.getUniqueId())) {
                names.add(s.getVictimName());
            }
            List<String> result = new ArrayList<>();
            for (String s : names) {
                if (s.toLowerCase().startsWith(args[0].toLowerCase())) {
                    result.add(s);
                }
            }
            return result;
        }

        if (args.length == 2 && sender instanceof Player) {
            Player p = (Player) sender;
            if (args[0].equalsIgnoreCase("break")) {
                List<String> allies = new ArrayList<>(plugin.getFriendManager().getFriends(p.getUniqueId()).values());
                List<String> result = new ArrayList<>();
                for (String s : allies) {
                    if (s.toLowerCase().startsWith(args[1].toLowerCase())) {
                        result.add(s);
                    }
                }
                return result;
            }
            if (args[0].equalsIgnoreCase("friend")) {
                List<String> sub = Arrays.asList("add", "remove", "break", "list");
                List<String> result = new ArrayList<>();
                for (String s : sub) {
                    if (s.toLowerCase().startsWith(args[1].toLowerCase())) {
                        result.add(s);
                    }
                }
                return result;
            }
        }

        return Collections.emptyList();
    }
}
