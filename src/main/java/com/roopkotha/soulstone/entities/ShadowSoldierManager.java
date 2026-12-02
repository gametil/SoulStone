package com.roopkotha.soulstone.entities;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages all active in-game shadow soldier instances and their AI lifecycle.
 * Guarantees: ONE UUID = ONE SHADOW ENTITY = ONE OWNER.
 * Prevents duplicates, handles clean dismissal, and deep-cleans orphaned world entities.
 */
public class ShadowSoldierManager {

    private final SoulStonePlugin plugin;

    // entityUUID -> ShadowSoldier
    private final Map<UUID, ShadowSoldier> activeSoldiersByEntity = new ConcurrentHashMap<>();

    // victimUUID -> ShadowSoldier (ensures only 1 active entity per victim UUID)
    private final Map<UUID, ShadowSoldier> activeSoldiersByVictim = new ConcurrentHashMap<>();

    // Active soul remnants lingering at death locations: victimUUID -> SoulRemnant
    private final Map<UUID, SoulRemnant> activeRemnants = new ConcurrentHashMap<>();

    private BukkitTask aiTask;

    public ShadowSoldierManager(SoulStonePlugin plugin) {
        this.plugin = plugin;
        startAILoop();
    }

    private void startAILoop() {
        aiTask = new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    // Safe snapshot iteration: immune to ConcurrentModificationException
                    List<ShadowSoldier> snapshot = new ArrayList<>(activeSoldiersByEntity.values());
                    for (ShadowSoldier soldier : snapshot) {
                        if (soldier == null) continue;

                        try {
                            if (soldier.getSoulData() != null &&
                                (soldier.getSoulData().isReleased() || soldier.getSoulData().getOwnerUUID() == null)) {
                                activeSoldiersByVictim.remove(soldier.getSoulData().getVictimUUID());
                                if (soldier.getEntity() != null) {
                                    activeSoldiersByEntity.remove(soldier.getEntity().getUniqueId());
                                }
                                soldier.releaseFromWorld();
                                continue;
                            }

                            // Check master online status
                            Player master = soldier.getMaster();
                            if (master == null || !master.isOnline()) {
                                if (soldier.getSoulData() != null) {
                                    dismissSoldier(soldier.getSoulData().getVictimUUID());
                                }
                                continue;
                            }

                            // Check entity validity
                            LivingEntity ent = soldier.getEntity();
                            if (ent == null || !ent.isValid() || ent.isDead()) {
                                if (ent != null) {
                                    activeSoldiersByEntity.remove(ent.getUniqueId());
                                }
                                if (soldier.getSoulData() != null) {
                                    activeSoldiersByVictim.remove(soldier.getSoulData().getVictimUUID());
                                }
                                continue;
                            }

                            // Tick AI
                            soldier.tickAI();
                        } catch (Throwable t) {
                            // Suppress individual tick errors to prevent console spam
                        }
                    }
                } catch (Throwable t) {
                    // Top-level guard: Bukkit task will never throw or spam warnings
                }
            }
        }.runTaskTimer(plugin, 10L, 1L);
    }

    /**
     * Wipes any entity in any loaded world matching the specified victim UUID.
     * Guarantees that orphaned or duplicate entities from previous sessions are cleanly deleted.
     */
    public void despawnWorldEntitiesForVictim(UUID victimUUID) {
        if (victimUUID == null) return;
        String victimUUIDStr = victimUUID.toString();
        NamespacedKey victimKey = new NamespacedKey(plugin, "soldier_victim_uuid");
        ExtractedSoul soul = plugin.getDatabaseManager().getSoul(victimUUID);
        String victimName = (soul != null) ? soul.getVictimName().toLowerCase() : null;

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                boolean match = false;
                if (entity.getPersistentDataContainer().has(victimKey, PersistentDataType.STRING)) {
                    String val = entity.getPersistentDataContainer().get(victimKey, PersistentDataType.STRING);
                    if (victimUUIDStr.equals(val)) {
                        match = true;
                    }
                }
                if (!match && victimName != null && entity.getCustomName() != null && entity instanceof LivingEntity) {
                    if (entity.getCustomName().toLowerCase().contains(victimName)) {
                        match = true;
                    }
                }
                if (match) {
                    try {
                        plugin.getEffectManager().playDismissEffect(entity.getLocation());
                    } catch (Throwable ignored) {}
                    entity.remove();
                }
            }
        }
    }

    /**
     * Wipes all entities in any loaded world belonging to the specified master.
     */
    public int despawnAllWorldEntitiesForMaster(UUID masterUUID) {
        if (masterUUID == null) return 0;
        String masterUUIDStr = masterUUID.toString();
        NamespacedKey ownerKey = new NamespacedKey(plugin, "soldier_owner_uuid");
        NamespacedKey victimKey = new NamespacedKey(plugin, "soldier_victim_uuid");
        int count = 0;

        List<ExtractedSoul> army = plugin.getDatabaseManager().getArmyForOwner(masterUUID);
        Set<String> victimUUIDs = new HashSet<>();
        Set<String> victimNames = new HashSet<>();
        for (ExtractedSoul s : army) {
            victimUUIDs.add(s.getVictimUUID().toString());
            victimNames.add(s.getVictimName().toLowerCase());
        }

        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) {
                boolean match = false;
                if (entity.getPersistentDataContainer().has(ownerKey, PersistentDataType.STRING)) {
                    String val = entity.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
                    if (masterUUIDStr.equals(val)) {
                        match = true;
                    }
                }
                if (!match && entity.getPersistentDataContainer().has(victimKey, PersistentDataType.STRING)) {
                    String val = entity.getPersistentDataContainer().get(victimKey, PersistentDataType.STRING);
                    if (victimUUIDs.contains(val)) {
                        match = true;
                    }
                }
                if (!match && entity.getCustomName() != null && entity instanceof LivingEntity) {
                    String cName = entity.getCustomName().toLowerCase();
                    for (String vName : victimNames) {
                        if (cName.contains(vName)) {
                            match = true;
                            break;
                        }
                    }
                }
                if (match) {
                    try {
                        plugin.getEffectManager().playDismissEffect(entity.getLocation());
                    } catch (Throwable ignored) {}
                    entity.remove();
                    count++;
                }
            }
        }
        return count;
    }

    /**
     * Checks if a soldier is currently summoned and valid in the world.
     */
    public boolean isSoldierActive(UUID victimUUID) {
        ShadowSoldier soldier = activeSoldiersByVictim.get(victimUUID);
        return soldier != null && soldier.getEntity() != null && soldier.getEntity().isValid();
    }

    /**
     * Returns all active soldiers currently summoned by a master.
     */
    public List<ShadowSoldier> getActiveSoldiersForMaster(UUID masterUUID) {
        List<ShadowSoldier> list = new ArrayList<>();
        for (ShadowSoldier soldier : activeSoldiersByVictim.values()) {
            if (soldier.getMaster() != null && soldier.getMaster().getUniqueId().equals(masterUUID)) {
                if (soldier.getEntity() != null && soldier.getEntity().isValid()) {
                    list.add(soldier);
                }
            }
        }
        return list;
    }

    /**
     * Summons an extracted shadow soldier into the world.
     * Prevents duplicate entities for the same victim UUID.
     */
    public boolean summonSoldier(Player master, ExtractedSoul soul) {
        if (master == null || soul == null) return false;

        UUID victimUUID = soul.getVictimUUID();

        // 0. Reject released or stale/unowned soul references
        ExtractedSoul dbSoul = plugin.getDatabaseManager().getSoul(victimUUID);
        if (soul.isReleased() || soul.getOwnerUUID() == null || !soul.getOwnerUUID().equals(master.getUniqueId()) ||
            dbSoul == null || dbSoul.isReleased() || dbSoul.getOwnerUUID() == null || !dbSoul.getOwnerUUID().equals(master.getUniqueId())) {
            master.sendMessage("§c§l[SOUL STONE] §7This soul has been released and can no longer be summoned.");
            return false;
        }

        // 1. Check recovery cooldown
        if (soul.isRecovering()) {
            master.sendMessage("§c§l[SOUL STONE] §d" + soul.getVictimName() + " §7is recovering in the shadows (" + soul.getRemainingRecoverySeconds() + "s remaining).");
            master.playSound(master.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 0.8f);
            return false;
        }

        // 2. DUPLICATE CHECK: If an active entity already exists, teleport it instead of spawning a duplicate!
        ShadowSoldier existing = activeSoldiersByVictim.get(victimUUID);
        if (existing != null && existing.getEntity() != null && existing.getEntity().isValid()) {
            existing.teleportToMaster();
            master.sendMessage("§5§l[SOUL STONE] §d" + soul.getVictimName() + " §7is already active! Called to your side.");
            master.playSound(master.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.2f);
            return true;
        }

        // Remove any orphaned entity in the world for this victim UUID before spawning
        despawnWorldEntitiesForVictim(victimUUID);

        // 3. Spawn exactly 1 new instance cleanly in front of the Monarch (never overlapping)
        org.bukkit.util.Vector forward = master.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() < 0.001) {
            forward = new org.bukkit.util.Vector(0, 0, 1);
        }
        forward.normalize().multiply(2.4);
        Location spawnLoc = master.getLocation().clone().add(forward);
        // Snap down to solid ground if master is airborne (up to 40 blocks below)
        for (int drop = 0; drop < 40; drop++) {
            Location below = spawnLoc.clone().add(0, -1, 0);
            if (below.getBlock().getType().isSolid()) {
                break;
            }
            spawnLoc = below;
        }
        ShadowSoldier soldier = new ShadowSoldier(plugin, soul, master);
        if (soldier.spawn(spawnLoc)) {
            activeSoldiersByEntity.put(soldier.getEntity().getUniqueId(), soldier);
            activeSoldiersByVictim.put(victimUUID, soldier);

            try {
                plugin.getEffectManager().playSummonEffect(spawnLoc);
            } catch (Throwable ignored) {}

            com.roopkotha.soulstone.database.ArmyStats stats = plugin.getDatabaseManager().getArmyStatsForOwner(master.getUniqueId());
            master.sendTitle("§5§l✦ A R I S E ✦", "§dSummoned: §f" + soul.getVictimName(), 8, 40, 12);
            master.sendMessage("§5§l[ARISE] §dSummoned: §f" + soul.getVictimName() + " §7(Army: §a" + stats.getSummoned() + " §7/ §e" + stats.getTotal() + "§7)");
            return true;
        }

        return false;
    }

    /**
     * Dismisses an active soldier back into storage.
     */
    public boolean dismissSoldier(UUID victimUUID) {
        ShadowSoldier soldier = activeSoldiersByVictim.remove(victimUUID);
        if (soldier != null) {
            if (soldier.getEntity() != null) {
                activeSoldiersByEntity.remove(soldier.getEntity().getUniqueId());
            }
            soldier.dismiss();
        }

        // Always remove any matching world entities to eliminate duplicates
        despawnWorldEntitiesForVictim(victimUUID);

        // Update database record
        ExtractedSoul soul = plugin.getDatabaseManager().getSoul(victimUUID);
        if (soul != null) {
            soul.setSummoned(false);
            soul.setStatus(com.roopkotha.soulstone.database.ShadowSoldierStatus.STORED);
            soul.setActiveEntityUUID(null);
            plugin.getDatabaseManager().saveDatabase();
        }

        return true;
    }

    /**
     * Unregisters an active soldier entity upon fatal defeat without overwriting its RECOVERING status to STORED.
     */
    public void unregisterActiveSoldier(UUID victimUUID) {
        ShadowSoldier soldier = activeSoldiersByVictim.remove(victimUUID);
        if (soldier != null && soldier.getEntity() != null) {
            activeSoldiersByEntity.remove(soldier.getEntity().getUniqueId());
        }
    }

    /**
     * Automatically releases a player's extracted soul when the original player dies.
     * Cleans up any active/summoned/recovering soldier, cancels AI/targeting, removes world entities,
     * persists the RELEASED state, and notifies both original player (or queues offline) and owner.
     */
    public boolean releaseSoulOnPlayerDeath(UUID victimUUID) {
        if (victimUUID == null) return false;

        Player victimPlayer = Bukkit.getPlayer(victimUUID);
        boolean victimOnline = (victimPlayer != null && victimPlayer.isOnline());

        UUID previousOwnerUUID = plugin.getDatabaseManager().releaseSoulOnDeath(victimUUID, !victimOnline);
        if (previousOwnerUUID == null) {
            return false;
        }

        // Remove active in-memory soldier & cancel AI/combat/targeting
        ShadowSoldier active = activeSoldiersByVictim.remove(victimUUID);
        if (active != null) {
            if (active.getEntity() != null) {
                activeSoldiersByEntity.remove(active.getEntity().getUniqueId());
            }
            active.releaseFromWorld();
        }

        // Guarantee no orphaned entities or remnants remain in any loaded world
        despawnWorldEntitiesForVictim(victimUUID);
        removeRemnant(victimUUID);

        // Notify original player immediately if online (offline queue already persisted above)
        if (victimOnline) {
            victimPlayer.sendMessage("§5§l[SOUL STONE] §dYour soul has been freed. Your shadow binding has been broken.");
            try {
                victimPlayer.playSound(victimPlayer.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.9f, 1.1f);
            } catch (Throwable ignored) {}
        }

        // Notify previous army owner if online
        Player previousOwner = Bukkit.getPlayer(previousOwnerUUID);
        if (previousOwner != null && previousOwner.isOnline()) {
            previousOwner.sendMessage("§8§l[SOUL STONE] §7A bound soul has been freed from your Shadow Army.");
            try {
                previousOwner.playSound(previousOwner.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.6f, 1.3f);
            } catch (Throwable ignored) {}
        }

        plugin.getLogger().info("[SoulStone] Automatic Soul Release: Freed soul " + victimUUID + " from owner " + previousOwnerUUID + ".");
        return true;
    }

    /**
     * Summons all available soldiers for a master.
     */
    public void summonAll(Player master) {
        List<ExtractedSoul> army = plugin.getDatabaseManager().getArmyForOwner(master.getUniqueId());
        if (army.isEmpty()) {
            master.sendMessage("§c§l[SOUL STONE] §7Your shadow army is currently empty. Slay enemies in PvP to extract souls.");
            return;
        }

        int count = 0;
        for (ExtractedSoul soul : army) {
            if (!soul.isRecovering() && !isSoldierActive(soul.getVictimUUID())) {
                if (summonSoldier(master, soul)) {
                    count++;
                }
            }
        }

        if (count > 0) {
            master.sendMessage("§5§l[SOUL STONE] §5§l\"ARISE!\" §7Summoned " + count + " shadow soldier(s) to your side.");
            master.playSound(master.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.7f, 1.2f);
        } else {
            master.sendMessage("§e§l[SOUL STONE] §7All soldiers are already active or recovering.");
        }
    }

    /**
     * Dismisses all active soldiers belonging to a master.
     */
    public void dismissAll(Player master) {
        int count = 0;

        // 1. Dismiss tracked instances in memory
        List<ExtractedSoul> army = plugin.getDatabaseManager().getArmyForOwner(master.getUniqueId());
        for (ExtractedSoul soul : army) {
            ShadowSoldier soldier = activeSoldiersByVictim.remove(soul.getVictimUUID());
            if (soldier != null) {
                if (soldier.getEntity() != null) {
                    activeSoldiersByEntity.remove(soldier.getEntity().getUniqueId());
                }
                soldier.dismiss();
                count++;
            }
            soul.setSummoned(false);
            soul.setStatus(com.roopkotha.soulstone.database.ShadowSoldierStatus.STORED);
            soul.setActiveEntityUUID(null);
        }

        // 2. Deep clean all world entities belonging to this master (eliminates duplicates / untracked entities)
        int worldRemoved = despawnAllWorldEntitiesForMaster(master.getUniqueId());
        count = Math.max(count, worldRemoved);

        plugin.getDatabaseManager().saveDatabase();

        if (count > 0) {
            master.sendMessage("§8§l[SOUL STONE] §7Dismissed " + count + " shadow soldier(s) back into the shadows.");
            master.playSound(master.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.0f, 0.5f);
        } else {
            master.sendMessage("§e§l[SOUL STONE] §7You have no active soldiers summoned.");
        }
    }

    // Remnant Management
    public void registerRemnant(SoulRemnant remnant) {
        SoulRemnant prev = activeRemnants.put(remnant.getVictimUUID(), remnant);
        if (prev != null) {
            prev.cleanup();
        }
    }

    public SoulRemnant getRemnant(UUID victimUUID) {
        SoulRemnant remnant = activeRemnants.get(victimUUID);
        if (remnant != null && remnant.isExpired()) {
            remnant.cleanup();
            activeRemnants.remove(victimUUID);
            return null;
        }
        return remnant;
    }

    public void removeRemnant(UUID victimUUID) {
        SoulRemnant remnant = activeRemnants.remove(victimUUID);
        if (remnant != null) {
            remnant.cleanup();
        }
    }

    public ShadowSoldier getByEntity(UUID entityUUID) {
        return activeSoldiersByEntity.get(entityUUID);
    }

    public ShadowSoldier getByVictim(UUID victimUUID) {
        return activeSoldiersByVictim.get(victimUUID);
    }

    public boolean isShadowSoldier(UUID entityUUID) {
        return activeSoldiersByEntity.containsKey(entityUUID);
    }

    public void shutdownAll() {
        if (aiTask != null && !aiTask.isCancelled()) {
            aiTask.cancel();
        }

        for (ShadowSoldier soldier : activeSoldiersByEntity.values()) {
            soldier.dismiss();
        }
        activeSoldiersByEntity.clear();
        activeSoldiersByVictim.clear();

        for (SoulRemnant remnant : activeRemnants.values()) {
            remnant.cleanup();
        }
        activeRemnants.clear();
    }
}
