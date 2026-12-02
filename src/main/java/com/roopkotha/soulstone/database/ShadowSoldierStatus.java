package com.roopkotha.soulstone.database;

/**
 * Tracks the precise lifecycle and behavioral state of an extracted Shadow Soldier.
 */
public enum ShadowSoldierStatus {
    STORED("Stored", "§8[STORED]"),
    SUMMONED("Summoned", "§a[SUMMONED]"),
    FOLLOWING("Following", "§b[FOLLOWING]"),
    GUARDING("Guarding", "§e[GUARDING]"),
    ATTACKING("Attacking", "§c[ATTACKING]"),
    RECOVERING("Recovering", "§4[RECOVERING]"),
    DISMISSED("Dismissed", "§7[DISMISSED]"),
    RELEASED("Released", "§8[RELEASED]");

    private final String displayName;
    private final String badge;

    ShadowSoldierStatus(String displayName, String badge) {
        this.displayName = displayName;
        this.badge = badge;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getBadge() {
        return badge;
    }

    public static ShadowSoldierStatus fromString(String str) {
        if (str == null || str.trim().isEmpty()) return STORED;
        try {
            return valueOf(str.toUpperCase());
        } catch (IllegalArgumentException e) {
            return STORED;
        }
    }
}
