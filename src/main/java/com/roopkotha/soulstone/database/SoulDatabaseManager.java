package com.roopkotha.soulstone.database;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Global database manager that enforces:
 * "ONE REAL PLAYER UUID = ONE EXTRACTED SHADOW = ONE OWNER"
 */
public class SoulDatabaseManager {

    private final SoulStonePlugin plugin;
    private final File databaseFile;
    private YamlConfiguration databaseConfig;

    // Single source of truth: victimUUID -> ExtractedSoul
    private final Map<UUID, ExtractedSoul> globalSoulsByVictim = new ConcurrentHashMap<>();

    // Permanently released soul records (victimUUID -> released ExtractedSoul snapshot)
    private final Map<UUID, ExtractedSoul> releasedSoulsByVictim = new ConcurrentHashMap<>();

    // Pending offline release notifications (victimUUID)
    private final Set<UUID> pendingReleaseNotifications = ConcurrentHashMap.newKeySet();

    // Owner cooldowns: ownerUUID -> nextAllowedExtractionEpochMillis
    private final Map<UUID, Long> ownerCooldowns = new ConcurrentHashMap<>();

    // Victim cooldowns: victimUUID -> nextAllowedExtractionEpochMillis (anti-farming)
    private final Map<UUID, Long> victimCooldowns = new ConcurrentHashMap<>();

    public SoulDatabaseManager(SoulStonePlugin plugin) {
        this.plugin = plugin;
        this.databaseFile = new File(plugin.getDataFolder(), "extracted_souls.yml");
        loadDatabase();
    }

    public synchronized void loadDatabase() {
        globalSoulsByVictim.clear();
        releasedSoulsByVictim.clear();
        pendingReleaseNotifications.clear();
        if (!databaseFile.exists()) {
            databaseFile.getParentFile().mkdirs();
            try {
                databaseFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Failed to create extracted_souls.yml: " + e.getMessage());
            }
        }

        databaseConfig = YamlConfiguration.loadConfiguration(databaseFile);
        ConfigurationSection soulsSection = databaseConfig.getConfigurationSection("souls");
        if (soulsSection != null) {
            for (String key : soulsSection.getKeys(false)) {
                try {
                    ConfigurationSection soulSection = soulsSection.getConfigurationSection(key);
                    if (soulSection != null) {
                        ExtractedSoul soul = ExtractedSoul.loadFromSection(soulSection);
                        if (soul.isReleased() || soul.getOwnerUUID() == null) {
                            soul.releaseOwnership();
                            releasedSoulsByVictim.put(soul.getVictimUUID(), soul);
                        } else {
                            globalSoulsByVictim.put(soul.getVictimUUID(), soul);
                        }
                    }
                } catch (Exception e) {
                    plugin.getLogger().warning("Failed to load soul entry '" + key + "': " + e.getMessage());
                }
            }
        }

        ConfigurationSection releasedSection = databaseConfig.getConfigurationSection("released_souls");
        if (releasedSection != null) {
            for (String key : releasedSection.getKeys(false)) {
                try {
                    ConfigurationSection soulSection = releasedSection.getConfigurationSection(key);
                    if (soulSection != null) {
                        ExtractedSoul soul = ExtractedSoul.loadFromSection(soulSection);
                        soul.releaseOwnership();
                        releasedSoulsByVictim.put(soul.getVictimUUID(), soul);
                    }
                } catch (Exception e) {
                    plugin.getLogger().warning("Failed to load released soul entry '" + key + "': " + e.getMessage());
                }
            }
        }

        for (String uuidStr : databaseConfig.getStringList("pending_release_notifications")) {
            try {
                pendingReleaseNotifications.add(UUID.fromString(uuidStr));
            } catch (Exception ignored) {}
        }

        plugin.getLogger().info("Loaded " + globalSoulsByVictim.size() + " unique shadow soul(s) and " +
                releasedSoulsByVictim.size() + " released record(s) from database.");
    }

