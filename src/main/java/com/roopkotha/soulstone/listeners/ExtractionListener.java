package com.roopkotha.soulstone.listeners;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ArmyStats;
import com.roopkotha.soulstone.database.ExtractedSoul;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDropItemEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side Player Death Listener & Combat Tracker.
 * Accurately detects real player deaths, attributes killers (direct melee, ranged, minions,
 * and indirect damage within combat window), enforces duplicate prevention, and executes
 * automatic soul extraction into the Shadow Army.
 */
public class ExtractionListener implements Listener {

    public static class CombatRecord {
        private final UUID attackerUUID;
        private final String attackerName;
        private final ItemStack weapon;
        private final String damageCause;
        private final long timestamp;

        public CombatRecord(UUID attackerUUID, String attackerName, ItemStack weapon, String damageCause, long timestamp) {
            this.attackerUUID = attackerUUID;
            this.attackerName = attackerName;
            this.weapon = weapon != null ? weapon.clone() : null;
            this.damageCause = damageCause;
            this.timestamp = timestamp;
        }

        public UUID getAttackerUUID() {
            return attackerUUID;
        }

        public String getAttackerName() {
            return attackerName;
        }

        public ItemStack getWeapon() {
            return weapon;
        }

        public String getDamageCause() {
            return damageCause;
        }

        public long getTimestamp() {
            return timestamp;
        }
    }

    public static class DeathLocationRecord {
        public final Location loc;
        public final long timestamp;

        public DeathLocationRecord(Location loc, long timestamp) {
            this.loc = loc;
            this.timestamp = timestamp;
        }
    }

    private final SoulStonePlugin plugin;
    private final Map<UUID, CombatRecord> recentAttackers = new ConcurrentHashMap<>();
    private final Set<UUID> lostStoneOnDeath = ConcurrentHashMap.newKeySet();
    private final Map<UUID, DeathLocationRecord> recentDeathLocations = new ConcurrentHashMap<>();

