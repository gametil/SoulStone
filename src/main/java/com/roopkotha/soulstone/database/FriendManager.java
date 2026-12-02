package com.roopkotha.soulstone.database;

import com.roopkotha.soulstone.SoulStonePlugin;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages friendly players / allies for each Shadow Monarch.
 * Shadow soldiers will never harm friends on this list.
 * Supports manual addition/removal and automated betrayal detection.
 */
public class FriendManager {

    private final SoulStonePlugin plugin;
    private final File friendsFile;
    private YamlConfiguration friendsConfig;

    // masterUUID -> Map<friendUUID, friendName>
    private final Map<UUID, Map<UUID, String>> friendsMap = new ConcurrentHashMap<>();

    public FriendManager(SoulStonePlugin plugin) {
        this.plugin = plugin;
        this.friendsFile = new File(plugin.getDataFolder(), "friends.yml");
        loadFriends();
    }

    public synchronized void loadFriends() {
        friendsMap.clear();
        if (!friendsFile.exists()) {
            friendsFile.getParentFile().mkdirs();
            try {
                friendsFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().severe("Failed to create friends.yml: " + e.getMessage());
            }
        }

        friendsConfig = YamlConfiguration.loadConfiguration(friendsFile);
        ConfigurationSection section = friendsConfig.getConfigurationSection("allies");
        if (section != null) {
            for (String masterKey : section.getKeys(false)) {
                try {
                    UUID masterUUID = UUID.fromString(masterKey);
                    ConfigurationSection friendSec = section.getConfigurationSection(masterKey);
                    if (friendSec != null) {
                        Map<UUID, String> map = new ConcurrentHashMap<>();
                        for (String fKey : friendSec.getKeys(false)) {
                            try {
                                UUID fUUID = UUID.fromString(fKey);
                                String fName = friendSec.getString(fKey + ".name", "Unknown");
                                map.put(fUUID, fName);
                            } catch (Exception ignored) {}
                        }
                        friendsMap.put(masterUUID, map);
                    }
                } catch (Exception ignored) {}
            }
        }
        plugin.getLogger().info("Loaded friendly allies for " + friendsMap.size() + " monarch(s).");
    }

