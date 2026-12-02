package com.roopkotha.soulstone.test;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import com.roopkotha.soulstone.database.ShadowRank;
import com.roopkotha.soulstone.database.ShadowSoldierStatus;
import com.roopkotha.soulstone.database.SoulDatabaseManager;
import com.roopkotha.soulstone.database.SoulStoneOwnershipManager;
import com.roopkotha.soulstone.entities.ShadowSoldier;
import com.roopkotha.soulstone.entities.ShadowSoldierManager;
import com.roopkotha.soulstone.entities.ai.ShadowSoldierAI;
import com.roopkotha.soulstone.items.SoulStoneItem;
import com.roopkotha.soulstone.listeners.ExtractionListener;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.PluginManager;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.*;
import java.util.logging.Logger;

/**
 * Comprehensive verification suite for Automatic Soul Release on Player Death (all 15 scenarios).
 */
public class AutomaticSoulReleaseTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean condition) {
        if (condition) {
            System.out.println("  [PASS] " + name);
            passed++;
        } else {
            System.err.println("  [FAIL] " + name);
            failed++;
        }
    }

    static class MockPlayerState {
        final UUID uuid = UUID.randomUUID();
        final String name;
        boolean online = true;
        boolean dead = false;
        final List<String> messages = new ArrayList<>();
        Location loc;

        MockPlayerState(String name, World w) {
            this.name = name;
            this.loc = new Location(w, 0, 64, 0);
        }
    }

    static class MockEntityState {
        final UUID uuid = UUID.randomUUID();
        boolean valid = true;
        boolean dead = false;
        boolean removed = false;
        Location loc;

        MockEntityState(World w) {
            this.loc = new Location(w, 2, 64, 0);
        }
    }

    private static final Map<UUID, Player> playerById = new HashMap<>();
    private static final List<Player> onlinePlayers = new ArrayList<>();

    private static Player mockPlayer(MockPlayerState st, PlayerInventory inv) {
        return (Player) Proxy.newProxyInstance(
                AutomaticSoulReleaseTest.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> st.uuid;
                    case "getName" -> st.name;
                    case "isOnline" -> st.online;
                    case "isValid" -> st.online && !st.dead;
                    case "isDead" -> st.dead;
                    case "getLocation", "getEyeLocation" -> st.loc.clone();
                    case "getWorld" -> st.loc.getWorld();
                    case "sendMessage" -> {
                        if (args != null && args.length > 0 && args[0] instanceof String s) {
                            st.messages.add(s);
                        }
                        yield null;
                    }
                    case "getInventory" -> inv;
                    case "getKiller" -> null;
                    case "getLastDamageCause" -> null;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> st.uuid.hashCode();
                    case "toString" -> "MockPlayer(" + st.name + ")";
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static LivingEntity mockLivingEntity(MockEntityState st) {
        PersistentDataContainer pdc = (PersistentDataContainer) Proxy.newProxyInstance(
                AutomaticSoulReleaseTest.class.getClassLoader(),
                new Class<?>[]{PersistentDataContainer.class},
                (p, m, a) -> defaultReturn(m.getReturnType())
        );
        return (LivingEntity) Proxy.newProxyInstance(
                AutomaticSoulReleaseTest.class.getClassLoader(),
                new Class<?>[]{LivingEntity.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getUniqueId" -> st.uuid;
                    case "isValid" -> st.valid && !st.removed;
                    case "isDead" -> st.dead;
                    case "remove" -> {
                        st.removed = true;
                        st.valid = false;
                        yield null;
                    }
                    case "getLocation", "getEyeLocation" -> st.loc.clone();
                    case "getWorld" -> st.loc.getWorld();
                    case "getPersistentDataContainer" -> pdc;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> st.uuid.hashCode();
                    default -> defaultReturn(method.getReturnType());
                }
        );
    }

    private static Object defaultReturn(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == double.class) return 0.0;
        if (type == float.class) return 0.0f;
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        return null;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("======================================================================");
        System.out.println("  AUTOMATIC SOUL RELEASE TEST SUITE (15 SCENARIOS)");
        System.out.println("======================================================================");

        File tempDataFolder = Files.createTempDirectory("soulstone_release_test").toFile();
        tempDataFolder.deleteOnExit();

        World mockWorld = (World) Proxy.newProxyInstance(
                AutomaticSoulReleaseTest.class.getClassLoader(),
                new Class<?>[]{World.class},
                (proxy, method, a) -> switch (method.getName()) {
                    case "getName" -> "world";
                    case "getPlayers" -> onlinePlayers;
                    case "getEntities" -> Collections.emptyList();
                    case "equals" -> proxy == a[0];
                    case "hashCode" -> 101;
                    default -> defaultReturn(method.getReturnType());
                }
        );

        PluginManager pm = (PluginManager) Proxy.newProxyInstance(
                AutomaticSoulReleaseTest.class.getClassLoader(),
                new Class<?>[]{PluginManager.class},
                (p, m, a) -> defaultReturn(m.getReturnType())
        );

        Server mockServer = (Server) Proxy.newProxyInstance(
                AutomaticSoulReleaseTest.class.getClassLoader(),
                new Class<?>[]{Server.class},
                (proxy, method, a) -> switch (method.getName()) {
                    case "getPlayer" -> {
                        if (a != null && a.length == 1 && a[0] instanceof UUID u) {
                            Player p = playerById.get(u);
                            yield (p != null && p.isOnline()) ? p : null;
                        }
                        yield null;
                    }
                    case "getWorlds" -> List.of(mockWorld);
                    case "getOnlinePlayers" -> onlinePlayers;
                    case "getPluginManager" -> pm;
                    case "getLogger" -> Logger.getLogger("AutomaticSoulReleaseTest");
                    case "getScoreboardManager" -> null;
                    default -> defaultReturn(method.getReturnType());
                }
        );

        Field serverField = Bukkit.class.getDeclaredField("server");
        serverField.setAccessible(true);
        serverField.set(null, mockServer);

        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("army.max_capacity", 50);

        // Allocate SoulStonePlugin without running JavaPlugin constructor
        sun.misc.Unsafe unsafe;
        Field fUnsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        fUnsafe.setAccessible(true);
        unsafe = (sun.misc.Unsafe) fUnsafe.get(null);

        SoulStonePlugin plugin = (SoulStonePlugin) unsafe.allocateInstance(SoulStonePlugin.class);

        // Set JavaPlugin fields via reflection
        Class<?> jp = plugin.getClass().getSuperclass();
        Field fData = jp.getDeclaredField("dataFolder");
        fData.setAccessible(true);
        fData.set(plugin, tempDataFolder);

        Field fLogger = jp.getDeclaredField("logger");
        fLogger.setAccessible(true);
        fLogger.set(plugin, Logger.getLogger("SoulStoneTest"));

        Field fConfig = jp.getDeclaredField("newConfig");
        fConfig.setAccessible(true);
        fConfig.set(plugin, cfg);

        Field fServer = jp.getDeclaredField("server");
        fServer.setAccessible(true);
        fServer.set(plugin, mockServer);

        Field fDesc = jp.getDeclaredField("description");
        fDesc.setAccessible(true);
        org.bukkit.plugin.PluginDescriptionFile desc = new org.bukkit.plugin.PluginDescriptionFile("SoulStone", "1.0.0", "com.roopkotha.soulstone.SoulStonePlugin");
        fDesc.set(plugin, desc);
        try {
            Field fMeta = jp.getDeclaredField("pluginMeta");
            fMeta.setAccessible(true);
            fMeta.set(plugin, desc);
        } catch (NoSuchFieldException ignored) {}

        SoulDatabaseManager db = new SoulDatabaseManager(plugin);
        Field fDb = SoulStonePlugin.class.getDeclaredField("databaseManager");
        fDb.setAccessible(true);
        fDb.set(plugin, db);

        SoulStoneItem stoneItem = (SoulStoneItem) unsafe.allocateInstance(SoulStoneItem.class);
        Field fStone = SoulStonePlugin.class.getDeclaredField("soulStoneItem");
        fStone.setAccessible(true);
        fStone.set(plugin, stoneItem);

        SoulStoneOwnershipManager ownMgr = new SoulStoneOwnershipManager(plugin);
        Field fOwn = SoulStonePlugin.class.getDeclaredField("ownershipManager");
        fOwn.setAccessible(true);
        fOwn.set(plugin, ownMgr);

        ShadowSoldierManager soldierMgr = (ShadowSoldierManager) unsafe.allocateInstance(ShadowSoldierManager.class);
        Field fSmPlugin = ShadowSoldierManager.class.getDeclaredField("plugin");
        fSmPlugin.setAccessible(true);
        fSmPlugin.set(soldierMgr, plugin);

        Field fByEnt = ShadowSoldierManager.class.getDeclaredField("activeSoldiersByEntity");
        fByEnt.setAccessible(true);
        fByEnt.set(soldierMgr, new java.util.concurrent.ConcurrentHashMap<>());

        Field fByVic = ShadowSoldierManager.class.getDeclaredField("activeSoldiersByVictim");
        fByVic.setAccessible(true);
        fByVic.set(soldierMgr, new java.util.concurrent.ConcurrentHashMap<>());

        Field fRem = ShadowSoldierManager.class.getDeclaredField("activeRemnants");
        fRem.setAccessible(true);
        fRem.set(soldierMgr, new java.util.concurrent.ConcurrentHashMap<>());

        Field fSm = SoulStonePlugin.class.getDeclaredField("soldierManager");
        fSm.setAccessible(true);
        fSm.set(plugin, soldierMgr);

        PlayerInventory emptyInv = (PlayerInventory) Proxy.newProxyInstance(
                AutomaticSoulReleaseTest.class.getClassLoader(),
                new Class<?>[]{PlayerInventory.class},
                (p, m, a) -> {
                    if (m.getName().equals("getContents")) return new ItemStack[0];
                    if (m.getName().equals("getSize")) return 36;
                    return defaultReturn(m.getReturnType());
                }
        );

        // Players: Owner A, Victims B, C, D, E
        MockPlayerState stA = new MockPlayerState("OwnerA", mockWorld);
        MockPlayerState stB = new MockPlayerState("VictimB", mockWorld);
        MockPlayerState stC = new MockPlayerState("VictimC", mockWorld);
        MockPlayerState stD = new MockPlayerState("VictimD", mockWorld);
        MockPlayerState stE = new MockPlayerState("VictimE", mockWorld);

        Player pA = mockPlayer(stA, emptyInv);
        Player pB = mockPlayer(stB, emptyInv);
        Player pC = mockPlayer(stC, emptyInv);
        Player pD = mockPlayer(stD, emptyInv);
        Player pE = mockPlayer(stE, emptyInv);

        for (Player p : List.of(pA, pB, pC, pD, pE)) {
            playerById.put(p.getUniqueId(), p);
            onlinePlayers.add(p);
        }

        // 1. Register B, C, D in Owner A's army (with distinct XP/ranks/stats)
        ExtractedSoul soulB = new ExtractedSoul(stB.uuid, stB.name, stA.uuid, stA.name,
                ShadowRank.ELITE_KNIGHT, 5, 45.0, 9.0, 0.30, System.currentTimeMillis());
        soulB.addExperience(120);
        ExtractedSoul soulC = new ExtractedSoul(stC.uuid, stC.name, stA.uuid, stA.name,
                ShadowRank.KNIGHT, 3, 35.0, 7.0, 0.28, System.currentTimeMillis());
        ExtractedSoul soulD = new ExtractedSoul(stD.uuid, stD.name, stA.uuid, stA.name,
                ShadowRank.SOLDIER, 2, 25.0, 5.0, 0.25, System.currentTimeMillis());

        db.registerSoulDirect(soulB);
        db.registerSoulDirect(soulC);
        db.registerSoulDirect(soulD);

        check("1. Owner A has 3 extracted souls (B, C, D)", db.getArmyForOwner(stA.uuid).size() == 3);

        // Simulate summoned active soldier for Victim C
        MockEntityState entCState = new MockEntityState(mockWorld);
        LivingEntity entC = mockLivingEntity(entCState);
        ShadowSoldier activeC = new ShadowSoldier(plugin, soulC, pA);
        Field fEnt = ShadowSoldier.class.getDeclaredField("entity");
        fEnt.setAccessible(true);
        fEnt.set(activeC, entC);
        ShadowSoldierAI aiC = new ShadowSoldierAI(plugin, entC, soulC, pA);
        Field fAi = ShadowSoldier.class.getDeclaredField("ai");
        fAi.setAccessible(true);
        fAi.set(activeC, aiC);
        soulC.setSummoned(true);
        soulC.setStatus(ShadowSoldierStatus.ATTACKING);
        soulC.setActiveEntityUUID(entCState.uuid);

        @SuppressWarnings("unchecked")
        Map<UUID, ShadowSoldier> byEnt = (Map<UUID, ShadowSoldier>) fByEnt.get(soldierMgr);
        @SuppressWarnings("unchecked")
        Map<UUID, ShadowSoldier> byVic = (Map<UUID, ShadowSoldier>) fByVic.get(soldierMgr);
        byEnt.put(entCState.uuid, activeC);
        byVic.put(stC.uuid, activeC);

        // 2 & 3 & 4 & 5 & 9 & 10 & 15. Victim C dies (e.g., environmental/void/mob death via ExtractionListener)
        ExtractionListener listener = new ExtractionListener(plugin);
        DamageSource mockDamageSource = (DamageSource) Proxy.newProxyInstance(
                AutomaticSoulReleaseTest.class.getClassLoader(),
                new Class<?>[]{DamageSource.class},
                (p, m, a) -> defaultReturn(m.getReturnType())
        );
        PlayerDeathEvent deathC = new PlayerDeathEvent(pC, mockDamageSource, new ArrayList<>(), 0, (Component) null, false);
        listener.onPlayerDeath(deathC);

        check("2-3. Victim C soul is automatically released (RELEASED, owner cleared)",
                soulC.isReleased() && soulC.getOwnerUUID() == null && !db.isSoulExtracted(stC.uuid));
        check("4. Online Victim C receives freedom notification",
                stC.messages.stream().anyMatch(m -> m.contains("Your soul has been freed")));
        check("5. Owner A loses Victim C and receives owner notification",
                db.getArmyForOwner(stA.uuid).size() == 2 &&
                stA.messages.stream().anyMatch(m -> m.contains("A bound soul has been freed")));
        check("8. Death event not cancelled (normal vanilla death/respawn preserved)", !deathC.isCancelled());
        check("9 & 15. Unrelated souls B and D remain in Owner A's army with stats intact",
                db.getArmyForOwner(stA.uuid).size() == 2 &&
                db.getSoul(stB.uuid).getLevel() == soulB.getLevel() &&
                db.getSoul(stB.uuid).getRank() == ShadowRank.ELITE_KNIGHT &&
                db.getSoul(stD.uuid).getOwnerUUID().equals(stA.uuid));
        check("10. Active summoned soldier C entity removed & AI cancelled",
                entCState.removed && !soldierMgr.isSoldierActive(stC.uuid) && aiC.isStandDown());

        // 6 & 7. Stale reference summon attempt rejected
        boolean summonStale = soldierMgr.summonSoldier(pA, soulC);
        check("6-7. Owner A cannot summon released soul C via stale reference", !summonStale);

        // 14. Duplicate death event does not trigger multiple releases
        int prevMsgCount = stC.messages.size();
        listener.onPlayerDeath(deathC);
        check("14. Duplicate death event is idempotent (no second release/message)",
                stC.messages.size() == prevMsgCount);

        // 11 & 13. Offline player death release -> pending notification delivered on join
        ExtractedSoul soulE = new ExtractedSoul(stE.uuid, stE.name, stA.uuid, stA.name,
                ShadowRank.SOLDIER, 1, 20.0, 4.0, 0.25, System.currentTimeMillis());
        db.registerSoulDirect(soulE);
        stE.online = false;
        boolean releasedOffline = soldierMgr.releaseSoulOnPlayerDeath(stE.uuid);
        check("11a. Offline player E soul released from persisted data",
                releasedOffline && soulE.isReleased() && db.hasPendingReleaseNotification(stE.uuid));

        // 12. Simulate server restart by reloading SoulDatabaseManager from disk
        SoulDatabaseManager reloadedDb = new SoulDatabaseManager(plugin);
        fDb.set(plugin, reloadedDb);
        check("12a. After restart, soul C & E remain released and not in Owner A's army",
                reloadedDb.getArmyForOwner(stA.uuid).size() == 2 &&
                !reloadedDb.isSoulExtracted(stC.uuid) &&
                !reloadedDb.isSoulExtracted(stE.uuid) &&
                reloadedDb.getReleasedSoul(stC.uuid) != null &&
                reloadedDb.getReleasedSoul(stC.uuid).isReleased());
        check("12b. After restart, pending notification for E persists",
                reloadedDb.hasPendingReleaseNotification(stE.uuid));

        // Deliver pending notification on PlayerJoinEvent
        stE.online = true;
        PlayerJoinEvent joinE = new PlayerJoinEvent(pE, (Component) null);
        listener.onPlayerJoin(joinE);
        check("11b. Reconnecting player E receives pending release notification",
                stE.messages.stream().anyMatch(m -> m.contains("Your soul has been freed")) &&
                !reloadedDb.hasPendingReleaseNotification(stE.uuid));

        System.out.println("======================================================================");
        System.out.println("  RESULT: " + passed + " / " + (passed + failed) + " ASSERTIONS PASSED");
        System.out.println("======================================================================");
        if (failed > 0) System.exit(1);
    }
}
