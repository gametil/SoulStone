package com.roopkotha.soulstone.listeners;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/**
 * Guarantees Soul Stone item permanence and soulbound security:
 * 1. Cannot be dropped onto the ground (Q key or dragging out of inventory).
 * 2. Cannot be stored into chests, barrels, shulker boxes, ender chests, hoppers, dispensers, or any container.
 * 3. Cannot be inserted into bundles.
 * 4. Cannot be moved or extracted by hoppers or droppers (fixing hopper glitches).
 * 5. Cannot be placed on item frames or armor stands.
 * 6. Cannot exist as a dropped Item entity in the world (any spawned entity is instantly purged).
 */
public class SoulStoneProtectionListener implements Listener {

    private final SoulStonePlugin plugin;

    public SoulStoneProtectionListener(SoulStonePlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Prevents players from dropping the Soul Stone on the ground (via Q or drag-and-drop).
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        Item itemDrop = event.getItemDrop();
        if (itemDrop == null || itemDrop.getItemStack() == null) return;

        if (plugin.getSoulStoneItem().isSoulStone(itemDrop.getItemStack())) {
            event.setCancelled(true);
            Player player = event.getPlayer();
            player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone is soulbound and cannot be dropped or discarded!");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
        }
    }

    /**
     * Prevents placing or moving the Soul Stone into any container (Chests, Hoppers, Barrels, Shulkers, Bundles, etc.).
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        ItemStack cursor = event.getCursor();
        ItemStack current = event.getCurrentItem();
        Inventory clickedInv = event.getClickedInventory();
        Inventory topInv = event.getView().getTopInventory();

        boolean cursorIsStone = plugin.getSoulStoneItem().isSoulStone(cursor);
        boolean currentIsStone = plugin.getSoulStoneItem().isSoulStone(current);

        // 1. Check Bundle Interaction (1.21+ bundles)
        if (cursor != null && current != null) {
            String cursorTypeName = cursor.getType().name();
            String currentTypeName = current.getType().name();
            if ((cursorTypeName.contains("BUNDLE") && currentIsStone) || (currentTypeName.contains("BUNDLE") && cursorIsStone)) {
                event.setCancelled(true);
                player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone cannot be stored inside bundles!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
                return;
            }
        }

        // 2. Drop click (Q or Ctrl+Q inside inventory)
        if (event.getClick() == ClickType.DROP || event.getClick() == ClickType.CONTROL_DROP) {
            if (currentIsStone) {
                event.setCancelled(true);
                player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone is soulbound and cannot be discarded!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
                return;
            }
        }

        // 3. Prevent clicking with Soul Stone on cursor into any non-player container
        if (cursorIsStone) {
            if (clickedInv != null && isContainer(clickedInv)) {
                event.setCancelled(true);
                player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone cannot be placed inside containers or storage!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
                return;
            }
        }

        // 4. Prevent Shift-clicking Soul Stone from player inventory into a container
        if (event.isShiftClick() && currentIsStone) {
            if (topInv != null && isContainer(topInv)) {
                event.setCancelled(true);
                player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone cannot be stored in containers!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
                return;
            }
        }

        // 5. Prevent Hotbar Number Key swap (1-9) into a container
        if (event.getClick() == ClickType.NUMBER_KEY) {
            if (clickedInv != null && isContainer(clickedInv)) {
                int hotbarSlot = event.getHotbarButton();
                if (hotbarSlot >= 0 && hotbarSlot < 9) {
                    ItemStack hotbarItem = player.getInventory().getItem(hotbarSlot);
                    if (plugin.getSoulStoneItem().isSoulStone(hotbarItem)) {
                        event.setCancelled(true);
                        player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone cannot be moved into containers!");
                        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
                        return;
                    }
                }
            }
        }

        // 6. Prevent Swap Offhand key (F) into a container
        if (event.getClick() == ClickType.SWAP_OFFHAND) {
            if (clickedInv != null && isContainer(clickedInv)) {
                ItemStack offhandItem = player.getInventory().getItemInOffHand();
                if (plugin.getSoulStoneItem().isSoulStone(offhandItem)) {
                    event.setCancelled(true);
                    player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone cannot be moved into containers!");
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
                    return;
                }
            }
        }
    }

    /**
     * Prevents dragging the Soul Stone across slots into any container.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        if (plugin.getSoulStoneItem().isSoulStone(event.getOldCursor())) {
            Inventory topInv = event.getView().getTopInventory();
            if (topInv != null && isContainer(topInv)) {
                int topSize = topInv.getSize();
                for (int slot : event.getRawSlots()) {
                    if (slot < topSize) {
                        event.setCancelled(true);
                        player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone cannot be dragged into containers!");
                        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
                        return;
                    }
                }
            }
        }
    }

    /**
     * Fixes Hopper Glitch: Prevents hoppers, droppers, and dispensers from moving the Soul Stone.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryMoveItem(InventoryMoveItemEvent event) {
        if (plugin.getSoulStoneItem().isSoulStone(event.getItem())) {
            event.setCancelled(true);
        }
    }

    /**
     * Fixes Hopper Glitch: Prevents hoppers and minecarts from picking up the Soul Stone from the ground.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onInventoryPickupItem(InventoryPickupItemEvent event) {
        Item item = event.getItem();
        if (item != null && item.getItemStack() != null) {
            if (plugin.getSoulStoneItem().isSoulStone(item.getItemStack())) {
                event.setCancelled(true);
                item.remove(); // Obliterate the item immediately
            }
        }
    }

    /**
     * Prevents placing the Soul Stone onto Item Frames, Glow Item Frames, Armor Stands, etc.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        ItemStack main = player.getInventory().getItemInMainHand();
        ItemStack off = player.getInventory().getItemInOffHand();

        if (plugin.getSoulStoneItem().isSoulStone(main) || plugin.getSoulStoneItem().isSoulStone(off)) {
            org.bukkit.entity.Entity entity = event.getRightClicked();
            if (entity instanceof ItemFrame || entity.getType().name().contains("FRAME") ||
                entity.getType().name().contains("ARMOR_STAND") || entity.getType().name().contains("ALLAY")) {
                event.setCancelled(true);
                player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone cannot be placed onto entities or item frames!");
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.7f);
            }
        }
    }

    /**
     * Absolute Ground Entity Purge: Cancels any Soul Stone Item entity from ever spawning in the world,
     * EXCEPT for authentic Crafting Trial drops from defeating the Shadow Guardian.
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onItemSpawnLowest(ItemSpawnEvent event) {
        Item item = event.getEntity();
        if (item != null && item.getItemStack() != null) {
            if (plugin.getSoulStoneItem().isSoulStone(item.getItemStack())) {
                if (plugin.getCraftTrialManager() != null &&
                    item.getPersistentDataContainer().has(plugin.getCraftTrialManager().getLegitimateDropKey(), org.bukkit.persistence.PersistentDataType.BYTE)) {
                    return; // Allow legitimate trial drop!
                }
                event.setCancelled(true);
                item.remove();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onItemSpawnHighest(ItemSpawnEvent event) {
        Item item = event.getEntity();
        if (item != null && item.getItemStack() != null) {
            if (plugin.getSoulStoneItem().isSoulStone(item.getItemStack())) {
                if (plugin.getCraftTrialManager() != null &&
                    item.getPersistentDataContainer().has(plugin.getCraftTrialManager().getLegitimateDropKey(), org.bukkit.persistence.PersistentDataType.BYTE)) {
                    return; // Allow legitimate trial drop!
                }
                event.setCancelled(true);
                item.remove();
            }
        }
    }

    /**
     * Authoritative Pickup Handler:
     * When a player picks up the legitimate dropped Soul Stone after defeating the Shadow Guardian,
     * atomically register global ownership and trigger victory fanfare!
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPickupItem(org.bukkit.event.entity.EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player player = (Player) event.getEntity();
        Item item = event.getItem();
        if (item == null || item.getItemStack() == null) return;

        if (plugin.getSoulStoneItem().isSoulStone(item.getItemStack())) {
            synchronized (plugin.getOwnershipManager()) {
                if (plugin.getOwnershipManager().hasGlobalOwner()) {
                    UUID owner = plugin.getOwnershipManager().getGlobalOwnerUUID();
                    if (!player.getUniqueId().equals(owner)) {
                        event.setCancelled(true);
                        player.sendMessage("§c§l[SOUL STONE] §cThe Soul Stone rejects you! It belongs to " + plugin.getOwnershipManager().getGlobalOwnerName());
                        return;
                    }
                    if (plugin.getOwnershipManager().hasSoulStoneInInventory(player)) {
                        event.setCancelled(true);
                        item.remove();
                        player.sendMessage("§c§l[SOUL STONE] §cYou already possess the Soul Stone! Duplicate purged.");
                        return;
                    }
                } else {
                    // Legitimate claim from trial drop!
                    plugin.getOwnershipManager().acquireOwnership(player, "TRIAL_DROP");
                    player.sendTitle("§6§l✦ SOUL STONE CLAIMED ✦", "§dArtifact of the Shadow Monarch", 10, 55, 15);
                    player.sendMessage("§5§l━━━━━━━━━ [ SOUL STONE CLAIMED ] ━━━━━━━━━");
                    player.sendMessage("§eYou have conquered the Shadow Trial and claimed the §6✦ Soul Stone ✦§e!");
                    player.sendMessage("§7You are now registered as the authoritative §5Shadow Monarch§7.");
                    player.sendMessage("§7Right-click to open your Shadow Army, or sneak + right-click to summon soldiers.");
                    player.sendMessage("§5§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
                    player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.2f);
                    player.playSound(player.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 0.8f);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(org.bukkit.event.player.PlayerJoinEvent event) {
        if (plugin.getOwnershipManager() != null) {
            plugin.getOwnershipManager().enforcePlayerIntegrity(event.getPlayer());
        }
    }

    /**
     * Helper to identify if an inventory belongs to an external container/storage (chest, barrel, hopper, etc.).
     */
    private boolean isContainer(Inventory inv) {
        if (inv == null) return false;
        InventoryType type = inv.getType();
        
        // Player's own inventory is allowed
        if (type == InventoryType.PLAYER || type == InventoryType.CRAFTING) {
            return false;
        }

        // All storage and processing containers are blocked
        return type == InventoryType.CHEST ||
               type == InventoryType.DISPENSER ||
               type == InventoryType.DROPPER ||
               type == InventoryType.FURNACE ||
               type == InventoryType.HOPPER ||
               type == InventoryType.SHULKER_BOX ||
               type == InventoryType.BARREL ||
               type == InventoryType.BLAST_FURNACE ||
               type == InventoryType.SMOKER ||
               type == InventoryType.BREWING ||
               type == InventoryType.ENDER_CHEST ||
               type == InventoryType.ANVIL ||
               type == InventoryType.SMITHING ||
               type == InventoryType.GRINDSTONE ||
               type == InventoryType.LOOM ||
               type == InventoryType.CARTOGRAPHY ||
               type == InventoryType.STONECUTTER ||
               type == InventoryType.MERCHANT ||
               type == InventoryType.BEACON ||
               type == InventoryType.LECTERN ||
               type.name().contains("CRAFTER") ||
               type.name().contains("CAMPFIRE");
    }
}