    public synchronized void saveFriends() {
        if (friendsConfig == null) {
            friendsConfig = new YamlConfiguration();
        }
        friendsConfig.set("allies", null);
        ConfigurationSection root = friendsConfig.createSection("allies");

        for (Map.Entry<UUID, Map<UUID, String>> entry : friendsMap.entrySet()) {
            String mKey = entry.getKey().toString();
            ConfigurationSection mSec = root.createSection(mKey);
            for (Map.Entry<UUID, String> fEntry : entry.getValue().entrySet()) {
                mSec.set(fEntry.getKey().toString() + ".name", fEntry.getValue());
                mSec.set(fEntry.getKey().toString() + ".timestamp", System.currentTimeMillis());
            }
        }

        try {
            friendsConfig.save(friendsFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save friends.yml: " + e.getMessage());
        }
    }

    /**
     * Checks if target is a friend/ally of the master.
     * Masters are always friendly to themselves.
     */
    public boolean isFriend(UUID masterUUID, UUID targetUUID) {
        if (masterUUID == null || targetUUID == null) return false;
        if (masterUUID.equals(targetUUID)) return true;

        Map<UUID, String> map = friendsMap.get(masterUUID);
        return map != null && map.containsKey(targetUUID);
    }

    /**
     * Manually adds a player to the friendly list.
     */
    public synchronized boolean addFriend(Player master, Player friend) {
        if (master == null || friend == null) return false;
        if (master.getUniqueId().equals(friend.getUniqueId())) {
            master.sendMessage("§c§l[FRIENDLY] §7You are already your own ruler.");
            return false;
        }

        Map<UUID, String> map = friendsMap.computeIfAbsent(master.getUniqueId(), k -> new ConcurrentHashMap<>());
        if (map.containsKey(friend.getUniqueId())) {
            master.sendMessage("§e§l[FRIENDLY] §f" + friend.getName() + " §7is already your ally.");
            return false;
        }

        map.put(friend.getUniqueId(), friend.getName());
        saveFriends();

        master.sendMessage("§a§l[FRIENDLY ALLY ADDED] §f" + friend.getName() + " §7is now your ally!");
        master.sendMessage("§7Your Shadow Army will §anever§7 harm them.");
        master.playSound(master.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);

        friend.sendMessage("§a§l[SOUL STONE] §7You were added as an ally of Shadow Monarch §e" + master.getName() + "§7!");
        friend.playSound(friend.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
        return true;
    }

    /**
     * Add friend by UUID & name (for offline players).
     */
    public synchronized boolean addFriendOffline(Player master, UUID friendUUID, String friendName) {
        if (master == null || friendUUID == null) return false;
        if (master.getUniqueId().equals(friendUUID)) return false;

        Map<UUID, String> map = friendsMap.computeIfAbsent(master.getUniqueId(), k -> new ConcurrentHashMap<>());
        map.put(friendUUID, friendName);
        saveFriends();

        master.sendMessage("§a§l[FRIENDLY ALLY ADDED] §f" + friendName + " §7is now your ally!");
        master.playSound(master.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
        return true;
    }

    /**
     * Manually removes a friend from the friendly list (Breaks the alliance and starts War!).
     */
    public synchronized boolean removeFriend(Player master, String friendName) {
        if (master == null || friendName == null) return false;
        Map<UUID, String> map = friendsMap.get(master.getUniqueId());
        if (map == null || map.isEmpty()) {
            master.sendMessage("§e§l[FRIENDLY] §7You have no allies on your friendly list.");
            return false;
        }

        UUID targetUUID = null;
        for (Map.Entry<UUID, String> entry : map.entrySet()) {
            if (entry.getValue().equalsIgnoreCase(friendName)) {
                targetUUID = entry.getKey();
                break;
            }
        }

        if (targetUUID == null) {
            master.sendMessage("§c§l[FRIENDLY] §7Player §f" + friendName + " §7is not in your friendly list.");
            return false;
        }

        map.remove(targetUUID);

        // Also remove reverse alliance if exists
        Map<UUID, String> revMap = friendsMap.get(targetUUID);
        if (revMap != null) {
            revMap.remove(master.getUniqueId());
        }

        saveFriends();

        // Screen title & war declaration on Master
        master.sendTitle("§4§l✦ ALLIANCE BROKEN ✦", "§cWar has started with " + friendName + "!", 8, 45, 12);
        master.sendMessage("§4§l━━━━━━━━━ [ ALLIANCE BROKEN ] ━━━━━━━━━");
        master.sendMessage("§cYour alliance with §e" + friendName + " §cwas manually broken!");
        master.sendMessage("§4§lWAR HAS STARTED! §7Your Shadow Army is now authorized to attack and kill them!");
        master.sendMessage("§4§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        master.playSound(master.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 1.0f, 0.6f);
        master.playSound(master.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.9f, 0.7f);

        Player online = Bukkit.getPlayer(targetUUID);
        if (online != null) {
            online.sendTitle("§4§l✦ ALLIANCE BROKEN ✦", "§c" + master.getName() + " broke the alliance! War has started!", 8, 45, 12);
            online.sendMessage("§4§l━━━━━━━━━ [ ALLIANCE BROKEN ] ━━━━━━━━━");
            online.sendMessage("§cYour alliance with Shadow Monarch §e" + master.getName() + " §cwas broken!");
            online.sendMessage("§4§lWAR HAS STARTED! §cThe Shadow Army will now attack you!");
            online.sendMessage("§4§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
            online.playSound(online.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 1.0f, 0.6f);
            online.playSound(online.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.9f, 0.7f);

            // Awaken soldiers and immediately target ex-friend
            List<com.roopkotha.soulstone.entities.ShadowSoldier> soldiers = plugin.getSoldierManager().getActiveSoldiersForMaster(master.getUniqueId());
            for (com.roopkotha.soulstone.entities.ShadowSoldier soldier : soldiers) {
                if (soldier.getAI() != null) {
                    soldier.getAI().setStandDown(false);
                    soldier.setCommandedTarget(online);
                }
            }
        }
        return true;
    }

    /**
     * When the Monarch strikes an ally, the alliance is broken and war begins!
     */
    public synchronized boolean handleAllianceBreakByMaster(Player master, Player exFriend) {
        if (master == null || exFriend == null) return false;

        boolean removed = false;
        Map<UUID, String> masterFriends = friendsMap.get(master.getUniqueId());
        if (masterFriends != null && masterFriends.remove(exFriend.getUniqueId()) != null) {
            removed = true;
        }

        Map<UUID, String> friendFriends = friendsMap.get(exFriend.getUniqueId());
        if (friendFriends != null && friendFriends.remove(master.getUniqueId()) != null) {
            removed = true;
        }

        if (removed) {
            saveFriends();
        }

        master.sendTitle("§4§l✦ ALLIANCE BROKEN ✦", "§cWar has started with " + exFriend.getName() + "!", 8, 45, 12);
        master.sendMessage("§4§l━━━━━━━━━ [ ALLIANCE BROKEN ] ━━━━━━━━━");
        master.sendMessage("§cYour alliance with §e" + exFriend.getName() + " §cwas broken!");
        master.sendMessage("§4§lWAR HAS STARTED! §7Your Shadow Army is now attacking to kill them!");
        master.sendMessage("§4§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        master.playSound(master.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 1.0f, 0.6f);
        master.playSound(master.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.9f, 0.7f);

        exFriend.sendTitle("§4§l✦ ALLIANCE BROKEN ✦", "§c" + master.getName() + " declared war on you!", 8, 45, 12);
        exFriend.sendMessage("§4§l━━━━━━━━━ [ ALLIANCE BROKEN ] ━━━━━━━━━");
        exFriend.sendMessage("§cYour alliance with Shadow Monarch §e" + master.getName() + " §cwas broken!");
        exFriend.sendMessage("§4§lWAR HAS STARTED! §cThe Shadow Army is swarming to kill you!");
        exFriend.sendMessage("§4§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        exFriend.playSound(exFriend.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 1.0f, 0.6f);
        exFriend.playSound(exFriend.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.9f, 0.7f);

        return true;
    }

    /**
     * Automatic Betrayal Removal:
     * When an ally attacks the Monarch, the alliance is automatically broken,
     * removing them from the friendly list so the shadow army immediately attacks!
     */
    public synchronized boolean handleAutomaticBetrayal(Player master, Player traitor) {
        if (master == null || traitor == null) return false;

        boolean removed = false;
        Map<UUID, String> map = friendsMap.get(master.getUniqueId());
        if (map != null && map.remove(traitor.getUniqueId()) != null) {
            removed = true;
        }

        Map<UUID, String> traitorFriends = friendsMap.get(traitor.getUniqueId());
        if (traitorFriends != null && traitorFriends.remove(master.getUniqueId()) != null) {
            removed = true;
        }

        if (removed) {
            saveFriends();
        }

        master.sendTitle("§4§l✦ ALLIANCE BROKEN ✦", "§c" + traitor.getName() + " attacked you! War has started!", 8, 45, 12);
        master.sendMessage("§4§l━━━━━━━━━ [ ALLIANCE BROKEN ] ━━━━━━━━━");
        master.sendMessage("§cYour alliance with §e" + traitor.getName() + " §cwas broken!");
        master.sendMessage("§4§lWAR HAS STARTED! §7Your Shadow Army is now swarming to kill the traitor!");
        master.sendMessage("§4§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        master.playSound(master.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 1.0f, 0.6f);
        master.playSound(master.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.9f, 0.7f);

        traitor.sendTitle("§4§l✦ ALLIANCE BROKEN ✦", "§cYou attacked the Monarch! War has started!", 8, 45, 12);
        traitor.sendMessage("§4§l━━━━━━━━━ [ ALLIANCE BROKEN ] ━━━━━━━━━");
        traitor.sendMessage("§cYour alliance was broken! You attacked Shadow Monarch §e" + master.getName() + "§c!");
        traitor.sendMessage("§4§lWAR HAS STARTED! §cThe Shadow Army is swarming to kill you!");
        traitor.sendMessage("§4§l━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        traitor.playSound(traitor.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 1.0f, 0.6f);
        traitor.playSound(traitor.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.9f, 0.7f);

        return true;
    }

    public Map<UUID, String> getFriends(UUID masterUUID) {
        Map<UUID, String> map = friendsMap.get(masterUUID);
        if (map == null) return Collections.emptyMap();
        return Collections.unmodifiableMap(map);
    }
}
