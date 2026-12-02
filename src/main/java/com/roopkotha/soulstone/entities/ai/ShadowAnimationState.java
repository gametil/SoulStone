package com.roopkotha.soulstone.entities.ai;

/**
 * Server-authoritative Animation State Machine for Shadow Soldiers.
 * Enforces strict priority hierarchy and synchronized multiplayer animations.
 */
public enum ShadowAnimationState {
    DISSIPATION(1, true),    // Priority 1 (Highest)
    ARISE(2, true),          // Priority 2
    TAKING_DAMAGE(3, true),  // Priority 3
    LEVEL_UP(3, true),       // Priority 3 (Level advancement celebration)
    AXE_CRIT(4, true),       // Priority 4
    SWORD_SWEEP(4, true),    // Priority 4
    SHIELD_BLOCK(5, false),  // Priority 5
    BOW_DRAW(6, true),       // Priority 6
    JUMPING(7, true),        // Priority 7
    SPRINTING(8, false),     // Priority 8
    WALKING(9, false),       // Priority 9
    IDLE(10, false);         // Priority 10 (Lowest)

    private final int priority;
    private final boolean transientState;

    ShadowAnimationState(int priority, boolean transientState) {
        this.priority = priority;
        this.transientState = transientState;
    }

    public int getPriority() {
        return priority;
    }

    public boolean isTransient() {
        return transientState;
    }

    /**
     * Determines whether this incoming state can override the currently active state.
     * Lower numeric value indicates higher priority.
     */
    public boolean canOverride(ShadowAnimationState current, boolean isCurrentActive) {
        if (!isCurrentActive) {
            return true;
        }
        return this.priority < current.priority;
    }
}
