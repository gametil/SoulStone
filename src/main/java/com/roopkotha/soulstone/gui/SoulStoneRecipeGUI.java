package com.roopkotha.soulstone.gui;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Arrays;
import java.util.List;

/**
 * Visual Crafting Preview GUI displaying the exact Making Contents / Ingredients
 * required to forge the authentic Soul Stone in a Crafting Table.
 */
public class SoulStoneRecipeGUI implements Listener {

    private final SoulStonePlugin plugin;
    public static final String GUI_TITLE = "§5§l✦ FORGING THE SOUL STONE ✦";

    public SoulStoneRecipeGUI(SoulStonePlugin plugin) {
        this.plugin = plugin;
    }

    public void openGUI(Player player) {
        Inventory inv = Bukkit.createInventory(null, 45, GUI_TITLE);

        // Fill background borders
        ItemStack blackGlass = createItem(Material.BLACK_STAINED_GLASS_PANE, " ", null);
        ItemStack purpleGlass = createItem(Material.PURPLE_STAINED_GLASS_PANE, " ", null);

        for (int i = 0; i < 45; i++) {
            inv.setItem(i, (i % 2 == 0) ? purpleGlass : blackGlass);
        }

        // Header Lore Book
        inv.setItem(4, createItem(Material.KNOWLEDGE_BOOK, "§d§l✦ THE LOST FORGING RITUAL ✦", Arrays.asList(
                "§8Ancient Shadow Alchemy",
                "§7When a Monarch falls in battle, the Soul Stone",
                "§7dissolves into the void so it cannot be stolen.",
                "",
                "§ePlace these 9 ingredients into a Crafting Table",
                "§eto reforge your bond with the Shadow Army!"
        )));

        // 3x3 Crafting Grid slots
        // Row 1: slots 11, 12, 13
        inv.setItem(11, createItem(Material.AMETHYST_SHARD, "§dAmethyst Shard", Arrays.asList("§7Slot [1, 1] - Resonating Crystal")));
        inv.setItem(12, createItem(Material.SOUL_SAND, "§6Soul Sand", Arrays.asList("§7Slot [1, 2] - Bound Spirit Matter")));
        inv.setItem(13, createItem(Material.AMETHYST_SHARD, "§dAmethyst Shard", Arrays.asList("§7Slot [1, 3] - Resonating Crystal")));

        // Row 2: slots 20, 21, 22
        inv.setItem(20, createItem(Material.SOUL_SAND, "§6Soul Sand", Arrays.asList("§7Slot [2, 1] - Bound Spirit Matter")));
        inv.setItem(21, createItem(Material.NETHER_STAR, "§bNether Star", Arrays.asList("§7Slot [2, 2] - Divine Core Catalyst")));
        inv.setItem(22, createItem(Material.SOUL_SAND, "§6Soul Sand", Arrays.asList("§7Slot [2, 3] - Bound Spirit Matter")));

        // Row 3: slots 29, 30, 31
        inv.setItem(29, createItem(Material.OBSIDIAN, "§5Obsidian", Arrays.asList("§7Slot [3, 1] - Void Armor Anchor")));
        inv.setItem(30, createItem(Material.CRYING_OBSIDIAN, "§dCrying Obsidian", Arrays.asList("§7Slot [3, 2] - Dimensional Seal")));
        inv.setItem(31, createItem(Material.OBSIDIAN, "§5Obsidian", Arrays.asList("§7Slot [3, 3] - Void Armor Anchor")));

        // Crafting Process Indicator
        inv.setItem(23, createItem(Material.CRAFTING_TABLE, "§e§l➔ COMBINE IN CRAFTING TABLE", Arrays.asList(
                "§7Craft in any standard Crafting Table.",
                "§7The resulting artifact retains all custom models,",
                "§7emissive textures, and your entire Shadow Army!"
        )));

        // Output Result
        inv.setItem(25, plugin.getSoulStoneItem().createSoulStone());

        // Close button
        inv.setItem(40, createItem(Material.BARRIER, "§c§lClose Menu", Arrays.asList("§7Click to exit recipe viewer.")));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.2f);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getView().getTitle().equals(GUI_TITLE)) {
            event.setCancelled(true);
            if (event.getRawSlot() == 40 && event.getWhoClicked() instanceof Player) {
                event.getWhoClicked().closeInventory();
            }
        }
    }

    private ItemStack createItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            if (lore != null) {
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }
        return item;
    }
}
