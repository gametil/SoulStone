package com.roopkotha.soulstone.entities.ai;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.util.Vector;

import java.util.UUID;

/**
 * Server-authoritative Animation State Synchronization Controller for Shadow Soldiers.
 * Enforces strict priority hierarchy, event-driven state transitions, and
 * full multiplayer synchronization of animations, poses, VFX, and SFX.
 */
public class ShadowAnimationController {

    private final SoulStonePlugin plugin;
    private final LivingEntity entity;
    private final ExtractedSoul soulData;
    private final Player master;
    private final CombatProfile combat;

    private ShadowAnimationState currentState = ShadowAnimationState.IDLE;
    private int remainingTicks = 0;
    private int safetyTimeoutTicks = 0;

    // Callbacks and targeting for delayed/synchronized action states
    private Runnable pendingActionCallback = null;
    private LivingEntity pendingTarget = null;
    private double pendingDamage = 0.0;
    private boolean isAxeCritDescending = false;

    // Movement tracking
    private Location lastLocation;
    private int stillTicks = 0;
    private int idleBreathingTicks = 0;
    private boolean suppressMasterLook = false;

    public void setSuppressMasterLook(boolean suppressMasterLook) {
        this.suppressMasterLook = suppressMasterLook;
    }

    public ShadowAnimationController(SoulStonePlugin plugin, LivingEntity entity, ExtractedSoul soulData, Player master, CombatProfile combat) {
        this.plugin = plugin;
        this.entity = entity;
        this.soulData = soulData;
        this.master = master;
        this.combat = combat;
        this.lastLocation = entity.getLocation();
    }

    /**
     * Attempts to transition to a new animation state.
     * Enforces the strict state priority order.
     */
    public synchronized boolean transitionTo(ShadowAnimationState newState, int durationTicks) {
        if (entity == null || !entity.isValid()) return false;

        boolean isCurrentActive = remainingTicks > 0 && currentState.isTransient();
        if (!newState.canOverride(currentState, isCurrentActive)) {
            return false;
        }

        // Clean up previous transient state if overridden
        if (currentState == ShadowAnimationState.AXE_CRIT) {
            isAxeCritDescending = false;
        }

        currentState = newState;
        remainingTicks = Math.max(0, durationTicks);
        safetyTimeoutTicks = Math.max(durationTicks * 3, 50); // Generous watchdog to prevent stuck states

        broadcastStateEntry(newState);
        return true;
    }

    /**
     * Broadcasts state entry animations, poses, and sounds to all tracking players.
     */
    private void broadcastStateEntry(ShadowAnimationState state) {
        Location loc = entity.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        switch (state) {
            case ARISE:
                plugin.getEffectManager().playAriseEmergence(entity, soulData.getVictimName(), master);
                break;

            case DISSIPATION:
                plugin.getEffectManager().playDissipationVFX(loc);
                break;

            case SWORD_SWEEP:
                entity.swingMainHand();
                if (pendingTarget != null && pendingTarget.isValid()) {
                    Location hitLoc = pendingTarget.getLocation().add(0, 0.8, 0);
                    plugin.getEffectManager().playSwordAttackVFX(hitLoc);
                    pendingTarget.damage(pendingDamage, entity);
                    applyKnockback(pendingTarget, 0.38, 0.22);
                    pendingTarget = null;
                }
                break;

            case AXE_CRIT:
                // Jump arc initiation
                Vector jumpVel = entity.getVelocity();
                jumpVel.setY(0.42);
                entity.setVelocity(jumpVel);
                plugin.getEffectManager().playJumpTakeoffVFX(loc);
                isAxeCritDescending = false;
                break;

            case SHIELD_BLOCK:
                entity.swingOffHand();
                plugin.getEffectManager().playShieldBlockVFX(loc);
                break;

            case BOW_DRAW:
                boolean isCrossbow = combat != null && combat.getWeaponType() == CombatProfile.WeaponType.CROSSBOW;
                plugin.getEffectManager().playBowDrawSFX(loc);
                break;

            case JUMPING:
                Vector jv = entity.getVelocity();
                jv.setY(0.42);
                entity.setVelocity(jv);
                plugin.getEffectManager().playJumpTakeoffVFX(loc);
                break;

            case TAKING_DAMAGE:
                try {
                    entity.playHurtAnimation(0.0f);
                } catch (Throwable ignored) {}
                plugin.getEffectManager().playDamageTakenVFX(loc);
                break;

            case LEVEL_UP:
                plugin.getEffectManager().playLevelUpEffect(entity, soulData.getLevel());
                break;

            case SPRINTING:
                try {
                    entity.setPose(Pose.STANDING);
                    entity.setSneaking(false);
                } catch (Throwable ignored) {}
                break;

            case WALKING:
                try {
                    entity.setPose(Pose.STANDING);
                    entity.setSneaking(false);
                } catch (Throwable ignored) {}
                break;

            case IDLE:
                // Synchronize sneaking with master
                syncMasterSneakPose();
                break;
        }
    }