    public synchronized void saveDatabase() {
        if (databaseConfig == null) {
            databaseConfig = new YamlConfiguration();
        }
        databaseConfig.set("souls", null); // clear section
        ConfigurationSection soulsSection = databaseConfig.createSection("souls");

        for (ExtractedSoul soul : globalSoulsByVictim.values()) {
            if (soul.isReleased() || soul.getOwnerUUID() == null) continue;
            ConfigurationSection s = soulsSection.createSection(soul.getVictimUUID().toString());
            soul.saveToSection(s);
        }

        databaseConfig.set("released_souls", null);
        ConfigurationSection releasedSection = databaseConfig.createSection("released_souls");
        for (ExtractedSoul soul : releasedSoulsByVictim.values()) {
            ConfigurationSection s = releasedSection.createSection(soul.getVictimUUID().toString());
            soul.saveToSection(s);
        }

        List<String> pendingList = new ArrayList<>();
        for (UUID id : pendingReleaseNotifications) {
            pendingList.add(id.toString());
        }
        databaseConfig.set("pending_release_notifications", pendingList);

        try {
            File parent = databaseFile.getParentFile();
            if (parent != null && !parent.exists()) {
                parent.mkdirs();
            }
            File tempFile = new File(parent, databaseFile.getName() + ".tmp");
            databaseConfig.save(tempFile);
            try {
                Files.move(tempFile.toPath(), databaseFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tempFile.toPath(), databaseFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save extracted_souls.yml: " + e.getMessage());
        }
    }

    /**
     * Checks if this victim UUID has already been extracted anywhere in the world.
     */
    public boolean isSoulExtracted(UUID victimUUID) {
        return globalSoulsByVictim.containsKey(victimUUID);
    }

    public ExtractedSoul getSoul(UUID victimUUID) {
        return globalSoulsByVictim.get(victimUUID);
    }

    /**
     * Strict duplicate, suicide, and permission validation.
     * Displays: "SOUL ALREADY CLAIMED" if already registered.
     */
    public synchronized boolean canExtract(Player killer, Player victim) {
        if (killer == null || victim == null) return false;

        UUID victimUUID = victim.getUniqueId();
        UUID killerUUID = killer.getUniqueId();

        // 1. Suicide / Self-kill check (can be toggled in config for solo testing)
        boolean allowSelf = plugin.getConfig().getBoolean("extraction.allow_self_kill_extraction", false);
        if (!allowSelf && killerUUID.equals(victimUUID)) {
            killer.sendMessage("§c§l[SOUL STONE] §cYou cannot extract your own soul.");
            return false;
        }

        // 2. Permission check
        if (!killer.hasPermission("soulstone.extract")) {
            killer.sendMessage("§c§l[SOUL STONE] §cYou lack the power to extract souls.");
            return false;
        }

        // 3. MANDATORY RULE: ONE REAL PLAYER UUID = ONE EXTRACTED SHADOW = ONE OWNER
        if (isSoulExtracted(victimUUID)) {
            ExtractedSoul existing = getSoul(victimUUID);
            String ownerDisplay = existing.getOwnerName();
            if (existing.getOwnerUUID().equals(killerUUID)) {
                killer.sendTitle("§c§lSOUL ALREADY CLAIMED", "§7" + victim.getName() + " is already in your Shadow Army.", 10, 45, 15);
                killer.sendMessage("§c§l[SOUL STONE] §cSOUL ALREADY CLAIMED: §f" + victim.getName() + " §7is already registered in your Shadow Army.");
            } else {
                killer.sendTitle("§c§lSOUL ALREADY CLAIMED", "§7" + victim.getName() + " is claimed by " + ownerDisplay + ".", 10, 45, 15);
                killer.sendMessage("§c§l[SOUL STONE] §cSOUL ALREADY CLAIMED: §f" + victim.getName() + " §7already belongs to " + ownerDisplay + ".");
            }
            killer.playSound(killer.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.6f);
            return false;
        }

        // 4. Victim Cooldown (anti-farming protection)
        long now = System.currentTimeMillis();
        int victimCd = plugin.getConfig().getInt("extraction.victim_cooldown_seconds", 0);
        if (victimCd > 0) {
            Long victimExpiry = victimCooldowns.get(victimUUID);
            if (victimExpiry != null && now < victimExpiry) {
                long remaining = (victimExpiry - now) / 1000;
                killer.sendMessage("§c§l[SOUL STONE] §cThis soul's spiritual energy is too unstable (" + remaining + "s cooldown).");
                return false;
            }
        }

        // 5. Killer Cooldown
        int ownerCd = plugin.getConfig().getInt("extraction.owner_cooldown_seconds", 0);
        if (ownerCd > 0) {
            Long killerExpiry = ownerCooldowns.get(killerUUID);
            if (killerExpiry != null && now < killerExpiry) {
                long remaining = (killerExpiry - now) / 1000;
                killer.sendMessage("§c§l[SOUL STONE] §cYour Soul Stone is recharging (" + remaining + "s remaining).");
                return false;
            }
        }

        // 6. Max Army Capacity check
        int maxCapacity = plugin.getConfig().getInt("army.max_capacity", 50);
        int currentArmySize = getArmyForOwner(killerUUID).size();
        if (currentArmySize >= maxCapacity) {
            killer.sendMessage("§c§l[SOUL STONE] §cYour Shadow Legion is at capacity (" + currentArmySize + "/" + maxCapacity + "). Dismiss or release souls first.");
            return false;
        }

        return true;
    }

    /**
     * Atomically extracts the soul and records ownership.
     */
    public synchronized ExtractedSoul extractSoul(Player killer, Player victim) {
        return extractSoul(killer, victim, "UNKNOWN", killer.getInventory().getItemInMainHand());
    }

    /**
     * Atomically extracts the soul with full combat attribution details.
     */
    public synchronized ExtractedSoul extractSoul(Player killer, Player victim, String damageSource, ItemStack weaponUsed) {
        if (!canExtract(killer, victim)) {
            return null;
        }

        UUID victimUUID = victim.getUniqueId();
        UUID killerUUID = killer.getUniqueId();

        // Calculate stats derived from the fallen player
        int victimLevel = Math.max(1, victim.getLevel());
        double victimMaxHealth = 20.0;
        if (victim.getAttribute(Attribute.MAX_HEALTH) != null) {
            victimMaxHealth = victim.getAttribute(Attribute.MAX_HEALTH).getValue();
        }

        ShadowRank rank = ShadowRank.calculateRank(victimLevel, victimMaxHealth);

        // Fetch config overrides if any
        double health = plugin.getConfig().getDouble("ranks." + rank.name().toLowerCase() + ".health", rank.getBaseHealth());
        double damage = plugin.getConfig().getDouble("ranks." + rank.name().toLowerCase() + ".damage", rank.getBaseDamage());
        double speed = plugin.getConfig().getDouble("ranks." + rank.name().toLowerCase() + ".speed", rank.getBaseSpeed());

        ExtractedSoul soul = new ExtractedSoul(
                victimUUID,
                victim.getName(),
                killerUUID,
                killer.getName(),
                rank,
                victimLevel,
                health,
                damage,
                speed,
                System.currentTimeMillis()
        );

        // Capture death location
        soul.updateLocation(victim.getLocation());

        // Dynamically capture, transform, and permanently store the player's custom shadow appearance
        if (plugin.getSkinManager() != null) {
            plugin.getSkinManager().applyImmediateLocalSkin(victim, soul);
            plugin.getSkinManager().processAndSaveSkin(victim, soul);
        }

        // Put into global database atomically
        globalSoulsByVictim.put(victimUUID, soul);

        // Set cooldowns if enabled
        int ownerCd = plugin.getConfig().getInt("extraction.owner_cooldown_seconds", 0);
        int victimCd = plugin.getConfig().getInt("extraction.victim_cooldown_seconds", 0);
        if (ownerCd > 0) {
            ownerCooldowns.put(killerUUID, System.currentTimeMillis() + (ownerCd * 1000L));
        }
        if (victimCd > 0) {
            victimCooldowns.put(victimUUID, System.currentTimeMillis() + (victimCd * 1000L));
        }

        // Persist to disk immediately
        saveDatabase();

        String weaponName = (weaponUsed != null && weaponUsed.getType() != org.bukkit.Material.AIR)
                ? weaponUsed.getType().name() : "UNARMED";
        plugin.getLogger().info(String.format("REAL PLAYER DEATH EXTRACTED: Victim %s (%s) killed by %s (%s) via %s [Weapon: %s].",
                victim.getName(), victimUUID, killer.getName(), killerUUID, damageSource, weaponName));

        return soul;
    }

    /**
     * Directly registers an extracted soul into the database (used by test/admin commands or migration).
     */
    public synchronized void registerSoulDirect(ExtractedSoul soul) {
        if (soul == null) return;
        globalSoulsByVictim.put(soul.getVictimUUID(), soul);
        saveDatabase();
    }

    /**
     * Derives real-time, persistent Army counts directly from registry records.
     */
    public ArmyStats getArmyStatsForOwner(UUID ownerUUID) {
        List<ExtractedSoul> army = getArmyForOwner(ownerUUID);
        int total = army.size();
        int summoned = 0;
        int stored = 0;
        int recovering = 0;
        int available = 0;

        for (ExtractedSoul soul : army) {
            if (soul.isRecovering()) {
                recovering++;
            } else if (soul.isSummoned()) {
                summoned++;
            } else {
                stored++;
                available++;
            }
        }

        int capacity = plugin.getConfig().getInt("army.max_capacity", 50);
        return new ArmyStats(total, summoned, stored, recovering, available, capacity);
    }

    /**
     * Retrieves all shadow soldiers belonging to a specific master.
     */
    public List<ExtractedSoul> getArmyForOwner(UUID ownerUUID) {
        List<ExtractedSoul> army = new ArrayList<>();
        if (ownerUUID == null) return army;
        for (ExtractedSoul soul : globalSoulsByVictim.values()) {
            if (!soul.isReleased() && soul.getOwnerUUID() != null && soul.getOwnerUUID().equals(ownerUUID)) {
                army.add(soul);
            }
        }
        army.sort(Comparator.comparingInt((ExtractedSoul s) -> s.getRank().getTier()).reversed());
        return army;
    }

    /**
     * Allows owner to release a soul forever.
     */
    public synchronized boolean releaseSoul(UUID victimUUID, UUID requesterUUID) {
        if (victimUUID == null || requesterUUID == null) return false;
        ExtractedSoul soul = globalSoulsByVictim.get(victimUUID);
        if (soul == null || soul.isReleased() || soul.getOwnerUUID() == null) return false;
        if (!soul.getOwnerUUID().equals(requesterUUID)) return false;

        globalSoulsByVictim.remove(victimUUID);
        soul.releaseOwnership();
        releasedSoulsByVictim.put(victimUUID, soul);
        saveDatabase();
        return true;
    }

    /**
     * Atomically releases an extracted soul when the original player dies.
     * Returns the previous owner's UUID if a soul was released, or null if none was bound.
     */
    public synchronized UUID releaseSoulOnDeath(UUID victimUUID, boolean queueOfflineNotification) {
        if (victimUUID == null) return null;
        ExtractedSoul soul = globalSoulsByVictim.get(victimUUID);
        if (soul == null || soul.isReleased() || soul.getOwnerUUID() == null) {
            return null;
        }

        UUID previousOwnerUUID = soul.getOwnerUUID();
        globalSoulsByVictim.remove(victimUUID);
        soul.releaseOwnership();
        releasedSoulsByVictim.put(victimUUID, soul);

        if (queueOfflineNotification) {
            pendingReleaseNotifications.add(victimUUID);
        }

        saveDatabase();
        return previousOwnerUUID;
    }

    public ExtractedSoul getReleasedSoul(UUID victimUUID) {
        return releasedSoulsByVictim.get(victimUUID);
    }

    public boolean hasPendingReleaseNotification(UUID playerUUID) {
        return playerUUID != null && pendingReleaseNotifications.contains(playerUUID);
    }

    public synchronized boolean consumePendingReleaseNotification(UUID playerUUID) {
        if (playerUUID == null) return false;
        if (pendingReleaseNotifications.remove(playerUUID)) {
            saveDatabase();
            return true;
        }
        return false;
    }

    public Collection<ExtractedSoul> getAllSouls() {
        return Collections.unmodifiableCollection(globalSoulsByVictim.values());
    }
}
