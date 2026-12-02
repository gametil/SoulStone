package com.roopkotha.soulstone.entities;

import com.destroystokyo.paper.SkinParts;
import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import org.bukkit.*;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.UUID;

/**
 * Spawns and manages genuine Player Humanoid Shadow Soldier entities.
 * Applies the transformed player shadow skin, renders full 3D player model layers
 * (hat, jacket, sleeves, pants), equips shadow weapons, and applies monarch glowing aura.
 */
public class ShadowModelManager {

    private final SoulStonePlugin plugin;

    public ShadowModelManager(SoulStonePlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Spawns an authentic Player-like humanoid Shadow Soldier displaying the exact
     * dynamically transformed skin of the fallen player.
     */
    public LivingEntity spawnPlayerShadowModel(Location spawnLocation, ExtractedSoul soulData, Player master) {
        World world = spawnLocation.getWorld();
        if (world == null) return null;

        LivingEntity entity = null;

        // 1. Primary: Native Player Humanoid Mannequin
        try {
            Mannequin mannequin = (Mannequin) world.spawnEntity(spawnLocation, EntityType.MANNEQUIN);
            mannequin.setCustomName("§5§l[" + soulData.getRank().name() + "] §d" + soulData.getVictimName());
            mannequin.setCustomNameVisible(true);
            mannequin.setRemoveWhenFarAway(false);
            mannequin.setPersistent(true);
            mannequin.setImmovable(false);
            mannequin.setInvulnerable(false);
            try { mannequin.setDescription(null); } catch (Throwable ignored) {}

            // Apply transformed player profile and textures
            applyTransformedSkinProfile(mannequin, soulData);

            // Enable all second/outer skin layers (hats, jacket, sleeves, pants, cape)
            SkinParts.Mutable skinParts = mannequin.getSkinParts();
            skinParts.setHatsEnabled(true);
            skinParts.setJacketEnabled(true);
            skinParts.setLeftSleeveEnabled(true);
            skinParts.setRightSleeveEnabled(true);
            skinParts.setLeftPantsEnabled(true);
            skinParts.setRightPantsEnabled(true);
            skinParts.setCapeEnabled(true);
            mannequin.setSkinParts(skinParts);

            entity = mannequin;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to spawn native Mannequin entity (" + t.getMessage() + "), using fallback.");
            try {
                // Fallback biped living entity
                entity = (LivingEntity) world.spawnEntity(spawnLocation, EntityType.ZOMBIE);
                entity.setSilent(true);
                entity.setCustomName("§5§l[" + soulData.getRank().name() + "] §d" + soulData.getVictimName());
                entity.setCustomNameVisible(true);
                entity.setRemoveWhenFarAway(false);
                entity.setPersistent(true);

                // Equip transformed player head on fallback entity
                equipFallbackHead(entity, soulData);
            } catch (Throwable t2) {
                plugin.getLogger().severe("Failed to spawn fallback humanoid: " + t2.getMessage());
                return null;
            }
        }

        // Persistent data identifiers
        PersistentDataContainer container = entity.getPersistentDataContainer();
        container.set(new NamespacedKey(plugin, "soldier_victim_uuid"), PersistentDataType.STRING, soulData.getVictimUUID().toString());
        container.set(new NamespacedKey(plugin, "soldier_owner_uuid"), PersistentDataType.STRING, master.getUniqueId().toString());

        // Equip Shadow Weapons and Shield
        equipWeapons(entity, soulData);

        // Glowing Purple Aura (Solo Leveling Shadow Monarch aesthetic)
        setupPurpleGlow(entity);

        return entity;
    }

    /**
     * Applies the transformed shadow skin profile to the humanoid mannequin entity.
     */
    private void applyTransformedSkinProfile(Mannequin mannequin, ExtractedSoul soulData) {
        try {
            PlayerProfile profile = Bukkit.createProfile(soulData.getVictimUUID(), soulData.getVictimName());

            String texturePayload = soulData.getSkinTexture();
            if (texturePayload != null && !texturePayload.isEmpty()) {
                profile.setProperty(new ProfileProperty("textures", texturePayload, soulData.getSkinSignature()));
            }

            mannequin.setProfile(ResolvableProfile.resolvableProfile(profile));
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not apply profile to mannequin: " + t.getMessage());
        }
    }

    /**
     * Updates an active humanoid model's skin in-place with newly signed Mojang textures
     * and ensures all 3D outer layers (hats, jacket, sleeves, pants, cape) remain active.
     */
    public void updateSoldierSkin(LivingEntity entity, ExtractedSoul soulData) {
        if (entity == null || !entity.isValid() || soulData == null) return;
        if (entity instanceof Mannequin) {
            Mannequin mannequin = (Mannequin) entity;
            applyTransformedSkinProfile(mannequin, soulData);
            SkinParts.Mutable skinParts = mannequin.getSkinParts();
            skinParts.setHatsEnabled(true);
            skinParts.setJacketEnabled(true);
            skinParts.setLeftSleeveEnabled(true);
            skinParts.setRightSleeveEnabled(true);
            skinParts.setLeftPantsEnabled(true);
            skinParts.setRightPantsEnabled(true);
            skinParts.setCapeEnabled(true);
            mannequin.setSkinParts(skinParts);
        } else {
            equipFallbackHead(entity, soulData);
        }
    }

    /**
     * Equips weapons and off-hand shield according to soldier rank.
     * Leaves torso and leg skin visible so the player's recognizable transformed clothing is seen!
     */
    public void equipWeapons(LivingEntity entity, ExtractedSoul soulData) {
        EntityEquipment eq = entity.getEquipment();
        if (eq == null) return;

        // 1. Mainhand Weapon
        ItemStack weapon;
        if (soulData.getRank().getTier() >= 4) {
            weapon = new ItemStack(Material.NETHERITE_SWORD);
            ItemMeta wm = weapon.getItemMeta();
            if (wm != null) {
                wm.setDisplayName("§5§lMonarch's Shadow Blade");
                wm.addEnchant(Enchantment.SHARPNESS, 3, true);
                wm.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                weapon.setItemMeta(wm);
            }
        } else if (soulData.getRank().getTier() == 3) {
            weapon = new ItemStack(Material.NETHERITE_AXE);
            ItemMeta wm = weapon.getItemMeta();
            if (wm != null) {
                wm.setDisplayName("§5§lShadow Battleaxe");
                wm.addEnchant(Enchantment.SHARPNESS, 2, true);
                wm.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                weapon.setItemMeta(wm);
            }
        } else {
            weapon = new ItemStack(Material.DIAMOND_SWORD);
            ItemMeta wm = weapon.getItemMeta();
            if (wm != null) {
                wm.setDisplayName("§5§lShadow Soldier Sword");
                wm.addEnchant(Enchantment.SHARPNESS, 1, true);
                wm.addItemFlags(ItemFlag.HIDE_ENCHANTS);
                weapon.setItemMeta(wm);
            }
        }
        eq.setItemInMainHand(weapon);
        if (entity instanceof org.bukkit.entity.Mob) {
            try {
                eq.setItemInMainHandDropChance(0.0f);
            } catch (Throwable ignored) {}
        }

        // 2. Offhand Shield
        ItemStack shield = new ItemStack(Material.SHIELD);
        ItemMeta sm = shield.getItemMeta();
        if (sm != null) {
            sm.setDisplayName("§5§lShadow Aegis");
            shield.setItemMeta(sm);
        }
        eq.setItemInOffHand(shield);
        if (entity instanceof org.bukkit.entity.Mob) {
            try {
                eq.setItemInOffHandDropChance(0.0f);
            } catch (Throwable ignored) {}
        }
    }

    public ItemStack createShadowBow(ExtractedSoul soulData) {
        ItemStack bow = new ItemStack(soulData.getRank().getTier() >= 5 ? Material.CROSSBOW : Material.BOW);
        ItemMeta bm = bow.getItemMeta();
        if (bm != null) {
            bm.setDisplayName(soulData.getRank().getTier() >= 5 ? "§5§lMonarch's Shadow Crossbow" : "§5§lShadow Archer Bow");
            bm.addEnchant(Enchantment.POWER, Math.min(5, soulData.getRank().getTier()), true);
            bm.addItemFlags(ItemFlag.HIDE_ENCHANTS);
            bow.setItemMeta(bm);
        }
        return bow;
    }

    private void equipFallbackHead(LivingEntity entity, ExtractedSoul soulData) {
        EntityEquipment eq = entity.getEquipment();
        if (eq == null) return;

        ItemStack skull = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta skullMeta = (SkullMeta) skull.getItemMeta();
        if (skullMeta != null) {
            PlayerProfile profile = Bukkit.createProfile(soulData.getVictimUUID(), soulData.getVictimName());
            if (soulData.getSkinTexture() != null && !soulData.getSkinTexture().isEmpty()) {
                profile.setProperty(new ProfileProperty("textures", soulData.getSkinTexture(), soulData.getSkinSignature()));
            }
            skullMeta.setPlayerProfile(profile);
            skullMeta.setDisplayName("§5§l" + soulData.getVictimName() + "'s Shadow Visage");
            skull.setItemMeta(skullMeta);
        }
        eq.setHelmet(skull);
        if (entity instanceof org.bukkit.entity.Mob) {
            try {
                eq.setHelmetDropChance(0.0f);
            } catch (Throwable ignored) {}
        }
    }

    public void setupPurpleGlow(LivingEntity entity) {
        if (!plugin.getConfig().getBoolean("effects.enable_glowing_purple", true)) return;

        Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
        Team team = scoreboard.getTeam("shadow_army");
        if (team == null) {
            team = scoreboard.registerNewTeam("shadow_army");
            team.setColor(ChatColor.DARK_PURPLE);
            team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
        }
        team.addEntry(entity.getUniqueId().toString());
        entity.setGlowing(true);
    }
}
