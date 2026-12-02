package com.roopkotha.soulstone.entities.ai;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.util.Vector;

/**
 * Server-authoritative physics, locomotion, and obstacle-avoidance engine
 * for realistic player-like movement (walking, sprinting, jumping, strafing, circling).
 */
public class PlayerMotionController {

    private final SoulStonePlugin plugin;
    private final LivingEntity entity;
    private ShadowAnimationController animationController;
    private int stuckTicks = 0;
    private int stepTicks = 0;
    private Location lastLocation;
    private boolean wasInAir = false;

    public PlayerMotionController(SoulStonePlugin plugin, LivingEntity entity) {
        this.plugin = plugin;
        this.entity = entity;
        this.lastLocation = entity.getLocation();
    }

    public void setAnimationController(ShadowAnimationController animationController) {
        this.animationController = animationController;
    }

    /**
     * Moves smoothly towards target destination with obstacle jumping and danger avoidance.
     */
    public void moveTowards(Location targetLoc, double speed, boolean allowJump) {
        if (targetLoc == null || entity == null || !entity.isValid()) return;

        Location currentLoc = entity.getLocation();
        World world = currentLoc.getWorld();
        if (world == null || !world.equals(targetLoc.getWorld())) return;

        // Face the target destination
        faceLocation(targetLoc);

        Vector dir = targetLoc.toVector().subtract(currentLoc.toVector());
        dir.setY(0); // Horizontal vector only

        double distance = dir.length();
        if (distance < 0.3) {
            stop();
            return;
        }

        dir.normalize().multiply(speed);

        // Danger check: Lava / Fire / Cliffs
        if (isHazardousAhead(currentLoc, dir)) {
            // Steer sideways to evade hazard
            Vector avoidDir = new Vector(-dir.getZ(), 0, dir.getX()).normalize().multiply(speed * 0.7);
            dir = avoidDir;
        }

        // Jump over obstacles
        if (allowJump && isObstacleAhead(currentLoc, dir)) {
            jump();
        }

        // Maintain existing vertical momentum (gravity or active jump)
        Vector currentVel = entity.getVelocity();
        dir.setY(currentVel.getY());

        entity.setVelocity(dir);
        applyLocomotionStep(currentLoc, dir);

        // Footstep VFX & SFX (throttled to natural humanoid walking cadence)
        stepTicks++;
        boolean isSprint = speed > 0.32;
        if (stepTicks % 4 == 0) {
            plugin.getEffectManager().playFootstepVFX(currentLoc, isSprint);
        }
        if (animationController != null) {
            animationController.updateLocomotion(true, isSprint);
        }

        checkLanding(currentLoc);
        trackStuck(currentLoc);
    }

    /**
     * Intelligent combat circling around an enemy.
     */
    public void circleAround(Location center, double radius, double speed, int tickOffset) {
        if (center == null || entity == null || !entity.isValid()) return;

        Location currentLoc = entity.getLocation();
        faceLocation(center);

        Vector toCenter = center.toVector().subtract(currentLoc.toVector());
        toCenter.setY(0);

        // Tangent vector perpendicular to the center
        Vector tangent = new Vector(-toCenter.getZ(), 0, toCenter.getX()).normalize();

        // Adjust orbit radius
        double currentDist = toCenter.length();
        Vector radialAdjust = toCenter.clone().normalize();
        if (currentDist > radius + 0.5) {
            tangent.add(radialAdjust.multiply(0.4)).normalize();
        } else if (currentDist < radius - 0.5) {
            tangent.subtract(radialAdjust.multiply(0.4)).normalize();
        }

        tangent.multiply(speed);

        if (isObstacleAhead(currentLoc, tangent)) {
            jump();
        }

        Vector currentVel = entity.getVelocity();
        tangent.setY(currentVel.getY());
        entity.setVelocity(tangent);
        applyLocomotionStep(currentLoc, tangent);

        if (++stepTicks % 4 == 0) {
            plugin.getEffectManager().playFootstepVFX(currentLoc, false);
        }
        checkLanding(currentLoc);
        trackStuck(currentLoc);
    }

