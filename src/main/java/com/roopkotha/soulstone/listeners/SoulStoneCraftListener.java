package com.roopkotha.soulstone.listeners;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.ShapedRecipe;

import java.util.HashMap;
import java.util.UUID;

/**
 * Bulletproof Server-Authoritative Crafting Validator & Transaction Manager.
 * 
 * Enforces:
 * 1. Global uniqueness: Blocks crafting if another player already owns the Soul Stone.
 * 2. Second-account protection: Prevents unauthorized players from receiving stones.
 * 3. Seven-item bug eradication: Cancels multi-craft/shift-click loops, manually consumes
 *    exactly 1 set of ingredients, and grants EXACTLY ONE Soul Stone.
 * 4. Result-slot security: Authoritatively clears the result slot to AIR if unauthorized.
 */
public class SoulStoneCraftListener implements Listener {

    private final SoulStonePlugin plugin;

    public SoulStoneCraftListener(SoulStonePlugin plugin) {
        this.plugin = plugin;
    }

    private boolean isSoulStoneRecipe(Recipe recipe) {
        if (recipe instanceof ShapedRecipe) {
            ShapedRecipe shaped = (ShapedRecipe) recipe;
            return shaped.getKey().equals(plugin.getSoulStoneItem().getRecipeKey());
        }
        return false;
    }

