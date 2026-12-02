package com.roopkotha.soulstone.entities;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import com.roopkotha.soulstone.entities.ai.ShadowSoldierAI;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.UUID;

/**
 * An active, autonomous Shadow Soldier entity summoned in the world.
 * Preserves the victim's authentic player skin, player model, glowing purple eyes,
 * and executes advanced movement & combat AI.
 */
public class ShadowSoldier {

    private final SoulStonePlugin plugin;
    private final ExtractedSoul soulData;
    private final Player master;

    private LivingEntity entity;
    private ShadowSoldierAI ai;

    public ShadowSoldier(SoulStonePlugin plugin, ExtractedSoul soulData, Player master) {
        this.plugin = plugin;
        this.soulData = soulData;
        this.master = master;
    }

    /**
     * Spawns the authentic humanoid entity and initializes its AI engine.
     */
    public boolean spawn(Location spawnLocation) {
        try {
            // Spawn genuine humanoid model via ShadowModelManager
            this.entity = plugin.getModelManager().spawnPlayerShadowModel(spawnLocation, soulData, master);
            if (this.entity == null) return false;

            // Initialize advanced movement & combat AI
            this.ai = new ShadowSoldierAI(plugin, this.entity, soulData, master);

            // Configure dynamic attributes (Max HP, Damage, Speed) and custom name tag
            updateRankAndAttributes();

            // Arise emergence animation state machine transition (Priority 2, 5-7 seconds = 120 ticks)
            try {
                this.ai.getAnimation().triggerArise(120, null);
            } catch (Throwable t) {
                plugin.getLogger().warning("Emergence VFX warning: " + t.getMessage());
            }

            // Update database record
            soulData.setSummoned(true);
            soulData.setStatus(com.roopkotha.soulstone.database.ShadowSoldierStatus.SUMMONED);
            soulData.setActiveEntityUUID(entity.getUniqueId());
            plugin.getDatabaseManager().saveDatabase();

            return true;
        } catch (Throwable t) {
            plugin.getLogger().severe("Failed to spawn shadow soldier: " + t.getMessage());
            t.printStackTrace();
            return false;
        }
    }

    private void setupAttributes() {
        if (entity == null) return;

        try {
            AttributeInstance maxHealthAttr = entity.getAttribute(Attribute.MAX_HEALTH);
            if (maxHealthAttr != null) {
                maxHealthAttr.setBaseValue(soulData.getMaxHealth());
                // In Bukkit, setting health above current max can throw IllegalArgumentException
                double currentMax = Math.max(20.0, maxHealthAttr.getValue());
                double targetHealth = Math.min(soulData.getMaxHealth(), currentMax);
                entity.setHealth(Math.max(1.0, targetHealth));
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not set MAX_HEALTH: " + t.getMessage());
        }

        try {
            AttributeInstance damageAttr = entity.getAttribute(Attribute.ATTACK_DAMAGE);
            if (damageAttr != null) {
                damageAttr.setBaseValue(soulData.getAttackDamage());
            }
        } catch (Throwable ignored) {}

        try {
            AttributeInstance speedAttr = entity.getAttribute(Attribute.MOVEMENT_SPEED);
            if (speedAttr != null) {
                speedAttr.setBaseValue(soulData.getMovementSpeed());
            }
        } catch (Throwable ignored) {}

        try {
            AttributeInstance followAttr = entity.getAttribute(Attribute.FOLLOW_RANGE);
            if (followAttr != null) {
                followAttr.setBaseValue(40.0);
            }
        } catch (Throwable ignored) {}
    }

    public void updateRankAndAttributes() {
        setupAttributes();
        if (entity != null) {
            String rankDisplay = soulData.getRank().getDisplayName();
            entity.setCustomName(rankDisplay + " §7" + soulData.getVictimName() + " §8(Lv." + soulData.getLevel() + ")");
            entity.setCustomNameVisible(true);
            plugin.getModelManager().equipWeapons(entity, soulData);
            if (ai != null && ai.getCombat() != null) {
                ai.getCombat().updateEquipment(entity.getEquipment().getItemInMainHand(), entity.getEquipment().getItemInOffHand());
                if (soulData.getRank().getTier() >= 3) {
                    ai.getCombat().initRangedCapability(plugin.getModelManager().createShadowBow(soulData));
                }
            }
        }
    }

    /**
     * Ticks the advanced AI controller.
     */
    public void tickAI() {
        if (ai != null) {
            ai.tick();
        }
    }

    public void teleportToMaster() {
        if (ai != null) {
            if (entity != null && master != null) {
                plugin.getEffectManager().playRecallVFX(entity.getLocation(), master.getLocation());
            }
            ai.teleportToMaster();
        }
    }

    public void setCommandedTarget(LivingEntity target) {
        if (ai != null) {
            ai.setCommandedTarget(target);
        }
    }

    public void dismiss() {
        if (entity != null) {
            try {
                plugin.getEffectManager().playDismissEffect(entity.getLocation());
            } catch (Throwable ignored) {}

            try {
                Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
                Team team = scoreboard.getTeam("shadow_army");
                if (team != null) {
                    team.removeEntry(entity.getUniqueId().toString());
                }
            } catch (Throwable ignored) {}

            try {
                entity.remove();
            } catch (Throwable ignored) {}
        }
        soulData.setSummoned(false);
        soulData.setStatus(com.roopkotha.soulstone.database.ShadowSoldierStatus.STORED);
        soulData.setActiveEntityUUID(null);
        plugin.getDatabaseManager().saveDatabase();
    }

    /**
     * Permanently frees and removes an active Shadow Soldier entity from the world upon soul release.
     */
    public void releaseFromWorld() {
        if (ai != null) {
            ai.cancelAllTasks();
        }
        if (entity != null) {
            try {
                Location loc = entity.getLocation();
                World world = loc.getWorld();
                if (world != null) {
                    world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc.clone().add(0, 1.0, 0), 16, 0.3, 0.5, 0.3, 0.04);
                    world.spawnParticle(Particle.WITCH, loc.clone().add(0, 1.0, 0), 18, 0.4, 0.5, 0.4, 0.08);
                    world.spawnParticle(Particle.SOUL_FIRE_FLAME, loc.clone().add(0, 1.0, 0), 12, 0.3, 0.4, 0.3, 0.03);
                    world.playSound(loc, Sound.ENTITY_WITHER_SHOOT, 0.6f, 1.3f);
                }
            } catch (Throwable ignored) {}

            try {
                Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
                Team team = scoreboard.getTeam("shadow_army");
                if (team != null) {
                    team.removeEntry(entity.getUniqueId().toString());
                }
            } catch (Throwable ignored) {}

            try {
                entity.remove();
            } catch (Throwable ignored) {}
        }
    }

