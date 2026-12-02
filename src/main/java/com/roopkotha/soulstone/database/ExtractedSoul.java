package com.roopkotha.soulstone.database;

import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;

import java.util.UUID;

/**
 * Represents a permanently extracted player soul.
 * Enforces: ONE REAL PLAYER UUID = ONE EXTRACTED SHADOW = ONE OWNER.
 */
public class ExtractedSoul {

    private final UUID victimUUID;
    private final String victimName;
    private UUID ownerUUID;
    private String ownerName;

    private ShadowRank rank;
    private int level;
    private double maxHealth;
    private double currentHealth;
    private double attackDamage;
    private double movementSpeed;

    // V2 Progression & Combat Statistics
    private long experience = 0;
    private int totalKills = 0;
    private int assists = 0;
    private double damageDealt = 0.0;
    private double damageReceived = 0.0;
    private double defense = 0.05;

    private final long extractionTimestamp;
    private long recoveryTimestamp;
    private ShadowSoldierStatus status;
    private boolean isSummoned;
    private UUID activeEntityUUID;

    // Location when active
    private String lastWorld;
    private double lastX;
    private double lastY;
    private double lastZ;
    private float lastYaw;
    private float lastPitch;

    // Skin & Metadata
    private String skinTexture;
    private String skinSignature;
    private String modelType = "classic";
    private String originalSkinSource;
    private String shadowSkinPath;
    private int transformVersion = 2;

    public ExtractedSoul(UUID victimUUID, String victimName, UUID ownerUUID, String ownerName,
                         ShadowRank rank, int level, double maxHealth, double attackDamage, double movementSpeed,
                         long extractionTimestamp) {
        this.victimUUID = victimUUID;
        this.victimName = victimName;
        this.ownerUUID = ownerUUID;
        this.ownerName = ownerName;
        this.rank = rank;
        this.level = Math.max(1, level);
        this.maxHealth = maxHealth;
        this.currentHealth = maxHealth;
        this.attackDamage = attackDamage;
        this.movementSpeed = movementSpeed;
        this.extractionTimestamp = extractionTimestamp;
        this.recoveryTimestamp = 0;
        this.status = ShadowSoldierStatus.STORED;
        this.isSummoned = false;
        this.activeEntityUUID = null;
    }

    public UUID getVictimUUID() {
        return victimUUID;
    }

    public String getVictimName() {
        return victimName;
    }