    /**
     * Ticks the animation controller once per server tick.
     */
    public void tick() {
        if (entity == null || !entity.isValid()) return;

        Location currentLoc = entity.getLocation();
        World world = currentLoc.getWorld();
        if (world == null) return;

        // Decrement transient state timers
        if (remainingTicks > 0) {
            remainingTicks--;
        }

        // Safety watchdog: ensure NO state ever gets permanently stuck
        if (safetyTimeoutTicks > 0) {
            safetyTimeoutTicks--;
            if (safetyTimeoutTicks == 0 && currentState.isTransient()) {
                forceResetToLocomotion();
            }
        }

        // Handle active state animations
        switch (currentState) {
            case ARISE:
                // Entity is stationary and invulnerable during emergence sequence
                if (remainingTicks <= 0) {
                    Runnable cb = pendingActionCallback;
                    pendingActionCallback = null;
                    forceResetToLocomotion();
                    if (cb != null) {
                        cb.run();
                    }
                }
                break;

            case DISSIPATION:
                // Death sequence completing
                if (remainingTicks <= 0 && pendingActionCallback != null) {
                    Runnable cb = pendingActionCallback;
                    pendingActionCallback = null;
                    cb.run();
                }
                break;

            case AXE_CRIT:
                // Monitor downward descent arc for the strike timing
                Vector currentVel = entity.getVelocity();
                if (!isAxeCritDescending && currentVel.getY() < 0.05) {
                    isAxeCritDescending = true;
                }

                if (isAxeCritDescending && (remainingTicks <= 2 || entity.isOnGround())) {
                    // Strike at descent / impact point!
                    entity.swingMainHand();
                    if (pendingTarget != null && pendingTarget.isValid()) {
                        Location hitLoc = pendingTarget.getLocation().add(0, 0.9, 0);
                        plugin.getEffectManager().playCritAttackVFX(hitLoc);
                        pendingTarget.damage(pendingDamage, entity);
                        applyKnockback(pendingTarget, 0.50, 0.28);
                        pendingTarget = null;
                    }
                    isAxeCritDescending = false;
                    remainingTicks = 0;
                    forceResetToLocomotion();
                }
                break;

            case SWORD_SWEEP:
                if (remainingTicks <= 0) {
                    forceResetToLocomotion();
                }
                break;

            case BOW_DRAW:
                // Face the target while drawing
                if (pendingTarget != null && pendingTarget.isValid()) {
                    faceLocation(pendingTarget.getEyeLocation());
                }

                if (remainingTicks <= 0) {
                    // Draw complete -> Release projectile!
                    entity.swingMainHand();
                    if (pendingTarget != null && pendingTarget.isValid()) {
                        Vector aim = pendingTarget.getEyeLocation().toVector().subtract(entity.getEyeLocation().toVector()).normalize();
                        Arrow arrow = world.spawnArrow(entity.getEyeLocation().add(aim.clone().multiply(0.5)), aim, 2.5f, 1.0f);
                        arrow.setShooter(entity);
                        arrow.setDamage(soulData.getAttackDamage());
                        plugin.getEffectManager().playBowReleaseVFX(entity.getEyeLocation(), aim);
                        pendingTarget = null;
                    }
                    if (pendingActionCallback != null) {
                        Runnable cb = pendingActionCallback;
                        pendingActionCallback = null;
                        cb.run();
                    }
                    forceResetToLocomotion();
                }
                break;

            case SHIELD_BLOCK:
                if (remainingTicks <= 0) {
                    forceResetToLocomotion();
                }
                break;

            case TAKING_DAMAGE:
                if (remainingTicks <= 0) {
                    forceResetToLocomotion();
                }
                break;

            case LEVEL_UP:
                if (remainingTicks <= 0) {
                    forceResetToLocomotion();
                }
                break;

            case JUMPING:
                if (entity.isOnGround() && remainingTicks <= 4) {
                    plugin.getEffectManager().playJumpLandingVFX(currentLoc);
                    remainingTicks = 0;
                    forceResetToLocomotion();
                }
                break;

            case SPRINTING:
                // Ground dust particles
                spawnSprintParticles(currentLoc, world);
                checkMovementIdle(currentLoc);
                break;

            case WALKING:
                // Trailing shadow particles
                spawnWalkParticles(currentLoc, world);
                checkMovementIdle(currentLoc);
                break;

            case IDLE:
                if (!suppressMasterLook) {
                    syncMasterSneakPose();
                    matchMasterYawPitch();
                }
                idleBreathingTicks++;
                if (idleBreathingTicks % 20 == 0) {
                    plugin.getEffectManager().playBreathingIdleVFX(entity);
                }
                break;
        }

        lastLocation = currentLoc;
    }

