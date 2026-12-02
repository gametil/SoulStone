package com.roopkotha.soulstone.entities;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.UUID;

/**
 * Lingering physical soul remnant of a defeated player.
 * Owners can right-click this remnant to extract the soul.
 */
public class SoulRemnant {

    private final SoulStonePlugin plugin;
    private final UUID victimUUID;
    private final String victimName;
    private final UUID killerUUID;
    private final Location location;
    private final long spawnTime;
    private final int durationSeconds;

    private ArmorStand primaryStand;
    private ArmorStand subStand;
    private BukkitTask particleTask;
    private boolean isExtracted = false;

    public SoulRemnant(SoulStonePlugin plugin, Player victim, Player killer, Location location, int durationSeconds) {
        this.plugin = plugin;
        this.victimUUID = victim.getUniqueId();
        this.victimName = victim.getName();
        this.killerUUID = killer.getUniqueId();
        this.location = location;
        this.spawnTime = System.currentTimeMillis();
        this.durationSeconds = durationSeconds;

        spawnVisualHologram();
        startParticleLoop();
    }

    private void spawnVisualHologram() {
        World world = location.getWorld();
        if (world == null) return;

        Location topLoc = location.clone().add(0, 0.4, 0);
        Location botLoc = location.clone().add(0, 0.1, 0);

        primaryStand = (ArmorStand) world.spawnEntity(topLoc, EntityType.ARMOR_STAND);
        primaryStand.setVisible(false);
        primaryStand.setGravity(false);
        primaryStand.setMarker(true);
        primaryStand.setCustomName("§5§l✦ DEFEATED SOUL: §d" + victimName + " §5✦");
        primaryStand.setCustomNameVisible(true);

        subStand = (ArmorStand) world.spawnEntity(botLoc, EntityType.ARMOR_STAND);
        subStand.setVisible(false);
        subStand.setGravity(false);
        subStand.setMarker(true);
        subStand.setCustomName("§8[Right-Click with Soul Stone to §5§lARISE§8]");
        subStand.setCustomNameVisible(true);
    }

    private void startParticleLoop() {
        particleTask = new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (isExtracted || (System.currentTimeMillis() - spawnTime) > (durationSeconds * 1000L)) {
                    cleanup();
                    cancel();
                    return;
                }

                World world = location.getWorld();
                if (world != null) {
                    world.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, location.clone().add(0, 0.2, 0), 2, 0.2, 0.3, 0.2, 0.01);
                    world.spawnParticle(Particle.PORTAL, location.clone().add(0, 0.4, 0), 3, 0.2, 0.2, 0.2, 0.05);
                }

                ticks += 5;
            }
        }.runTaskTimer(plugin, 0L, 5L);
    }

    public boolean isExpired() {
        return (System.currentTimeMillis() - spawnTime) > (durationSeconds * 1000L);
    }

    public void cleanup() {
        if (particleTask != null && !particleTask.isCancelled()) {
            particleTask.cancel();
        }
        if (primaryStand != null && primaryStand.isValid()) {
            primaryStand.remove();
        }
        if (subStand != null && subStand.isValid()) {
            subStand.remove();
        }
    }

    public UUID getVictimUUID() {
        return victimUUID;
    }

    public String getVictimName() {
        return victimName;
    }

    public UUID getKillerUUID() {
        return killerUUID;
    }

    public Location getLocation() {
        return location;
    }

    public boolean isExtracted() {
        return isExtracted;
    }

    public void setExtracted(boolean extracted) {
        isExtracted = extracted;
    }
}
