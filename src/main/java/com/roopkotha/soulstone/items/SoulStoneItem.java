package com.roopkotha.soulstone.items;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

public class SoulStoneItem {

    private final SoulStonePlugin plugin;
    private final NamespacedKey soulStoneKey;
    private final NamespacedKey recipeKey;

    public SoulStoneItem(SoulStonePlugin plugin) {
        this.plugin = plugin;
        this.soulStoneKey = new NamespacedKey(plugin, "is_soulstone");
        this.recipeKey = new NamespacedKey(plugin, "soul_stone_crafting");
    }

    public Material getBaseMaterial() {
        String matName = plugin.getConfig().getString("items.soul_stone.material", "NETHER_STAR");
        Material mat = Material.matchMaterial(matName);
        return mat != null ? mat : Material.NETHER_STAR;
    }

    public ItemStack createSoulStone() {
        ItemStack item = new ItemStack(getBaseMaterial());
        ItemMeta meta = item.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(ChatColor.GOLD + "" + ChatColor.BOLD + "✦ SOUL STONE ✦");

            List<String> lore = new ArrayList<>();
            lore.add(ChatColor.DARK_GRAY + "Artifact of the Shadow Monarch");
            lore.add("");
            lore.add(ChatColor.LIGHT_PURPLE + "▸ " + ChatColor.WHITE + "Right-Click: " + ChatColor.GRAY + "Open Soul Army Menu");
            lore.add(ChatColor.LIGHT_PURPLE + "▸ " + ChatColor.WHITE + "Left-Click (Aim at Target): " + ChatColor.RED + "Command Army to Attack");
            lore.add(ChatColor.LIGHT_PURPLE + "▸ " + ChatColor.WHITE + "Sneak + Right-Click: " + ChatColor.GREEN + "Summon All Soldiers");
            lore.add(ChatColor.LIGHT_PURPLE + "▸ " + ChatColor.WHITE + "Sneak + Left-Click: " + ChatColor.DARK_RED + "Dismiss All Soldiers");
            lore.add(ChatColor.LIGHT_PURPLE + "▸ " + ChatColor.WHITE + "/soulstone friend add <name>: " + ChatColor.AQUA + "Register Ally (Friendly Fire OFF)");
            lore.add("");
            lore.add(ChatColor.DARK_PURPLE + "" + ChatColor.ITALIC + "\"I command the fallen to ARISE.\"");

            meta.setLore(lore);

            // Persistent data identification (strictly distinguishes custom Soul Stone from vanilla items)
            PersistentDataContainer container = meta.getPersistentDataContainer();
            container.set(soulStoneKey, PersistentDataType.BYTE, (byte) 1);

            // CustomModelData for resource pack custom fiery crystal texture
            int cmd = plugin.getConfig().getInt("items.soul_stone.custom_model_data", 10001);
            if (cmd > 0) {
                meta.setCustomModelData(cmd);
            }

            // Purple enchantment glint
            meta.addEnchant(Enchantment.LUCK_OF_THE_SEA, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

            item.setItemMeta(meta);
        }

        return item;
    }

    public boolean isSoulStone(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return false;

        // Must match configured base material
        if (item.getType() != getBaseMaterial()) return false;

        // Vanilla items without ItemMeta are NEVER the Soul Stone!
        if (!item.hasItemMeta()) return false;

        ItemMeta meta = item.getItemMeta();
        if (meta == null) return false;

        // 1. Primary check: PersistentDataContainer (100% exact identifier)
        PersistentDataContainer container = meta.getPersistentDataContainer();
        if (container.has(soulStoneKey, PersistentDataType.BYTE)) {
            return true;
        }
        if (container.has(new NamespacedKey("soulstone", "is_soulstone"), PersistentDataType.BYTE)) {
            return true;
        }

        // 2. Secondary check: CustomModelData 10001 AND display name containing "Soul Stone"
        if (meta.hasCustomModelData()) {
            int cmd = meta.getCustomModelData();
            int configCmd = plugin.getConfig().getInt("items.soul_stone.custom_model_data", 10001);
            if (cmd == 10001 || cmd == configCmd) {
                if (meta.hasDisplayName()) {
                    String cleanName = ChatColor.stripColor(meta.getDisplayName()).toLowerCase();
                    if (cleanName.contains("soul stone") || cleanName.contains("soulstone") || cleanName.contains("soul_stone")) {
                        return true;
                    }
                }
            }
        }

        // Any vanilla Nether Star or normal item without the custom Soul Stone data is NOT a Soul Stone!
        return false;
    }

    public NamespacedKey getSoulStoneKey() {
        return soulStoneKey;
    }

    public NamespacedKey getRecipeKey() {
        return recipeKey;
    }

    public void registerRecipe() {
        boolean enabled = plugin.getConfig().getBoolean("crafting.enabled", true);
        if (!enabled) return;

        try {
            Bukkit.removeRecipe(recipeKey);
        } catch (Throwable ignored) {}

        try {
            org.bukkit.inventory.ShapedRecipe recipe = new org.bukkit.inventory.ShapedRecipe(recipeKey, createSoulStone());
            recipe.shape("ASA", "SNS", "OCO");
            recipe.setIngredient('A', Material.AMETHYST_SHARD);
            recipe.setIngredient('S', Material.SOUL_SAND);
            recipe.setIngredient('N', Material.NETHER_STAR);
            recipe.setIngredient('O', Material.OBSIDIAN);
            recipe.setIngredient('C', Material.CRYING_OBSIDIAN);

            Bukkit.addRecipe(recipe);
            plugin.getLogger().info("[SoulStone] Registered authentic Soul Stone crafting recipe.");
        } catch (Throwable t) {
            plugin.getLogger().warning("[SoulStone] Could not register Soul Stone recipe: " + t.getMessage());
        }
    }
}
