package com.roopkotha.soulstone.database;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Authoritative Server-Side Global Ownership Registry for the Soul Stone.
 * Enforces the strict rule: EXACTLY ONE SOUL STONE OWNER WORLDWIDE.
 * 
 * Features:
 * 1. Persistent storage in soul_stone_ownership.yml (survives server restarts).
 * 2. Atomic ownership acquisition and release (prevents race conditions & second-account bypasses).
 * 3. Authoritative validation for crafting, abilities, commands, and PvP extraction.
 * 4. Anti-duplication inventory integrity verification.
 */
public class SoulStoneOwnershipManager {

    private final SoulStonePlugin plugin;
    private final File dataFile;
    private YamlConfiguration config;

    private UUID ownerUUID = null;
    private String ownerName = null;
    private long acquiredAt = 0L;
    private String acquisitionType = null;
    private boolean active = false;

    public SoulStoneOwnershipManager(SoulStonePlugin plugin) {
        this.plugin = plugin;
        this.dataFile = new File(plugin.getDataFolder(), "soul_stone_ownership.yml");
        load();
    }

    /**
     * Loads the global owner state from disk.
     */
    public synchronized void load() {
        if (!dataFile.exists()) {
            dataFile.getParentFile().mkdirs();
            try {
                dataFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not create soul_stone_ownership.yml", e);
            }
        }

        config = YamlConfiguration.loadConfiguration(dataFile);
        this.active = config.getBoolean("active", false);
        String uuidStr = config.getString("owner_uuid", null);

        if (active && uuidStr != null && !uuidStr.trim().isEmpty()) {
            try {
                this.ownerUUID = UUID.fromString(uuidStr.trim());
                this.ownerName = config.getString("owner_name", "Unknown Monarch");
                this.acquiredAt = config.getLong("acquired_at", System.currentTimeMillis());
                this.acquisitionType = config.getString("acquisition_type", "UNKNOWN");
                plugin.getLogger().info(String.format("[SoulStone] Loaded Authoritative Soul Stone Owner: %s (%s) [Acquired via %s]",
                        ownerName, ownerUUID, acquisitionType));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("[SoulStone] Invalid UUID in soul_stone_ownership.yml: " + uuidStr);
                this.active = false;
                this.ownerUUID = null;
                this.ownerName = null;
            }
        } else {
            this.active = false;
            this.ownerUUID = null;
            this.ownerName = null;
            plugin.getLogger().info("[SoulStone] No active Soul Stone owner registered. Crafting is unreserved.");
        }
    }

