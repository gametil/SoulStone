package com.roopkotha.soulstone.entities;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import com.roopkotha.soulstone.database.ShadowRank;
import com.roopkotha.soulstone.entities.ai.ShadowAnimationState;
import com.roopkotha.soulstone.entities.ai.ShadowSoldierAI;
import com.roopkotha.soulstone.skin.ShadowSkinManager;
import com.roopkotha.soulstone.skin.ShadowSkinTransformer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages the Crafting Shadow Guardian Trial:
 * 1. Spawns a shadow clone of the crafter with their transformed player skin, glowing purple eyes, and outer layers.
 * 2. Executes a cinematic 5 to 7 second entry animation sequence before transitioning to active combat.
 * 3. Engages players with advanced combat AI (sword combos, axe crits, shield blocking, dodging).
 * 4. Drops the authentic Soul Stone upon the guardian being killed (or getting a kill).
 */
public class ShadowCraftTrialManager {

    private final SoulStonePlugin plugin;
    private final NamespacedKey trialKey;
    private final NamespacedKey crafterKey;
    private final NamespacedKey legitimateDropKey;
    private final org.bukkit.scheduler.BukkitTask watchdogTask;
    private volatile String cachedBossSignedValue = null;
    private volatile String cachedBossSignedSignature = null;

    // Active trials: Crafter UUID -> Active Guardian Entity UUID
    private final Map<UUID, UUID> activeTrials = new ConcurrentHashMap<>();
    private final Map<UUID, ShadowSoldierAI> activeAIs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> trialStartTime = new ConcurrentHashMap<>();
    private final Map<UUID, org.bukkit.boss.BossBar> activeBossBars = new ConcurrentHashMap<>();

    private static final String BOSS_TEXTURE_URL = "http://textures.minecraft.net/texture/1b2047303bc5e76d405b776204c690aec8f4d7a9b34c2ca0bae58da842ec1cf1";

    public ShadowCraftTrialManager(SoulStonePlugin plugin) {
        this.plugin = plugin;
        this.trialKey = new NamespacedKey(plugin, "is_crafting_trial");
        this.crafterKey = new NamespacedKey(plugin, "crafter_uuid");
        this.legitimateDropKey = new NamespacedKey(plugin, "legitimate_trial_drop");

        // Pre-warm the signed Shadow Guardian Boss skin on startup so the very first summon uses it immediately
        prewarmBossSkin();

        // 1-tick loop to tick trial guardian AIs smoothly and enforce 5-minute timeout
        this.watchdogTask = new BukkitRunnable() {
            @Override
            public void run() {
                tickTrials();
            }
        }.runTaskTimer(plugin, 10L, 1L);
    }

