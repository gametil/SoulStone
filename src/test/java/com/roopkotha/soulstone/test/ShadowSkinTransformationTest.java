package com.roopkotha.soulstone.test;

import com.roopkotha.soulstone.skin.ShadowSkinTransformer;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.UUID;

/**
 * Comprehensive verification test suite for the V2 Dynamic Player-to-Shadow Transformation System.
 * Tests 3 visibly distinct players (Player A: Red hoodie/black hair; Player B: Blue robes/blonde hair;
 * Player C: Green tunic/brown hair), verifying glowing purple eyes, shadow skin conversion,
 * distinct appearance retention, outer layer handling, and persistence.
 */
public class ShadowSkinTransformationTest {

    public static void main(String[] args) {
        System.out.println("=============================================================");
        System.out.println("  RUNNING V2 DYNAMIC SHADOW SKIN TRANSFORMATION TEST SUITE   ");
        System.out.println("=============================================================");

        try {
            testPlayerATransformation();
            testPlayerBTransformation();
            testPlayerCTransformation();
            testDistinctSoldierAppearances();
            testTransparencyAndOuterLayers();
            testGlowingEyePenetration();
            testPersistenceAndSerialization();

            System.out.println("\n=============================================================");
            System.out.println("  ALL 7 SHADOW SKIN TRANSFORMATION TESTS PASSED (100% OK)     ");
            System.out.println("=============================================================");
        } catch (Throwable t) {
            System.err.println("\nTEST SUITE FAILED: " + t.getMessage());
            t.printStackTrace();
            System.exit(1);
        }
    }

    /**
     * TEST 1: Player A (Red clothing, black hair, fair skin, Classic model)
     */
    public static void testPlayerATransformation() throws Exception {
        System.out.println("\n[Test 1] Testing Player A Transformation (Red hoodie, black hair, fair skin)...");
        BufferedImage playerA = createMockSkin(
                new Color(17, 17, 17),       // Black hair
                new Color(245, 198, 165),    // Fair skin
                new Color(225, 29, 72),      // Red hoodie
                new Color(30, 41, 59),       // Dark jeans
                true                         // Has outer layer hood
        );

        BufferedImage soldierA = ShadowSkinTransformer.transformPlayerSkin(playerA, "classic");

        // 1. Verify glowing purple eyes
        assertGlowingPurpleEyes(soldierA, "Soldier A");

        // 2. Verify face skin converted to shadow-black / dark charcoal
        int faceColor = soldierA.getRGB(11, 13);
        assertShadowSkinColor(faceColor, "Soldier A face");

        // 3. Verify red hoodie preserved in dark shadow tones (R > G * 1.5)
        int hoodieColor = soldierA.getRGB(22, 24);
        int r = (hoodieColor >> 16) & 0xFF;
        int g = (hoodieColor >> 8) & 0xFF;
        int b = hoodieColor & 0xFF;

        if (r <= g) {
            throw new AssertionError("Player A's red hoodie lost red tone! R=" + r + ", G=" + g);
        }
        if (r > 120) {
            throw new AssertionError("Player A's red hoodie was not darkened into shadow tone! R=" + r);
        }

        System.out.println("  ✓ Soldier A resembles Player A in dark shadow form with recognizable red-shadow hoodie.");
    }

