package com.roopkotha.soulstone.effects;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.*;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Complete Animation, VFX, and SFX Engine for the Soul Stone system.
 * Inspired by Sung Jin-Woo's Shadow Monarch power from Solo Leveling.
 */
public class EffectManager {

    private final SoulStonePlugin plugin;

    // Palette: Solo Leveling Shadow Monarch Themes
    private final Particle.DustOptions purpleDust;
    private final Particle.DustOptions eyePurpleDust;
    private final Particle.DustOptions orangeSoulDust;
    private final Particle.DustOptions darkVoidDust;

    // Sound Cooldowns to prevent audio spam in large battles
    private final Map<UUID, Long> soundCooldowns = new ConcurrentHashMap<>();

    public EffectManager(SoulStonePlugin plugin) {
        this.plugin = plugin;
        this.purpleDust = new Particle.DustOptions(Color.fromRGB(150, 20, 240), 1.4f);
        this.eyePurpleDust = new Particle.DustOptions(Color.fromRGB(210, 60, 255), 1.0f);
        this.orangeSoulDust = new Particle.DustOptions(Color.fromRGB(255, 140, 0), 1.2f);
        this.darkVoidDust = new Particle.DustOptions(Color.fromRGB(15, 6, 25), 1.5f);
    }

    // =========================================================================
    // 1. ARISE — SUMMONING SEQUENCE
    // =========================================================================

