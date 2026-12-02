package com.roopkotha.soulstone.listeners;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.entities.ShadowSoldier;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class CombatListener implements Listener {

    private final SoulStonePlugin plugin;
    private final Map<UUID, Map<UUID, Double>> damageContributions = new ConcurrentHashMap<>();

    public CombatListener(SoulStonePlugin plugin) {
        this.plugin = plugin;
    }

    private void recordContribution(UUID victimId, ShadowSoldier soldier, double damage) {
        if (victimId == null || soldier == null) return;
        damageContributions.computeIfAbsent(victimId, k -> new ConcurrentHashMap<>())
                .merge(soldier.getSoulData().getVictimUUID(), damage, Double::sum);
    }

    /**
     * Prevents shadow soldiers from combusting in daylight.
     */
    @EventHandler
    public void onCombust(EntityCombustEvent event) {
        if (plugin.getSoldierManager().isShadowSoldier(event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /**
     * Prevents shadow soldiers from targeting their master or friendly soldiers.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityTarget(EntityTargetLivingEntityEvent event) {
        if (!plugin.getSoldierManager().isShadowSoldier(event.getEntity().getUniqueId())) return;
        LivingEntity target = event.getTarget();
        if (target == null) return;

        ShadowSoldier soldier = plugin.getSoldierManager().getByEntity(event.getEntity().getUniqueId());
        if (soldier != null && soldier.getAI() != null) {
            if (soldier.getAI().isFriendly(target)) {
                event.setCancelled(true);
            }
        }
    }

    /**
     * Intercept, Protect, Assist, and Friendly-Fire Rules.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        Entity victim = event.getEntity();

        ShadowSoldier damagerSoldier = plugin.getSoldierManager().getByEntity(damager.getUniqueId());
        ShadowSoldier victimSoldier = plugin.getSoldierManager().getByEntity(victim.getUniqueId());

        // 1. Soldier cannot hurt its own master
        if (damagerSoldier != null && victim instanceof Player) {
            if (damagerSoldier.getMaster().getUniqueId().equals(victim.getUniqueId())) {
                event.setCancelled(true);
                return;
            }
        }

        // 2. Master cannot hurt their own soldier
        if (damager instanceof Player && victimSoldier != null) {
            if (victimSoldier.getMaster().getUniqueId().equals(damager.getUniqueId())) {
                event.setCancelled(true);
                damager.sendMessage("§8[Soul Stone] §7You cannot harm your own shadow soldier.");
                return;
            }
        }

        // 3. Soldiers of the same master cannot hurt each other
        if (damagerSoldier != null && victimSoldier != null) {
            if (damagerSoldier.getMaster().getUniqueId().equals(victimSoldier.getMaster().getUniqueId())) {
                event.setCancelled(true);
                return;
            }
        }

        // 3b. Shield Blocking Mechanics for Shadow Soldier
        if (victimSoldier != null && victimSoldier.getAI() != null) {
            if (victimSoldier.getAI().getAnimation().getCurrentState() == com.roopkotha.soulstone.entities.ai.ShadowAnimationState.SHIELD_BLOCK) {
                event.setCancelled(true);
                plugin.getEffectManager().playShieldBlockVFX(victimSoldier.getEntity().getLocation());
                victimSoldier.getEntity().getWorld().playSound(victimSoldier.getEntity().getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 1.0f);
                return;
            }
        }

        // 4. FRIENDLY FIRE & ALLIANCE COMBAT INTERACTION:
        // Players on the friendly list CAN hit each other (friendly sparring/testing hits allowed).
        // The bot/soldier will NEVER attack the friend, and hits do NOT break the alliance.
        // The alliance is ONLY broken when a player manually types /soulstone friend remove <name> or /soulstone break <name>.
        if (damager instanceof Player && victim instanceof Player) {
            Player pDamager = (Player) damager;
            Player pVictim = (Player) victim;

            boolean isAlly = plugin.getFriendManager().isFriend(pDamager.getUniqueId(), pVictim.getUniqueId()) ||
                             plugin.getFriendManager().isFriend(pVictim.getUniqueId(), pDamager.getUniqueId());

            if (isAlly && !pDamager.getUniqueId().equals(pVictim.getUniqueId())) {
                // Friendly sparring: Hit connects normally, but DO NOT break alliance and DO NOT alert soldiers!
                return;
            }
        }

        // B. Soldier cannot harm master's registered allies (unless war was declared and alliance broken)
        if (damagerSoldier != null && victim instanceof Player) {
            Player master = damagerSoldier.getMaster();
            Player pVictim = (Player) victim;
            if (plugin.getFriendManager().isFriend(master.getUniqueId(), pVictim.getUniqueId())) {
                event.setCancelled(true);
                if (damagerSoldier.getAI() != null) {
                    damagerSoldier.getAI().setCommandedTarget(null);
                }
                return;
            }
        }

        // Record soldier damage dealt and contribution towards kill/assist
        if (damagerSoldier != null) {
            damagerSoldier.getSoulData().recordDamageDealt(event.getFinalDamage());
            recordContribution(victim.getUniqueId(), damagerSoldier, event.getFinalDamage());
        } else if (damager instanceof Projectile && ((Projectile) damager).getShooter() instanceof LivingEntity) {
            ShadowSoldier shooterSoldier = plugin.getSoldierManager().getByEntity(((LivingEntity) ((Projectile) damager).getShooter()).getUniqueId());
            if (shooterSoldier != null) {
                shooterSoldier.getSoulData().recordDamageDealt(event.getFinalDamage());
                recordContribution(victim.getUniqueId(), shooterSoldier, event.getFinalDamage());
            }
        }

        // 5. Intercept & Protect: When Master is attacked, all soldiers awaken from stand down and swarm the attacker!
        if (victim instanceof Player) {
            Player master = (Player) victim;
            LivingEntity attacker = null;
            if (damager instanceof LivingEntity) {
                attacker = (LivingEntity) damager;
            } else if (damager instanceof Projectile && ((Projectile) damager).getShooter() instanceof LivingEntity) {
                attacker = (LivingEntity) ((Projectile) damager).getShooter();
            }

            if (attacker != null) {
                // Only retaliate if attacker is not one of master's soldiers and not an ally
                if (damagerSoldier == null || !damagerSoldier.getMaster().getUniqueId().equals(master.getUniqueId())) {
                    if (!plugin.getFriendManager().isFriend(master.getUniqueId(), attacker.getUniqueId())) {
                        List<ShadowSoldier> soldiers = plugin.getSoldierManager().getActiveSoldiersForMaster(master.getUniqueId());
                        for (ShadowSoldier soldier : soldiers) {
                            if (soldier.getAI() != null) {
                                soldier.getAI().setStandDown(false);
                                soldier.setCommandedTarget(attacker);
                            }
                        }
                    }
                }
            }
        }

        // 6. Assist: When Master attacks an enemy, all soldiers awaken from stand down and swarm that enemy!
        Player master = null;
        if (damager instanceof Player) {
            master = (Player) damager;
        } else if (damager instanceof Projectile) {
            Projectile proj = (Projectile) damager;
            if (proj.getShooter() instanceof Player) {
                master = (Player) proj.getShooter();
            }
        }

        if (master != null && victim instanceof LivingEntity) {
            LivingEntity target = (LivingEntity) victim;
            if (victimSoldier == null || !victimSoldier.getMaster().getUniqueId().equals(master.getUniqueId())) {
                if (!plugin.getFriendManager().isFriend(master.getUniqueId(), target.getUniqueId())) {
                    List<ShadowSoldier> soldiers = plugin.getSoldierManager().getActiveSoldiersForMaster(master.getUniqueId());
                    for (ShadowSoldier soldier : soldiers) {
                        if (soldier.getAI() != null) {
                            soldier.getAI().setStandDown(false);
                            soldier.setCommandedTarget(target);
                        }
                    }
                }
            }
        }
    }

    /**
     * Post-Kill Stand Down:
     * When the monarch or shadow army eliminates an enemy player in PvP,
     * soldiers stand down and return to master's side. They will not attack
     * any player until the master hits or gets hit.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onVictimDeath(org.bukkit.event.entity.PlayerDeathEvent event) {
        Player victim = event.getEntity();
        if (victim == null) return;

        // Check if killed by a Crafting Trial Guardian (Guardian achieves a kill!)
        if (plugin.getCraftTrialManager() != null && victim.getLastDamageCause() instanceof EntityDamageByEntityEvent) {
            Entity damager = ((EntityDamageByEntityEvent) victim.getLastDamageCause()).getDamager();
            LivingEntity guardian = null;
            if (damager instanceof LivingEntity && plugin.getCraftTrialManager().isTrialGuardian(damager)) {
                guardian = (LivingEntity) damager;
            } else if (damager instanceof Projectile && ((Projectile) damager).getShooter() instanceof LivingEntity) {
                LivingEntity shooter = (LivingEntity) ((Projectile) damager).getShooter();
                if (plugin.getCraftTrialManager().isTrialGuardian(shooter)) {
                    guardian = shooter;
                }
            }
            if (guardian != null) {
                plugin.getCraftTrialManager().handleGuardianKill(guardian, victim);
                return;
            }
        }

        Player killer = victim.getKiller();
        if (killer == null && victim.getLastDamageCause() instanceof EntityDamageByEntityEvent) {
            Entity damager = ((EntityDamageByEntityEvent) victim.getLastDamageCause()).getDamager();
            ShadowSoldier s = plugin.getSoldierManager().getByEntity(damager.getUniqueId());
            if (s != null) {
                killer = s.getMaster();
            }
        }

        if (killer != null && !killer.getUniqueId().equals(victim.getUniqueId())) {
            List<ShadowSoldier> soldiers = plugin.getSoldierManager().getActiveSoldiersForMaster(killer.getUniqueId());
            if (!soldiers.isEmpty()) {
                for (ShadowSoldier soldier : soldiers) {
                    if (soldier.getAI() != null) {
                        soldier.getAI().setStandDown(true);
                    }
                    // Battle Victory Experience
                    boolean leveledUp = soldier.getSoulData().addExperience(75);
                    handleSoldierProgression(soldier, leveledUp, false);
                }
                killer.sendMessage("§8§l[SHADOW ARMY] §7Victory achieved against §d" + victim.getName() + "§7! Soldiers standing down.");
                killer.sendMessage("§8Soldiers are peacefully guarding you and awarded battle victory experience.");
                killer.playSound(killer.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.9f, 0.8f);
            }
        }
    }

    /**
     * Entity death handler: Awards kill & assist experience, evaluates level advancement & rank evolution.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim == null || victim instanceof Player) return; // Player PvP deaths handled exclusively by onVictimDeath

        // Check Shadow Soldier Death (e.g. /kill, void, or generic_kill)
        ShadowSoldier defeatedSoldier = plugin.getSoldierManager().getByEntity(victim.getUniqueId());
        if (defeatedSoldier != null) {
            defeatedSoldier.onFatalDefeat();
            plugin.getSoldierManager().unregisterActiveSoldier(defeatedSoldier.getSoulData().getVictimUUID());
            event.getDrops().clear();
            return;
        }

        // Check Crafting Trial Guardian Defeat
        if (plugin.getCraftTrialManager() != null && plugin.getCraftTrialManager().isTrialGuardian(victim)) {
            LivingEntity killer = null;
            if (victim.getLastDamageCause() instanceof EntityDamageByEntityEvent) {
                Entity damager = ((EntityDamageByEntityEvent) victim.getLastDamageCause()).getDamager();
                if (damager instanceof LivingEntity) killer = (LivingEntity) damager;
                else if (damager instanceof Projectile && ((Projectile) damager).getShooter() instanceof LivingEntity) {
                    killer = (LivingEntity) ((Projectile) damager).getShooter();
                }
            }
            plugin.getCraftTrialManager().handleGuardianDefeat(victim, killer);
            event.getDrops().clear();
            return;
        }

        Map<UUID, Double> contributors = damageContributions.remove(victim.getUniqueId());

        // Determine direct killer soldier if any
        ShadowSoldier killerSoldier = null;
        if (victim.getLastDamageCause() instanceof EntityDamageByEntityEvent) {
            Entity damager = ((EntityDamageByEntityEvent) victim.getLastDamageCause()).getDamager();
            if (damager != null) {
                killerSoldier = plugin.getSoldierManager().getByEntity(damager.getUniqueId());
                if (killerSoldier == null && damager instanceof Projectile && ((Projectile) damager).getShooter() instanceof LivingEntity) {
                    killerSoldier = plugin.getSoldierManager().getByEntity(((LivingEntity) ((Projectile) damager).getShooter()).getUniqueId());
                }
            }
        }

        // Award kill progression
        if (killerSoldier != null) {
            double dmgDealt = (contributors != null && contributors.containsKey(killerSoldier.getSoulData().getVictimUUID())) ?
                    contributors.get(killerSoldier.getSoulData().getVictimUUID()) : 10.0;
            boolean leveledUp = killerSoldier.getSoulData().recordKill(dmgDealt);
            handleSoldierProgression(killerSoldier, leveledUp, true);
        }

        // Award assist progression to all other contributing shadow soldiers
        if (contributors != null) {
            for (Map.Entry<UUID, Double> entry : contributors.entrySet()) {
                UUID soldierVictimUUID = entry.getKey();
                if (killerSoldier != null && killerSoldier.getSoulData().getVictimUUID().equals(soldierVictimUUID)) {
                    continue; // Killer already processed
                }
                ShadowSoldier assister = plugin.getSoldierManager().getByVictim(soldierVictimUUID);
                if (assister != null) {
                    boolean leveledUp = assister.getSoulData().recordAssist(entry.getValue());
                    handleSoldierProgression(assister, leveledUp, false);
                }
            }
        }
    }

    /**
     * Handles visual effects, attribute upgrades, and player notifications upon level-up or rank evolution.
     */
    private void handleSoldierProgression(ShadowSoldier soldier, boolean leveledUp, boolean isKill) {
        Player master = soldier.getMaster();

        if (leveledUp) {
            if (soldier.getEntity() != null) {
                plugin.getEffectManager().playLevelUpEffect(soldier.getEntity(), soldier.getSoulData().getLevel());
            }
            soldier.updateRankAndAttributes();
            plugin.getDatabaseManager().saveDatabase();

            if (master != null && master.isOnline()) {
                master.sendMessage("§8§l[SHADOW ARMY] §d" + soldier.getSoulData().getVictimName() +
                        " §7has leveled up to §bLevel " + soldier.getSoulData().getLevel() + "§7! (Max HP: " +
                        String.format("%.1f", soldier.getSoulData().getMaxHealth()) + ", Damage: " +
                        String.format("%.1f", soldier.getSoulData().getAttackDamage()) + ", Defense: " +
                        String.format("%.0f%%", soldier.getSoulData().getDefense() * 100) + ")");
            }
        }

        // Check Rank Evolution Milestone
        if (soldier.getSoulData().checkRankEvolution()) {
            if (soldier.getEntity() != null) {
                plugin.getEffectManager().playRankEvolutionEffect(soldier.getEntity(), soldier.getSoulData().getRank());
            }
            soldier.updateRankAndAttributes();
            plugin.getDatabaseManager().saveDatabase();

            if (master != null && master.isOnline()) {
                master.sendMessage("§5§l✦ SHADOW EVOLUTION ✦ §d" + soldier.getSoulData().getVictimName() +
                        " §7has evolved into " + soldier.getSoulData().getRank().getDisplayName() + "§7!");
                master.sendTitle("§5§l✦ RANK EVOLUTION ✦", soldier.getSoulData().getRank().getDisplayName() + " §7" + soldier.getSoulData().getVictimName(), 10, 50, 15);
            }
        }
    }

    /**
     * Handles damage and fatal defeat on shadow soldiers with defense mitigation, TAKING_DAMAGE, and DISSIPATION states.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSoldierDamage(EntityDamageEvent event) {
        // Crafting Trial Guardian Damage Handling
        if (plugin.getCraftTrialManager() != null && plugin.getCraftTrialManager().isTrialGuardian(event.getEntity())) {
            LivingEntity guardian = (LivingEntity) event.getEntity();
            // During entry animation (ARISE, 120 ticks = 6s), guardian is invulnerable!
            if (guardian.getTicksLived() < 120) {
                event.setCancelled(true);
                return;
            }

            double rawDamage = event.getDamage();
            double mitigatedDamage = rawDamage * 0.80; // 20% defense
            event.setDamage(mitigatedDamage);

            if (event instanceof EntityDamageByEntityEvent edbe) {
                Player attackerPlayer = null;
                if (edbe.getDamager() instanceof Player p) attackerPlayer = p;
                else if (edbe.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) attackerPlayer = p;
                if (attackerPlayer != null) {
                    plugin.getCraftTrialManager().onGuardianDamaged(guardian, attackerPlayer, mitigatedDamage);
                }
            }

            double finalDamage = event.getFinalDamage();
            if (guardian.getHealth() - finalDamage <= 0) {
                event.setCancelled(true);
                LivingEntity killer = null;
                if (event instanceof EntityDamageByEntityEvent) {
                    Entity damager = ((EntityDamageByEntityEvent) event).getDamager();
                    if (damager instanceof LivingEntity) killer = (LivingEntity) damager;
                    else if (damager instanceof Projectile && ((Projectile) damager).getShooter() instanceof LivingEntity) {
                        killer = (LivingEntity) ((Projectile) damager).getShooter();
                    }
                }
                plugin.getCraftTrialManager().handleGuardianDefeat(guardian, killer);
            }
            return;
        }

        ShadowSoldier soldier = plugin.getSoldierManager().getByEntity(event.getEntity().getUniqueId());
        if (soldier == null || soldier.getEntity() == null) return;

        // Apply defense damage mitigation (5% to 75% passive damage reduction based on rank and level)
        double defense = soldier.getSoulData().getDefense();
        double rawDamage = event.getDamage();
        double mitigatedDamage = rawDamage * (1.0 - Math.min(0.75, defense));

        // Active Shield Blocking: Absorbs 60% of remaining incoming damage when shield is raised!
        if (soldier.getAI() != null && soldier.getAI().getCombat() != null && soldier.getAI().getCombat().isBlocking()) {
            mitigatedDamage *= 0.40; // 60% shield absorption
            try {
                soldier.getEntity().getWorld().playSound(soldier.getEntity().getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.0f, 1.0f);
                plugin.getEffectManager().playShieldBlockVFX(soldier.getEntity().getLocation());
            } catch (Throwable ignored) {}
        }

        event.setDamage(mitigatedDamage);

        double finalDamage = event.getFinalDamage();
        soldier.getSoulData().recordDamageReceived(finalDamage);

        if (soldier.getEntity().getHealth() - finalDamage <= 0) {
            event.setCancelled(true);
            soldier.onFatalDefeat();
            plugin.getSoldierManager().unregisterActiveSoldier(soldier.getSoulData().getVictimUUID());
        } else {
            // Priority 3: TAKING_DAMAGE animation state
            if (soldier.getAI() != null && soldier.getAI().getAnimation() != null) {
                soldier.getAI().getAnimation().triggerTakingDamage(finalDamage);
            }
        }
    }

    /**
     * Synchronizes sneaking pose between Master and active Shadow Soldiers in real-time.
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerToggleSneak(org.bukkit.event.player.PlayerToggleSneakEvent event) {
        Player player = event.getPlayer();
        List<ShadowSoldier> soldiers = plugin.getSoldierManager().getActiveSoldiersForMaster(player.getUniqueId());
        if (!soldiers.isEmpty()) {
            for (ShadowSoldier soldier : soldiers) {
                if (soldier.getAI() != null && soldier.getAI().getAnimation() != null) {
                    soldier.getAI().getAnimation().syncMasterSneakPose();
                }
            }
        }
    }
}