    /**
     * Persists the global owner state to disk immediately.
     */
    public synchronized void save() {
        if (config == null) {
            config = new YamlConfiguration();
        }

        config.set("active", active);
        config.set("owner_uuid", ownerUUID != null ? ownerUUID.toString() : null);
        config.set("owner_name", ownerName);
        config.set("acquired_at", acquiredAt);
        config.set("acquisition_type", acquisitionType);

        try {
            config.save(dataFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not save soul_stone_ownership.yml", e);
        }
    }

    /**
     * Returns true if there is an active, registered global owner of the Soul Stone.
     */
    public synchronized boolean hasGlobalOwner() {
        return active && ownerUUID != null;
    }

    /**
     * Returns the UUID of the current global owner, or null if unowned.
     */
    public synchronized UUID getGlobalOwnerUUID() {
        return (active && ownerUUID != null) ? ownerUUID : null;
    }

    /**
     * Returns the username of the current global owner, or null if unowned.
     */
    public synchronized String getGlobalOwnerName() {
        return (active && ownerUUID != null) ? ownerName : null;
    }

    /**
     * Checks if the given UUID is the registered active global owner.
     */
    public synchronized boolean isOwner(UUID uuid) {
        if (uuid == null || !active || ownerUUID == null) return false;
        return ownerUUID.equals(uuid);
    }

    /**
     * Checks if the given Player is the registered active global owner.
     */
    public synchronized boolean isOwner(Player player) {
        if (player == null) return false;
        return isOwner(player.getUniqueId());
    }

    /**
     * Atomically acquires ownership of the Soul Stone for a player.
     * Guaranteed thread-safe: Exactly ONE player can succeed.
     * 
     * @return true if ownership was successfully acquired, false if already owned or blocked.
     */
    public synchronized boolean acquireOwnership(Player player, String type) {
        if (player == null) return false;
        UUID playerUUID = player.getUniqueId();

        // 1. If someone else already owns the Soul Stone, reject immediately!
        if (hasGlobalOwner() && !ownerUUID.equals(playerUUID)) {
            plugin.getLogger().warning(String.format("[SoulStone] Ownership acquisition rejected for %s (%s). Current owner: %s (%s).",
                    player.getName(), playerUUID, ownerName, ownerUUID));
            return false;
        }

        // 2. If this player already has a stone in inventory, reject duplicate acquisition!
        if (hasSoulStoneInInventory(player)) {
            plugin.getLogger().warning(String.format("[SoulStone] Duplicate acquisition rejected for %s (%s): already has stone.",
                    player.getName(), playerUUID));
            return false;
        }

        // 3. Register ownership
        this.ownerUUID = playerUUID;
        this.ownerName = player.getName();
        this.acquiredAt = System.currentTimeMillis();
        this.acquisitionType = type;
        this.active = true;

        save();

        plugin.getLogger().info(String.format("[SoulStone] GLOBAL OWNERSHIP GRANTED: %s (%s) via %s.",
                ownerName, ownerUUID, acquisitionType));
        return true;
    }

    /**
     * Releases ownership of the Soul Stone (e.g. upon owner death dissipation).
     * Unlocks the crafting recipe for all players.
     */
    public synchronized boolean releaseOwnership(UUID uuid, String reason) {
        if (!isOwner(uuid)) {
            return false;
        }

        String prevOwner = ownerName;
        this.active = false;
        this.ownerUUID = null;
        this.ownerName = null;
        this.acquiredAt = 0L;
        this.acquisitionType = null;

        save();

        plugin.getLogger().info(String.format("[SoulStone] GLOBAL OWNERSHIP RELEASED from %s (%s) [Reason: %s]. Crafting is now unlocked.",
                prevOwner, uuid, reason));
        return true;
    }

    /**
     * Admin forced ownership assignment.
     */
    public synchronized void forceSetOwner(Player target, String type) {
        if (target == null) return;
        this.ownerUUID = target.getUniqueId();
        this.ownerName = target.getName();
        this.acquiredAt = System.currentTimeMillis();
        this.acquisitionType = type;
        this.active = true;
        save();
        plugin.getLogger().info(String.format("[SoulStone] Admin forced ownership to %s (%s).", ownerName, ownerUUID));
    }

    /**
     * Admin forced reset of global ownership.
     */
    public synchronized void forceResetOwner(String reason) {
        String prev = ownerName != null ? ownerName : "None";
        this.active = false;
        this.ownerUUID = null;
        this.ownerName = null;
        this.acquiredAt = 0L;
        this.acquisitionType = null;
        save();
        plugin.getLogger().info(String.format("[SoulStone] Admin reset global ownership [Previous: %s, Reason: %s].", prev, reason));
    }

    /**
     * Checks if a player has a legitimate Soul Stone anywhere in their inventory,
     * including main inventory, hotbar, offhand, cursor, or crafting view.
     */
    public boolean hasSoulStoneInInventory(Player player) {
        if (player == null) return false;

        // Inventory contents
        ItemStack[] contents = player.getInventory().getContents();
        for (ItemStack item : contents) {
            if (plugin.getSoulStoneItem().isSoulStone(item)) {
                return true;
            }
        }

        // Offhand
        if (plugin.getSoulStoneItem().isSoulStone(player.getInventory().getItemInOffHand())) {
            return true;
        }

        // Cursor
        if (plugin.getSoulStoneItem().isSoulStone(player.getItemOnCursor())) {
            return true;
        }

        // Open top inventory
        try {
            if (player.getOpenInventory() != null && player.getOpenInventory().getTopInventory() != null) {
                for (ItemStack item : player.getOpenInventory().getTopInventory().getContents()) {
                    if (plugin.getSoulStoneItem().isSoulStone(item)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}

        return false;
    }

    /**
     * Enforces anti-duplication integrity on an online player.
     * 1. If a non-owner has a Soul Stone, it is completely purged.
     * 2. If the owner has more than one Soul Stone, excess items are purged so exactly 1 remains.
     */
    public synchronized void enforcePlayerIntegrity(Player player) {
        if (player == null || !player.isOnline()) return;

        boolean isRegisteredOwner = isOwner(player);
        int stoneCount = 0;

        // Check main inventory
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            ItemStack item = player.getInventory().getItem(i);
            if (plugin.getSoulStoneItem().isSoulStone(item)) {
                stoneCount += item.getAmount();
                if (!isRegisteredOwner || stoneCount > 1) {
                    player.getInventory().setItem(i, null);
                }
            }
        }

        // Check offhand
        ItemStack offhand = player.getInventory().getItemInOffHand();
        if (plugin.getSoulStoneItem().isSoulStone(offhand)) {
            stoneCount += offhand.getAmount();
            if (!isRegisteredOwner || stoneCount > 1) {
                player.getInventory().setItemInOffHand(null);
            }
        }

        // Check cursor
        ItemStack cursor = player.getItemOnCursor();
        if (plugin.getSoulStoneItem().isSoulStone(cursor)) {
            stoneCount += cursor.getAmount();
            if (!isRegisteredOwner || stoneCount > 1) {
                player.setItemOnCursor(null);
            }
        }

        if (!isRegisteredOwner && stoneCount > 0) {
            player.sendMessage("§c§l[SOUL STONE] §cYou are not the registered Soul Stone owner! The unauthorized artifact dissolved.");
            plugin.getLogger().warning(String.format("[SECURITY] Purged %d unauthorized Soul Stone(s) from %s (%s). Registered owner is: %s (%s).",
                    stoneCount, player.getName(), player.getUniqueId(), ownerName, ownerUUID));
            player.updateInventory();
        } else if (isRegisteredOwner && stoneCount > 1) {
            plugin.getLogger().warning(String.format("[SECURITY] Purged %d duplicate Soul Stone(s) from owner %s. Retained exactly 1.",
                    stoneCount - 1, player.getName()));
            player.updateInventory();
        }
    }
}
