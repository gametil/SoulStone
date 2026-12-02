package com.roopkotha.soulstone.test;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import com.roopkotha.soulstone.database.ShadowRank;
import com.roopkotha.soulstone.entities.ai.ShadowSoldierAI;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mannequin;
import org.bukkit.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.*;

/**
 * Tests the actual compiled ShadowSoldierAI boss target-selection and real-player detection
 * across all 10 required scenarios using dynamic Bukkit API proxies.
 */
public class BossTargetingTest {

    private static int passed = 0;
    private static int total = 0;

    static class MockPlayerState {
        UUID uuid = UUID.randomUUID();
        String name;
        boolean online = true;
        boolean valid = true;
        boolean dead = false;
        boolean hasNpcMeta = false;
        boolean hasAddress = true;
        GameMode gameMode = GameMode.SURVIVAL;
        Location loc;

        MockPlayerState(String name, World w, double x, double y, double z) {
            this.name = name;
            this.loc = new Location(w, x, y, z);
        }
    }

    private static final List<Player> onlinePlayers = new ArrayList<>();
    private static final Map<UUID, Player> playerByUuid = new HashMap<>();

    private static Player createMockPlayer(MockPlayerState st) {
        Player p = (Player) Proxy.newProxyInstance(
                BossTargetingTest.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getUniqueId": return st.uuid;
                        case "getName": return st.name;
                        case "isOnline": return st.online;
                        case "isValid": return st.valid;
                        case "isDead": return st.dead;
                        case "hasMetadata":
                            if (args != null && args.length == 1 && st.hasNpcMeta) {
                                String k = String.valueOf(args[0]);
                                return "NPC".equals(k) || "fake_player".equals(k) || "bot".equals(k);
                            }
                            return false;
                        case "getAddress":
                            return st.hasAddress ? new InetSocketAddress("127.0.0.1", 50000) : null;
                        case "getGameMode": return st.gameMode;
                        case "getLocation": return st.loc.clone();
                        case "getEyeLocation": return st.loc.clone().add(0, 1.62, 0);
                        case "getWorld": return st.loc.getWorld();
                        case "equals": return proxy == args[0];
                        case "hashCode": return st.uuid.hashCode();
                        case "toString": return "MockPlayer(" + st.name + ")";
                        default: return defaultVal(method.getReturnType());
                    }
                }
        );
        return p;
    }

    private static Object defaultVal(Class<?> t) {
        if (t == boolean.class) return false;
        if (t == int.class) return 0;
        if (t == long.class) return 0L;
        if (t == double.class) return 0.0;
        if (t == float.class) return 0.0f;
        return null;
    }

    private static void check(String name, boolean cond) {
        total++;
        if (cond) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            System.out.println("  [FAIL] " + name);
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("======================================================================");
        System.out.println("  BOSS AI TARGETING & REAL-PLAYER DETECTION TEST SUITE (10 SCENARIOS)");
        System.out.println("======================================================================");

        World mockWorld = (World) Proxy.newProxyInstance(
                BossTargetingTest.class.getClassLoader(),
                new Class<?>[]{World.class},
                (proxy, method, mArgs) -> {
                    switch (method.getName()) {
                        case "getPlayers": return new ArrayList<>(onlinePlayers);
                        case "getName": return "world";
                        case "equals": return proxy == mArgs[0];
                        case "hashCode": return 12345;
                        default: return defaultVal(method.getReturnType());
                    }
                }
        );

        Server mockServer = (Server) Proxy.newProxyInstance(
                BossTargetingTest.class.getClassLoader(),
                new Class<?>[]{Server.class},
                (proxy, method, mArgs) -> {
                    switch (method.getName()) {
                        case "getPlayer":
                            if (mArgs != null && mArgs.length == 1 && mArgs[0] instanceof UUID u) {
                                Player found = playerByUuid.get(u);
                                return (found != null && found.isOnline()) ? found : null;
                            }
                            return null;
                        case "getOnlinePlayers": return new ArrayList<>(onlinePlayers);
                        case "getLogger": return java.util.logging.Logger.getLogger("BossTest");
                        default: return defaultVal(method.getReturnType());
                    }
                }
        );

        Field srvField = Bukkit.class.getDeclaredField("server");
        srvField.setAccessible(true);
        srvField.set(null, mockServer);

        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("boss.detection_radius", 80.0);
        cfg.set("boss.arena_radius", 96.0);
        cfg.set("boss.retaliation_duration_ticks", 5);
        cfg.set("boss.retaliation_switch_min_damage", 4.0);
        cfg.set("boss.ignored_fake_players", Arrays.asList("Technoblade", "Dream"));

        Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
        SoulStonePlugin mockPlugin = (SoulStonePlugin) unsafe.allocateInstance(SoulStonePlugin.class);
        Field cfgField = org.bukkit.plugin.java.JavaPlugin.class.getDeclaredField("newConfig");
        cfgField.setAccessible(true);
        cfgField.set(mockPlugin, cfg);

        MockPlayerState stA = new MockPlayerState("PlayerA", mockWorld, 10, 100, 0);
        MockPlayerState stB = new MockPlayerState("PlayerB", mockWorld, 4, 100, 0);
        MockPlayerState stTechno = new MockPlayerState("Technoblade", mockWorld, 1, 100, 0);
        MockPlayerState stDream = new MockPlayerState("Dream", mockWorld, 1, 100, 1);
        MockPlayerState stCitizensNpc = new MockPlayerState("ArenaGuard", mockWorld, 1, 100, -1);
        stCitizensNpc.hasNpcMeta = true;
        MockPlayerState stNullAddrBot = new MockPlayerState("PacketBot", mockWorld, 2, 100, 0);
        stNullAddrBot.hasAddress = false;

        Player pA = createMockPlayer(stA);
        Player pB = createMockPlayer(stB);
        Player pTechno = createMockPlayer(stTechno);
        Player pDream = createMockPlayer(stDream);
        Player pNpc = createMockPlayer(stCitizensNpc);
        Player pNullBot = createMockPlayer(stNullAddrBot);

        // Mock boss LivingEntity at (0, 100, 0)
        Location bossLoc = new Location(mockWorld, 0, 100, 0);
        final double[] bossHp = { 120.0 };
        LivingEntity bossEntity = (LivingEntity) Proxy.newProxyInstance(
                BossTargetingTest.class.getClassLoader(),
                new Class<?>[]{Mannequin.class},
                (proxy, method, mArgs) -> {
                    switch (method.getName()) {
                        case "getUniqueId": return UUID.nameUUIDFromBytes("Boss".getBytes());
                        case "isValid": return true;
                        case "isDead": return false;
                        case "getLocation": return bossLoc.clone();
                        case "getEyeLocation": return bossLoc.clone().add(0, 1.62, 0);
                        case "getWorld": return mockWorld;
                        case "getVelocity": return new org.bukkit.util.Vector(0, 0, 0);
                        case "getHealth": return bossHp[0];
                        case "isOnGround": return true;
                        default: return defaultVal(method.getReturnType());
                    }
                }
        );

        ExtractedSoul soul = new ExtractedSoul(UUID.randomUUID(), "ShadowGuardian", stA.uuid, stA.name, ShadowRank.COMMANDER, 15, 120.0, 9.0, 0.34, System.currentTimeMillis());
        ShadowSoldierAI ai = new ShadowSoldierAI(mockPlugin, bossEntity, soul, pA);
        ai.setTrialBoss(true);
        ai.setArenaOrigin(bossLoc);

        java.lang.reflect.Method updateTarget = ShadowSoldierAI.class.getDeclaredMethod("updateTarget");
        updateTarget.setAccessible(true);

        // Helper to register active players
        Runnable syncPlayers = () -> {
            onlinePlayers.clear();
            playerByUuid.clear();
            for (Player p : Arrays.asList(pA, pB, pTechno, pDream, pNpc, pNullBot)) {
                if (p.isOnline()) {
                    onlinePlayers.add(p);
                    playerByUuid.put(p.getUniqueId(), p);
                }
            }
        };
        syncPlayers.run();

        // 1. Player A summons boss -> boss targets Player A (even though Techno/Dream/PlayerB are closer!)
        updateTarget.invoke(ai);
        check("1. Summoner PlayerA targeted over closer bots/players", pA.equals(ai.getCurrentTarget()));
        check("1b. Summoner UUID preserved", stA.uuid.equals(ai.getSummonerUUID()));

        // 2 & 3. Fake NPCs Technoblade, Dream, Citizens NPC, NullAddr bot rejected by isRealCombatPlayer
        check("2. Fake NPC Technoblade ignored", !ai.isRealCombatPlayer(pTechno));
        check("3. Fake NPC Dream ignored", !ai.isRealCombatPlayer(pDream));
        check("3b. Citizens/metadata NPC ignored", !ai.isRealCombatPlayer(pNpc));
        check("3c. Null-address simulated bot ignored", !ai.isRealCombatPlayer(pNullBot));

        // 4. PlayerB enters nearby detection radius (50 blocks) while PlayerA is outside arena
        stA.loc = new Location(mockWorld, 150, 100, 0);
        stB.loc = new Location(mockWorld, 50, 100, 0);
        updateTarget.invoke(ai);
        check("4. Boss detects real PlayerB at 50 blocks when summoner out of arena", pB.equals(ai.getCurrentTarget()));

        // 5 & 6. PlayerA returns, both nearby; PlayerB attacks boss -> temporary retaliation, then back to PlayerA
        stA.loc = new Location(mockWorld, 10, 100, 0);
        stB.loc = new Location(mockWorld, 4, 100, 0);
        updateTarget.invoke(ai);
        check("6. Both nearby -> Priority 1 returns to Summoner PlayerA", pA.equals(ai.getCurrentTarget()));

        ai.recordBossAttacker(pB, 8.0);
        updateTarget.invoke(ai);
        check("5. PlayerB attacks boss -> Priority 2 retaliates against PlayerB", pB.equals(ai.getCurrentTarget()));

        for (int i = 0; i < 6; i++) updateTarget.invoke(ai);
        check("6b. After retaliation expires -> Priority 1 returns to Summoner PlayerA", pA.equals(ai.getCurrentTarget()));

        // 7. Target PlayerA dies -> boss immediately selects valid alternative PlayerB
        stA.dead = true;
        updateTarget.invoke(ai);
        check("7. Summoner dies -> boss selects valid PlayerB", pB.equals(ai.getCurrentTarget()));

        // 8. Target PlayerB disconnects -> boss selects alive returning PlayerA (or null if none)
        stB.online = false;
        stA.dead = false;
        syncPlayers.run();
        updateTarget.invoke(ai);
        check("8. Target disconnects -> boss selects returning Summoner PlayerA", pA.equals(ai.getCurrentTarget()));

        // 9. All real players leave -> boss clears target safely even with fake bots surrounding it
        stA.online = false;
        syncPlayers.run();
        updateTarget.invoke(ai);
        check("9 & 10. All real players leave while fake bots surround boss -> target is null", ai.getCurrentTarget() == null);

        // 11. Creative / Spectator players ignored by combat targeting
        stA.online = true;
        stA.gameMode = GameMode.CREATIVE;
        syncPlayers.run();
        check("11. Creative mode player rejected by isRealCombatPlayer", !ai.isRealCombatPlayer(pA));
        stA.gameMode = GameMode.SPECTATOR;
        check("11b. Spectator mode player rejected by isRealCombatPlayer", !ai.isRealCombatPlayer(pA));
        stA.gameMode = GameMode.SURVIVAL;

        // 12. Boss Phase Transitions (Phase 1 -> Phase 2 at <=66% HP -> Phase 3 at <=33% HP)
        check("12a. Boss starts in Phase 1 (100% HP)", ai.getBossPhase() == 1);
        bossHp[0] = 70.0; // 58.3% HP
        updateTarget.invoke(ai);
        check("12b. Boss transitions to Phase 2 at <=66% HP", ai.getBossPhase() == 2);
        bossHp[0] = 35.0; // 29.2% HP
        updateTarget.invoke(ai);
        check("12c. Boss transitions to Phase 3 at <=33% HP", ai.getBossPhase() == 3);

        System.out.println("======================================================================");
        System.out.println(String.format("  RESULT: %d / %d ASSERTIONS PASSED", passed, total));
        System.out.println("======================================================================");
        if (passed != total) System.exit(1);
    }
}