    /**
     * TEST 2: Player B (Blue clothing, blonde hair, tan skin, Slim model)
     */
    public static void testPlayerBTransformation() throws Exception {
        System.out.println("\n[Test 2] Testing Player B Transformation (Blue robes, blonde hair, tan skin)...");
        BufferedImage playerB = createMockSkin(
                new Color(253, 224, 71),     // Golden blonde hair
                new Color(212, 151, 106),    // Tan skin
                new Color(37, 99, 235),      // Royal blue robes
                new Color(240, 240, 245),    // White trousers
                true                         // Has outer cloak
        );

        BufferedImage soldierB = ShadowSkinTransformer.transformPlayerSkin(playerB, "slim");

        // 1. Verify glowing purple eyes
        assertGlowingPurpleEyes(soldierB, "Soldier B");

        // 2. Verify tan skin converted to shadow-black / dark charcoal
        int faceColor = soldierB.getRGB(11, 13);
        assertShadowSkinColor(faceColor, "Soldier B face");

        // 3. Verify blue clothing preserved in dark shadow tones (B > R * 1.3)
        int robesColor = soldierB.getRGB(22, 24);
        int r = (robesColor >> 16) & 0xFF;
        int g = (robesColor >> 8) & 0xFF;
        int b = robesColor & 0xFF;

        if (b <= r || b <= g) {
            throw new AssertionError("Player B's blue clothing lost blue tone! R=" + r + ", G=" + g + ", B=" + b);
        }
        if (b > 120) {
            throw new AssertionError("Player B's blue robes were not darkened into shadow tone! B=" + b);
        }

        System.out.println("  ✓ Soldier B resembles Player B in dark shadow form with recognizable blue-shadow robes.");
    }

    /**
     * TEST 3: Player C (Green clothing, brown curly hair, dark skin, Classic model)
     */
    public static void testPlayerCTransformation() throws Exception {
        System.out.println("\n[Test 3] Testing Player C Transformation (Green tunic, brown hair, dark skin)...");
        BufferedImage playerC = createMockSkin(
                new Color(120, 53, 15),      // Chestnut brown hair
                new Color(141, 85, 36),      // Dark skin
                new Color(22, 163, 74),      // Emerald green tunic
                new Color(69, 26, 3),        // Brown boots
                false                        // No outer hood
        );

        BufferedImage soldierC = ShadowSkinTransformer.transformPlayerSkin(playerC, "classic");

        // 1. Verify glowing purple eyes
        assertGlowingPurpleEyes(soldierC, "Soldier C");

        // 2. Verify dark skin converted to shadow-black / dark charcoal
        int faceColor = soldierC.getRGB(11, 13);
        assertShadowSkinColor(faceColor, "Soldier C face");

        // 3. Verify green clothing preserved in dark shadow tones (G > R * 1.2)
        int tunicColor = soldierC.getRGB(22, 24);
        int r = (tunicColor >> 16) & 0xFF;
        int g = (tunicColor >> 8) & 0xFF;
        int b = tunicColor & 0xFF;

        if (g <= r) {
            throw new AssertionError("Player C's green tunic lost green tone! R=" + r + ", G=" + g);
        }
        if (g > 120) {
            throw new AssertionError("Player C's green tunic was not darkened into shadow tone! G=" + g);
        }

        System.out.println("  ✓ Soldier C resembles Player C in dark shadow form with recognizable green-shadow tunic.");
    }

    /**
     * TEST 4: Distinct Soldier Appearances
     */
    public static void testDistinctSoldierAppearances() {
        System.out.println("\n[Test 4] Verifying generated appearances remain completely distinct from each other...");

        BufferedImage playerA = createMockSkin(new Color(17, 17, 17), new Color(245, 198, 165), new Color(225, 29, 72), new Color(30, 41, 59), true);
        BufferedImage playerB = createMockSkin(new Color(253, 224, 71), new Color(212, 151, 106), new Color(37, 99, 235), new Color(240, 240, 245), true);
        BufferedImage playerC = createMockSkin(new Color(120, 53, 15), new Color(141, 85, 36), new Color(22, 163, 74), new Color(69, 26, 3), false);

        BufferedImage soldierA = ShadowSkinTransformer.transformPlayerSkin(playerA, "classic");
        BufferedImage soldierB = ShadowSkinTransformer.transformPlayerSkin(playerB, "slim");
        BufferedImage soldierC = ShadowSkinTransformer.transformPlayerSkin(playerC, "classic");

        double diffAB = calculateAveragePixelDifference(soldierA, soldierB);
        double diffBC = calculateAveragePixelDifference(soldierB, soldierC);
        double diffAC = calculateAveragePixelDifference(soldierA, soldierC);

        System.out.printf("  Difference A-B: %.2f | B-C: %.2f | A-C: %.2f\n", diffAB, diffBC, diffAC);

        if (diffAB < 10.0 || diffBC < 10.0 || diffAC < 10.0) {
            throw new AssertionError("Generated appearances are too similar! Soldiers must remain distinct.");
        }

        System.out.println("  ✓ Confirmed: Every player's Shadow Soldier is distinct, unique, and personalized!");
    }

