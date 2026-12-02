package com.roopkotha.soulstone.database;

/**
 * 6-Tier Shadow Soldier Rank and Evolution Hierarchy.
 * Higher ranks receive enhanced combat intelligence, increased survivability,
 * devastating attack power, and prestigious visual auras.
 */
public enum ShadowRank {
    SOLDIER("§7Normal Shadow", 1, 35.0, 6.0, 0.28, 0.05, 0, 0),
    ELITE("§bElite Shadow", 2, 50.0, 8.5, 0.30, 0.10, 10, 15),
    KNIGHT("§dKnight", 3, 70.0, 11.5, 0.32, 0.15, 25, 40),
    ELITE_KNIGHT("§5Elite Knight", 4, 95.0, 14.5, 0.34, 0.20, 45, 80),
    COMMANDER("§6Commander", 5, 135.0, 18.5, 0.36, 0.25, 70, 150),
    GENERAL("§4§lGeneral", 6, 185.0, 24.0, 0.38, 0.35, 90, 300);

    private final String displayName;
    private final int tier;
    private final double baseHealth;
    private final double baseDamage;
    private final double baseSpeed;
    private final double baseDefense;
    private final int requiredLevel;
    private final int requiredKills;

    ShadowRank(String displayName, int tier, double baseHealth, double baseDamage, double baseSpeed,
               double baseDefense, int requiredLevel, int requiredKills) {
        this.displayName = displayName;
        this.tier = tier;
        this.baseHealth = baseHealth;
        this.baseDamage = baseDamage;
        this.baseSpeed = baseSpeed;
        this.baseDefense = baseDefense;
        this.requiredLevel = requiredLevel;
        this.requiredKills = requiredKills;
    }

    public String getDisplayName() {
        return displayName;
    }

    public int getTier() {
        return tier;
    }

    public double getBaseHealth() {
        return baseHealth;
    }

    public double getBaseDamage() {
        return baseDamage;
    }

    public double getBaseSpeed() {
        return baseSpeed;
    }

    public double getBaseDefense() {
        return baseDefense;
    }

    public int getRequiredLevel() {
        return requiredLevel;
    }

    public int getRequiredKills() {
        return requiredKills;
    }

    /**
     * Determines whether a soldier qualifies for rank promotion based on level and kill milestones.
     */
    public ShadowRank getNextRank() {
        switch (this) {
            case SOLDIER: return ELITE;
            case ELITE: return KNIGHT;
            case KNIGHT: return ELITE_KNIGHT;
            case ELITE_KNIGHT: return COMMANDER;
            case COMMANDER: return GENERAL;
            case GENERAL: return GENERAL; // Max rank
            default: return this;
        }
    }

    public boolean canEvolve(int level, int kills) {
        ShadowRank next = getNextRank();
        if (next == this) return false;
        return level >= next.requiredLevel && kills >= next.requiredKills;
    }

    /**
     * Calculates the baseline initial rank when a new player soul is extracted.
     */
    public static ShadowRank calculateRank(int playerLevel, double maxHealth) {
        if (playerLevel >= 85 || maxHealth >= 45.0) {
            return GENERAL;
        } else if (playerLevel >= 65 || maxHealth >= 35.0) {
            return COMMANDER;
        } else if (playerLevel >= 40) {
            return ELITE_KNIGHT;
        } else if (playerLevel >= 25) {
            return KNIGHT;
        } else if (playerLevel >= 12) {
            return ELITE;
        } else {
            return SOLDIER;
        }
    }

    public static ShadowRank fromString(String name) {
        if (name == null) return SOLDIER;
        String clean = name.trim().toUpperCase();
        // Backwards compatibility with former GRAND_MARSHAL
        if (clean.equals("GRAND_MARSHAL")) return GENERAL;
        try {
            return ShadowRank.valueOf(clean);
        } catch (IllegalArgumentException e) {
            return SOLDIER;
        }
    }
}
