package com.roopkotha.soulstone.database;

/**
 * Encapsulates real-time, registry-derived Shadow Army count metrics.
 * Ensures army counts are derived directly from persistent registry records
 * rather than unreliable entity counting.
 */
public class ArmyStats {

    private final int total;
    private final int summoned;
    private final int stored;
    private final int recovering;
    private final int available;
    private final int capacity;

    public ArmyStats(int total, int summoned, int stored, int recovering, int available, int capacity) {
        this.total = total;
        this.summoned = summoned;
        this.stored = stored;
        this.recovering = recovering;
        this.available = available;
        this.capacity = capacity;
    }

    public int getTotal() {
        return total;
    }

    public int getSummoned() {
        return summoned;
    }

    public int getStored() {
        return stored;
    }

    public int getRecovering() {
        return recovering;
    }

    public int getAvailable() {
        return available;
    }

    public int getCapacity() {
        return capacity;
    }

    public String getDisplaySummary() {
        return "§5§lSHADOW ARMY: §e" + total + " §7/ §b" + capacity +
                " §7(§aSummoned: " + summoned +
                " §7| §eStored: " + stored +
                " §7| §cRecovering: " + recovering +
                " §7| §bAvailable: " + available + "§7)";
    }
}