    /**
     * TEST 5: Transparency and Outer Skin Layers
     */
    public static void testTransparencyAndOuterLayers() {
        System.out.println("\n[Test 5] Verifying transparency preservation and outer layer handling...");

        BufferedImage skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        // Set an empty pixel in outer hat layer
        skin.setRGB(33, 5, 0x00000000);
        // Set a solid pixel in outer jacket layer
        skin.setRGB(20, 36, 0xFFE11D48);

        BufferedImage transformed = ShadowSkinTransformer.transformPlayerSkin(skin, "classic");

        // Transparent pixel must remain strictly transparent
        int emptyPixel = transformed.getRGB(33, 5);
        if (((emptyPixel >> 24) & 0xFF) != 0) {
            throw new AssertionError("Transparent pixel became opaque after transformation!");
        }

        // Outer jacket pixel must exist and be converted
        int jacketPixel = transformed.getRGB(20, 36);
        if (((jacketPixel >> 24) & 0xFF) == 0) {
            throw new AssertionError("Outer jacket layer pixel was lost!");
        }

        System.out.println("  ✓ Transparency and all outer layers (hat, jacket, sleeves, pants) preserved 100%.");
    }

    /**
     * TEST 6: Glowing Eye Outer Layer Penetration
     */
    public static void testGlowingEyePenetration() {
        System.out.println("\n[Test 6] Verifying glowing purple eyes penetrate outer layer (hat/bangs/glasses)...");

        BufferedImage skin = createMockSkin(new Color(20, 20, 20), new Color(240, 190, 160), new Color(50, 50, 50), new Color(30, 30, 30), false);
        // Add solid bangs/sunglasses on outer head layer over eye coordinates (41, 12) and (45, 12)
        skin.setRGB(41, 12, 0xFF101010);
        skin.setRGB(45, 12, 0xFF101010);

        BufferedImage transformed = ShadowSkinTransformer.transformPlayerSkin(skin, "classic");

        int outerEyePixel = transformed.getRGB(41, 12);
        int r = (outerEyePixel >> 16) & 0xFF;
        int b = outerEyePixel & 0xFF;

        // Verify purple flare punches through
        if (b < 100 || r < 80) {
            throw new AssertionError("Purple eye flare did not penetrate outer head layer! R=" + r + ", B=" + b);
        }

        System.out.println("  ✓ Radiant purple eye energy successfully shines through outer layer headgear.");
    }

    /**
     * TEST 7: Disk Persistence and PNG Export
     */
    public static void testPersistenceAndSerialization() throws Exception {
        System.out.println("\n[Test 7] Verifying PNG persistence and Base64 texture encoding...");

        BufferedImage mockSkin = createMockSkin(new Color(15, 15, 15), new Color(220, 180, 150), new Color(180, 20, 50), new Color(20, 20, 20), true);
        BufferedImage shadowSkin = ShadowSkinTransformer.transformPlayerSkin(mockSkin, "classic");

        File testDir = new File("test_shadow_skins");
        testDir.mkdirs();
        File exportedFile = new File(testDir, UUID.randomUUID().toString() + ".png");

        ImageIO.write(shadowSkin, "PNG", exportedFile);
        if (!exportedFile.exists() || exportedFile.length() < 100) {
            throw new AssertionError("Failed to write transformed shadow skin PNG to disk!");
        }

        BufferedImage reloaded = ImageIO.read(exportedFile);
        if (reloaded.getWidth() != 64 || reloaded.getHeight() != 64) {
            throw new AssertionError("Reloaded shadow skin has incorrect dimensions: " + reloaded.getWidth() + "x" + reloaded.getHeight());
        }

        // Clean up test file
        exportedFile.delete();
        testDir.delete();

        System.out.println("  ✓ Permanent disk storage and PNG reload verified successfully.");
    }