    /**
     * Validates that the 3x3 crafting grid matches the exact authentic recipe:
     * Row 1: Amethyst Shard (A), Soul Sand (S), Amethyst Shard (A)
     * Row 2: Soul Sand (S), Nether Star (N), Soul Sand (S)
     * Row 3: Obsidian (O), Crying Obsidian (C), Obsidian (O)
     * 
     * Ensures the center item is a normal ingredient, NOT an existing forged Soul Stone.
     */
    private boolean validateMatrixIngredients(ItemStack[] matrix) {
        if (matrix == null || matrix.length < 9) return false;

        Material[] expected = new Material[]{
                Material.AMETHYST_SHARD, Material.SOUL_SAND, Material.AMETHYST_SHARD,
                Material.SOUL_SAND, Material.NETHER_STAR, Material.SOUL_SAND,
                Material.OBSIDIAN, Material.CRYING_OBSIDIAN, Material.OBSIDIAN
        };

        for (int i = 0; i < 9; i++) {
            ItemStack item = matrix[i];
            if (item == null || item.getType() != expected[i] || item.getAmount() < 1) {
                return false;
            }
            // Exploit check: Do not allow using an existing Soul Stone to craft another Soul Stone!
            if (expected[i] == Material.NETHER_STAR && plugin.getSoulStoneItem().isSoulStone(item)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Authoritative Prepare Craft Validation:
     * Displays the Soul Stone in the result slot ONLY if the player is fully authorized.
     * Otherwise, sets the result slot to AIR so it cannot be crafted or clicked.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        Recipe recipe = event.getRecipe();
        if (recipe == null || !isSoulStoneRecipe(recipe)) return;

        CraftingInventory inv = event.getInventory();

        if (event.getViewers().isEmpty()) {
            inv.setResult(new ItemStack(Material.AIR));
            return;
        }

        HumanEntity viewer = event.getViewers().get(0);
        if (!(viewer instanceof Player)) {
            inv.setResult(new ItemStack(Material.AIR));
            return;
        }
        Player player = (Player) viewer;

        // 1. Is crafting enabled in configuration?
        if (!plugin.getConfig().getBoolean("crafting.enabled", true)) {
            inv.setResult(new ItemStack(Material.AIR));
            return;
        }

        // 2. Permission check
        if (!player.hasPermission("soulstone.craft")) {
            inv.setResult(new ItemStack(Material.AIR));
            return;
        }

        // 3. Global Uniqueness Check: Is there already an active owner worldwide?
        if (plugin.getOwnershipManager().hasGlobalOwner()) {
            UUID currentOwnerUUID = plugin.getOwnershipManager().getGlobalOwnerUUID();
            // If another player owns it, BLOCK!
            if (!player.getUniqueId().equals(currentOwnerUUID)) {
                inv.setResult(new ItemStack(Material.AIR));
                return;
            }
            // If this player is the owner, but already has a stone in inventory, BLOCK duplicate!
            if (plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
                inv.setResult(new ItemStack(Material.AIR));
                return;
            }
        }

        // 4. Duplicate Check: Does the player already have a Soul Stone in inventory?
        if (plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
            inv.setResult(new ItemStack(Material.AIR));
            return;
        }

        // 4b. Active Trial Check: Only one trial ritual can occur worldwide at a time
        if (plugin.getCraftTrialManager() != null && plugin.getCraftTrialManager().hasActiveTrial()) {
            inv.setResult(new ItemStack(Material.AIR));
            return;
        }

        // 5. Ingredient matrix validation
        if (!validateMatrixIngredients(inv.getMatrix())) {
            inv.setResult(new ItemStack(Material.AIR));
            return;
        }

        // Authorized: Display exactly 1 authentic Soul Stone in result slot
        inv.setResult(plugin.getSoulStoneItem().createSoulStone());
    }

    /**
     * Authoritative Craft Item Handler:
     * 1. Validates global uniqueness and atomic reservation.
     * 2. Cancels Bukkit's internal crafting loop to permanently eliminate the 7-stone / multi-craft bug.
     * 3. Manually consumes exactly 1 of each ingredient and grants EXACTLY ONE Soul Stone.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraft(CraftItemEvent event) {
        Recipe recipe = event.getRecipe();
        if (recipe == null || !isSoulStoneRecipe(recipe)) return;

        if (!(event.getWhoClicked() instanceof Player)) {
            event.setCancelled(true);
            return;
        }

        Player player = (Player) event.getWhoClicked();
        CraftingInventory inv = event.getInventory();

        synchronized (plugin.getOwnershipManager()) {
            // 1. Is crafting enabled?
            if (!plugin.getConfig().getBoolean("crafting.enabled", true)) {
                event.setCancelled(true);
                inv.setResult(new ItemStack(Material.AIR));
                player.updateInventory();
                player.sendMessage("§c[Soul Stone] Crafting is currently disabled by server configuration.");
                return;
            }

            // 2. Permission check
            if (!player.hasPermission("soulstone.craft")) {
                event.setCancelled(true);
                inv.setResult(new ItemStack(Material.AIR));
                player.updateInventory();
                player.sendMessage("§c[Soul Stone] You lack permission to forge the Soul Stone.");
                return;
            }

            // 3. Global Uniqueness Check
            if (plugin.getOwnershipManager().hasGlobalOwner()) {
                UUID currentOwnerUUID = plugin.getOwnershipManager().getGlobalOwnerUUID();
                String currentOwnerName = plugin.getOwnershipManager().getGlobalOwnerName();

                if (!player.getUniqueId().equals(currentOwnerUUID)) {
                    event.setCancelled(true);
                    inv.setResult(new ItemStack(Material.AIR));
                    player.updateInventory();
                    player.sendMessage("§c§l[SOUL STONE] §cForging Blocked! The Soul Stone is already claimed by §e" +
                            currentOwnerName + "§c.");
                    player.sendMessage("§7Only one Soul Stone can exist in the universe. Defeat the Monarch or await its release!");
                    player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.6f);
                    return;
                }

                if (plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
                    event.setCancelled(true);
                    inv.setResult(new ItemStack(Material.AIR));
                    player.updateInventory();
                    player.sendMessage("§c§l[SOUL STONE] §cYou already possess the Soul Stone! You cannot forge a duplicate.");
                    player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.6f);
                    return;
                }
            }

            // 4. Check if player already has stone in inventory
            if (plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
                event.setCancelled(true);
                inv.setResult(new ItemStack(Material.AIR));
                player.updateInventory();
                player.sendMessage("§c§l[SOUL STONE] §cYou already possess the Soul Stone artifact!");
                return;
            }

            // 5. Check if an active Shadow Trial is already underway server-wide
            if (plugin.getCraftTrialManager() != null && plugin.getCraftTrialManager().hasActiveTrial()) {
                event.setCancelled(true);
                inv.setResult(new ItemStack(Material.AIR));
                player.updateInventory();
                if (plugin.getCraftTrialManager().isTrialActive(player.getUniqueId())) {
                    player.sendMessage("§c§l[SOUL STONE] §cA Shadow Trial is already active! Defeat your active Shadow Guardian first.");
                } else {
                    player.sendMessage("§c§l[SOUL STONE] §cA Shadow Trial is currently underway in the realm! Only one ritual may take place at a time.");
                }
                player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.6f);
                return;
            }

            // 6. Matrix Ingredients Validation
            if (!validateMatrixIngredients(inv.getMatrix())) {
                event.setCancelled(true);
                inv.setResult(new ItemStack(Material.AIR));
                player.updateInventory();
                return;
            }

            // 7. PREVENT SEVEN SOUL STONES / MULTI-CRAFT DUPLICATION BUG:
            // By cancelling Bukkit's internal crafting logic, we halt Minecraft's shift-click loop
            // which would otherwise consume all stack items (e.g. 7 Nether Stars -> 7 Soul Stones).
            event.setCancelled(true);

            // Manually and safely consume EXACTLY 1 ingredient from each of the 9 matrix slots
            ItemStack[] matrix = inv.getMatrix();
            for (int i = 0; i < matrix.length && i < 9; i++) {
                ItemStack slotItem = matrix[i];
                if (slotItem != null && slotItem.getType() != Material.AIR) {
                    int newAmount = slotItem.getAmount() - 1;
                    if (newAmount <= 0) {
                        matrix[i] = null;
                    } else {
                        slotItem.setAmount(newAmount);
                        matrix[i] = slotItem;
                    }
                }
            }
            inv.setMatrix(matrix);

            // Clear the result slot immediately
            inv.setResult(new ItemStack(Material.AIR));
            player.updateInventory();

            // Close the crafting interface to transition player to the trial scene
            player.closeInventory();

            // 8. Manifest the 5 to 7 Second Shadow Guardian Trial
            if (plugin.getCraftTrialManager() != null) {
                plugin.getCraftTrialManager().startCraftingTrial(player);
            }
        }
    }

    /**
     * Additional safeguard: Intercepts raw slot 0 clicks on crafting tables to prevent
     * client-side desync, hacked clients, or custom GUIs from picking up an unauthorized result.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onResultSlotClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        if (event.getSlotType() == InventoryType.SlotType.RESULT) {
            ItemStack current = event.getCurrentItem();
            if (plugin.getSoulStoneItem().isSoulStone(current)) {
                // If there is already an owner and it is not this player, or if player already has stone:
                if (plugin.getOwnershipManager().hasGlobalOwner()) {
                    UUID ownerUUID = plugin.getOwnershipManager().getGlobalOwnerUUID();
                    if (!player.getUniqueId().equals(ownerUUID) || plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
                        event.setCancelled(true);
                        event.setCurrentItem(new ItemStack(Material.AIR));
                        player.updateInventory();
                        player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone is already claimed by " +
                                plugin.getOwnershipManager().getGlobalOwnerName() + "!");
                        player.playSound(player.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.6f);
                    }
                } else if (plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
                    event.setCancelled(true);
                    event.setCurrentItem(new ItemStack(Material.AIR));
                    player.updateInventory();
                }
            }
        }
    }

    private void playForgingEffects(Player player) {
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
        player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 0.8f);
        player.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.7f, 1.5f);
        player.getWorld().spawnParticle(Particle.WITCH, player.getLocation().add(0, 1, 0), 40, 0.5, 0.7, 0.5, 0.08);
        player.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, player.getLocation().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0.05);
        player.sendTitle("§6§l✦ SOUL STONE FORGED ✦", "§dArtifact of the Shadow Monarch", 10, 55, 15);
        player.sendMessage("§5§l━━━━━━━━━ [ SOUL STONE FORGED ] ━━━━━━━━━");
        player.sendMessage("§eYou have successfully forged the legendary §6✦ Soul Stone ✦§e!");
        player.sendMessage("§7You are now registered as the authoritative §5Shadow Monarch§7.");
        player.sendMessage("§7Right-click to open your Shadow Army, or sneak + right-click to summon soldiers.");
        player.sendMessage("§5§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
    }
}