    public UUID getOwnerUUID() {
        return ownerUUID;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    public ShadowRank getRank() {
        return rank;
    }

    public void setRank(ShadowRank rank) {
        this.rank = rank;
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = Math.max(1, level);
    }

    public double getMaxHealth() {
        return maxHealth;
    }

    public void setMaxHealth(double maxHealth) {
        this.maxHealth = maxHealth;
    }

    public double getCurrentHealth() {
        return currentHealth;
    }

    public void setCurrentHealth(double currentHealth) {
        this.currentHealth = Math.min(this.maxHealth, Math.max(0.0, currentHealth));
    }

    public double getAttackDamage() {
        return attackDamage;
    }

    public void setAttackDamage(double attackDamage) {
        this.attackDamage = attackDamage;
    }

    public double getMovementSpeed() {
        return movementSpeed;
    }

    public void setMovementSpeed(double movementSpeed) {
        this.movementSpeed = movementSpeed;
    }

    // V2 Progression & Combat Statistics Methods
    public long getExperience() {
        return experience;
    }

    public void setExperience(long experience) {
        this.experience = experience;
    }

    public int getTotalKills() {
        return totalKills;
    }

    public void setTotalKills(int totalKills) {
        this.totalKills = totalKills;
    }

    public int getAssists() {
        return assists;
    }

    public void setAssists(int assists) {
        this.assists = assists;
    }

    public double getDamageDealt() {
        return damageDealt;
    }

    public void setDamageDealt(double damageDealt) {
        this.damageDealt = damageDealt;
    }

    public double getDamageReceived() {
        return damageReceived;
    }

    public void setDamageReceived(double damageReceived) {
        this.damageReceived = damageReceived;
    }

    public double getDefense() {
        return defense;
    }

    public void setDefense(double defense) {
        this.defense = Math.max(0.0, Math.min(0.75, defense));
    }

    public long getRequiredExperience() {
        return Math.round(100.0 * Math.pow(level, 1.35));
    }

    /**
     * Adds XP and evaluates level advancement with stat improvements.
     * Returns true if the soldier leveled up.
     */
    public boolean addExperience(long xp) {
        if (xp <= 0) return false;
        this.experience += xp;
        boolean leveledUp = false;
        while (this.experience >= getRequiredExperience() && this.level < 100) {
            this.experience -= getRequiredExperience();
            this.level++;
            // Stat improvements upon level-up
            this.maxHealth += 2.5;
            this.currentHealth = Math.min(this.maxHealth, this.currentHealth + 2.5);
            this.attackDamage += 0.40;
            this.defense = Math.min(0.65, this.defense + 0.005);
            this.movementSpeed = Math.min(0.40, this.movementSpeed + 0.001);
            leveledUp = true;
        }
        return leveledUp;
    }

    /**
     * Evaluates rank evolution milestones and triggers rank advancement.
     * Returns true if rank upgraded.
     */
    public boolean checkRankEvolution() {
        if (rank.canEvolve(level, totalKills)) {
            ShadowRank next = rank.getNextRank();
            this.rank = next;
            // Rank evolution leaps
            this.maxHealth = Math.max(this.maxHealth, next.getBaseHealth());
            this.currentHealth = this.maxHealth;
            this.attackDamage = Math.max(this.attackDamage, next.getBaseDamage());
            this.movementSpeed = Math.max(this.movementSpeed, next.getBaseSpeed());
            this.defense = Math.max(this.defense, next.getBaseDefense());
            return true;
        }
        return false;
    }

    public boolean recordKill(double damage) {
        this.totalKills++;
        this.damageDealt += damage;
        return addExperience(50 + (level * 5));
    }

    public boolean recordAssist(double damage) {
        this.assists++;
        this.damageDealt += damage;
        return addExperience(25 + (level * 2));
    }

    public void recordDamageDealt(double damage) {
        this.damageDealt += damage;
    }

    public void recordDamageReceived(double damage) {
        this.damageReceived += damage;
    }

    public long getExtractionTimestamp() {
        return extractionTimestamp;
    }

    public long getRecoveryTimestamp() {
        return recoveryTimestamp;
    }

    public void setRecoveryTimestamp(long recoveryTimestamp) {
        this.recoveryTimestamp = recoveryTimestamp;
        if (isRecovering()) {
            this.status = ShadowSoldierStatus.RECOVERING;
            this.isSummoned = false;
        } else if (this.status == ShadowSoldierStatus.RECOVERING) {
            this.status = ShadowSoldierStatus.STORED;
        }
    }

    public boolean isRecovering() {
        return System.currentTimeMillis() < recoveryTimestamp;
    }

    public long getRemainingRecoverySeconds() {
        long diff = recoveryTimestamp - System.currentTimeMillis();
        return diff > 0 ? (diff / 1000) : 0;
    }

    public ShadowSoldierStatus getStatus() {
        if (isRecovering()) {
            return ShadowSoldierStatus.RECOVERING;
        }
        if (isSummoned && status == ShadowSoldierStatus.STORED) {
            return ShadowSoldierStatus.SUMMONED;
        }
        if (!isSummoned && status == ShadowSoldierStatus.SUMMONED) {
            return ShadowSoldierStatus.STORED;
        }
        return status != null ? status : ShadowSoldierStatus.STORED;
    }

    public void setStatus(ShadowSoldierStatus status) {
        this.status = status;
        if (status == ShadowSoldierStatus.SUMMONED || status == ShadowSoldierStatus.FOLLOWING ||
            status == ShadowSoldierStatus.GUARDING || status == ShadowSoldierStatus.ATTACKING) {
            this.isSummoned = true;
        } else if (status == ShadowSoldierStatus.STORED || status == ShadowSoldierStatus.DISMISSED ||
                   status == ShadowSoldierStatus.RECOVERING || status == ShadowSoldierStatus.RELEASED) {
            this.isSummoned = false;
        }
    }

    public boolean isReleased() {
        return this.status == ShadowSoldierStatus.RELEASED;
    }

    /**
     * Permanently releases this soul from its current owner and clears all active bindings.
     */
    public void releaseOwnership() {
        this.ownerUUID = null;
        this.ownerName = null;
        this.isSummoned = false;
        this.activeEntityUUID = null;
        this.recoveryTimestamp = 0;
        this.status = ShadowSoldierStatus.RELEASED;
    }

    public boolean isSummoned() {
        return isSummoned && !isRecovering();
    }

    public void setSummoned(boolean summoned) {
        this.isSummoned = summoned;
        if (summoned) {
            this.status = ShadowSoldierStatus.SUMMONED;
        } else if (this.status != ShadowSoldierStatus.RECOVERING) {
            this.status = ShadowSoldierStatus.STORED;
        }
    }

    public UUID getActiveEntityUUID() {
        return activeEntityUUID;
    }

    public void setActiveEntityUUID(UUID activeEntityUUID) {
        this.activeEntityUUID = activeEntityUUID;
    }

    public void updateLocation(Location loc) {
        if (loc != null && loc.getWorld() != null) {
            this.lastWorld = loc.getWorld().getName();
            this.lastX = loc.getX();
            this.lastY = loc.getY();
            this.lastZ = loc.getZ();
            this.lastYaw = loc.getYaw();
            this.lastPitch = loc.getPitch();
        }
    }

    public String getLastWorld() {
        return lastWorld;
    }

    public double getLastX() {
        return lastX;
    }

    public double getLastY() {
        return lastY;
    }

    public double getLastZ() {
        return lastZ;
    }

    public float getLastYaw() {
        return lastYaw;
    }

    public float getLastPitch() {
        return lastPitch;
    }

    public String getSkinTexture() {
        return skinTexture;
    }

    public void setSkinTexture(String skinTexture) {
        this.skinTexture = skinTexture;
    }

    public String getSkinSignature() {
        return skinSignature;
    }

    public void setSkinSignature(String skinSignature) {
        this.skinSignature = skinSignature;
    }

    public String getModelType() {
        return modelType != null ? modelType : "classic";
    }

    public void setModelType(String modelType) {
        this.modelType = modelType;
    }

    public String getOriginalSkinSource() {
        return originalSkinSource;
    }

    public void setOriginalSkinSource(String originalSkinSource) {
        this.originalSkinSource = originalSkinSource;
    }

    public String getShadowSkinPath() {
        return shadowSkinPath;
    }

    public void setShadowSkinPath(String shadowSkinPath) {
        this.shadowSkinPath = shadowSkinPath;
    }

    public int getTransformVersion() {
        return transformVersion;
    }

    public void setTransformVersion(int transformVersion) {
        this.transformVersion = transformVersion;
    }

    public void saveToSection(ConfigurationSection section) {
        section.set("victim_uuid", victimUUID.toString());
        section.set("victim_name", victimName);
        section.set("owner_uuid", ownerUUID != null ? ownerUUID.toString() : null);
        section.set("owner_name", ownerName);
        section.set("rank", rank.name());
        section.set("level", level);
        section.set("experience", experience);
        section.set("total_kills", totalKills);
        section.set("assists", assists);
        section.set("damage_dealt", damageDealt);
        section.set("damage_received", damageReceived);
        section.set("defense", defense);
        section.set("max_health", maxHealth);
        section.set("current_health", currentHealth);
        section.set("attack_damage", attackDamage);
        section.set("movement_speed", movementSpeed);
        section.set("extraction_timestamp", extractionTimestamp);
        section.set("recovery_timestamp", recoveryTimestamp);
        section.set("status", getStatus().name());
        section.set("is_summoned", isSummoned);
        section.set("active_entity_uuid", activeEntityUUID != null ? activeEntityUUID.toString() : null);

        if (lastWorld != null) {
            section.set("location.world", lastWorld);
            section.set("location.x", lastX);
            section.set("location.y", lastY);
            section.set("location.z", lastZ);
            section.set("location.yaw", lastYaw);
            section.set("location.pitch", lastPitch);
        }

        if (skinTexture != null) {
            section.set("skin.texture", skinTexture);
            section.set("skin.signature", skinSignature);
        }
        section.set("skin.model_type", getModelType());
        if (originalSkinSource != null) section.set("skin.original_source", originalSkinSource);
        if (shadowSkinPath != null) section.set("skin.shadow_path", shadowSkinPath);
        section.set("skin.transform_version", transformVersion);
    }

    public static ExtractedSoul loadFromSection(ConfigurationSection section) {
        UUID victimUUID = UUID.fromString(section.getString("victim_uuid"));
        String victimName = section.getString("victim_name", "Unknown Player");
        String ownerUuidStr = section.getString("owner_uuid", null);
        UUID ownerUUID = (ownerUuidStr != null && !ownerUuidStr.isEmpty()) ? UUID.fromString(ownerUuidStr) : null;
        String ownerName = section.getString("owner_name", ownerUUID != null ? "Unknown Monarch" : null);
        ShadowRank rank = ShadowRank.fromString(section.getString("rank", "SOLDIER"));
        int level = section.getInt("level", 1);
        double maxHealth = section.getDouble("max_health", rank.getBaseHealth());
        double attackDamage = section.getDouble("attack_damage", rank.getBaseDamage());
        double movementSpeed = section.getDouble("movement_speed", rank.getBaseSpeed());
        long extractionTimestamp = section.getLong("extraction_timestamp", System.currentTimeMillis());

        ExtractedSoul soul = new ExtractedSoul(victimUUID, victimName, ownerUUID, ownerName,
                rank, level, maxHealth, attackDamage, movementSpeed, extractionTimestamp);

        soul.experience = section.getLong("experience", 0L);
        soul.totalKills = section.getInt("total_kills", 0);
        soul.assists = section.getInt("assists", 0);
        soul.damageDealt = section.getDouble("damage_dealt", 0.0);
        soul.damageReceived = section.getDouble("damage_received", 0.0);
        soul.defense = section.getDouble("defense", rank.getBaseDefense());

        soul.setCurrentHealth(section.getDouble("current_health", maxHealth));
        soul.setRecoveryTimestamp(section.getLong("recovery_timestamp", 0));
        soul.setStatus(ShadowSoldierStatus.fromString(section.getString("status", "STORED")));

        if (section.contains("location.world")) {
            soul.lastWorld = section.getString("location.world");
            soul.lastX = section.getDouble("location.x", 0.0);
            soul.lastY = section.getDouble("location.y", 0.0);
            soul.lastZ = section.getDouble("location.z", 0.0);
            soul.lastYaw = (float) section.getDouble("location.yaw", 0.0);
            soul.lastPitch = (float) section.getDouble("location.pitch", 0.0);
        }

        if (section.contains("skin.texture")) {
            soul.skinTexture = section.getString("skin.texture");
            soul.skinSignature = section.getString("skin.signature");
        }
        soul.modelType = section.getString("skin.model_type", "classic");
        soul.originalSkinSource = section.getString("skin.original_source", null);
        soul.shadowSkinPath = section.getString("skin.shadow_path", null);
        soul.transformVersion = section.getInt("skin.transform_version", 2);

        // On server reboot, clean entity association to avoid ghost references
        soul.setSummoned(false);
        soul.setActiveEntityUUID(null);
        return soul;
    }
}
