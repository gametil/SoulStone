package com.roopkotha.soulstone;

import com.roopkotha.soulstone.commands.AriseCommand;
import com.roopkotha.soulstone.commands.SoulStoneCommand;
import com.roopkotha.soulstone.database.SoulDatabaseManager;
import com.roopkotha.soulstone.effects.EffectManager;
import com.roopkotha.soulstone.entities.ShadowModelManager;
import com.roopkotha.soulstone.entities.ShadowSoldierManager;
import com.roopkotha.soulstone.gui.SoulArmyGUI;
import com.roopkotha.soulstone.items.SoulStoneItem;
import com.roopkotha.soulstone.listeners.CombatListener;
import com.roopkotha.soulstone.listeners.ExtractionListener;
import com.roopkotha.soulstone.listeners.SoulStoneInteractionListener;
import com.roopkotha.soulstone.resourcepack.ResourcePackManager;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

public final class SoulStonePlugin extends JavaPlugin {

    private static SoulStonePlugin instance;

    private SoulDatabaseManager databaseManager;
    private com.roopkotha.soulstone.database.SoulStoneOwnershipManager ownershipManager;
    private com.roopkotha.soulstone.database.FriendManager friendManager;
    private SoulStoneItem soulStoneItem;
    private EffectManager effectManager;
    private ShadowModelManager modelManager;
    private com.roopkotha.soulstone.skin.ShadowSkinManager skinManager;
    private ShadowSoldierManager soldierManager;
    private com.roopkotha.soulstone.entities.ShadowCraftTrialManager craftTrialManager;
    private SoulArmyGUI armyGUI;
    private com.roopkotha.soulstone.gui.SoulStoneRecipeGUI recipeGUI;
    private ResourcePackManager resourcePackManager;

    @Override
    public void onEnable() {
        instance = this;

        // 1. Config
        saveDefaultConfig();

        // 2. Managers
        this.databaseManager = new SoulDatabaseManager(this);
        this.ownershipManager = new com.roopkotha.soulstone.database.SoulStoneOwnershipManager(this);
        this.friendManager = new com.roopkotha.soulstone.database.FriendManager(this);
        this.soulStoneItem = new SoulStoneItem(this);
        this.effectManager = new EffectManager(this);
        this.modelManager = new ShadowModelManager(this);
        this.skinManager = new com.roopkotha.soulstone.skin.ShadowSkinManager(this);
        this.soldierManager = new ShadowSoldierManager(this);
        this.craftTrialManager = new com.roopkotha.soulstone.entities.ShadowCraftTrialManager(this);
        this.armyGUI = new SoulArmyGUI(this);
        this.recipeGUI = new com.roopkotha.soulstone.gui.SoulStoneRecipeGUI(this);
        this.resourcePackManager = new ResourcePackManager(this);

        // 2b. Register Authentic Crafting Recipe
        this.soulStoneItem.registerRecipe();

        // 3. Register Listeners
        PluginManager pm = getServer().getPluginManager();
        pm.registerEvents(new ExtractionListener(this), this);
        pm.registerEvents(new com.roopkotha.soulstone.listeners.SoulStoneProtectionListener(this), this);
        pm.registerEvents(new SoulStoneInteractionListener(this), this);
        pm.registerEvents(new CombatListener(this), this);
        pm.registerEvents(new com.roopkotha.soulstone.listeners.SoulStoneCraftListener(this), this);
        pm.registerEvents(this.armyGUI, this);
        pm.registerEvents(this.recipeGUI, this);
        pm.registerEvents(this.resourcePackManager, this);

        // 4. Register Commands
        SoulStoneCommand ssCmd = new SoulStoneCommand(this);
        if (getCommand("soulstone") != null) {
            getCommand("soulstone").setExecutor(ssCmd);
            getCommand("soulstone").setTabCompleter(ssCmd);
        }

        AriseCommand ariseCmd = new AriseCommand(this);
        if (getCommand("arise") != null) {
            getCommand("arise").setExecutor(ariseCmd);
            getCommand("arise").setTabCompleter(ariseCmd);
        }

        // 5. Ambient Holding Aura Task (Every 10 ticks / 0.5s)
        getServer().getScheduler().runTaskTimer(this, () -> {
            boolean holdingFx = getConfig().getBoolean("items.soul_stone.enable_holding_effects", true);
            if (!holdingFx) return;

            for (org.bukkit.entity.Player player : getServer().getOnlinePlayers()) {
                if (soulStoneItem.isSoulStone(player.getInventory().getItemInMainHand()) ||
                    soulStoneItem.isSoulStone(player.getInventory().getItemInOffHand())) {
                    effectManager.playHoldingAura(player);
                }
            }
        }, 10L, 10L);

        // 6. Rogue Ground Entity Purge Task (Every 60 ticks / 3s)
        // Ensures no unauthorized Soul Stone item entity can persist on the ground, while preserving legitimate trial drops
        getServer().getScheduler().runTaskTimer(this, () -> {
            for (org.bukkit.World world : getServer().getWorlds()) {
                for (org.bukkit.entity.Entity entity : world.getEntitiesByClass(org.bukkit.entity.Item.class)) {
                    org.bukkit.entity.Item item = (org.bukkit.entity.Item) entity;
                    if (item.getItemStack() != null && soulStoneItem.isSoulStone(item.getItemStack())) {
                        if (craftTrialManager != null && item.getPersistentDataContainer().has(craftTrialManager.getLegitimateDropKey(), org.bukkit.persistence.PersistentDataType.BYTE)) {
                            continue; // Preserve legitimate trial drops from the Shadow Guardian defeat
                        }
                        item.remove();
                    }
                }
            }
        }, 60L, 60L);

        // 7. Authoritative Anti-Duplication Integrity Enforcement (Every 40 ticks / 2s)
        // Purges unauthorized stones from non-owners and enforces maximum of 1 stone globally
        getServer().getScheduler().runTaskTimer(this, () -> {
            if (ownershipManager != null) {
                for (org.bukkit.entity.Player player : getServer().getOnlinePlayers()) {
                    ownershipManager.enforcePlayerIntegrity(player);
                }
            }
        }, 40L, 40L);

        getLogger().info("==========================================");
        getLogger().info("  SOUL STONE — SHADOW MONARCH SYSTEM");
        getLogger().info("  Realistic Player Model & Movement AI: ON");
        getLogger().info("  Unique Soul Tracking & Anti-Duplicate: ON");
        getLogger().info("  Version 1.0.0 for Paper 1.21.x Enabled!");
        getLogger().info("==========================================");
    }