    /**
     * Intelligent combat strafing (alternating left / right while facing enemy).
     */
    public void strafe(Location target, double forwardFactor, double strafeFactor, boolean strafeLeft) {
        if (target == null || entity == null || !entity.isValid()) return;

        Location currentLoc = entity.getLocation();
        faceLocation(target);

        Vector toTarget = target.toVector().subtract(currentLoc.toVector());
        toTarget.setY(0);
        if (toTarget.lengthSquared() < 0.001) {
            return;
        }
        toTarget.normalize();

        Vector strafeVec = new Vector(-toTarget.getZ(), 0, toTarget.getX()).normalize();
        if (!strafeLeft) {
            strafeVec.multiply(-1.0);
        }

        Vector combined = toTarget.multiply(forwardFactor).add(strafeVec.multiply(strafeFactor));
        if (combined.lengthSquared() > 0.001) {
            combined.normalize().multiply(Math.max(Math.abs(forwardFactor), Math.abs(strafeFactor)));
        }

        if (isObstacleAhead(currentLoc, combined)) {
            jump();
        }

        Vector currentVel = entity.getVelocity();
        combined.setY(currentVel.getY());
        entity.setVelocity(combined);
        applyLocomotionStep(currentLoc, combined);

        if (++stepTicks % 4 == 0) {
            plugin.getEffectManager().playFootstepVFX(currentLoc, true);
        }
        checkLanding(currentLoc);
        trackStuck(currentLoc);
    }

    /**
     * Retreats backwards from a threat while keeping eyes locked onto it.
     */
    public void retreatFrom(Location threat, double speed) {
        if (threat == null || entity == null || !entity.isValid()) return;

        Location currentLoc = entity.getLocation();
        faceLocation(threat);

        Vector away = currentLoc.toVector().subtract(threat.toVector());
        away.setY(0);

        if (away.lengthSquared() > 0.001) {
            away.normalize().multiply(speed);
        }

        if (isObstacleAhead(currentLoc, away)) {
            jump();
        }

        Vector currentVel = entity.getVelocity();
        away.setY(currentVel.getY());
        entity.setVelocity(away);
        applyLocomotionStep(currentLoc, away);

        if (++stepTicks % 4 == 0) {
            plugin.getEffectManager().playFootstepVFX(currentLoc, true);
        }
        checkLanding(currentLoc);
        trackStuck(currentLoc);
    }

    public void jump() {
        if (entity.isOnGround()) {
            Vector vel = entity.getVelocity();
            vel.setY(0.42); // Vanilla player jump impulse
            entity.setVelocity(vel);
            if (animationController != null) {
                animationController.triggerJump();
            } else {
                plugin.getEffectManager().playJumpTakeoffVFX(entity.getLocation());
            }
            wasInAir = true;
        }
    }

    private void applyLocomotionStep(Location currentLoc, Vector horizontalDir) {
        // Velocity-driven physics preserves gravity, ground collisions, and smooth client leg-swing interpolation.
    }

    private void checkLanding(Location loc) {
        if (entity.isOnGround()) {
            if (wasInAir) {
                plugin.getEffectManager().playJumpLandingVFX(loc);
                wasInAir = false;
            }
        } else {
            wasInAir = true;
        }
    }

    public void stop() {
        Vector vel = entity.getVelocity();
        vel.setX(0);
        vel.setZ(0);
        entity.setVelocity(vel);
        if (animationController != null) {
            animationController.updateLocomotion(false, false);
        }
    }

