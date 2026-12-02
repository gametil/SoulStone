package com.roopkotha.soulstone.entities.ai;

public enum ShadowAIState {
    IDLE("Idle"),
    FOLLOWING("Following Master"),
    SPRINTING("Sprinting"),
    COMBAT_APPROACH("Approaching Target"),
    COMBAT_CIRCLING("Circling Enemy"),
    COMBAT_STRAFING("Strafing"),
    MELEE_ATTACK("Striking"),
    CRIT_JUMP_ATTACK("Critical Jump Attack"),
    SHIELD_BLOCKING("Blocking with Shield"),
    RANGED_DRAWING("Drawing Bow"),
    RANGED_RELEASING("Releasing Arrow"),
    RETREATING("Tactical Retreat"),
    STUCK_TELEPORT("Shadow Teleport");

    private final String display;

    ShadowAIState(String display) {
        this.display = display;
    }

    public String getDisplay() {
        return display;
    }
}
