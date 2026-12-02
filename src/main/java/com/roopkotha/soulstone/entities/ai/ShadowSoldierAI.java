package com.roopkotha.soulstone.entities.ai;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import com.roopkotha.soulstone.entities.ShadowSoldier;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;

import java.util.UUID;

/**
 * Intelligent player-like Movement & Combat AI engine
 * with full visual effects, sound design, native Mob pathfinding, and animation synchronization.
 */
public class ShadowSoldierAI {

    private final SoulStonePlugin plugin;
    private final LivingEntity entity;
    private final ExtractedSoul soulData;
    private final Player master;

    private final PlayerMotionController motion;
    private final CombatProfile combat;
    private final ShadowAnimationController animation;

    private ShadowAIState state = ShadowAIState.IDLE;
    private LivingEntity currentTarget = null;
    private LivingEntity commandedTarget = null;
    private boolean standDown = false;
    private boolean trialBoss = false;
    private final UUID summonerUUID;
    private Location arenaOrigin;
    private UUID retaliationTargetUUID = null;
    private int retaliationTicksRemaining = 0;
    private int bossDashCooldown = 0;
    private int bossCritCooldown = 0;
    private int bossShockwaveCooldown = 0;
    private int bossExecutionCooldown = 0;
    private int bossExecutionChargeTicks = 0;
    private int bossAegisCooldown = 0;
    private int bossAuraCooldown = 0;
    private int bossPhase = 1;
    private final java.util.Map<UUID, Double> bossThreatTable = new java.util.concurrent.ConcurrentHashMap<>();

    public void setTrialBoss(boolean trialBoss) {
        this.trialBoss = trialBoss;
        if (this.animation != null) {
            this.animation.setSuppressMasterLook(trialBoss);
        }
        if (trialBoss && this.arenaOrigin == null && this.entity != null) {
            this.arenaOrigin = this.entity.getLocation().clone();
        }
    }

    public void setArenaOrigin(Location origin) {
        this.arenaOrigin = (origin != null) ? origin.clone() : null;
    }

    public UUID getSummonerUUID() {
        return summonerUUID;
    }

    public int getBossPhase() {
        return bossPhase;
    }

    public void recordBossAttacker(Player attacker, double damage) {
        if (!trialBoss || !isRealCombatPlayer(attacker)) return;
        UUID attackerId = attacker.getUniqueId();
        bossThreatTable.merge(attackerId, Math.max(1.0, damage), Double::sum);
        double minSwitchDmg = plugin.getConfig().getDouble("boss.retaliation_switch_min_damage", 4.0);
        int retTicks = plugin.getConfig().getInt("boss.retaliation_duration_ticks", 100);
        if (!attackerId.equals(summonerUUID) && damage >= minSwitchDmg) {
            this.retaliationTargetUUID = attackerId;
            this.retaliationTicksRemaining = retTicks;
        }
        // Defensive Ability (Phase 2+): Raise Shadow Aegis when under heavy attack
        if (bossPhase >= 2 && bossAegisCooldown <= 0 && damage >= 5.0) {
            bossAegisCooldown = plugin.getConfig().getInt("boss.aegis_cooldown_ticks", 240);
            combat.startBlocking(30);
            animation.triggerShieldBlock(30);
            entity.getWorld().playSound(entity.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 0.7f);
        }
    }

    private int tickCounter = 0;
    private boolean strafeLeft = true;

    public ShadowSoldierAI(SoulStonePlugin plugin, LivingEntity entity, ExtractedSoul soulData, Player master) {
        this.plugin = plugin;
        this.entity = entity;
        this.soulData = soulData;
        this.master = master;
        this.summonerUUID = (master != null) ? master.getUniqueId() : null;
        this.motion = new PlayerMotionController(plugin, entity);
        this.combat = new CombatProfile();

        if (entity.getEquipment() != null) {
            combat.updateEquipment(entity.getEquipment().getItemInMainHand(), entity.getEquipment().getItemInOffHand());
        }

        this.animation = new ShadowAnimationController(plugin, entity, soulData, master, this.combat);
        this.motion.setAnimationController(this.animation);
    }

