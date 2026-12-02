package com.roopkotha.soulstone.listeners;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.entities.ShadowSoldier;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;

import java.util.List;

public class SoulStoneInteractionListener implements Listener {

    private final SoulStonePlugin plugin;
    private final java.util.Map<java.util.UUID, Long> lastInteract = new java.util.concurrent.ConcurrentHashMap<>();

    public SoulStoneInteractionListener(SoulStonePlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerQuit(org.bukkit.event.player.PlayerQuitEvent event) {
        lastInteract.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        try {
            handlePlayerInteract(event);
        } catch (Throwable t) {
            plugin.getLogger().severe("Error in PlayerInteractEvent: " + t.getMessage());
            t.printStackTrace();
        }
    }

    private void handlePlayerInteract(PlayerInteractEvent event) {
        // Prevent firing twice for main hand and off hand
        if (event.getHand() != EquipmentSlot.HAND) return;

        ItemStack item = event.getItem();
        if (!plugin.getSoulStoneItem().isSoulStone(item)) return;

        Player player = event.getPlayer();

        // Authoritative Server-Side Ownership Check:
        if (!plugin.getOwnershipManager().isOwner(player)) {
            event.setCancelled(true);
            player.sendMessage("§c§l[SOUL STONE] §cYou are not the registered owner of this Soul Stone!");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.6f);
            plugin.getOwnershipManager().enforcePlayerIntegrity(player);
            return;
        }

        Action action = event.getAction();

        // 350ms debounce to prevent rapid spam
        long now = System.currentTimeMillis();
        Long lastTime = lastInteract.get(player.getUniqueId());
        if (lastTime != null && (now - lastTime) < 350L) {
            event.setCancelled(true);
            return;
        }
        lastInteract.put(player.getUniqueId(), now);

        if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            event.setCancelled(true);

            if (player.isSneaking()) {
                // Sneak + Right-Click: Quick Summon All
                plugin.getSoldierManager().summonAll(player);
            } else {
                // Right-Click: Open Soul Army Management GUI
                plugin.getArmyGUI().openGUI(player);
            }
        } else if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            event.setCancelled(true);

            if (player.isSneaking()) {
                // Sneak + Left-Click: Dismiss All
                plugin.getSoldierManager().dismissAll(player);
            } else {
                // Left-Click: Command Attack via Raytrace
                commandAttackTarget(player);
            }
        }
    }

    /**
     * Commands all active shadow soldiers to focus attack on the entity in crosshairs.
     */
    private void commandAttackTarget(Player player) {
        RayTraceResult result = player.getWorld().rayTraceEntities(
                player.getEyeLocation(),
                player.getLocation().getDirection(),
                30.0,
                0.8,
                e -> e instanceof LivingEntity && !e.getUniqueId().equals(player.getUniqueId())
        );

        List<ShadowSoldier> soldiers = plugin.getSoldierManager().getActiveSoldiersForMaster(player.getUniqueId());

        if (soldiers.isEmpty()) {
            player.sendMessage("§e§l[SOUL STONE] §7You have no active soldiers summoned. Right-click with the Soul Stone to summon them!");
            return;
        }

        if (result != null && result.getHitEntity() instanceof LivingEntity) {
            LivingEntity target = (LivingEntity) result.getHitEntity();

            // Registered ally: Bot will NEVER attack them until alliance is manually broken
            if (target instanceof Player && plugin.getFriendManager().isFriend(player.getUniqueId(), target.getUniqueId())) {
                player.sendMessage("§e§l[FRIENDLY ALLY] §f" + target.getName() + " §7is your ally! The bot will never attack them.");
                player.sendMessage("§7To break your alliance manually and declare war: §c/soulstone friend remove " + target.getName());
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.0f, 0.8f);
                return;
            }

            if (soldiers.get(0).getAI() != null && soldiers.get(0).getAI().isFriendly(target)) {
                player.sendMessage("§c§l[SOUL STONE] §7You cannot command soldiers to attack friendly shadow allies.");
                return;
            }

            int count = 0;
            for (ShadowSoldier soldier : soldiers) {
                if (soldier.getAI() != null) {
                    soldier.getAI().setStandDown(false);
                }
                soldier.setCommandedTarget(target);
                count++;
            }

            player.sendMessage("§5§l[SOUL STONE] §dCommanded §e" + count + " §dshadow soldier(s) to attack §f" + target.getName() + "§d!");
            player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.7f, 1.4f);
        } else {
            player.sendMessage("§8[Soul Stone] §7Point your crosshair at an enemy and Left-Click with the Soul Stone to command your army to attack!");
        }
    }

    /**
     * Melee attack with Soul Stone: Command active soldiers to focus attack on hit entity.
     */
    @EventHandler
    public void onTargetCommand(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)) return;
        if (!(event.getEntity() instanceof LivingEntity)) return;

        Player player = (Player) event.getDamager();
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!plugin.getSoulStoneItem().isSoulStone(held)) return;

        if (!plugin.getOwnershipManager().isOwner(player)) {
            plugin.getOwnershipManager().enforcePlayerIntegrity(player);
            return;
        }

        LivingEntity target = (LivingEntity) event.getEntity();

        // If striking a registered ally with Soul Stone, sparring hit connects, but soldiers will NOT attack
        if (target instanceof Player && plugin.getFriendManager().isFriend(player.getUniqueId(), target.getUniqueId())) {
            return;
        }

        List<ShadowSoldier> soldiers = plugin.getSoldierManager().getActiveSoldiersForMaster(player.getUniqueId());

        int commanded = 0;
        for (ShadowSoldier soldier : soldiers) {
            if (soldier.getAI() != null) {
                soldier.getAI().setStandDown(false);
            }
            soldier.setCommandedTarget(target);
            commanded++;
        }

        if (commanded > 0) {
            player.sendMessage("§5§l[SOUL STONE] §dCommanded " + commanded + " shadow soldier(s) to strike §f" + target.getName() + "§d!");
            player.playSound(player.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.7f, 1.4f);
        }
    }
}
