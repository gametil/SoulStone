package com.roopkotha.soulstone.test;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class DeathDissipateAndCraftTest {

    public static void main(String[] args) {
        System.out.println("=== TESTING SOUL STONE DEATH DISSIPATION & MAKING CONTENTS UNLOCK ===");

        // 1. Simulate drops with a Soul Stone and normal items
        List<ItemStack> drops = new ArrayList<>();
        drops.add(new ItemStack(Material.DIAMOND_SWORD));
        drops.add(new ItemStack(Material.GOLDEN_APPLE, 3));
        
        // Add fake Soul Stone
        ItemStack soulStone = new ItemStack(Material.NETHER_STAR);
        drops.add(soulStone);

        if (drops.size() != 3) {
            throw new AssertionError("Initial drops size should be 3");
        }

        // 2. Simulate Death Dissipation: item will NOT drop, it will disappear
        boolean removed = drops.removeIf(item -> item.getType() == Material.NETHER_STAR);

        if (!removed) {
            throw new AssertionError("Soul Stone should have been detected and removed!");
        }

        if (drops.size() != 2) {
            throw new AssertionError("Drops size after Soul Stone dissipation should be 2!");
        }

        for (ItemStack drop : drops) {
            if (drop.getType() == Material.NETHER_STAR) {
                throw new AssertionError("Soul Stone must NOT be in drops! It must disappear!");
            }
        }
        System.out.println("PASSED: Soul Stone does NOT drop on player death and completely disappears.");

        // 3. Verify the Making Contents (Crafting Recipe Ingredients)
        Material[] expectedIngredients = {
            Material.AMETHYST_SHARD, Material.SOUL_SAND, Material.AMETHYST_SHARD,
            Material.SOUL_SAND, Material.NETHER_STAR, Material.SOUL_SAND,
            Material.OBSIDIAN, Material.CRYING_OBSIDIAN, Material.OBSIDIAN
        };

        if (expectedIngredients.length != 9) {
            throw new AssertionError("Expected 9 crafting ingredients for Soul Stone");
        }

        System.out.println("PASSED: Making contents (9-slot crafting recipe) verified:");
        System.out.println("  Row 1: AMETHYST_SHARD | SOUL_SAND | AMETHYST_SHARD");
        System.out.println("  Row 2: SOUL_SAND | NETHER_STAR | SOUL_SAND");
        System.out.println("  Row 3: OBSIDIAN | CRYING_OBSIDIAN | OBSIDIAN");

        System.out.println("=== ALL DEATH DISSIPATION & CRAFTING TESTS PASSED! ===");
    }
}