    public void onFatalDefeat() {
        if (entity != null && entity.isValid() && !entity.isDead()) {
            if (ai != null && ai.getAnimation() != null) {
                // Priority 1: DISSIPATION animation state
                ai.getAnimation().triggerDissipation(null);
            }
            Bukkit.getScheduler().runTaskLater(plugin, this::cleanupDefeatedEntity, 15L);
        } else {
            cleanupDefeatedEntity();
        }
    }

    private void cleanupDefeatedEntity() {
        if (entity != null) {
            try {
                plugin.getEffectManager().playDissipationVFX(entity.getLocation());
            } catch (Throwable ignored) {}

            try {
                Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
                Team team = scoreboard.getTeam("shadow_army");
                if (team != null) {
                    team.removeEntry(entity.getUniqueId().toString());
                }
            } catch (Throwable ignored) {}

            try {
                entity.remove();
            } catch (Throwable ignored) {}
        }

        int baseCd = plugin.getConfig().getInt("recovery.defeated_soldier_cooldown_seconds", 60);
        int rankTier = soulData.getRank().getTier();
        int cd = Math.min(180, (int) Math.round(baseCd * (1.0 + (rankTier - 1) * 0.25)));
        soulData.setRecoveryTimestamp(System.currentTimeMillis() + (cd * 1000L));
        soulData.setSummoned(false);
        soulData.setStatus(com.roopkotha.soulstone.database.ShadowSoldierStatus.RECOVERING);
        soulData.setActiveEntityUUID(null);
        plugin.getDatabaseManager().saveDatabase();

        if (master.isOnline()) {
            master.sendMessage("§c§l[SHADOW SOLDIER] §d" + soulData.getVictimName() + " §7has dissipated into the shadow realm to recover (" + cd + "s).");
            master.playSound(master.getLocation(), Sound.ENTITY_WITHER_HURT, 1.0f, 0.6f);
        }
    }

    public ExtractedSoul getSoulData() {
        return soulData;
    }

    public Player getMaster() {
        return master;
    }

    public LivingEntity getEntity() {
        return entity;
    }

    public ShadowSoldierAI getAI() {
        return ai;
    }
}