    private void prewarmBossSkin() {
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) new java.net.URL(BOSS_TEXTURE_URL).openConnection();
                conn.setRequestProperty("User-Agent", "SoulStone-ShadowMonarch/1.0");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                if (conn.getResponseCode() == 200) {
                    try (java.io.InputStream in = conn.getInputStream()) {
                        return javax.imageio.ImageIO.read(in);
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }).thenAccept(bossImg -> {
            if (bossImg != null) {
                plugin.getSkinManager().uploadToMineskin(bossImg, "classic").thenAccept(res -> {
                    if (res != null && res.value != null && !res.value.isEmpty()) {
                        cachedBossSignedValue = res.value;
                        cachedBossSignedSignature = res.signature;
                        plugin.getLogger().info("[SoulStone] Shadow Guardian Boss skin signed and cached.");
                    }
                });
            }
        });
    }

    public boolean isTrialActive(UUID crafterUUID) {
        if (crafterUUID == null) return false;
        UUID entityUUID = activeTrials.get(crafterUUID);
        if (entityUUID == null) return false;
        Entity entity = Bukkit.getEntity(entityUUID);
        return entity != null && entity.isValid();
    }

    public boolean hasActiveTrial() {
        if (activeTrials.isEmpty()) return false;
        for (UUID entityUUID : activeTrials.values()) {
            Entity entity = Bukkit.getEntity(entityUUID);
            if (entity != null && entity.isValid()) {
                return true;
            }
        }
        return false;
    }

    public boolean isTrialGuardian(UUID entityUUID) {
        if (entityUUID == null) return false;
        return activeTrials.containsValue(entityUUID);
    }

    public boolean isTrialGuardian(Entity entity) {
        if (entity == null) return false;
        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        return pdc.has(trialKey, PersistentDataType.BYTE);
    }

    /**
     * Initiates the 5 to 7 second Crafting Trial Ritual.
     */
    public boolean startCraftingTrial(Player crafter) {
        if (crafter == null || !crafter.isOnline()) return false;

        Location playerLoc = crafter.getLocation();
        World world = playerLoc.getWorld();
        if (world == null) return false;

        // Calculate spawn location 2.8 blocks in front of the crafter
        Vector dir = playerLoc.getDirection().setY(0);
        if (dir.lengthSquared() < 0.001) {
            dir = new Vector(0, 0, 1);
        } else {
            dir.normalize();
        }
        Location spawnLoc = playerLoc.clone().add(dir.multiply(2.8));
        spawnLoc.setY(playerLoc.getY());
        for (int drop = 0; drop < 40; drop++) {
            Location below = spawnLoc.clone().add(0, -1, 0);
            if (below.getBlock().getType().isSolid()) break;
            spawnLoc = below;
        }
        spawnLoc.setYaw(playerLoc.getYaw() + 180.0f); // Face the crafter
        spawnLoc.setPitch(0.0f);

        final String bossTextureUrl = "http://textures.minecraft.net/texture/1b2047303bc5e76d405b776204c690aec8f4d7a9b34c2ca0bae58da842ec1cf1";
        String modelType = "classic";
        String skinTexture = cachedBossSignedValue;
        String skinSignature = cachedBossSignedSignature;

        if (skinTexture == null || skinTexture.isEmpty()) {
            String rawJson = "{\"timestamp\":" + System.currentTimeMillis()
                    + ",\"profileId\":\"" + UUID.randomUUID().toString().replace("-", "") + "\""
                    + ",\"profileName\":\"ShadowGuardian\""
                    + ",\"textures\":{\"SKIN\":{\"url\":\"" + bossTextureUrl + "\"}}}";
            skinTexture = java.util.Base64.getEncoder().encodeToString(rawJson.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }

        double bossMaxHp = plugin.getConfig().getDouble("boss.max_health", 120.0);
        double bossDamage = plugin.getConfig().getDouble("boss.attack_damage", 9.0);
        double bossSpeed = plugin.getConfig().getDouble("boss.movement_speed", 0.34);

        ExtractedSoul trialSoul = new ExtractedSoul(
                UUID.randomUUID(),
                "ShadowGuardian",
                crafter.getUniqueId(),
                crafter.getName(),
                ShadowRank.COMMANDER,
                Math.max(15, crafter.getLevel()),
                bossMaxHp,
                bossDamage,
                bossSpeed,
                System.currentTimeMillis()
        );
        trialSoul.setDefense(0.20);
        trialSoul.setModelType(modelType);
        trialSoul.setSkinTexture(skinTexture);
        if (skinSignature != null && !skinSignature.isEmpty()) {
            trialSoul.setSkinSignature(skinSignature);
        }

        // Spawn humanoid mannequin entity with the Shadow Guardian boss skin
        LivingEntity guardian = plugin.getModelManager().spawnPlayerShadowModel(spawnLoc, trialSoul, crafter);
        if (guardian == null) {
            crafter.sendMessage("§c[Soul Stone] Failed to manifest the Shadow Guardian ritual. Please try again.");
            return false;
        }

        // Download exact boss skin & sign via Mineskin once (cached for instant future summons)
        if (cachedBossSignedValue == null || cachedBossSignedSignature == null) {
            final ExtractedSoul fTrialSoul = trialSoul;
            final UUID guardianUUID = guardian.getUniqueId();
            java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection) new java.net.URL(bossTextureUrl).openConnection();
                    conn.setRequestProperty("User-Agent", "SoulStone-ShadowMonarch/1.0");
                    conn.setConnectTimeout(5000);
                    conn.setReadTimeout(5000);
                    if (conn.getResponseCode() == 200) {
                        try (java.io.InputStream in = conn.getInputStream()) {
                            return javax.imageio.ImageIO.read(in);
                        }
                    }
                } catch (Throwable ignored) {}
                return null;
            }).thenAccept(bossImg -> {
                if (bossImg != null) {
                    plugin.getSkinManager().uploadToMineskin(bossImg, modelType).thenAccept(res -> {
                        if (res != null && res.value != null && !res.value.isEmpty()) {
                            cachedBossSignedValue = res.value;
                            cachedBossSignedSignature = res.signature;
                            fTrialSoul.setSkinTexture(res.value);
                            fTrialSoul.setSkinSignature(res.signature);
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                Entity ent = Bukkit.getEntity(guardianUUID);
                                if (ent instanceof LivingEntity && ent.isValid()) {
                                    plugin.getModelManager().updateSoldierSkin((LivingEntity) ent, fTrialSoul);
                                }
                            });
                        }
                    });
                }
            });
        }

        // Configure attributes
        try {
            AttributeInstance maxHp = guardian.getAttribute(Attribute.MAX_HEALTH);
            if (maxHp != null) {
                maxHp.setBaseValue(75.0);
                guardian.setHealth(75.0);
            }
        } catch (Throwable ignored) {}

        try {
            AttributeInstance dmg = guardian.getAttribute(Attribute.ATTACK_DAMAGE);
            if (dmg != null) {
                dmg.setBaseValue(9.0);
            }
        } catch (Throwable ignored) {}

        try {
            AttributeInstance spd = guardian.getAttribute(Attribute.MOVEMENT_SPEED);
            if (spd != null) {
                spd.setBaseValue(0.32);
            }
        } catch (Throwable ignored) {}

        // Custom name
        guardian.setCustomName("§5§l✦ SHADOW GUARDIAN BOSS ✦");
        guardian.setCustomNameVisible(true);

        // Create dedicated Purple BossBar
        org.bukkit.boss.BossBar bossBar = Bukkit.createBossBar(
                "§5§l✦ SHADOW GUARDIAN BOSS ✦",
                org.bukkit.boss.BarColor.PURPLE,
                org.bukkit.boss.BarStyle.SEGMENTED_10
        );
        bossBar.setProgress(1.0);
        for (Player p : world.getPlayers()) {
            if (p.getLocation().distanceSquared(spawnLoc) <= 80.0 * 80.0) {
                bossBar.addPlayer(p);
            }
        }
        activeBossBars.put(guardian.getUniqueId(), bossBar);

        // Tag entity
        PersistentDataContainer pdc = guardian.getPersistentDataContainer();
        pdc.set(trialKey, PersistentDataType.BYTE, (byte) 1);
        pdc.set(crafterKey, PersistentDataType.STRING, crafter.getUniqueId().toString());

        // Equip weapons
        plugin.getModelManager().equipWeapons(guardian, trialSoul);

        // Initialize AI Controller (hostile trial boss mode!)
        ShadowSoldierAI ai = new ShadowSoldierAI(plugin, guardian, trialSoul, crafter);
        ai.setTrialBoss(true);
        ai.setArenaOrigin(spawnLoc);
        try { guardian.setInvulnerable(false); } catch (Throwable ignored) {}
        try {
            org.bukkit.attribute.AttributeInstance kbAttr = guardian.getAttribute(org.bukkit.attribute.Attribute.KNOCKBACK_RESISTANCE);
            if (kbAttr != null) {
                kbAttr.setBaseValue(plugin.getConfig().getDouble("boss.knockback_resistance", 0.40));
            }
        } catch (Throwable ignored) {}
        activeTrials.put(crafter.getUniqueId(), guardian.getUniqueId());
        activeAIs.put(guardian.getUniqueId(), ai);
        trialStartTime.put(guardian.getUniqueId(), System.currentTimeMillis());

        if (crafter.getGameMode() == GameMode.CREATIVE) {
            crafter.sendMessage("§e[Soul Stone] Tip: Switch to §f/gamemode survival §eso the Shadow Guardian Boss can attack you!");
        }

        // 5 to 7 seconds entry animation sequence (120 ticks = 6.0 seconds)
        // During ARISE, the guardian is invulnerable and stationary
        ai.getAnimation().triggerArise(120, () -> {
            // Callback executed at tick 120 (transition to combat)
            if (guardian.isValid()) {
                plugin.getEffectManager().playTargetLockVFX(crafter);
                ai.setCommandedTarget(crafter);
                if (guardian instanceof Mob) {
                    ((Mob) guardian).setTarget(crafter);
                }
                crafter.sendMessage("§c§l[SHADOW TRIAL] §eThe Shadow Guardian awakens! Battle has begun!");
                crafter.playSound(crafter.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.0f, 1.2f);
            }
        });

        // Broadcast Title & Chat
        crafter.sendTitle("§5§l✦ SHADOW TRIAL ✦", "§dDefeat your Shadow to claim the Soul Stone!", 10, 80, 20);

        crafter.sendMessage("§5§l━━━━━━━━━ [ SHADOW TRIAL INITIATED ] ━━━━━━━━━");
        crafter.sendMessage("§7The crafting altar resonates with dark celestial power...");
        crafter.sendMessage("§eA shadow reflection of yourself is emerging from the void!");
        crafter.sendMessage("§cThe guardian will awaken in 6 seconds. Defeat him to claim the §6✦ Soul Stone ✦§c!");
        crafter.sendMessage("§5§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");

        return true;
    }

    private void tickTrials() {
        long now = System.currentTimeMillis();

        activeTrials.entrySet().removeIf(entry -> {
            UUID crafterUUID = entry.getKey();
            UUID entityUUID = entry.getValue();

            Entity entity = Bukkit.getEntity(entityUUID);
            if (entity == null || !entity.isValid() || entity.isDead()) {
                activeAIs.remove(entityUUID);
                trialStartTime.remove(entityUUID);
                removeBossBar(entityUUID);
                return true;
            }

            // Check 5-minute timeout
            Long start = trialStartTime.get(entityUUID);
            if (start != null && (now - start) > (300 * 1000L)) {
                entity.remove();
                activeAIs.remove(entityUUID);
                trialStartTime.remove(entityUUID);
                removeBossBar(entityUUID);
                Player crafter = Bukkit.getPlayer(crafterUUID);
                if (crafter != null && crafter.isOnline()) {
                    crafter.sendMessage("§8[Soul Stone] §7The Shadow Guardian returned to the void due to inactivity.");
                }
                return true;
            }

            // Update BossBar HP & nearby players (80-block radius)
            if (entity instanceof LivingEntity living) {
                org.bukkit.boss.BossBar bar = activeBossBars.get(entityUUID);
                if (bar != null) {
                    double maxHp = 75.0;
                    try {
                        org.bukkit.attribute.AttributeInstance attr = living.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                        if (attr != null && attr.getValue() > 0) maxHp = attr.getValue();
                    } catch (Throwable ignored) {}
                    double prog = Math.max(0.0, Math.min(1.0, living.getHealth() / maxHp));
                    bar.setProgress(prog);
                    bar.setTitle("§5§l✦ SHADOW GUARDIAN BOSS ✦ §d(" + (int) Math.ceil(living.getHealth()) + " / " + (int) maxHp + " HP)");
                    for (Player p : entity.getWorld().getPlayers()) {
                        if (p.getLocation().distanceSquared(entity.getLocation()) <= 80.0 * 80.0) {
                            if (!bar.getPlayers().contains(p)) bar.addPlayer(p);
                        } else {
                            if (bar.getPlayers().contains(p)) bar.removePlayer(p);
                        }
                    }
                }
            }

            // Tick active AI
            ShadowSoldierAI ai = activeAIs.get(entityUUID);
            if (ai != null) {
                ai.tick();
            }

            return false;
        });
    }

    /**
     * Handles the Shadow Guardian defeat:
     * Dissipates the guardian entity and drops the legitimate Soul Stone!
     */
    public void handleGuardianDefeat(LivingEntity guardian, LivingEntity killer) {
        if (guardian == null) return;
        Location loc = guardian.getLocation();
        World world = loc.getWorld();
        if (world == null) return;

        // Retrieve crafter metadata
        PersistentDataContainer pdc = guardian.getPersistentDataContainer();
        String crafterUUIDStr = pdc.get(crafterKey, PersistentDataType.STRING);
        UUID crafterUUID = crafterUUIDStr != null ? UUID.fromString(crafterUUIDStr) : null;
        String crafterName = (crafterUUID != null && Bukkit.getPlayer(crafterUUID) != null) ?
                Bukkit.getPlayer(crafterUUID).getName() : "The Challenger";

        // Unregister from active trials
        if (crafterUUID != null) {
            activeTrials.remove(crafterUUID);
        }
        activeAIs.remove(guardian.getUniqueId());
        trialStartTime.remove(guardian.getUniqueId());
        removeBossBar(guardian.getUniqueId());

        // Play dissipation VFX
        plugin.getEffectManager().playDissipationVFX(loc);
        plugin.getEffectManager().playTrialDropVFX(loc);

        // Spawn authentic Soul Stone Item entity
        spawnAuthenticSoulStoneDrop(loc, crafterName);

        // Remove entity safely
        guardian.remove();

        // Broadcast victory
        Bukkit.broadcastMessage("§5§l✦ SHADOW CONQUERED ✦ §d" + crafterName + " §7has defeated their Shadow Guardian!");
        Bukkit.broadcastMessage("§6✦ The Soul Stone has materialized upon the battlefield! ✦");
    }

    public void onGuardianDamaged(LivingEntity guardian, Player attacker, double damage) {
        if (guardian == null || attacker == null) return;
        ShadowSoldierAI ai = activeAIs.get(guardian.getUniqueId());
        if (ai != null) {
            ai.recordBossAttacker(attacker, damage);
        }
    }

    /**
     * Handles the Shadow Guardian killing a player:
     * The guardian DOES NOT die or drop the Soul Stone—it stays alive and moves on to the next nearby player!
     */
    public void handleGuardianKill(LivingEntity guardian, Player victim) {
        if (guardian == null || victim == null) return;
        ShadowSoldierAI ai = activeAIs.get(guardian.getUniqueId());
        if (ai != null) {
            ai.setCommandedTarget(null);
            ai.setStandDown(false);
        }
        Bukkit.broadcastMessage("§5§l✦ SHADOW GUARDIAN ✦ §d" + victim.getName() + " §7was slain! The Boss continues its rampage!");
    }

    private void removeBossBar(UUID guardianUUID) {
        org.bukkit.boss.BossBar bar = activeBossBars.remove(guardianUUID);
        if (bar != null) {
            bar.removeAll();
        }
    }

    private void spawnAuthenticSoulStoneDrop(Location loc, String crafterName) {
        World world = loc.getWorld();
        if (world == null) return;

        ItemStack soulStone = plugin.getSoulStoneItem().createSoulStone();

        // Spawn drop entity with legitimate trial drop key so ProtectionListener allows it
        Item drop = world.spawn(loc.clone().add(0, 0.5, 0), Item.class, item -> {
            item.setItemStack(soulStone);
            item.getPersistentDataContainer().set(legitimateDropKey, PersistentDataType.BYTE, (byte) 1);
            item.setGlowing(true);
            item.setUnlimitedLifetime(true);
            item.setCustomName("§6§l✦ Soul Stone ✦ §7(Click / Walk to Claim)");
            item.setCustomNameVisible(true);
        });

        if (drop != null) {
            drop.setVelocity(new Vector(0, 0.25, 0));
        }
    }

    public NamespacedKey getLegitimateDropKey() {
        return legitimateDropKey;
    }

    public void cleanupAll() {
        if (watchdogTask != null && !watchdogTask.isCancelled()) {
            watchdogTask.cancel();
        }
        for (UUID entityUUID : activeTrials.values()) {
            Entity e = Bukkit.getEntity(entityUUID);
            if (e != null) {
                e.remove();
            }
        }
        activeTrials.clear();
        activeAIs.clear();
        trialStartTime.clear();
        for (org.bukkit.boss.BossBar bar : activeBossBars.values()) {
            bar.removeAll();
        }
        activeBossBars.clear();
    }
}