    /**
     * Executes the multi-phase dramatic emergence sequence:
     * Body emerges from a pool of shadow on the ground, purple energy spirals upwards,
     * deep bass impacts play, and the UI displays ARISE.
     */
    public void playAriseEmergence(LivingEntity soldier, String victimName, Player master) {
        if (soldier == null || soldier.getWorld() == null) return;
        Location loc = soldier.getLocation();
        World world = loc.getWorld();

        // Screen Title: ARISE + Soldier Name
        if (master != null && master.isOnline()) {
            master.sendTitle("§5§l✦ A R I S E ✦", "§d" + victimName, 10, 80, 20);
        }

        // Custom Resource Pack SFX + Fallback SFX: Deep cinematic bass impact & magical charging
        playCustomSound(loc, "soulstone:soulstone.arise", 1.2f, 1.0f);
        playPitchVaryingSound(loc, Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.45f);
        playPitchVaryingSound(loc, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.9f, 0.70f);
        playPitchVaryingSound(loc, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1.0f, 0.65f);

        // 5 to 7 seconds cinematic entry animation sequence (120 ticks = 6.0 seconds)
        final Location groundOrigin = loc.clone();
        final float baseYaw = loc.getYaw();
        try {
            soldier.setGravity(false);
            soldier.setPose(org.bukkit.entity.Pose.SNEAKING, true);
            soldier.teleport(groundOrigin);
        } catch (Throwable ignored) {}

        new BukkitRunnable() {
            int tick = 0;

            private void drawRuneLine(World w, Location a, Location b, Particle.DustOptions dust, int steps) {
                for (int s = 1; s < steps; s++) {
                    double t = s / (double) steps;
                    double lx = a.getX() + (b.getX() - a.getX()) * t;
                    double ly = a.getY() + (b.getY() - a.getY()) * t;
                    double lz = a.getZ() + (b.getZ() - a.getZ()) * t;
                    w.spawnParticle(Particle.DUST, lx, ly, lz, 1, 0, 0, 0, 0, dust, true);
                }
            }

            @Override
            public void run() {
                if (!soldier.isValid()) {
                    try { soldier.setGravity(true); } catch (Throwable ignored) {}
                    cancel();
                    return;
                }

                Location current = soldier.getLocation();

                // Continuous Summoning Circle on Ground (Ticks 0-115): Concentric Rotating Rings + Hexagram Runes + Shadow Pool
                if (tick <= 115 && tick % 2 == 0) {
                    double rot = tick * 0.04;
                    double outerR = Math.min(2.6, 0.6 + (tick / 20.0) * 2.0);
                    double innerR = outerR * 0.54;

                    // Outer arcane purple ring (36 points)
                    for (int i = 0; i < 36; i++) {
                        double angle = rot + (2 * Math.PI * i) / 36.0;
                        double x = outerR * Math.cos(angle);
                        double z = outerR * Math.sin(angle);
                        Location pLoc = groundOrigin.clone().add(x, 0.08, z);
                        world.spawnParticle(Particle.DUST, pLoc, 1, 0, 0, 0, 0, purpleDust, true);
                        if (i % 3 == 0) {
                            world.spawnParticle(Particle.DUST, groundOrigin.clone().add(x * 1.08, 0.04, z * 1.08), 1, 0, 0, 0, 0, darkVoidDust, true);
                        }
                    }

                    // Inner counter-rotating magenta ring (24 points)
                    for (int i = 0; i < 24; i++) {
                        double angle = -rot * 1.5 + (2 * Math.PI * i) / 24.0;
                        double x = innerR * Math.cos(angle);
                        double z = innerR * Math.sin(angle);
                        world.spawnParticle(Particle.DUST, groundOrigin.clone().add(x, 0.1, z), 1, 0, 0, 0, 0, eyePurpleDust, true);
                    }

                    // Hexagram / Star Rune Lines inside Summoning Circle (once expanded)
                    if (tick >= 12) {
                        Location[] hexPts = new Location[6];
                        for (int k = 0; k < 6; k++) {
                            double a = rot + (2 * Math.PI * k) / 6.0;
                            hexPts[k] = groundOrigin.clone().add(outerR * 0.92 * Math.cos(a), 0.1, outerR * 0.92 * Math.sin(a));
                        }
                        // Two overlapping triangles forming the Shadow Monarch summoning seal
                        drawRuneLine(world, hexPts[0], hexPts[2], purpleDust, 6);
                        drawRuneLine(world, hexPts[2], hexPts[4], purpleDust, 6);
                        drawRuneLine(world, hexPts[4], hexPts[0], purpleDust, 6);
                        drawRuneLine(world, hexPts[1], hexPts[3], eyePurpleDust, 6);
                        drawRuneLine(world, hexPts[3], hexPts[5], eyePurpleDust, 6);
                        drawRuneLine(world, hexPts[5], hexPts[1], eyePurpleDust, 6);
                    }

                    // 4 Vertical Corner Shadow Pillars around circle perimeter
                    for (int c = 0; c < 4; c++) {
                        double a = rot + (Math.PI / 2.0) * c;
                        double px = outerR * Math.cos(a);
                        double pz = outerR * Math.sin(a);
                        double pillarH = (tick % 16) * 0.14;
                        world.spawnParticle(Particle.SOUL_FIRE_FLAME, groundOrigin.clone().add(px, pillarH, pz), 1, 0.02, 0.05, 0.02, 0.01, null, true);
                    }

                    // Dark Shadow Summon Hole (dense dark void pool inside the inner ring)
                    world.spawnParticle(Particle.DUST, groundOrigin.clone().add(0, 0.04, 0), 8, innerR * 0.45, 0.02, innerR * 0.45, 0, darkVoidDust, true);
                    world.spawnParticle(Particle.SQUID_INK, groundOrigin.clone().add(0, 0.06, 0), 4, innerR * 0.35, 0.02, innerR * 0.35, 0.005, null, true);
                }

                // Phase 1 (Ticks 0-35, 0.0-1.75s): Dense Shadow Pool & Void Smoke
                if (tick <= 35) {
                    if (tick % 4 == 0) {
                        world.spawnParticle(Particle.SQUID_INK, groundOrigin.clone().add(0, 0.1, 0), 6, 0.7, 0.05, 0.7, 0.01, null, true);
                        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, groundOrigin.clone().add(0, 0.1, 0), 4, 0.4, 0.15, 0.4, 0.01, null, true);
                        playPitchVaryingSound(groundOrigin, Sound.BLOCK_RESPAWN_ANCHOR_AMBIENT, 0.7f, 0.7f);
                    }
                }

                // Physical Emergence: Soldier rises from crouched shadow (0.0 -> +0.30 -> 0.0) without clipping into floor blocks
                if (tick <= 60) {
                    double emergeProgress = tick / 60.0;
                    double yOffset = Math.sin(emergeProgress * Math.PI) * 0.30;
                    Location riseLoc = groundOrigin.clone().add(0, yOffset, 0);
                    riseLoc.setYaw(baseYaw + (float) (tick * 6.0));
                    riseLoc.setPitch(tick < 35 ? 15.0f : 0.0f);
                    try {
                        if (tick == 35) {
                            soldier.setPose(org.bukkit.entity.Pose.STANDING, true);
                        }
                        soldier.teleport(riseLoc);
                        if (tick == 60) {
                            soldier.setGravity(true);
                            soldier.setPose(org.bukkit.entity.Pose.STANDING, true);
                            soldier.swingMainHand();
                        }
                    } catch (Throwable ignored) {}
                }

                // Phase 2 (Ticks 20-75, 1.0-3.75s): Double-Helix Purple Energy Vortex around rising body
                if (tick >= 20 && tick <= 75) {
                    double progress = (tick - 20) / 55.0;
                    double height = progress * 2.2;
                    double angle = tick * 0.45;
                    double sx = 0.85 * Math.cos(angle);
                    double sz = 0.85 * Math.sin(angle);
                    Location spiralLoc = groundOrigin.clone().add(sx, height, sz);
                    Location spiralLoc2 = groundOrigin.clone().add(-sx, height, -sz);

                    try {
                        world.spawnParticle(Particle.DUST, spiralLoc, 2, 0.05, 0.05, 0.05, 0, purpleDust, true);
                        world.spawnParticle(Particle.DRAGON_BREATH, spiralLoc2, 2, 0.05, 0.05, 0.05, 0.01, 1.0f, true);
                        world.spawnParticle(Particle.SOUL_FIRE_FLAME, groundOrigin.clone().add(0, height * 0.6, 0), 1, 0.2, 0.2, 0.2, 0.02, null, true);
                    } catch (Throwable ignored) {}

                    if (tick % 15 == 0) {
                        playPitchVaryingSound(groundOrigin, Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 0.8f, 0.7f);
                    }
                }

                // Phase 3 (Ticks 75-105, 3.75-5.25s): Radiant Purple Eye Ignition & Posture Extension
                if (tick >= 75 && tick <= 105) {
                    try { soldier.setGravity(true); } catch (Throwable ignored) {}
                    Location eyeLoc = soldier.getEyeLocation();
                    world.spawnParticle(Particle.DUST, eyeLoc.clone().add(0, -0.1, 0), 5, 0.15, 0.08, 0.15, 0, eyePurpleDust);
                    if (tick == 80) {
                        playPitchVaryingSound(current, Sound.ITEM_TRIDENT_THUNDER, 0.8f, 0.95f);
                        playPitchVaryingSound(current, Sound.ENTITY_WARDEN_TENDRIL_CLICKS, 0.9f, 1.2f);
                    }
                    if (tick == 95) {
                        soldier.swingMainHand();
                        playPitchVaryingSound(current, Sound.ITEM_ARMOR_EQUIP_NETHERITE, 1.0f, 0.9f);
                    }
                }

                // Phase 4 (Ticks 105-120, 5.25-6.0s): Heavy Final Awakening Shockwave & Battle Transition
                if (tick >= 105) {
                    try {
                        world.spawnParticle(Particle.PORTAL, current.clone().add(0, 1.0, 0), 30, 0.6, 0.8, 0.6, 0.15, null, true);
                        world.spawnParticle(Particle.WITCH, current.clone().add(0, 1.0, 0), 20, 0.4, 0.6, 0.4, 0.05, null, true);
                    } catch (Throwable ignored) {}

                    if (tick == 115) {
                        playPitchVaryingSound(current, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.8f);
                        playPitchVaryingSound(current, Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 1.0f, 0.85f);
                    }

                    if (tick >= 120) {
                        try { soldier.setGravity(true); } catch (Throwable ignored) {}
                        cancel();
                    }
                }

                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // =========================================================================
    // 2. SOUL EXTRACTION SEQUENCE
    // =========================================================================

    /**
     * Executes the PvP soul extraction ceremony:
     * Silhouette rises, orange stone energy transforms into purple shadow energy,
     * extraction beam streams to the Soul Stone, and confirmation UI displays.
     */
    public void playSoulExtractionSequence(Player killer, Location deathLoc, String victimName) {
        World world = deathLoc.getWorld();
        if (world == null || killer == null) return;

        // UI Feedback
        killer.sendTitle("§6§l✦ SOUL EXTRACTED ✦", "§dNEW SHADOW ACQUIRED: §f" + victimName, 10, 50, 15);

        // Custom Resource Pack SFX + Fallback SFX
        playCustomSound(deathLoc, "soulstone:soulstone.extract", 1.0f, 1.0f);
        playPitchVaryingSound(deathLoc, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 0.55f);
        playPitchVaryingSound(deathLoc, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.8f, 1.2f);
        playPitchVaryingSound(deathLoc, Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 1.0f, 0.70f);

        // Streaming Extraction Beam connecting Death Spot to Soul Stone
        new BukkitRunnable() {
            int step = 0;

            @Override
            public void run() {
                if (step > 12 || !killer.isOnline() || !killer.getWorld().equals(world)) {
                    cancel();
                    return;
                }

                Location stoneLoc = killer.getEyeLocation().subtract(0, 0.2, 0);
                Vector beam = stoneLoc.toVector().subtract(deathLoc.toVector());
                double dist = beam.length();
                Vector stepVec = beam.clone().normalize().multiply(0.4);

                Location currentBeam = deathLoc.clone().add(0, 0.8, 0);
                for (double d = 0; d < dist; d += 0.4) {
                    currentBeam.add(stepVec);
                    if (step < 6) {
                        // Morphing: Orange Soul energy
                        world.spawnParticle(Particle.DUST, currentBeam, 1, 0, 0, 0, 0, orangeSoulDust);
                    } else {
                        // Transformed: Deep Purple Shadow energy
                        world.spawnParticle(Particle.DUST, currentBeam, 1, 0, 0, 0, 0, purpleDust);
                    }
                }

                try {
                    // Rising soul silhouette at origin
                    world.spawnParticle(Particle.SOUL, deathLoc.clone().add(0, 0.5 + (step * 0.1), 0), 2, 0.2, 0.3, 0.2, 0.02);
                    world.spawnParticle(Particle.WITCH, deathLoc.clone().add(0, 0.8, 0), 3, 0.3, 0.4, 0.3, 0.02);
                } catch (Throwable ignored) {}

                step++;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    /**
     * Feedback when extraction is rejected (duplicate soul).
     */
    public void playExtractionRejected(Player killer) {
        if (killer == null) return;
        killer.sendTitle("§c§lEXTRACTION REJECTED", "§8THIS SOUL HAS ALREADY BEEN EXTRACTED", 5, 40, 10);
        killer.sendMessage("§c§l[SOUL STONE] §cTHIS SOUL HAS ALREADY BEEN EXTRACTED.");
        playPitchVaryingSound(killer.getLocation(), Sound.BLOCK_ANVIL_LAND, 1.0f, 0.6f);
        playPitchVaryingSound(killer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 0.8f);
    }

    // =========================================================================
    // 3. SHADOW AURA & AMBIENT EFFECTS
    // =========================================================================

    /**
     * Subtle, non-spammy persistent dark shadow aura.
     * Intensity increases when in active combat.
     */
    public void playSoldierAmbient(LivingEntity soldier) {
        if (soldier == null || !soldier.isValid()) return;
        try {
            Location eyeLoc = soldier.getEyeLocation();
            Location baseLoc = soldier.getLocation();
            World world = soldier.getWorld();

            // 1. Glowing purple eye particles
            Location eyeCenter = eyeLoc.clone().add(eyeLoc.getDirection().multiply(0.2));
            world.spawnParticle(Particle.DUST, eyeCenter, 1, 0.05, 0.05, 0.05, 0, eyePurpleDust);

            // 2. Trailing black smoke from legs / feet
            world.spawnParticle(Particle.SMOKE, baseLoc.clone().add(0, 0.15, 0), 1, 0.15, 0.15, 0.15, 0.01);

            // 3. Occasional dark void pulse around shoulders
            if (Math.random() < 0.25) {
                world.spawnParticle(Particle.DUST, eyeLoc.clone().subtract(0, 0.4, 0), 1, 0.25, 0.1, 0.25, 0, darkVoidDust);
            }
        } catch (Throwable ignored) {}
    }

    // =========================================================================
    // 4. MOVEMENT VFX & SFX
    // =========================================================================

    public void playFootstepVFX(Location loc, boolean isSprint) {
        World world = loc.getWorld();
        if (world == null) return;

        if (isSprint) {
            world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.1, 0), 2, 0.15, 0.05, 0.15, 0, purpleDust);
            world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc.clone().add(0, 0.1, 0), 1, 0.1, 0.05, 0.1, 0.01);
            if (canPlaySound(loc, 8)) {
                playPitchVaryingSound(loc, Sound.BLOCK_SOUL_SOIL_STEP, 0.5f, 1.2f);
            }
        } else {
            world.spawnParticle(Particle.SMOKE, loc.clone().add(0, 0.05, 0), 1, 0.08, 0.02, 0.08, 0.005);
            if (canPlaySound(loc, 14)) {
                playPitchVaryingSound(loc, Sound.BLOCK_SOUL_SAND_STEP, 0.35f, 1.0f);
            }
        }
    }

    public void playJumpTakeoffVFX(Location loc) {
        World world = loc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.SQUID_INK, loc.clone().add(0, 0.1, 0), 4, 0.2, 0.05, 0.2, 0.02);
        world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.1, 0), 3, 0.2, 0.05, 0.2, 0, purpleDust);
        playPitchVaryingSound(loc, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.4f, 1.6f);
    }

    public void playJumpLandingVFX(Location loc) {
        World world = loc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.1, 0), 4, 0.3, 0.05, 0.3, 0, darkVoidDust);
        playPitchVaryingSound(loc, Sound.BLOCK_SOUL_SAND_FALL, 0.6f, 0.9f);
    }

    // =========================================================================
    // 5. MELEE COMBAT VFX & SFX
    // =========================================================================

    public void playSwordAttackVFX(Location hitLoc) {
        World world = hitLoc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.SWEEP_ATTACK, hitLoc.clone().add(0, 0.8, 0), 1, 0, 0, 0, 0);
        world.spawnParticle(Particle.DUST, hitLoc.clone().add(0, 0.8, 0), 4, 0.25, 0.2, 0.25, 0, purpleDust);
        world.spawnParticle(Particle.END_ROD, hitLoc.clone().add(0, 0.9, 0), 6, 0.2, 0.2, 0.2, 0.05);

        playCustomSound(hitLoc, "soulstone:soulstone.slash", 0.85f, 1.0f);
        playPitchVaryingSound(hitLoc, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.9f, 1.0f);
        playPitchVaryingSound(hitLoc, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.8f, 1.1f);
    }

    public void playCritAttackVFX(Location hitLoc) {
        World world = hitLoc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.CRIT, hitLoc.clone().add(0, 1.0, 0), 16, 0.35, 0.4, 0.35, 0.15);
        world.spawnParticle(Particle.DUST, hitLoc.clone().add(0, 1.0, 0), 8, 0.3, 0.3, 0.3, 0, purpleDust);
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, hitLoc.clone().add(0, 0.2, 0), 3, 0.3, 0.1, 0.3, 0.02);

        playCustomSound(hitLoc, "soulstone:soulstone.strike", 1.0f, 1.0f);
        playPitchVaryingSound(hitLoc, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.1f);
        playPitchVaryingSound(hitLoc, Sound.ENTITY_WARDEN_ATTACK_IMPACT, 0.7f, 1.4f);
    }

    public void playAxeAttackVFX(Location hitLoc) {
        World world = hitLoc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.DUST, hitLoc.clone().add(0, 0.9, 0), 10, 0.3, 0.3, 0.3, 0, purpleDust);
        world.spawnParticle(Particle.EXPLOSION, hitLoc.clone().add(0, 0.5, 0), 1, 0, 0, 0, 0);

        playCustomSound(hitLoc, "soulstone:soulstone.strike", 1.0f, 0.85f);
        playPitchVaryingSound(hitLoc, Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1.0f, 0.85f);
        playPitchVaryingSound(hitLoc, Sound.ITEM_AXE_STRIP, 0.9f, 0.8f);
    }

    public void playShieldBlockVFX(Location shieldLoc) {
        World world = shieldLoc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.FIREWORK, shieldLoc.clone().add(0, 1.0, 0), 8, 0.2, 0.2, 0.2, 0.05);
        world.spawnParticle(Particle.DUST, shieldLoc.clone().add(0, 1.0, 0), 6, 0.2, 0.2, 0.2, 0, purpleDust);

        playPitchVaryingSound(shieldLoc, Sound.ITEM_SHIELD_BLOCK, 1.0f, 1.0f);
    }

    public void playDamageTakenVFX(Location hitLoc) {
        World world = hitLoc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.DUST, hitLoc.clone().add(0, 0.8, 0), 5, 0.2, 0.3, 0.2, 0, purpleDust);
        world.spawnParticle(Particle.DAMAGE_INDICATOR, hitLoc.clone().add(0, 1.0, 0), 2, 0.1, 0.2, 0.1, 0.02);

        playPitchVaryingSound(hitLoc, Sound.ENTITY_WITHER_HURT, 0.7f, 1.4f);
    }

    // =========================================================================
    // 6. RANGED COMBAT VFX & SFX
    // =========================================================================

    public void playBowDrawSFX(Location loc) {
        playPitchVaryingSound(loc, Sound.ITEM_CROSSBOW_LOADING_START, 0.7f, 1.2f);
    }

    public void playBowReleaseVFX(Location eyeLoc, Vector dir) {
        World world = eyeLoc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.DUST, eyeLoc.clone().add(dir.clone().multiply(0.4)), 3, 0.1, 0.1, 0.1, 0, purpleDust);
        playPitchVaryingSound(eyeLoc, Sound.ENTITY_ARROW_SHOOT, 1.0f, 1.0f);
    }

    // =========================================================================
    // 7. SHADOW DISSIPATION (DEATH & DISMISSAL)
    // =========================================================================

    public void playDissipationVFX(Location loc) {
        World world = loc.getWorld();
        if (world == null) return;

        // Shadow puddle pulling downward
        world.spawnParticle(Particle.SQUID_INK, loc.clone().add(0, 0.1, 0), 15, 0.4, 0.05, 0.4, 0.02);
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc.clone().add(0, 0.5, 0), 12, 0.3, 0.4, 0.3, 0.02);
        world.spawnParticle(Particle.PORTAL, loc.clone().add(0, 0.8, 0), 25, 0.4, 0.5, 0.4, 0.1);

        playCustomSound(loc, "soulstone:soulstone.dismiss", 1.0f, 1.0f);
        playPitchVaryingSound(loc, Sound.ENTITY_WITHER_DEATH, 0.7f, 1.5f);
        playPitchVaryingSound(loc, Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.9f, 0.8f);
    }

    public void playDismissEffect(Location loc) {
        World world = loc.getWorld();
        if (world == null) return;

        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc.clone().add(0, 0.5, 0), 10, 0.3, 0.4, 0.3, 0.02);
        world.spawnParticle(Particle.DUST, loc.clone().add(0, 0.5, 0), 8, 0.3, 0.3, 0.3, 0, purpleDust);

        playCustomSound(loc, "soulstone:soulstone.dismiss", 0.9f, 1.1f);
        playPitchVaryingSound(loc, Sound.ENTITY_PHANTOM_BITE, 0.7f, 0.6f);
        playPitchVaryingSound(loc, Sound.BLOCK_FIRE_EXTINGUISH, 0.8f, 0.7f);
    }

    public void playSummonEffect(Location loc) {
        World world = loc.getWorld();
        if (world == null) return;

        try {
            world.spawnParticle(Particle.WITCH, loc.clone().add(0, 0.8, 0), 15, 0.3, 0.5, 0.3, 0.04, null, true);
            world.spawnParticle(Particle.PORTAL, loc.clone().add(0, 0.5, 0), 20, 0.4, 0.4, 0.4, 0.08, null, true);
        } catch (Throwable ignored) {}

        playCustomSound(loc, "soulstone:soulstone.summon", 1.0f, 1.0f);
        playPitchVaryingSound(loc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.7f);
        playPitchVaryingSound(loc, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.8f, 0.8f);
    }

    // =========================================================================
    // 7b. LEVEL UP & EVOLUTION VFX & SFX
    // =========================================================================

    /**
     * Cinematic level-up burst: expanding purple shockwave, ascending flame pillar,
     * glowing eye flash, and resonant level up sound.
     */
    public void playLevelUpEffect(LivingEntity soldier, int newLevel) {
        if (soldier == null || !soldier.isValid()) return;
        Location loc = soldier.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        // Ground shockwave
        for (int i = 0; i < 24; i++) {
            double angle = (2 * Math.PI * i) / 24.0;
            double x = 1.8 * Math.cos(angle);
            double z = 1.8 * Math.sin(angle);
            world.spawnParticle(Particle.DUST, loc.clone().add(x, 0.1, z), 2, 0.05, 0.05, 0.05, 0, purpleDust);
            world.spawnParticle(Particle.WITCH, loc.clone().add(x, 0.1, z), 1, 0, 0, 0, 0);
        }

        // Ascending violet flame pillar
        for (double y = 0.2; y <= 2.2; y += 0.3) {
            world.spawnParticle(Particle.PORTAL, loc.clone().add(0, y, 0), 6, 0.3, 0.1, 0.3, 0.05);
            world.spawnParticle(Particle.SOUL_FIRE_FLAME, loc.clone().add(0, y, 0), 2, 0.2, 0.1, 0.2, 0.02);
        }

        // Glowing eye flash
        Location eyeLoc = soldier.getEyeLocation();
        world.spawnParticle(Particle.END_ROD, eyeLoc, 6, 0.15, 0.15, 0.15, 0.04);
        world.spawnParticle(Particle.DUST, eyeLoc, 8, 0.15, 0.1, 0.15, 0, eyePurpleDust);

        // Sound effects: Resonant dark level up
        playPitchVaryingSound(loc, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 0.75f);
        playPitchVaryingSound(loc, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 1.25f);
        playPitchVaryingSound(loc, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1.0f, 0.9f);
    }

    /**
     * Grand Rank Evolution sequence: massive dimensional rift shockwave,
     * crown particle burst, and thunderous sound.
     */
    public void playRankEvolutionEffect(LivingEntity soldier, com.roopkotha.soulstone.database.ShadowRank newRank) {
        if (soldier == null || !soldier.isValid()) return;
        Location loc = soldier.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        // Massive expanding dual-ring shockwave
        for (int r = 1; r <= 3; r++) {
            int points = r * 16;
            for (int i = 0; i < points; i++) {
                double angle = (2 * Math.PI * i) / points;
                double x = r * Math.cos(angle);
                double z = r * Math.sin(angle);
                world.spawnParticle(Particle.DUST, loc.clone().add(x, 0.15, z), 2, 0, 0, 0, 0, purpleDust);
                world.spawnParticle(Particle.SQUID_INK, loc.clone().add(x, 0.1, z), 1, 0.05, 0.05, 0.05, 0.02);
            }
        }

        // Ascending dark smoke & violet vortex
        world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, loc.clone().add(0, 0.5, 0), 12, 0.4, 0.8, 0.4, 0.03, null, true);
        world.spawnParticle(Particle.DRAGON_BREATH, loc.clone().add(0, 1.2, 0), 20, 0.5, 0.6, 0.5, 0.04, 1.0f, true);
        world.spawnParticle(Particle.END_ROD, soldier.getEyeLocation(), 10, 0.2, 0.2, 0.2, 0.05, null, true);

        // Thunderous audio impact
        playPitchVaryingSound(loc, Sound.BLOCK_END_PORTAL_SPAWN, 1.0f, 0.70f);
        playPitchVaryingSound(loc, Sound.ENTITY_WARDEN_SONIC_BOOM, 1.0f, 0.85f);
        playPitchVaryingSound(loc, Sound.ITEM_TRIDENT_THUNDER, 0.9f, 0.80f);
    }

    /**
     * Recall animation: Shadow leap into ground at origin and shadow burst at destination.
     */
    public void playRecallVFX(Location origin, Location destination) {
        if (origin != null && origin.getWorld() != null) {
            World w1 = origin.getWorld();
            w1.spawnParticle(Particle.SQUID_INK, origin.clone().add(0, 0.2, 0), 10, 0.3, 0.1, 0.3, 0.02);
            w1.spawnParticle(Particle.DUST, origin.clone().add(0, 0.2, 0), 8, 0.3, 0.1, 0.3, 0, darkVoidDust);
            playPitchVaryingSound(origin, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.7f);
        }

        if (destination != null && destination.getWorld() != null) {
            World w2 = destination.getWorld();
            w2.spawnParticle(Particle.PORTAL, destination.clone().add(0, 1.0, 0), 25, 0.4, 0.6, 0.4, 0.1);
            w2.spawnParticle(Particle.DUST, destination.clone().add(0, 0.5, 0), 12, 0.3, 0.4, 0.3, 0, purpleDust);
            playPitchVaryingSound(destination, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.9f, 1.1f);
        }
    }

    /**
     * Subtle breathing idle effect: gentle chest/eye shimmer.
     */
    public void playBreathingIdleVFX(LivingEntity soldier) {
        if (soldier == null || !soldier.isValid()) return;
        World world = soldier.getWorld();
        if (world == null) return;

        Location eyeLoc = soldier.getEyeLocation();
        world.spawnParticle(Particle.DUST, eyeLoc.clone().add(0, -0.2, 0), 1, 0.1, 0.05, 0.1, 0, darkVoidDust);
    }

    // =========================================================================
    // 8. MASTER COMMAND FEEDBACK
    // =========================================================================

    public void playTargetLockVFX(LivingEntity target) {
        if (target == null || !target.isValid()) return;
        Location headLoc = target.getEyeLocation().add(0, 0.4, 0);
        World world = target.getWorld();

        world.spawnParticle(Particle.DUST, headLoc, 4, 0.15, 0.1, 0.15, 0, purpleDust);
        playPitchVaryingSound(headLoc, Sound.ENTITY_WARDEN_TENDRIL_CLICKS, 0.7f, 1.4f);
    }

    public void playCommandVFX(LivingEntity soldier, String commandType) {
        if (soldier == null || !soldier.isValid()) return;
        Location eyeLoc = soldier.getEyeLocation();
        World world = soldier.getWorld();

        switch (commandType.toUpperCase()) {
            case "ATTACK":
                world.spawnParticle(Particle.DUST, eyeLoc, 6, 0.2, 0.1, 0.2, 0, eyePurpleDust);
                playPitchVaryingSound(eyeLoc, Sound.ENTITY_WITHER_SHOOT, 0.6f, 1.5f);
                break;
            case "FOLLOW":
                playPitchVaryingSound(eyeLoc, Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 0.8f);
                break;
            case "RECALL":
                world.spawnParticle(Particle.PORTAL, eyeLoc, 15, 0.3, 0.4, 0.3, 0.1);
                playPitchVaryingSound(eyeLoc, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.0f);
                break;
        }
    }

    // =========================================================================
    // 9. HELPER: PITCH VARIATION & RATE LIMITING
    // =========================================================================

    public void playPitchVaryingSound(Location loc, Sound sound, float volume, float basePitch) {
        if (loc == null || loc.getWorld() == null || !plugin.getConfig().getBoolean("effects.enable_dark_sounds", true)) return;
        // Pitch variation to prevent robotic repetition
        float pitch = basePitch + (float) ((Math.random() - 0.5) * 0.12);
        pitch = Math.max(0.5f, Math.min(2.0f, pitch));
        loc.getWorld().playSound(loc, sound, volume, pitch);
    }

    public void playCustomSound(Location loc, String soundKey, float volume, float pitch) {
        if (loc == null || loc.getWorld() == null || !plugin.getConfig().getBoolean("effects.enable_dark_sounds", true)) return;
        try {
            loc.getWorld().playSound(loc, soundKey, org.bukkit.SoundCategory.PLAYERS, volume, pitch);
        } catch (Exception ignored) {}
    }

    private boolean canPlaySound(Location loc, int minIntervalTicks) {
        long now = System.currentTimeMillis();
        // Simple rate limiting per chunk / area
        int key = loc.getBlockX() ^ (loc.getBlockZ() << 16);
        UUID dummy = new UUID(key, 0);
        Long last = soundCooldowns.get(dummy);
        long minMillis = minIntervalTicks * 50L;
        if (last == null || (now - last) > minMillis) {
            soundCooldowns.put(dummy, now);
            return true;
        }
        return false;
    }

    // =========================================================================
    // 10. SOUL STONE ITEM HOLDING PARTICLES
    // =========================================================================

    /**
     * Ambient swirling flames and glowing soul embers around a player holding the Soul Stone.
     * Matches the burning fiery crystal artifact artwork.
     */
    public void playHoldingAura(Player player) {
        if (player == null || !player.isOnline()) return;
        Location loc = player.getLocation().add(0, 0.8, 0);
        World world = loc.getWorld();
        if (world == null) return;

        // Subtle flame ember and orange dust
        world.spawnParticle(Particle.FLAME, loc.clone().add((Math.random() - 0.5) * 0.5, (Math.random() - 0.5) * 0.5, (Math.random() - 0.5) * 0.5), 1, 0.01, 0.03, 0.01, 0.01);
        world.spawnParticle(Particle.DUST, loc.clone().add((Math.random() - 0.5) * 0.4, (Math.random() - 0.5) * 0.4, (Math.random() - 0.5) * 0.4), 1, orangeSoulDust);

        if (Math.random() < 0.20) {
            world.spawnParticle(Particle.SOUL_FIRE_FLAME, loc.clone().add((Math.random() - 0.5) * 0.4, (Math.random() - 0.5) * 0.4, (Math.random() - 0.5) * 0.4), 1, 0.01, 0.02, 0.01, 0.005);
        }

        // Ambient soul heartbeat pulse (1 in 20 cycles = ~10 seconds)
        if (Math.random() < 0.05) {
            playCustomSound(loc, "soulstone:soulstone.heartbeat", 0.5f, 1.0f);
        }
    }

    /**
     * Triumphant drop VFX when the Crafting Trial Guardian is slain or concludes the trial.
     * Illuminates the dropped Soul Stone with a radiant beam and divine challenge sound.
     */
    public void playTrialDropVFX(Location loc) {
        if (loc == null || loc.getWorld() == null) return;
        World world = loc.getWorld();

        world.spawnParticle(Particle.PORTAL, loc.clone().add(0, 1.0, 0), 60, 0.5, 1.5, 0.5, 0.2);
        world.spawnParticle(Particle.WITCH, loc.clone().add(0, 0.5, 0), 30, 0.3, 0.5, 0.3, 0.05);
        world.spawnParticle(Particle.SOUL_FIRE_FLAME, loc.clone().add(0, 0.3, 0), 20, 0.3, 0.3, 0.3, 0.02);
        world.spawnParticle(Particle.END_ROD, loc.clone().add(0, 1.0, 0), 12, 0.25, 0.25, 0.25, 0.05);

        playPitchVaryingSound(loc, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.2f, 1.0f);
        playPitchVaryingSound(loc, Sound.BLOCK_BEACON_ACTIVATE, 1.0f, 0.8f);
        playPitchVaryingSound(loc, Sound.ITEM_TRIDENT_THUNDER, 0.9f, 0.8f);
    }
}