    private void checkMovementIdle(Location currentLoc) {
        double distSq = currentLoc.distanceSquared(lastLocation);
        if (distSq < 0.005) {
            stillTicks++;
            if (stillTicks >= 4) {
                transitionTo(ShadowAnimationState.IDLE, 0);
            }
        } else {
            stillTicks = 0;
        }
    }

    private void spawnWalkParticles(Location loc, World world) {
        Location footLoc = loc.clone().add(0, 0.1, 0);
        world.spawnParticle(Particle.DUST, footLoc, 2, 0.15, 0.05, 0.15, 0,
                new Particle.DustOptions(Color.fromRGB(150, 20, 240), 1.2f));
        world.spawnParticle(Particle.SMOKE, footLoc, 1, 0.1, 0.02, 0.1, 0.005);
    }

    private void spawnSprintParticles(Location loc, World world) {
        Location footLoc = loc.clone().add(0, 0.05, 0);
        Block below = loc.clone().subtract(0, 0.2, 0).getBlock();
        if (below.getType() != Material.AIR) {
            try {
                world.spawnParticle(Particle.BLOCK, footLoc, 4, 0.2, 0.05, 0.2, below.getBlockData());
            } catch (Throwable ignored) {
                world.spawnParticle(Particle.DUST, footLoc, 3, 0.2, 0.05, 0.2, 0,
                        new Particle.DustOptions(Color.fromRGB(40, 40, 40), 1.2f));
            }
        }
        world.spawnParticle(Particle.DUST, footLoc, 3, 0.2, 0.05, 0.2, 0,
                new Particle.DustOptions(Color.fromRGB(180, 40, 255), 1.3f));
    }

    /**
     * Synchronizes sneaking pose with the Master:
     * When master sneaks, the soldier immediately assumes Pose.SNEAKING.
     */
    public void syncMasterSneakPose() {
        if (master != null && master.isOnline()) {
            boolean masterSneaking = master.isSneaking();
            try {
                if (masterSneaking) {
                    entity.setPose(Pose.SNEAKING);
                    entity.setSneaking(true);
                } else {
                    entity.setPose(Pose.STANDING);
                    entity.setSneaking(false);
                }
            } catch (Throwable ignored) {}
        }
    }

    /**
     * Matches master's yaw and pitch when idle.
     */
    public void matchMasterYawPitch() {
        if (master != null && master.isOnline()) {
            try {
                entity.setRotation(master.getLocation().getYaw(), master.getLocation().getPitch());
            } catch (Throwable ignored) {}
        }
    }

    private void faceLocation(Location target) {
        if (target == null || entity == null || !entity.isValid()) return;
        Location loc = entity.getEyeLocation();
        if (loc.getWorld() == null || !loc.getWorld().equals(target.getWorld())) return;

        double dx = target.getX() - loc.getX();
        double dy = target.getY() - loc.getY();
        double dz = target.getZ() - loc.getZ();
        double distXZ = Math.sqrt(dx * dx + dz * dz);
        if (distXZ < 0.25) return;

        float targetYaw = (float) Math.toDegrees(-Math.atan2(dx, dz));
        float targetPitch = (float) Math.toDegrees(-Math.atan2(dy, distXZ));
        targetPitch = Math.max(-35.0f, Math.min(35.0f, targetPitch));
        if (Float.isNaN(targetYaw) || Float.isNaN(targetPitch)) return;

        float currentYaw = entity.getLocation().getYaw();
        float deltaYaw = (targetYaw - currentYaw) % 360.0f;
        if (deltaYaw >= 180.0f) deltaYaw -= 360.0f;
        if (deltaYaw < -180.0f) deltaYaw += 360.0f;

        float currentPitch = entity.getLocation().getPitch();
        float deltaPitch = targetPitch - currentPitch;
        if (Math.abs(deltaYaw) < 2.0f && Math.abs(deltaPitch) < 2.0f) return;

        float newYaw = currentYaw + Math.max(-28.0f, Math.min(28.0f, deltaYaw));
        float newPitch = currentPitch + Math.max(-18.0f, Math.min(18.0f, deltaPitch));
        try {
            entity.setRotation(newYaw, newPitch);
        } catch (Throwable ignored) {}
    }