    @Override
    public void onDisable() {
        getLogger().info("Shutting down Soul Stone system...");

        // Despawn and safely recall all active soldiers to shadow realm
        if (soldierManager != null) {
            soldierManager.shutdownAll();
        }

        if (craftTrialManager != null) {
            craftTrialManager.cleanupAll();
        }

        // Save unique soul registry
        if (databaseManager != null) {
            databaseManager.saveDatabase();
        }

        // Save authoritative ownership registry
        if (ownershipManager != null) {
            ownershipManager.save();
        }

        // Shutdown internal resource pack HTTP server
        if (resourcePackManager != null) {
            resourcePackManager.shutdown();
        }

        getLogger().info("Soul Stone system safely disabled.");
    }

    public static SoulStonePlugin getInstance() {
        return instance;
    }

    public SoulDatabaseManager getDatabaseManager() {
        return databaseManager;
    }

    public com.roopkotha.soulstone.database.SoulStoneOwnershipManager getOwnershipManager() {
        return ownershipManager;
    }

    public com.roopkotha.soulstone.database.FriendManager getFriendManager() {
        return friendManager;
    }

    public SoulStoneItem getSoulStoneItem() {
        return soulStoneItem;
    }

    public EffectManager getEffectManager() {
        return effectManager;
    }

    public ShadowModelManager getModelManager() {
        return modelManager;
    }

    public com.roopkotha.soulstone.skin.ShadowSkinManager getSkinManager() {
        return skinManager;
    }

    public ShadowSoldierManager getSoldierManager() {
        return soldierManager;
    }

    public com.roopkotha.soulstone.entities.ShadowCraftTrialManager getCraftTrialManager() {
        return craftTrialManager;
    }

    public SoulArmyGUI getArmyGUI() {
        return armyGUI;
    }

    public com.roopkotha.soulstone.gui.SoulStoneRecipeGUI getRecipeGUI() {
        return recipeGUI;
    }

    public ResourcePackManager getResourcePackManager() {
        return resourcePackManager;
    }
}
