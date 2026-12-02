package com.roopkotha.soulstone.entities.ai;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

public class CombatProfile {

    public enum WeaponType {
        SWORD(12, 2.7, 1.0),
        AXE(20, 2.5, 1.3),
        BOW(25, 16.0, 1.0),
        CROSSBOW(28, 18.0, 1.2),
        UNARMED(10, 2.2, 0.8);

        private final int cooldownTicks;
        private final double attackRange;
        private final double damageMultiplier;

        WeaponType(int cooldownTicks, double attackRange, double damageMultiplier) {
            this.cooldownTicks = cooldownTicks;
            this.attackRange = attackRange;
            this.damageMultiplier = damageMultiplier;
        }

        public int getCooldownTicks() {
            return cooldownTicks;
        }

        public double getAttackRange() {
            return attackRange;
        }

        public double getDamageMultiplier() {
            return damageMultiplier;
        }
    }

    private WeaponType weaponType;
    private boolean hasShield;
    private int attackCooldown;
    private int shieldBlockTicks;
    private int bowDrawTicks;

    private ItemStack meleeWeapon;
    private ItemStack rangedWeapon;

    public CombatProfile() {
        this.weaponType = WeaponType.SWORD;
        this.hasShield = false;
        this.attackCooldown = 0;
        this.shieldBlockTicks = 0;
        this.bowDrawTicks = 0;
        this.meleeWeapon = null;
        this.rangedWeapon = null;
    }

    public void initRangedCapability(ItemStack bowItem) {
        this.rangedWeapon = bowItem;
    }

    public boolean hasRangedCapability() {
        return rangedWeapon != null;
    }

    public void switchToRanged(org.bukkit.entity.LivingEntity entity) {
        if (rangedWeapon == null || entity == null || entity.getEquipment() == null) return;
        if (this.meleeWeapon == null) {
            this.meleeWeapon = entity.getEquipment().getItemInMainHand();
        }
        entity.getEquipment().setItemInMainHand(rangedWeapon);
        updateEquipment(rangedWeapon, entity.getEquipment().getItemInOffHand());
    }

    public void switchToMelee(org.bukkit.entity.LivingEntity entity) {
        if (meleeWeapon == null || entity == null || entity.getEquipment() == null) return;
        entity.getEquipment().setItemInMainHand(meleeWeapon);
        updateEquipment(meleeWeapon, entity.getEquipment().getItemInOffHand());
    }

    public void updateEquipment(ItemStack mainHand, ItemStack offHand) {
        if (mainHand == null || mainHand.getType() == Material.AIR) {
            this.weaponType = WeaponType.UNARMED;
        } else {
            String name = mainHand.getType().name();
            if (name.endsWith("_SWORD")) {
                this.weaponType = WeaponType.SWORD;
                this.meleeWeapon = mainHand;
            } else if (name.endsWith("_AXE")) {
                this.weaponType = WeaponType.AXE;
                this.meleeWeapon = mainHand;
            } else if (name.equals("BOW")) {
                this.weaponType = WeaponType.BOW;
                this.rangedWeapon = mainHand;
            } else if (name.equals("CROSSBOW")) {
                this.weaponType = WeaponType.CROSSBOW;
                this.rangedWeapon = mainHand;
            } else {
                this.weaponType = WeaponType.UNARMED;
            }
        }

        this.hasShield = offHand != null && offHand.getType() == Material.SHIELD;
    }

    public WeaponType getWeaponType() {
        return weaponType;
    }

    public boolean hasShield() {
        return hasShield;
    }

    public boolean isRanged() {
        return weaponType == WeaponType.BOW || weaponType == WeaponType.CROSSBOW;
    }

    public boolean canAttack() {
        return attackCooldown <= 0;
    }

    public void resetCooldown() {
        this.attackCooldown = weaponType.getCooldownTicks();
    }

    public void tickCooldowns() {
        if (attackCooldown > 0) attackCooldown--;
        if (shieldBlockTicks > 0) shieldBlockTicks--;
        if (bowDrawTicks > 0) bowDrawTicks--;
    }

    public int getAttackCooldown() {
        return attackCooldown;
    }

    public boolean isBlocking() {
        return shieldBlockTicks > 0;
    }

    public void startBlocking(int ticks) {
        this.shieldBlockTicks = ticks;
    }

    public int getBowDrawTicks() {
        return bowDrawTicks;
    }

    public void startBowDraw() {
        this.bowDrawTicks = weaponType.getCooldownTicks();
    }
}