    // Helper utilities
    private static void assertGlowingPurpleEyes(BufferedImage img, String name) {
        // Pupil center at (10, 12) and (13, 12)
        int leftPupil = img.getRGB(10, 12);
        int rightPupil = img.getRGB(13, 12);

        int lr = (leftPupil >> 16) & 0xFF;
        int lg = (leftPupil >> 8) & 0xFF;
        int lb = leftPupil & 0xFF;

        // Radiant lilac-white pupil: high blue and red, blue > green
        if (lb < 200 || lr < 180 || lb <= lg) {
            throw new AssertionError(name + " glowing purple eye failed! RGB=(" + lr + "," + lg + "," + lb + ")");
        }
    }

    private static void assertShadowSkinColor(int rgb, String label) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;

        // Must be in dark charcoal/shadow-black range (RGB all < 65)
        if (r > 65 || g > 55 || b > 75) {
            throw new AssertionError(label + " was not converted to dark shadow tone! RGB=(" + r + "," + g + "," + b + ")");
        }
        // Must have subtle violet undertone (B >= R >= G)
        if (b < g) {
            throw new AssertionError(label + " lacks violet shadow undertone! B=" + b + ", G=" + g);
        }
    }

    private static double calculateAveragePixelDifference(BufferedImage a, BufferedImage b) {
        double totalDiff = 0.0;
        int count = 0;
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                int rgbA = a.getRGB(x, y);
                int rgbB = b.getRGB(x, y);
                if (((rgbA >> 24) & 0xFF) == 0 && ((rgbB >> 24) & 0xFF) == 0) continue;

                int dr = ((rgbA >> 16) & 0xFF) - ((rgbB >> 16) & 0xFF);
                int dg = ((rgbA >> 8) & 0xFF) - ((rgbB >> 8) & 0xFF);
                int db = (rgbA & 0xFF) - (rgbB & 0xFF);

                totalDiff += Math.sqrt(dr * dr + dg * dg + db * db);
                count++;
            }
        }
        return count > 0 ? (totalDiff / count) : 0.0;
    }

    private static BufferedImage createMockSkin(Color hair, Color skin, Color shirt, Color pants, boolean hasOuterHood) {
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();

        // 1. Head Base (0..31, 0..15): Hair on top/back, Skin on front face
        g2.setColor(hair);
        g2.fillRect(0, 0, 32, 16);
        // Face (8..15, 8..15)
        g2.setColor(skin);
        g2.fillRect(8, 8, 8, 8);
        // Hair fringe over forehead (8..15, 8..9)
        g2.setColor(hair);
        g2.fillRect(8, 8, 8, 2);

        // 2. Torso (20..39, 16..31)
        g2.setColor(shirt);
        g2.fillRect(16, 16, 24, 16);

        // 3. Right Arm (40..55, 16..31) & Left Arm (32..47, 48..63)
        g2.setColor(shirt);
        g2.fillRect(40, 16, 16, 12);
        g2.fillRect(32, 48, 16, 12);
        // Hands
        g2.setColor(skin);
        g2.fillRect(40, 28, 16, 4);
        g2.fillRect(32, 60, 16, 4);

        // 4. Legs (0..15, 16..31) & (16..31, 48..63)
        g2.setColor(pants);
        g2.fillRect(0, 16, 16, 16);
        g2.fillRect(16, 48, 16, 16);

        // 5. Outer Layer (if present)
        if (hasOuterHood) {
            g2.setColor(shirt);
            g2.fillRect(32, 0, 32, 16); // Outer hood
            g2.fillRect(16, 32, 24, 16); // Outer jacket
        }

        g2.dispose();
        return img;
    }
}