    /**
     * Executes the AI decision loop on server ticks.
     */
    public void tick() {
        try {
            if (entity == null || !entity.isValid() || master == null || !master.isOnline()) {
                return;
            }
            if (!trialBoss && soulData != null && (soulData.isReleased() || soulData.getOwnerUUID() == null)) {
                cancelAllTasks();
                try { entity.remove(); } catch (Throwable ignored) {}
                return;
            }

            tickCounter++;
            combat.tickCooldowns();

            // Tick animation state synchronization controller (suppress master look during boss/combat)
            animation.setSuppressMasterLook(trialBoss || currentTarget != null);
            animation.tick();
            if (animation.getCurrentState() == ShadowAnimationState.ARISE ||
                animation.getCurrentState() == ShadowAnimationState.DISSIPATION) {
                return; // Wait for emergence or dissipation to finish
            }

            // 1. Target Evaluation
            updateTarget();
            animation.setSuppressMasterLook(trialBoss || currentTarget != null);

            // 2. State Machine & Execution
            if (currentTarget != null && currentTarget.isValid() && !currentTarget.isDead()) {
                executeCombatAI();
            } else {
                executeFollowAI();
            }

            // 3. Ambient Shadow Aura & Purple Eyes (efficient 10Hz tick cadence)
            if (tickCounter % 2 == 0 && plugin.getConfig().getBoolean("effects.enable_ambient_particles", true)) {
                plugin.getEffectManager().playSoldierAmbient(entity);
            }
        } catch (Throwable t) {
            // Defensive guard: never let an individual tick error crash the server task
        }
    }

    /**
     * Target priority hierarchy:
     * 1. Commanded target
     * 2. Protect Master (entity damaging the master)
     * 3. Retaliate against soldier's attacker
     * 4. Nearby Hostile Mobs
     */
    private void updateTarget() {
        if (trialBoss) {
            updateBossTarget();
            return;
        }

        // If standing down after a kill, do not attack any player until combat resumes
        if (standDown) {
            if (commandedTarget != null && isValidEnemy(commandedTarget)) {
                standDown = false;
            } else {
                return;
            }
        }

        LivingEntity previousTarget = currentTarget;

        // Clear invalid targets
        if (currentTarget != null) {
            if (!currentTarget.isValid() || currentTarget.isDead() || isFriendly(currentTarget)) {
                if (currentTarget.isDead()) {
                    plugin.getEffectManager().playPitchVaryingSound(entity.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.7f, 1.4f);
                }
                currentTarget = null;
                if (entity instanceof Mob) {
                    ((Mob) entity).setTarget(null);
                }
            }
        }

        // Priority 1: Commanded target
        if (commandedTarget != null && commandedTarget.isValid() && !commandedTarget.isDead() && !isFriendly(commandedTarget)) {
            currentTarget = commandedTarget;
        } else {
            // Priority 2: Protect Master
            if (master.getLastDamageCause() instanceof EntityDamageByEntityEvent) {
                Entity damager = ((EntityDamageByEntityEvent) master.getLastDamageCause()).getDamager();
                if (damager instanceof LivingEntity && isValidEnemy((LivingEntity) damager)) {
                    currentTarget = (LivingEntity) damager;
                }
            }

            // Priority 3: Retaliate against soldier's attacker
            if (currentTarget == null && entity.getLastDamageCause() instanceof EntityDamageByEntityEvent) {
                Entity damager = ((EntityDamageByEntityEvent) entity.getLastDamageCause()).getDamager();
                if (damager instanceof LivingEntity && isValidEnemy((LivingEntity) damager)) {
                    currentTarget = (LivingEntity) damager;
                }
            }

            // Priority 4: Nearby Hostile Mobs (auto-defense)
            if (currentTarget == null && plugin.getConfig().getBoolean("army.auto_defend_hostiles", true)) {
                for (Entity nearby : entity.getNearbyEntities(15, 8, 15)) {
                    if (nearby instanceof Monster && isValidEnemy((LivingEntity) nearby)) {
                        currentTarget = (LivingEntity) nearby;
                        break;
                    }
                }
            }
        }

        // Play Target Lock Feedback when acquiring a new target
        if (currentTarget != null && !currentTarget.equals(previousTarget)) {
            if (plugin.getEffectManager() != null) {
                plugin.getEffectManager().playTargetLockVFX(currentTarget);
            }
            if (entity instanceof Mob) {
                ((Mob) entity).setTarget(currentTarget);
            }
        }
    }