    public ExtractionListener(SoulStonePlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Combat Tagging: Tracks all player-inflicted damage so indirect deaths (fall after knockback,
     * fire aspect burn, void, minion assists) are correctly attributed to the responsible player.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player victim = (Player) event.getEntity();

        Player attacker = null;
        ItemStack weapon = null;
        String cause = event.getCause().name();

        Entity damager = event.getDamager();
        if (damager instanceof Player) {
            attacker = (Player) damager;
            weapon = attacker.getInventory().getItemInMainHand();
        } else if (damager instanceof Projectile) {
            Projectile proj = (Projectile) damager;
            if (proj.getShooter() instanceof Player) {
                attacker = (Player) proj.getShooter();
                weapon = attacker.getInventory().getItemInMainHand();
                cause = "PROJECTILE_" + proj.getType().name();
            }
        } else if (damager instanceof Tameable) {
            Tameable tame = (Tameable) damager;
            if (tame.getOwner() instanceof Player) {
                attacker = (Player) tame.getOwner();
                cause = "MINION_" + damager.getType().name();
            }
        } else if (damager instanceof AreaEffectCloud) {
            AreaEffectCloud aec = (AreaEffectCloud) damager;
            if (aec.getSource() instanceof Player) {
                attacker = (Player) aec.getSource();
                cause = "POTION_CLOUD";
            }
        } else if (damager instanceof TNTPrimed) {
            TNTPrimed tnt = (TNTPrimed) damager;
            if (tnt.getSource() instanceof Player) {
                attacker = (Player) tnt.getSource();
                cause = "TNT_EXPLOSION";
            }
        } else if (damager instanceof LivingEntity) {
            LivingEntity living = (LivingEntity) damager;
            // Do NOT attribute Shadow Guardian Trial Boss attacks to the crafter as PvP extraction!
            if (plugin.getCraftTrialManager() != null && plugin.getCraftTrialManager().isTrialGuardian(living)) {
                return;
            }
            PersistentDataContainer pdc = living.getPersistentDataContainer();
            NamespacedKey ownerKey = new NamespacedKey(plugin, "soldier_owner_uuid");
            if (pdc.has(ownerKey, PersistentDataType.STRING)) {
                String ownerUUIDStr = pdc.get(ownerKey, PersistentDataType.STRING);
                if (ownerUUIDStr != null) {
                    try {
                        attacker = Bukkit.getPlayer(UUID.fromString(ownerUUIDStr));
                        cause = "SHADOW_SOLDIER";
                    } catch (Exception ignored) {}
                }
            }
        }

        if (attacker != null && !attacker.getUniqueId().equals(victim.getUniqueId())) {
            recentAttackers.put(victim.getUniqueId(), new CombatRecord(
                    attacker.getUniqueId(),
                    attacker.getName(),
                    weapon,
                    cause,
                    System.currentTimeMillis()
            ));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerDeathEarly(PlayerDeathEvent event) {
        processDeathDrops(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (event.isCancelled()) return;
        processDeathDrops(event);
        try {
            handlePlayerDeath(event);
        } catch (Throwable t) {
            plugin.getLogger().severe("Error processing player death extraction: " + t.getMessage());
            t.printStackTrace();
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeathLate(PlayerDeathEvent event) {
        processDeathDrops(event);
    }

    /**
     * Completely purges all Soul Stones from a player's inventory, offhand, cursor, and crafting grid.
     */
    public boolean purgeSoulStones(Player player) {
        if (player == null) return false;
        boolean removed = false;

        // Slots 0-35 + armor
        for (int i = 0; i < player.getInventory().getSize(); i++) {
            ItemStack it = player.getInventory().getItem(i);
            if (plugin.getSoulStoneItem().isSoulStone(it)) {
                removed = true;
                player.getInventory().setItem(i, null);
            }
        }

        // Offhand
        if (plugin.getSoulStoneItem().isSoulStone(player.getInventory().getItemInOffHand())) {
            removed = true;
            player.getInventory().setItemInOffHand(null);
        }

        // Cursor
        if (plugin.getSoulStoneItem().isSoulStone(player.getItemOnCursor())) {
            removed = true;
            player.setItemOnCursor(null);
        }

        // Open crafting / top inventory
        try {
            if (player.getOpenInventory() != null && player.getOpenInventory().getTopInventory() != null) {
                for (int i = 0; i < player.getOpenInventory().getTopInventory().getSize(); i++) {
                    ItemStack it = player.getOpenInventory().getTopInventory().getItem(i);
                    if (plugin.getSoulStoneItem().isSoulStone(it)) {
                        removed = true;
                        player.getOpenInventory().getTopInventory().setItem(i, null);
                    }
                }
            }
        } catch (Throwable ignored) {}

        return removed;
    }

    /**
     * Intercepts and purges any Soul Stone from player death drops, inventory, and keeping lists.
     * Guarantees that the Soul Stone artifact NEVER drops on the ground under any circumstances.
     */
    private void processDeathDrops(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        if (victim == null) return;

        boolean hadStone = false;

        // 1. Remove from event.getDrops()
        if (event.getDrops() != null) {
            Iterator<ItemStack> it = event.getDrops().iterator();
            while (it.hasNext()) {
                ItemStack item = it.next();
                if (plugin.getSoulStoneItem().isSoulStone(item)) {
                    hadStone = true;
                    it.remove();
                }
            }
        }

        // 2. Remove from Paper's getItemsToKeep()
        try {
            if (event.getItemsToKeep() != null) {
                if (event.getItemsToKeep().removeIf(item -> plugin.getSoulStoneItem().isSoulStone(item))) {
                    hadStone = true;
                }
            }
        } catch (Throwable ignored) {}

        // 3. Clear from victim inventory, offhand, cursor, and open inventory completely
        if (purgeSoulStones(victim)) {
            hadStone = true;
        }

        if (hadStone || plugin.getOwnershipManager().isOwner(victim)) {
            lostStoneOnDeath.add(victim.getUniqueId());
            recentDeathLocations.put(victim.getUniqueId(), new DeathLocationRecord(victim.getLocation(), System.currentTimeMillis()));
            handleSoulStoneDissipation(victim, victim.getKiller());
        }
    }

    /**
     * Prevents dying or dead players from dropping a Soul Stone into the world.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityDropItem(EntityDropItemEvent event) {
        if (event.getEntity() instanceof Player) {
            Player p = (Player) event.getEntity();
            if (p.isDead() || p.getHealth() <= 0.0) {
                if (plugin.getSoulStoneItem().isSoulStone(event.getItemDrop().getItemStack())) {
                    event.setCancelled(true);
                    event.getItemDrop().remove();
                }
            }
        }
    }

    /**
     * Intercepts and purges any Soul Stone Item entity spawned at/near a death location.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        Item item = event.getEntity();
        if (item == null || item.getItemStack() == null) return;

        if (plugin.getSoulStoneItem().isSoulStone(item.getItemStack())) {
            Location loc = item.getLocation();
            long now = System.currentTimeMillis();
            for (Map.Entry<UUID, DeathLocationRecord> entry : recentDeathLocations.entrySet()) {
                DeathLocationRecord rec = entry.getValue();
                if (now - rec.timestamp < 3500L && rec.loc.getWorld() != null && rec.loc.getWorld().equals(loc.getWorld())) {
                    if (rec.loc.distanceSquared(loc) < 36.0) { // within 6 blocks of death
                        event.setCancelled(true);
                        item.remove();
                        plugin.getLogger().info("[SoulStone] Intercepted and deleted death drop Item entity of Soul Stone at " + loc);
                        break;
                    }
                }
            }
        }
    }

    private void handlePlayerDeath(PlayerDeathEvent event) {
        // 1. Only process real player deaths
        Player victim = event.getEntity();
        if (victim == null) return;

        // 1b. Automatic Soul Release: if this dying player's soul is stored in any Shadow Army, free it immediately
        boolean releasedOnThisDeath = false;
        if (plugin.getSoldierManager() != null) {
            releasedOnThisDeath = plugin.getSoldierManager().releaseSoulOnPlayerDeath(victim.getUniqueId());
        }
        // Prevent the death that released the soul from immediately re-extracting it in the same event
        if (releasedOnThisDeath) {
            recentAttackers.remove(victim.getUniqueId());
            return;
        }

        // 2. Identify the Killer (Direct Melee, Projectile, Minion, Indirect Combat Tag)
        Player killer = victim.getKiller();
        String damageSource = "DIRECT_PVP";
        ItemStack weaponUsed = null;

        EntityDamageEvent lastDamage = victim.getLastDamageCause();
        if (lastDamage != null) {
            damageSource = lastDamage.getCause().name();
        }

        if (lastDamage instanceof EntityDamageByEntityEvent) {
            EntityDamageByEntityEvent edbe = (EntityDamageByEntityEvent) lastDamage;
            Entity damager = edbe.getDamager();

            if (damager instanceof Player) {
                killer = (Player) damager;
                damageSource = "PLAYER_MELEE";
                weaponUsed = killer.getInventory().getItemInMainHand();
            } else if (damager instanceof Projectile) {
                Projectile proj = (Projectile) damager;
                if (proj.getShooter() instanceof Player) {
                    killer = (Player) proj.getShooter();
                    damageSource = "PROJECTILE_" + proj.getType().name();
                    weaponUsed = killer.getInventory().getItemInMainHand();
                }
            } else if (damager instanceof Tameable) {
                Tameable tame = (Tameable) damager;
                if (tame.getOwner() instanceof Player) {
                    killer = (Player) tame.getOwner();
                    damageSource = "MINION_" + damager.getType().name();
                }
            } else if (damager instanceof AreaEffectCloud) {
                AreaEffectCloud aec = (AreaEffectCloud) damager;
                if (aec.getSource() instanceof Player) {
                    killer = (Player) aec.getSource();
                    damageSource = "LINGERING_POTION";
                }
            } else if (damager instanceof TNTPrimed) {
                TNTPrimed tnt = (TNTPrimed) damager;
                if (tnt.getSource() instanceof Player) {
                    killer = (Player) tnt.getSource();
                    damageSource = "TNT_EXPLOSION";
                }
            } else if (damager instanceof LivingEntity) {
                PersistentDataContainer pdc = damager.getPersistentDataContainer();
                NamespacedKey ownerKey = new NamespacedKey(plugin, "soldier_owner_uuid");
                if (pdc.has(ownerKey, PersistentDataType.STRING)) {
                    String ownerUUIDStr = pdc.get(ownerKey, PersistentDataType.STRING);
                    if (ownerUUIDStr != null) {
                        try {
                            killer = Bukkit.getPlayer(UUID.fromString(ownerUUIDStr));
                            damageSource = "SHADOW_SOLDIER_ASSIST";
                        } catch (Exception ignored) {}
                    }
                }
            }
        }

        // Check recent combat tag memory for indirect deaths (knockback fall, fire tick, drowning, void)
        CombatRecord record = recentAttackers.remove(victim.getUniqueId());
        if (killer == null && record != null) {
            long windowMillis = plugin.getConfig().getInt("extraction.combat_tag_window_seconds", 15) * 1000L;
            if (System.currentTimeMillis() - record.getTimestamp() <= windowMillis) {
                Player taggedPlayer = Bukkit.getPlayer(record.getAttackerUUID());
                if (taggedPlayer != null && taggedPlayer.isOnline()) {
                    killer = taggedPlayer;
                    damageSource = "COMBAT_ASSIST_" + record.getDamageCause() + "_" + (lastDamage != null ? lastDamage.getCause().name() : "INDIRECT");
                    weaponUsed = record.getWeapon();
                }
            }
        }

        // Environmental deaths with no valid player combat attribution are ignored
        if (killer == null) {
            plugin.getLogger().fine("[SoulStone] Death of " + victim.getName() + " ignored (no player killer attributed).");
            return;
        }

        // Suicide / Self-harm check (can be toggled in config for solo testing)
        boolean allowSelf = plugin.getConfig().getBoolean("extraction.allow_self_kill_extraction", false);
        if (!allowSelf && killer.getUniqueId().equals(victim.getUniqueId())) {
            return;
        }

        if (weaponUsed == null || weaponUsed.getType() == Material.AIR) {
            weaponUsed = killer.getInventory().getItemInMainHand();
        }

        // 3. Verify Killer Soul Stone Possession & Eligibility
        boolean requireHolding = plugin.getConfig().getBoolean("extraction.require_holding_stone_on_kill", false);
        boolean requireInInventory = plugin.getConfig().getBoolean("extraction.require_stone_in_inventory", true);
        boolean autoGrantIfMissing = plugin.getConfig().getBoolean("extraction.auto_grant_stone_if_missing", false);

        boolean hasStone = false;
        ItemStack main = killer.getInventory().getItemInMainHand();
        ItemStack off = killer.getInventory().getItemInOffHand();

        if (plugin.getSoulStoneItem().isSoulStone(main) || plugin.getSoulStoneItem().isSoulStone(off)) {
            hasStone = true;
        } else {
            // Check entire inventory (slots 0-35 + armor + extra)
            for (ItemStack item : killer.getInventory().getContents()) {
                if (plugin.getSoulStoneItem().isSoulStone(item)) {
                    hasStone = true;
                    break;
                }
            }
        }

        // Handle item requirement checks (Stone must be crafted; killers NEVER get a free stone on kill!)
        if (!hasStone) {
            if (requireHolding) {
                killer.sendMessage("§e§l[SOUL STONE] §7You defeated §f" + victim.getName() + "§7, but you must hold the §6✦ Soul Stone ✦§7 in your hand to extract their soul!");
                plugin.getLogger().info("[SoulStone] " + killer.getName() + " defeated " + victim.getName() + " without holding a Soul Stone.");
                return;
            } else if (requireInInventory) {
                killer.sendMessage("§e§l[SOUL STONE] §7You defeated §f" + victim.getName() + "§7, but you need a §6✦ Soul Stone ✦§7 in your inventory to capture souls! (§d/soulstone recipe§7)");
                plugin.getLogger().info("[SoulStone] " + killer.getName() + " defeated " + victim.getName() + " without a Soul Stone in inventory. Extraction skipped.");
                return;
            } else {
                // Configured to not require item
                hasStone = true;
            }
        }

        // Authoritative Global Ownership Check
        if (!plugin.getOwnershipManager().isOwner(killer)) {
            killer.sendMessage("§e§l[SOUL STONE] §7You defeated §f" + victim.getName() + "§7, but you are not the registered Soul Stone Monarch!");
            plugin.getLogger().info("[SoulStone] " + killer.getName() + " killed " + victim.getName() + " but is not the registered owner. Extraction skipped.");
            return;
        }

        // 4. Duplicate Check: ONE REAL PLAYER UUID = ONE SHADOW ENTITY = ONE OWNER
        UUID victimUUID = victim.getUniqueId();
        if (plugin.getDatabaseManager().isSoulExtracted(victimUUID)) {
            ExtractedSoul existing = plugin.getDatabaseManager().getSoul(victimUUID);
            String ownerDisplay = existing != null ? existing.getOwnerName() : "another monarch";

            killer.sendTitle("§c§lSOUL ALREADY CLAIMED", "§7" + victim.getName() + " is already in a Shadow Army.", 10, 45, 15);
            killer.sendMessage("§c§l[SOUL STONE] §cSOUL ALREADY CLAIMED: §f" + victim.getName() + " §7already belongs to §e" + ownerDisplay + "§7.");
            killer.playSound(killer.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.6f);
            plugin.getLogger().info("[SoulStone] " + killer.getName() + " killed " + victim.getName() + ", but this soul is already registered to " + ownerDisplay + ". Duplicate prevented.");
            return;
        }

        // 5. Automatic Soul Extraction
        boolean autoExtract = plugin.getConfig().getBoolean("extraction.auto_extract_on_kill", true);
        Location deathLoc = victim.getLocation();

        if (autoExtract) {
            ArmyStats prevStats = plugin.getDatabaseManager().getArmyStatsForOwner(killer.getUniqueId());
            int prevCount = prevStats.getTotal();

            ExtractedSoul soul = plugin.getDatabaseManager().extractSoul(killer, victim, damageSource, weaponUsed);
            if (soul != null) {
                ArmyStats newStats = plugin.getDatabaseManager().getArmyStatsForOwner(killer.getUniqueId());
                int newCount = newStats.getTotal();

                // Trigger Extraction VFX & SFX
                plugin.getEffectManager().playSoulExtractionSequence(killer, deathLoc, victim.getName());

                // Screen Title Notification
                killer.sendTitle("§5§l✦ A R I S E ✦", "§dShadow Acquired: §f" + victim.getName(), 10, 50, 15);

                // Chat Notification with live Army counts
                killer.sendMessage("§5§l━━━━━━━━━ [ SOUL EXTRACTED ] ━━━━━━━━━");
                killer.sendMessage("§dShadow Acquired: §f" + victim.getName() + " §7(" + soul.getRank().getDisplayName() + " §7- Level " + soul.getLevel() + ")");
                killer.sendMessage("§5§lShadow Army: §e" + prevCount + " §7→ §a" + newCount +
                        " §7(§a" + newStats.getSummoned() + " §7Summoned / §e" + newStats.getTotal() + " §7Total / §b" + newStats.getCapacity() + " §7Max)");
                killer.sendMessage("§5§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");

                // Immediately summon the soldier
                plugin.getSoldierManager().summonSoldier(killer, soul);

                plugin.getLogger().info(String.format("[SoulStone] Kill registered: %s extracted soul of %s via %s. Army size: %d/%d.",
                        killer.getName(), victim.getName(), damageSource, newCount, newStats.getCapacity()));
            } else {
                plugin.getLogger().warning(String.format("[SoulStone] Could not extract soul of %s for %s (check cooldowns or capacity).",
                        victim.getName(), killer.getName()));
            }
        }
    }

    private void handleSoulStoneDissipation(Player victim, Player killer) {
        Location loc = victim.getLocation();
        World world = loc.getWorld();
        if (world != null) {
            // Dark smoke, witch particles, soul flames, and shattering sound
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc.clone().add(0, 1, 0), 25, 0.35, 0.6, 0.35, 0.05);
            world.spawnParticle(Particle.WITCH, loc.clone().add(0, 1, 0), 30, 0.5, 0.6, 0.5, 0.1);
            world.spawnParticle(Particle.SOUL_FIRE_FLAME, loc.clone().add(0, 1, 0), 20, 0.4, 0.5, 0.4, 0.04);
            world.playSound(loc, Sound.BLOCK_GLASS_BREAK, 1.0f, 0.6f);
            world.playSound(loc, Sound.ENTITY_WITHER_SHOOT, 0.8f, 0.8f);
        }

        // Unlock the making contents (recipe discovery in vanilla recipe book)
        victim.discoverRecipe(plugin.getSoulStoneItem().getRecipeKey());
        lostStoneOnDeath.add(victim.getUniqueId());

        // Notify victim
        victim.sendTitle("§c§l✦ SOUL STONE DISSOLVED ✦", "§eForging Recipe Unlocked!", 10, 60, 15);
        victim.sendMessage("§c§l━━━━━━━━━ [ SOUL STONE DISSOLVED ] ━━━━━━━━━");
        victim.sendMessage("§cYour Soul Stone shattered into the void upon death and will not drop!");
        victim.sendMessage("§5§l✦ CRAFTING UNLOCKED ✦ §7The knowledge to forge a new Soul Stone has been unlocked.");
        victim.sendMessage("§7Check your Crafting Table recipe book or type §d/soulstone recipe §7to view the making contents.");
        victim.sendMessage("§c§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");

        // Dismiss active soldiers so they safely return to shadow storage
        plugin.getSoldierManager().dismissAll(victim);

        // Atomically release global ownership so another player can craft the Soul Stone
        plugin.getOwnershipManager().releaseOwnership(victim.getUniqueId(), "DEATH_DISSIPATION");

        // If a player killed the stone holder, they also unlock the making contents
        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            killer.discoverRecipe(plugin.getSoulStoneItem().getRecipeKey());
            killer.sendMessage("§e§l[SOUL STONE] §f" + victim.getName() + "§7's Soul Stone dissolved into dark smoke upon defeat. It cannot be looted from the ground!");
            killer.sendMessage("§5§l✦ RECIPE UNLOCKED ✦ §7You have unlocked the recipe to forge a Soul Stone! Type §d/soulstone recipe§7.");
        }

        plugin.getLogger().info("[SoulStone] " + victim.getName() + " died with a Soul Stone. Item dissolved from drops and crafting recipe was unlocked.");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerRespawnEarly(PlayerRespawnEvent event) {
        handleRespawnPurge(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        handleRespawnPurge(event.getPlayer());
    }

    private void handleRespawnPurge(Player player) {
        if (player == null) return;
        if (lostStoneOnDeath.contains(player.getUniqueId())) {
            purgeSoulStones(player);

            // Additional delayed sweeps to defeat server keepInventory or inventory restoration plugins
            plugin.getServer().getScheduler().runTask(plugin, () -> purgeSoulStones(player));
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                purgeSoulStones(player);
                lostStoneOnDeath.remove(player.getUniqueId());
            }, 5L);

            player.sendMessage("§5§l✦ SHADOW MONARCH ✦ §7Your army remains stored in the shadows. Forge a new Soul Stone (§d/soulstone recipe§7) to command them again!");
            player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1.0f, 1.2f);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (lostStoneOnDeath.contains(player.getUniqueId())) {
            purgeSoulStones(player);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                purgeSoulStones(player);
                lostStoneOnDeath.remove(player.getUniqueId());
            }, 5L);
        }
        if (plugin.getDatabaseManager() != null &&
            plugin.getDatabaseManager().consumePendingReleaseNotification(player.getUniqueId())) {
            player.sendMessage("§5§l[SOUL STONE] §dYour soul has been freed. Your shadow binding has been broken.");
            try {
                player.playSound(player.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.9f, 1.1f);
            } catch (Throwable ignored) {}
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        recentAttackers.remove(id);
        recentDeathLocations.remove(id);
    }
}