    public void faceLocation(Location target) {
        if (target == null || entity == null || !entity.isValid()) return;
        Location current = entity.getEyeLocation();
        if (current.getWorld() == null || !current.getWorld().equals(target.getWorld())) return;

        double dx = target.getX() - current.getX();
        double dy = target.getY() - current.getY();
        double dz = target.getZ() - current.getZ();

        double distXZ = Math.sqrt(dx * dx + dz * dz);
        if (distXZ < 0.25) return; // Prevent 180-degree yaw snapping when overlapping target XZ

        float targetYaw = (float) Math.toDegrees(-Math.atan2(dx, dz));
        float targetPitch = (float) Math.toDegrees(-Math.atan2(dy, distXZ));
        targetPitch = Math.max(-35.0f, Math.min(35.0f, targetPitch));

        if (Float.isNaN(targetYaw) || Float.isNaN(targetPitch) ||
            Float.isInfinite(targetYaw) || Float.isInfinite(targetPitch)) return;

        float currentYaw = entity.getLocation().getYaw();
        float currentPitch = entity.getLocation().getPitch();

        float deltaYaw = wrapDegrees(targetYaw - currentYaw);
        float deltaPitch = targetPitch - currentPitch;

        // Deadzone to prevent micro-jitter
        if (Math.abs(deltaYaw) < 2.0f && Math.abs(deltaPitch) < 2.0f) return;

        // Smooth human-like turn-rate cap (prevents instant 180/360 "fan" spinning)
        float maxYawStep = 28.0f;
        float maxPitchStep = 18.0f;
        float newYaw = currentYaw + Math.max(-maxYawStep, Math.min(maxYawStep, deltaYaw));
        float newPitch = currentPitch + Math.max(-maxPitchStep, Math.min(maxPitchStep, deltaPitch));

        try {
            entity.setRotation(newYaw, newPitch);
        } catch (Throwable ignored) {}
    }

    private static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360.0f;
        if (wrapped >= 180.0f) wrapped -= 360.0f;
        if (wrapped < -180.0f) wrapped += 360.0f;
        return wrapped;
    }

    private boolean isObstacleAhead(Location currentLoc, Vector dir) {
        if (dir.lengthSquared() < 0.001) return false;

        Vector look = dir.clone().normalize().multiply(0.8);
        Location ahead = currentLoc.clone().add(look);

        Block footBlock = ahead.getBlock();
        Block headBlock = ahead.clone().add(0, 1.0, 0).getBlock();
        Block aboveHead = ahead.clone().add(0, 2.0, 0).getBlock();

        boolean footSolid = footBlock.getType().isSolid() || isStepBlock(footBlock.getType());
        boolean headPassable = !headBlock.getType().isSolid();
        boolean abovePassable = !aboveHead.getType().isSolid();

        return footSolid && headPassable && abovePassable;
    }

    private boolean isHazardousAhead(Location currentLoc, Vector dir) {
        if (dir.lengthSquared() < 0.001) return false;

        Vector look = dir.clone().normalize().multiply(1.5);
        Location ahead = currentLoc.clone().add(look);

        Block block = ahead.getBlock();
        Material mat = block.getType();

        // 1. Fire / Lava hazards
        if (mat == Material.LAVA || mat == Material.FIRE || mat == Material.SOUL_FIRE ||
            mat == Material.CAMPFIRE || mat == Material.SOUL_CAMPFIRE) {
            return true;
        }

        // 2. Dangerous deep drops / cliffs (cliff > 3 blocks)
        Block floor1 = ahead.clone().subtract(0, 1, 0).getBlock();
        Block floor2 = ahead.clone().subtract(0, 2, 0).getBlock();
        Block floor3 = ahead.clone().subtract(0, 3, 0).getBlock();

        return !floor1.getType().isSolid() && !floor2.getType().isSolid() && !floor3.getType().isSolid();
    }

    private boolean isStepBlock(Material m) {
        String name = m.name();
        return name.contains("SLAB") || name.contains("STAIRS") || name.contains("CARPET") || name.contains("FENCE");
    }

    private void trackStuck(Location currentLoc) {
        if (lastLocation != null && lastLocation.getWorld().equals(currentLoc.getWorld())) {
            if (lastLocation.distanceSquared(currentLoc) < 0.05) {
                stuckTicks++;
            } else {
                stuckTicks = 0;
            }
        }
        lastLocation = currentLoc.clone();
    }

    public boolean isStuck() {
        return stuckTicks > 40; // Stuck for > 2 seconds
    }

    public void resetStuck() {
        stuckTicks = 0;
    }
}