    /**
     * Boss Target Selection with strict Real-Player validation and 3-tier priority:
     * Priority 1: Summoner (UUID-verified)
     * Priority 2: Active real-player attacker (temporary retaliation window)
     * Priority 3: Nearby real players within detection_radius & arena_radius
     */
    private void updateBossTarget() {
        standDown = false;
        if (bossDashCooldown > 0) bossDashCooldown--;
        if (bossCritCooldown > 0) bossCritCooldown--;
        if (bossShockwaveCooldown > 0) bossShockwaveCooldown--;
        if (bossExecutionCooldown > 0) bossExecutionCooldown--;
        if (bossAegisCooldown > 0) bossAegisCooldown--;
        if (bossAuraCooldown > 0) bossAuraCooldown--;

        // Evaluate Boss Phase transitions based on health percentage
        double maxHp = soulData.getMaxHealth() > 0 ? soulData.getMaxHealth() : 120.0;
        double hpPct = entity.getHealth() / maxHp;
        if (hpPct <= 0.33 && bossPhase < 3) {
            bossPhase = 3;
            for (Player p : entity.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(entity.getLocation()) <= 80.0 * 80.0) {
                    p.sendMessage("§4§l✦ SHADOW GUARDIAN: PHASE 3 — MONARCH'S WRATH! ✦");
                    try { p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.8f, 1.2f); } catch (Throwable ignored) {}
                }
            }
        } else if (hpPct <= 0.66 && bossPhase < 2) {
            bossPhase = 2;
            for (Player p : entity.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(entity.getLocation()) <= 80.0 * 80.0) {
                    p.sendMessage("§5§l✦ SHADOW GUARDIAN: PHASE 2 — SHADOW SURGE! ✦");
                    try { p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.8f, 1.1f); } catch (Throwable ignored) {}
                }
            }
        }

        // Shadow Aura: periodic presence pulse affecting nearby hostile players
        if (bossAuraCooldown <= 0 && entity.getWorld() != null) {
            bossAuraCooldown = plugin.getConfig().getInt("boss.aura_interval_ticks", 80);
            Location c = entity.getLocation();
            for (int i = 0; i < 16; i++) {
                double a = (2 * Math.PI * i) / 16.0;
                c.getWorld().spawnParticle(Particle.DUST, c.clone().add(2.2 * Math.cos(a), 0.2, 2.2 * Math.sin(a)),
                        1, 0, 0, 0, 0, new Particle.DustOptions(Color.fromRGB(140, 30, 220), 1.3f));
            }
            for (Player p : entity.getWorld().getPlayers()) {
                if (isRealCombatPlayer(p) && p.getLocation().distanceSquared(c) <= 36.0) {
                    try {
                        p.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS, 35, 0, true, false));
                    } catch (Throwable ignored) {}
                }
            }
        }

        double detectionRadius = plugin.getConfig().getDouble("boss.detection_radius", 80.0);
        double arenaRadius = plugin.getConfig().getDouble("boss.arena_radius", 96.0);
        Location anchor = (arenaOrigin != null) ? arenaOrigin : entity.getLocation();

        LivingEntity previousTarget = currentTarget;
        if (currentTarget != null) {
            if (!isRealCombatPlayer(currentTarget) ||
                !currentTarget.getWorld().equals(entity.getWorld()) ||
                currentTarget.getLocation().distanceSquared(anchor) > arenaRadius * arenaRadius) {
                currentTarget = null;
            }
        }

        Player selected = null;

        // Priority 2: Temporary retaliation against an active real attacker
        if (retaliationTicksRemaining > 0) {
            retaliationTicksRemaining--;
            if (retaliationTargetUUID != null) {
                Player ret = Bukkit.getPlayer(retaliationTargetUUID);
                if (isRealCombatPlayer(ret) && ret.getWorld().equals(entity.getWorld()) &&
                    ret.getLocation().distanceSquared(anchor) <= arenaRadius * arenaRadius) {
                    selected = ret;
                } else {
                    retaliationTargetUUID = null;
                    retaliationTicksRemaining = 0;
                }
            }
        }

        // Priority 1: Summoner (primary target by UUID)
        if (selected == null && summonerUUID != null) {
            Player summoner = Bukkit.getPlayer(summonerUUID);
            if (isRealCombatPlayer(summoner) && summoner.getWorld().equals(entity.getWorld())) {
                double distSqArena = summoner.getLocation().distanceSquared(anchor);
                double distSqBoss = summoner.getLocation().distanceSquared(entity.getLocation());
                if (distSqArena <= arenaRadius * arenaRadius && distSqBoss <= detectionRadius * detectionRadius) {
                    selected = summoner;
                }
            }
        }

        // Priority 3: Nearby real players within detection & arena radius (scored by threat & distance)
        if (selected == null) {
            double bestScore = -Double.MAX_VALUE;
            for (Player p : entity.getWorld().getPlayers()) {
                if (!isRealCombatPlayer(p)) continue;
                double distSqBoss = p.getLocation().distanceSquared(entity.getLocation());
                double distSqArena = p.getLocation().distanceSquared(anchor);
                if (distSqBoss > detectionRadius * detectionRadius || distSqArena > arenaRadius * arenaRadius) continue;

                double threat = bossThreatTable.getOrDefault(p.getUniqueId(), 0.0);
                double score = (threat * 2.0) - Math.sqrt(distSqBoss);
                if (score > bestScore) {
                    bestScore = score;
                    selected = p;
                }
            }
        }

        currentTarget = selected;

        if (currentTarget != null && !currentTarget.equals(previousTarget)) {
            if (plugin.getEffectManager() != null) {
                plugin.getEffectManager().playTargetLockVFX(currentTarget);
            }
            if (entity instanceof Mob) {
                ((Mob) entity).setTarget(currentTarget);
            }
        }
    }

    /**
     * Distinguishes genuine online combat players from NPCs, Mannequins, Citizens/bot plugins,
     * and configured fake test bots (such as Technoblade / Dream).
     */
    public boolean isRealCombatPlayer(Entity candidate) {
        if (!(candidate instanceof Player p)) return false;
        if (!p.isOnline() || !p.isValid() || p.isDead()) return false;
        if (p instanceof Mannequin) return false;
        if (p.hasMetadata("NPC") || p.hasMetadata("fake_player") || p.hasMetadata("bot") || p.hasMetadata("Citizens")) return false;
        if (Bukkit.getPlayer(p.getUniqueId()) == null) return false;
        if (p.getAddress() == null) return false;
        if (p.getGameMode() == GameMode.SPECTATOR || p.getGameMode() == GameMode.CREATIVE) return false;

        if (plugin.getSoldierManager() != null && plugin.getSoldierManager().isShadowSoldier(p.getUniqueId())) return false;
        if (plugin.getCraftTrialManager() != null && plugin.getCraftTrialManager().isTrialGuardian(p)) return false;

        java.util.List<String> ignoredBots = plugin.getConfig().getStringList("boss.ignored_fake_players");
        for (String botName : ignoredBots) {
            if (botName != null && botName.equalsIgnoreCase(p.getName())) {
                return false;
            }
        }
        return true;
    }

    private void executeCombatAI() {
        Location targetLoc = currentTarget.getLocation();
        Location currentLoc = entity.getLocation();

        // Cross-world check
        if (!targetLoc.getWorld().equals(currentLoc.getWorld())) {
            currentTarget = null;
            return;
        }

        double distance = currentLoc.distance(targetLoc);

        // Set native Mob target & long-range pathfinding (>5 blocks); close combat is steered smoothly by PlayerMotionController
        if (entity instanceof Mob) {
            try {
                Mob mob = (Mob) entity;
                if (mob.getTarget() == null || !mob.getTarget().equals(currentTarget)) {
                    mob.setTarget(currentTarget);
                }
                if (mob.getPathfinder() != null) {
                    if (distance > 5.0) {
                        mob.getPathfinder().moveTo(targetLoc, 1.35);
                    } else {
                        mob.getPathfinder().stopPathfinding();
                    }
                }
            } catch (Throwable ignored) {}
        }

        // Boss Special Abilities (Phase-gated, cooldown-controlled, range-validated)
        if (trialBoss) {
            // Ability 1: Dark Dash / Shadow Strike (Phase 1+, 5-14 blocks)
            if (distance >= 5.0 && distance <= 14.0 && bossDashCooldown <= 0) {
                bossDashCooldown = (bossPhase >= 3) ? 60 : 90;
                Vector dashDir = targetLoc.toVector().subtract(currentLoc.toVector()).setY(0);
                if (dashDir.lengthSquared() > 0.01) {
                    dashDir.normalize().multiply(0.88).setY(0.28);
                    entity.setVelocity(dashDir);
                    if (plugin.getEffectManager() != null) {
                        plugin.getEffectManager().playSwordAttackVFX(currentLoc.clone().add(0, 1.0, 0));
                    }
                    currentLoc.getWorld().playSound(currentLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 0.8f);
                }
            }

            // Ability 2: Shadow Shockwave (Phase 2+, AoE <= 5.5 blocks)
            double shockRadius = plugin.getConfig().getDouble("boss.shockwave_radius", 5.5);
            if (bossPhase >= 2 && distance <= shockRadius && bossShockwaveCooldown <= 0) {
                bossShockwaveCooldown = plugin.getConfig().getInt("boss.shockwave_cooldown_ticks", 200);
                double shockDmg = plugin.getConfig().getDouble("boss.shockwave_damage", 6.0);
                World w = currentLoc.getWorld();
                if (w != null) {
                    for (int i = 0; i < 24; i++) {
                        double a = (2 * Math.PI * i) / 24.0;
                        w.spawnParticle(Particle.DUST, currentLoc.clone().add(shockRadius * 0.7 * Math.cos(a), 0.25, shockRadius * 0.7 * Math.sin(a)),
                                2, 0.1, 0.1, 0.1, 0, new Particle.DustOptions(Color.fromRGB(170, 40, 255), 1.5f));
                    }
                    w.playSound(currentLoc, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 1.4f);
                    for (Player p : w.getPlayers()) {
                        if (isRealCombatPlayer(p) && p.getLocation().distanceSquared(currentLoc) <= shockRadius * shockRadius) {
                            p.damage(shockDmg, entity);
                            Vector kb = p.getLocation().toVector().subtract(currentLoc.toVector()).setY(0);
                            if (kb.lengthSquared() > 0.001) {
                                kb.normalize().multiply(0.75).setY(0.35);
                                p.setVelocity(kb);
                            }
                        }
                    }
                }
            }

            // Ability 3: Critical Execution (Phase 3, telegraphed 1-second charge -> 1.75x strike)
            if (bossPhase >= 3 && bossExecutionChargeTicks > 0) {
                bossExecutionChargeTicks--;
                currentLoc.getWorld().spawnParticle(Particle.WITCH, currentLoc.clone().add(0, 1.2, 0), 8, 0.4, 0.4, 0.4, 0.02);
                if (bossExecutionChargeTicks == 0 && distance <= 4.5 && isRealCombatPlayer(currentTarget)) {
                    double execMult = plugin.getConfig().getDouble("boss.execution_multiplier", 1.75);
                    double execDmg = soulData.getAttackDamage() * execMult;
                    entity.swingMainHand();
                    currentTarget.damage(execDmg, entity);
                    currentLoc.getWorld().spawnParticle(Particle.CRIT, currentTarget.getLocation().add(0, 1.0, 0), 20, 0.4, 0.5, 0.4, 0.2);
                    currentLoc.getWorld().playSound(currentLoc, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.2f, 0.7f);
                    if (currentTarget instanceof Player tp) {
                        tp.sendMessage("§4§l✦ CRITICAL EXECUTION! ✦");
                    }
                }
                return;
            } else if (bossPhase >= 3 && distance <= 4.5 && bossExecutionCooldown <= 0) {
                bossExecutionCooldown = plugin.getConfig().getInt("boss.execution_cooldown_ticks", 280);
                bossExecutionChargeTicks = 20; // 1.0s telegraph warning
                currentLoc.getWorld().playSound(currentLoc, Sound.ITEM_TRIDENT_THUNDER, 1.0f, 0.7f);
                if (currentTarget instanceof Player tp) {
                    tp.sendMessage("§c§l⚠ Shadow Guardian is charging CRITICAL EXECUTION! Dodge! ⚠");
                }
                return;
            }
        }

        // Tactical retreat if health < 20% (regular soldiers only; boss fights to the death)
        double maxHp = soulData.getMaxHealth();
        if (!trialBoss && entity.getHealth() < (maxHp * 0.20)) {
            state = ShadowAIState.RETREATING;
            motion.retreatFrom(targetLoc, 0.35);
            entity.getWorld().spawnParticle(Particle.SMOKE, currentLoc.clone().add(0, 0.5, 0), 4, 0.3, 0.4, 0.3, 0.02);
            return;
        }

        // Dynamic weapon switching based on distance
        if (combat.hasRangedCapability()) {
            if (distance > 7.0 && !combat.isRanged()) {
                combat.switchToRanged(entity);
            } else if (distance <= 4.0 && combat.isRanged()) {
                combat.switchToMelee(entity);
            }
        }

        if (combat.isRanged()) {
            executeRangedCombat(targetLoc, distance);
        } else {
            executeMeleeCombat(targetLoc, distance);
        }
    }

    private void executeMeleeCombat(Location targetLoc, double distance) {
        double attackRange = combat.getWeaponType().getAttackRange();

        // Smoothly face the target
        motion.faceLocation(currentTarget.getEyeLocation());

        // Team Coordination / Pincer Positioning only while approaching from > 4 blocks
        Location moveTarget = (distance > 4.0) ? getCoordinatedPincerLocation(targetLoc) : targetLoc;

        if (distance > attackRange) {
            boolean isSprint = (distance > 5.5);
            state = isSprint ? ShadowAIState.SPRINTING : ShadowAIState.COMBAT_APPROACH;
            motion.moveTowards(moveTarget, isSprint ? 0.40 : 0.30, true);
        } else {
            // In melee range -> Strike!
            if (combat.canAttack()) {
                motion.stop();
                double dmg = soulData.getAttackDamage() * combat.getWeaponType().getDamageMultiplier();
                boolean isBossCrit = false;
                if (trialBoss && bossCritCooldown <= 0) {
                    double critChance = plugin.getConfig().getDouble("boss.crit_chance", 0.15);
                    if (Math.random() < critChance) {
                        double critMult = plugin.getConfig().getDouble("boss.crit_multiplier", 1.5);
                        dmg *= critMult;
                        bossCritCooldown = plugin.getConfig().getInt("boss.crit_cooldown_ticks", 60);
                        isBossCrit = true;
                    }
                }
                if (combat.getWeaponType() == CombatProfile.WeaponType.AXE) {
                    state = ShadowAIState.CRIT_JUMP_ATTACK;
                    animation.triggerAxeCrit(currentTarget, dmg * (trialBoss ? 1.0 : 1.5));
                } else {
                    state = ShadowAIState.MELEE_ATTACK;
                    animation.triggerSwordSweep(currentTarget, dmg);
                }
                if (isBossCrit) {
                    entity.getWorld().spawnParticle(Particle.CRIT, currentTarget.getLocation().add(0, 1.0, 0), 15, 0.3, 0.4, 0.3, 0.15);
                    entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.1f, 0.9f);
                    if (currentTarget instanceof Player tp) {
                        tp.sendMessage("§5§l✦ CRITICAL SHADOW STRIKE! ✦");
                    }
                }
                combat.resetCooldown();
            } else {
                if (combat.hasShield() && isTargetAttacking()) {
                    state = ShadowAIState.SHIELD_BLOCKING;
                    combat.startBlocking(15);
                    animation.triggerShieldBlock(15);
                    motion.stop();
                } else if (distance > attackRange * 0.85) {
                    // Stay within melee reach without erratic sideways/backwards oscillation
                    state = ShadowAIState.COMBAT_APPROACH;
                    motion.moveTowards(targetLoc, 0.22, true);
                } else {
                    state = ShadowAIState.COMBAT_APPROACH;
                    motion.stop();
                }
            }
        }
    }

    private Location getCoordinatedPincerLocation(Location targetLoc) {
        if (master == null) return targetLoc;
        java.util.List<ShadowSoldier> allies = plugin.getSoldierManager().getActiveSoldiersForMaster(master.getUniqueId());
        int myIndex = 0;
        int totalTargeting = 0;
        for (ShadowSoldier s : allies) {
            if (s.getAI() != null && currentTarget.equals(s.getAI().getCurrentTarget())) {
                if (s.getEntity() != null && s.getEntity().getUniqueId().equals(entity.getUniqueId())) {
                    myIndex = totalTargeting;
                }
                totalTargeting++;
            }
        }

        if (totalTargeting <= 1) return targetLoc;

        // Offset approach angle based on soldier index to surround the enemy in a pincer formation
        double angleOffset = myIndex * (2.0 * Math.PI / totalTargeting);
        double flankDist = 2.0;
        double targetYawRad = Math.toRadians(targetLoc.getYaw()) + angleOffset;
        return targetLoc.clone().add(Math.sin(targetYawRad) * flankDist, 0, -Math.cos(targetYawRad) * flankDist);
    }

    private void performAttack(double damageMultiplier, boolean isCrit) {
        if (currentTarget == null || !currentTarget.isValid()) return;

        // Visual weapon swing
        entity.swingMainHand();

        double baseDmg = soulData.getAttackDamage() * combat.getWeaponType().getDamageMultiplier();
        double finalDamage = baseDmg * damageMultiplier;

        Location hitLoc = currentTarget.getLocation().add(0, 1.0, 0);

        if (isCrit) {
            plugin.getEffectManager().playCritAttackVFX(hitLoc);
        } else if (combat.getWeaponType() == CombatProfile.WeaponType.AXE) {
            plugin.getEffectManager().playAxeAttackVFX(hitLoc);
        } else {
            plugin.getEffectManager().playSwordAttackVFX(hitLoc);
        }

        // Deal actual server damage
        currentTarget.damage(finalDamage, entity);

        // Apply knockback
        Vector kb = currentTarget.getLocation().toVector().subtract(entity.getLocation().toVector());
        kb.setY(0);
        if (kb.lengthSquared() > 0.001) {
            kb.normalize().multiply(0.38).setY(0.22);
            currentTarget.setVelocity(kb);
        }
    }

    private void executeRangedCombat(Location targetLoc, double distance) {
        motion.faceLocation(currentTarget.getEyeLocation());

        if (distance < 5.0) {
            state = ShadowAIState.RETREATING;
            motion.retreatFrom(targetLoc, 0.35);
        } else if (distance > 16.0) {
            state = ShadowAIState.COMBAT_APPROACH;
            motion.moveTowards(targetLoc, 0.30, true);
        } else {
            motion.stop();

            if (combat.canAttack()) {
                state = ShadowAIState.RANGED_DRAWING;
                combat.startBowDraw();
                int drawTicks = (combat.getWeaponType() == CombatProfile.WeaponType.CROSSBOW) ? 14 : 10;
                animation.triggerBowDraw(currentTarget, drawTicks, () -> combat.resetCooldown());
            }
        }
    }

    private void executeFollowAI() {
        if (trialBoss) {
            state = ShadowAIState.IDLE;
            motion.stop();
            animation.updateLocomotion(false, false);
            return;
        }
        Location masterLoc = master.getLocation();
        Location currentLoc = entity.getLocation();

        // Cross-world check
        if (!masterLoc.getWorld().equals(currentLoc.getWorld())) {
            teleportToMaster();
            return;
        }

        double distance = currentLoc.distance(masterLoc);
        double maxDist = plugin.getConfig().getDouble("army.teleport_distance", 24.0);
        double followDist = plugin.getConfig().getDouble("army.follow_distance", 3.5);

        if (distance > maxDist || motion.isStuck()) {
            teleportToMaster();
            return;
        }

        if (distance <= followDist) {
            state = ShadowAIState.IDLE;
            motion.stop();
            animation.updateLocomotion(false, false);
            if (entity instanceof Mob) {
                try {
                    Mob mob = (Mob) entity;
                    if (mob.getTarget() != null) mob.setTarget(null);
                    if (mob.getPathfinder() != null) mob.getPathfinder().stopPathfinding();
                } catch (Throwable ignored) {}
            }
            motion.faceLocation(master.getEyeLocation().add(master.getLocation().getDirection().multiply(4)));
        } else {
            boolean isSprint = (distance > 8.0);
            state = isSprint ? ShadowAIState.SPRINTING : ShadowAIState.FOLLOWING;
            double speed = isSprint ? 0.40 : 0.25;
            if (entity instanceof Mob) {
                try {
                    Mob mob = (Mob) entity;
                    if (mob.getTarget() != null) mob.setTarget(null);
                    if (mob.getPathfinder() != null) mob.getPathfinder().moveTo(masterLoc, isSprint ? 1.35 : 1.15);
                } catch (Throwable ignored) {}
            }
            motion.moveTowards(masterLoc, speed, true);
            animation.updateLocomotion(true, isSprint);
        }
    }

    public void teleportToMaster() {
        if (entity == null || master == null) return;
        Location dest = master.getLocation().clone().add((Math.random() - 0.5) * 2.5, 0, (Math.random() - 0.5) * 2.5);
        // Snap down to solid ground if master is airborne (up to 16 blocks below)
        for (int drop = 0; drop < 16; drop++) {
            Location below = dest.clone().add(0, -1, 0);
            if (below.getBlock().getType().isSolid()) {
                break;
            }
            dest = below;
        }
        entity.teleport(dest);
        plugin.getEffectManager().playCommandVFX(entity, "RECALL");
        motion.resetStuck();
        state = ShadowAIState.IDLE;
        if (entity instanceof Mob) {
            ((Mob) entity).getPathfinder().stopPathfinding();
        }
    }

    private boolean isTargetAttacking() {
        if (currentTarget instanceof Mob) {
            return ((Mob) currentTarget).getTarget() != null && ((Mob) currentTarget).getTarget().equals(entity);
        }
        return false;
    }

    public boolean isValidEnemy(LivingEntity e) {
        if (e == null || !e.isValid() || e.isDead()) return false;
        return !isFriendly(e);
    }

    public boolean isFriendly(LivingEntity e) {
        if (e == null) return true;
        UUID uuid = e.getUniqueId();

        // 1. Never attack master (unless this is the hostile Shadow Guardian Trial Boss)
        if (!trialBoss && master != null && uuid.equals(master.getUniqueId())) return true;

        // 2. Never attack master's registered allies / friends
        if (e instanceof Player) {
            if (plugin.getFriendManager().isFriend(master.getUniqueId(), uuid)) {
                return true;
            }
        }

        // 3. Never attack other shadow soldiers of the same master
        ShadowSoldier otherSoldier = plugin.getSoldierManager().getByEntity(uuid);
        if (otherSoldier != null && otherSoldier.getMaster().getUniqueId().equals(master.getUniqueId())) {
            return true;
        }

        // 4. Never attack friendly/passive animals unless commanded
        if (e instanceof Animals || e instanceof Tameable || e instanceof Villager) {
            return commandedTarget == null || !commandedTarget.getUniqueId().equals(uuid);
        }

        return false;
    }

    public void setStandDown(boolean standDown) {
        this.standDown = standDown;
        if (standDown) {
            this.commandedTarget = null;
            this.currentTarget = null;
            if (entity instanceof Mob) {
                ((Mob) entity).setTarget(null);
            }
            this.state = ShadowAIState.FOLLOWING;
            teleportToMaster();
        }
    }

    public boolean isStandDown() {
        return standDown;
    }

    public void setCommandedTarget(LivingEntity target) {
        this.commandedTarget = target;
        this.currentTarget = target;
        if (entity instanceof Mob && target != null) {
            ((Mob) entity).setTarget(target);
            ((Mob) entity).getPathfinder().moveTo(target.getLocation(), 1.4);
        }
        if (target != null) {
            plugin.getEffectManager().playCommandVFX(entity, "ATTACK");
        }
    }

    public ShadowAIState getState() {
        return state;
    }

    public LivingEntity getCurrentTarget() {
        return currentTarget;
    }

    public CombatProfile getCombat() {
        return combat;
    }

    public void cancelAllTasks() {
        this.standDown = true;
        this.currentTarget = null;
        this.commandedTarget = null;
        this.retaliationTargetUUID = null;
        this.retaliationTicksRemaining = 0;
        this.state = ShadowAIState.IDLE;
        if (entity instanceof Mob mob) {
            try {
                mob.setTarget(null);
                if (mob.getPathfinder() != null) {
                    mob.getPathfinder().stopPathfinding();
                }
            } catch (Throwable ignored) {}
        }
        try {
            motion.stop();
        } catch (Throwable ignored) {}
    }

    public ShadowAnimationController getAnimation() {
        return animation;
    }
}