    private void applyKnockback(LivingEntity target, double horizontal, double vertical) {
        Vector kb = target.getLocation().toVector().subtract(entity.getLocation().toVector());
        kb.setY(0);
        if (kb.lengthSquared() > 0.001) {
            kb.normalize().multiply(horizontal).setY(vertical);
            target.setVelocity(kb);
        }
    }

    private void forceResetToLocomotion() {
        remainingTicks = 0;
        safetyTimeoutTicks = 0;
        pendingActionCallback = null;
        pendingTarget = null;
        isAxeCritDescending = false;
        try {
            entity.setGravity(true);
            entity.setPose(org.bukkit.entity.Pose.STANDING, true);
        } catch (Throwable ignored) {}

        Vector vel = entity.getVelocity();
        double horizontalSpeed = Math.sqrt(vel.getX() * vel.getX() + vel.getZ() * vel.getZ());
        if (horizontalSpeed > 0.30) {
            currentState = ShadowAnimationState.SPRINTING;
        } else if (horizontalSpeed > 0.05) {
            currentState = ShadowAnimationState.WALKING;
        } else {
            currentState = ShadowAnimationState.IDLE;
            syncMasterSneakPose();
        }
    }

    // =========================================================================
    // PUBLIC ACTION TRIGGERS
    // =========================================================================

    public boolean triggerArise(int durationTicks, Runnable onComplete) {
        this.pendingActionCallback = onComplete;
        return transitionTo(ShadowAnimationState.ARISE, durationTicks);
    }

    public boolean triggerDissipation(Runnable onComplete) {
        this.pendingActionCallback = onComplete;
        return transitionTo(ShadowAnimationState.DISSIPATION, 15);
    }

    public boolean triggerTakingDamage(double damage) {
        return transitionTo(ShadowAnimationState.TAKING_DAMAGE, 6);
    }

    public boolean triggerLevelUp() {
        return transitionTo(ShadowAnimationState.LEVEL_UP, 15);
    }

    public boolean triggerSwordSweep(LivingEntity target, double damage) {
        this.pendingTarget = target;
        this.pendingDamage = damage;
        return transitionTo(ShadowAnimationState.SWORD_SWEEP, 5);
    }

    public boolean triggerAxeCrit(LivingEntity target, double damage) {
        this.pendingTarget = target;
        this.pendingDamage = damage;
        return transitionTo(ShadowAnimationState.AXE_CRIT, 8);
    }

    public boolean triggerShieldBlock(int durationTicks) {
        return transitionTo(ShadowAnimationState.SHIELD_BLOCK, durationTicks);
    }

    public boolean triggerBowDraw(LivingEntity target, int drawTicks, Runnable onRelease) {
        this.pendingTarget = target;
        this.pendingActionCallback = onRelease;
        return transitionTo(ShadowAnimationState.BOW_DRAW, drawTicks);
    }

    public boolean triggerJump() {
        return transitionTo(ShadowAnimationState.JUMPING, 8);
    }

    public void updateLocomotion(boolean isMoving, boolean isSprinting) {
        if (remainingTicks > 0 && currentState.isTransient()) {
            return; // Lower priority locomotion cannot override active combat/special state
        }

        if (!isMoving) {
            if (currentState != ShadowAnimationState.IDLE) {
                transitionTo(ShadowAnimationState.IDLE, 0);
            }
        } else if (isSprinting) {
            if (currentState != ShadowAnimationState.SPRINTING) {
                transitionTo(ShadowAnimationState.SPRINTING, 0);
            }
        } else {
            if (currentState != ShadowAnimationState.WALKING) {
                transitionTo(ShadowAnimationState.WALKING, 0);
            }
        }
    }

    /**
     * Synchronizes state to a newly connected or tracking player.
     */
    public void syncToPlayer(Player player) {
        if (player == null || !player.isOnline()) return;
        // Pose and equipment are natively tracked by Paper; ensure current sneaking/pose is up-to-date
        if (currentState == ShadowAnimationState.IDLE) {
            syncMasterSneakPose();
        }
    }

    public ShadowAnimationState getCurrentState() {
        return currentState;
    }

    public boolean isCurrentActive() {
        return remainingTicks > 0 && currentState.isTransient();
    }

    public int getRemainingTicks() {
        return remainingTicks;
    }
}
