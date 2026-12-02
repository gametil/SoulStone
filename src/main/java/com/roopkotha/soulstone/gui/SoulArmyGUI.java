package com.roopkotha.soulstone.gui;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import com.roopkotha.soulstone.entities.ShadowSoldier;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;

import java.text.SimpleDateFormat;
import java.util.*;

public class SoulArmyGUI implements Listener {

    private final SoulStonePlugin plugin;
    public static final String GUI_TITLE = "§5§l✦ SHADOW MONARCH ARMY ✦";
    private final NamespacedKey victimKey;

    public SoulArmyGUI(SoulStonePlugin plugin) {
        this.plugin = plugin;
        this.victimKey = new NamespacedKey(plugin, "gui_victim_uuid");
    }

    public void openGUI(Player player) {
        Inventory inv = Bukkit.createInventory(null, 54, GUI_TITLE);

        // 1. Fill borders
        ItemStack blackGlass = createPane(Material.BLACK_STAINED_GLASS_PANE, " ");
        ItemStack purpleGlass = createPane(Material.PURPLE_STAINED_GLASS_PANE, " ");

        for (int i = 0; i < 54; i++) {
            if (i < 9 || i >= 45 || i % 9 == 0 || i % 9 == 8) {
                inv.setItem(i, (i % 2 == 0) ? purpleGlass : blackGlass);
            }
        }

        // Army Metrics
        com.roopkotha.soulstone.database.ArmyStats stats = plugin.getDatabaseManager().getArmyStatsForOwner(player.getUniqueId());

        // Top Header: Soul Stone Artifact Icon
        inv.setItem(4, createButton(Material.NETHER_STAR, "§6§l✦ THE SOUL STONE ✦", Arrays.asList(
                "§8Monarch's Core Artifact",
                "§7Command your extracted shadow army,",
                "§7inspect soldier stats, and summon them.",
                "",
                "§5§lSHADOW ARMY: §e" + stats.getTotal() + " §7/ §b" + stats.getCapacity(),
                "§7▸ Total: §e" + stats.getTotal(),
                "§7▸ Summoned: §a" + stats.getSummoned(),
                "§7▸ Stored: §e" + stats.getStored(),
                "§7▸ Recovering: §c" + stats.getRecovering(),
                "§7▸ Available: §b" + stats.getAvailable()
        )));

        // 2. Populate Soldier Heads
        List<ExtractedSoul> army = plugin.getDatabaseManager().getArmyForOwner(player.getUniqueId());
        int[] contentSlots = {
                10, 11, 12, 13, 14, 15, 16,
                19, 20, 21, 22, 23, 24, 25,
                28, 29, 30, 31, 32, 33, 34,
                37, 38, 39, 40, 41, 42, 43
        };

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm");

        for (int idx = 0; idx < army.size() && idx < contentSlots.length; idx++) {
            ExtractedSoul soul = army.get(idx);
            boolean isSummoned = plugin.getSoldierManager().isSoldierActive(soul.getVictimUUID());
            boolean isRecovering = soul.isRecovering();

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta meta = (SkullMeta) head.getItemMeta();
            if (meta != null) {
                meta.setDisplayName("§5§l✦ " + soul.getRank().getDisplayName() + " §d" + soul.getVictimName());

                List<String> lore = new ArrayList<>();
                lore.add("§8━━━━━━━━━━━━━━━━━━━━━━━━━");

                if (isRecovering) {
                    lore.add("§7Status: §c§l[RECOVERING (" + soul.getRemainingRecoverySeconds() + "s)]");
                } else if (isSummoned) {
                    lore.add("§7Status: §a§l[ACTIVE IN WORLD]");
                } else {
                    lore.add("§7Status: §8§l[STORED IN SHADOWS]");
                }

                lore.add("§7Rank: §f" + soul.getRank().getDisplayName());
                lore.add("§7Level: §e" + soul.getLevel());
                lore.add("§7Health: §c❤ " + soul.getMaxHealth() + " HP");
                lore.add("§7Attack Damage: §6⚔ " + soul.getAttackDamage());
                lore.add("§7Movement Speed: §b⚡ " + soul.getMovementSpeed());
                lore.add("§7Extracted: §e" + sdf.format(new Date(soul.getExtractionTimestamp())));
                lore.add("§8━━━━━━━━━━━━━━━━━━━━━━━━━");
                lore.add("§e▸ [Left-Click]: §fSummon / Call to Side");
                lore.add("§c▸ [Right-Click]: §fDismiss into Shadows");
                lore.add("§4▸ [Shift + Right-Click]: §fRelease Soul Forever");

                meta.setLore(lore);
                meta.getPersistentDataContainer().set(victimKey, PersistentDataType.STRING, soul.getVictimUUID().toString());

                try {
                    Player online = Bukkit.getPlayer(soul.getVictimUUID());
                    if (online != null) {
                        meta.setOwningPlayer(online);
                    } else {
                        meta.setOwningPlayer(Bukkit.getOfflinePlayer(soul.getVictimUUID()));
                    }
                } catch (Throwable ignored) {}

                head.setItemMeta(meta);
            }

            inv.setItem(contentSlots[idx], head);
        }

        // 3. Control Buttons in bottom row
        inv.setItem(47, createButton(Material.EMERALD_BLOCK, "§a§l✦ SUMMON ALL ✦", Arrays.asList(
                "§7Click to summon all available",
                "§7shadow soldiers into battle."
        )));

        int friendCount = plugin.getFriendManager().getFriends(player.getUniqueId()).size();
        inv.setItem(48, createButton(Material.SHIELD, "§b§l✦ ALLIES & FRIENDLY FIRE ✦", Arrays.asList(
                "§8Monarch Protection Registry",
                "§7Allies will §anever§7 be harmed by",
                "§7your Shadow Army soldiers.",
                "",
                "§7Current Allies: §e" + friendCount,
                "§b▸ [Click]: §fView all allies in chat",
                "§e▸ Add: §f/soulstone friend add <player>",
                "§c▸ Break / Remove: §f/soulstone break <player>",
                "",
                "§7Allies can spar/hit each other,",
                "§7the bot will §cnever§7 attack them",
                "§7until you manually break the alliance!"
        )));

        inv.setItem(49, createButton(Material.NETHER_STAR, "§5§l✦ SHADOW ARMY ✦", Arrays.asList(
                "§7Total: §e" + stats.getTotal(),
                "§7Summoned: §a" + stats.getSummoned(),
                "§7Stored: §e" + stats.getStored(),
                "§7Recovering: §c" + stats.getRecovering(),
                "§7Available: §b" + stats.getAvailable(),
                "§7Capacity: §f" + stats.getCapacity()
        )));

        inv.setItem(51, createButton(Material.REDSTONE_BLOCK, "§c§l✦ DISMISS ALL ✦", Arrays.asList(
                "§7Click to recall and delete all",
                "§7active shadow soldiers in the world."
        )));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 1.0f, 0.8f);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        try {
            if (event.getView() == null || event.getView().getTitle() == null) return;
            if (!event.getView().getTitle().contains("SHADOW MONARCH ARMY")) return;

            handleInventoryClick(event);
        } catch (Throwable t) {
            plugin.getLogger().severe("Error in GUI click: " + t.getMessage());
            t.printStackTrace();
        }
    }

    @EventHandler
    public void onInventoryDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (event.getView() != null && event.getView().getTitle() != null &&
            event.getView().getTitle().contains("SHADOW MONARCH ARMY")) {
            event.setCancelled(true);
        }
    }

    private void handleInventoryClick(InventoryClickEvent event) {
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (!plugin.getOwnershipManager().isOwner(player) || !plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
            player.closeInventory();
            player.sendMessage("§c[Soul Stone] Only the registered Soul Stone owner may command the Shadow Army.");
            return;
        }
        ItemStack current = event.getCurrentItem();
        if (current == null || current.getType() == Material.AIR) return;

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 54) return;

        // 1. Control buttons
        if (slot == 47) {
            // Summon All
            plugin.getSoldierManager().summonAll(player);
            Bukkit.getScheduler().runTask(plugin, () -> openGUI(player));
            return;
        }

        if (slot == 48) {
            // View Allies in Chat
            player.closeInventory();
            player.performCommand("soulstone friend list");
            player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_DIAMOND, 1.0f, 1.2f);
            return;
        }

        if (slot == 51) {
            // Dismiss All
            plugin.getSoldierManager().dismissAll(player);
            Bukkit.getScheduler().runTask(plugin, () -> openGUI(player));
            return;
        }

        // 2. Soldier Head Interaction
        if (current.getType() == Material.PLAYER_HEAD && current.hasItemMeta()) {
            ItemMeta meta = current.getItemMeta();
            if (meta != null && meta.getPersistentDataContainer().has(victimKey, PersistentDataType.STRING)) {
                String uuidStr = meta.getPersistentDataContainer().get(victimKey, PersistentDataType.STRING);
                if (uuidStr == null) return;

                UUID victimUUID = UUID.fromString(uuidStr);
                ExtractedSoul soul = plugin.getDatabaseManager().getSoul(victimUUID);
                if (soul == null || !player.getUniqueId().equals(soul.getOwnerUUID())) return;

                ClickType click = event.getClick();

                if (click == ClickType.SHIFT_RIGHT) {
                    // Release Soul Forever
                    plugin.getSoldierManager().dismissSoldier(victimUUID);
                    plugin.getDatabaseManager().releaseSoul(victimUUID, player.getUniqueId());
                    player.sendMessage("§4§l[SOUL STONE] §7Released the soul of §d" + soul.getVictimName() + "§7. The soul is free once more.");
                    player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 0.5f);
                    Bukkit.getScheduler().runTask(plugin, () -> openGUI(player));
                } else if (click.isRightClick()) {
                    // Dismiss single soldier
                    plugin.getSoldierManager().dismissSoldier(victimUUID);
                    player.sendMessage("§8§l[SOUL STONE] §d" + soul.getVictimName() + " §7has retreated into the shadows.");
                    player.playSound(player.getLocation(), Sound.ENTITY_PHANTOM_BITE, 1.0f, 0.6f);
                    Bukkit.getScheduler().runTask(plugin, () -> openGUI(player));
                } else if (click.isLeftClick()) {
                    // Summon or Teleport if already active
                    if (plugin.getSoldierManager().isSoldierActive(victimUUID)) {
                        ShadowSoldier soldier = plugin.getSoldierManager().getByVictim(victimUUID);
                        if (soldier != null) {
                            soldier.teleportToMaster();
                        }
                        player.sendMessage("§5§l[SOUL STONE] §d" + soul.getVictimName() + " §7is already active! Called to your side.");
                        player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.2f);
                    } else {
                        plugin.getSoldierManager().summonSoldier(player, soul);
                    }
                    Bukkit.getScheduler().runTask(plugin, () -> openGUI(player));
                }
            }
        }
    }

    private ItemStack createPane(Material material, String name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            item.setItemMeta(meta);
        }
        return item;
    }

    private ItemStack createButton(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            if (material == Material.NETHER_STAR) {
                int cmd = plugin.getConfig().getInt("items.soul_stone.custom_model_data", 10001);
                if (cmd > 0) {
                    meta.setCustomModelData(cmd);
                }
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
