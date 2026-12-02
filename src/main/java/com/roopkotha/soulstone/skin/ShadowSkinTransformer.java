package com.roopkotha.soulstone.skin;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * Dedicated component responsible for processing a fallen player's original
 * Minecraft skin texture and dynamically transforming it into an authentic,
 * recognizable Shadow Soldier skin.
 *
 * Preserves the original pixel-art style, recognizable hairstyle, clothing patterns,
 * transparency, outer skin layers, and arm layouts (Classic vs Slim), while converting
 * skin tones into shadow-black/dark charcoal shades and adding glowing purple eyes
 * and subtle purple highlights.
 */
public class ShadowSkinTransformer {

    // Shadow transformation palette constants (Solo Leveling Shadow Monarch aesthetic)
    public static final int COLOR_MAIN_SHADOW = 0xFF130E1D;      // Near-black with deep violet undertone
    public static final int COLOR_SECONDARY_SHADOW = 0xFF221C2E; // Dark charcoal with shadow violet
    public static final int COLOR_DEEP_SHADOW = 0xFF0A0711;      // Almost black / void shadow
    public static final int COLOR_PURPLE_HIGHLIGHT = 0xFF5B21B6; // Dark violet edge highlight
    public static final int COLOR_ENERGY_DETAIL = 0xFFA855F7;    // Vibrant violet energy flare
    public static final int COLOR_EYE_CORE = 0xFFE9D5FF;         // Radiant lilac-white pupil glow
    public static final int COLOR_EYE_IRIS = 0xFFA855F7;         // Vibrant violet iris
    public static final int COLOR_EYE_AURA = 0xFF6B21A8;         // Deep purple eye socket aura

    /**
     * Transforms an original Minecraft skin into a dynamic Shadow Soldier skin.
     *
     * @param originalSkin the source 64x64 (or legacy 64x32) skin image
     * @param modelType "classic" (4px arms) or "slim" (3px arms)
     * @return transformed 64x64 RGBA Shadow Soldier skin
     */
    public static BufferedImage transformPlayerSkin(BufferedImage originalSkin, String modelType) {
        if (originalSkin == null) {
            return createDefaultShadowSkin(modelType);
        }

        // Standardize to 64x64 ARGB format
        BufferedImage skin64 = ensure64x64(originalSkin);
        int width = skin64.getWidth();
        int height = skin64.getHeight();

        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        boolean isSlim = "slim".equalsIgnoreCase(modelType);

        // Pass 1: Pixel-level shadow transformation
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = skin64.getRGB(x, y);
                int alpha = (argb >> 24) & 0xFF;

                // Preserve exact transparency
                if (alpha == 0) {
                    output.setRGB(x, y, 0);
                    continue;
                }

                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;

                // Check if pixel is within head eye region on the base layer
                if (isHeadEyePixel(x, y)) {
                    int eyeColor = computeGlowingEyePixel(x, y, alpha);
                    output.setRGB(x, y, eyeColor);
                    continue;
                }

                // Check if this is a skin tone (face, neck, hands, bare limbs)
                if (isHumanSkinTone(r, g, b, x, y)) {
                    int shadowSkinColor = convertSkinToneToShadow(r, g, b, alpha);
                    output.setRGB(x, y, shadowSkinColor);
                } else {
                    // Hair, clothing patterns, accessories, armor
                    int shadowClothingColor = convertClothingToShadow(r, g, b, alpha);
                    output.setRGB(x, y, shadowClothingColor);
                }
            }
        }

        // Pass 2: Outer layer eye transparency & flare penetration
        enhanceOuterHeadLayer(output);

        // Pass 3: Subtle purple highlights on silhouette edges
        applySubtlePurpleHighlights(output, skin64, isSlim);

        return output;
    }

    /**
     * Ensures the skin is in modern 64x64 format. If legacy 64x32, converts to 64x64.
     */
    public static BufferedImage ensure64x64(BufferedImage src) {
        if (src.getWidth() == 64 && src.getHeight() == 64 && src.getType() == BufferedImage.TYPE_INT_ARGB) {
            return src;
        }

        BufferedImage res = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = res.createGraphics();

        if (src.getWidth() == 64 && src.getHeight() == 32) {
            // Legacy skin: draw top half
            g2.drawImage(src, 0, 0, null);
            // Copy right arm to left arm (mirrored), and right leg to left leg (mirrored)
            // Left leg base: (16, 48) from Right leg base (0, 16)
            g2.drawImage(src, 16, 48, 32, 64, 0, 16, 16, 32, null);
            // Left arm base: (32, 48) from Right arm base (40, 16)
            g2.drawImage(src, 32, 48, 48, 64, 40, 16, 56, 32, null);
        } else {
            g2.drawImage(src, 0, 0, 64, 64, null);
        }
        g2.dispose();
        return res;
    }

    /**
     * Checks if coordinates fall within the front face eye sockets of the head.
     * Head Front: X in [8, 15], Y in [8, 15].
     * Left Eye (Viewer Left / Player Right): X in [9, 10], Y in [11, 12].
     * Right Eye (Viewer Right / Player Left): X in [13, 14], Y in [11, 12].
     */
    public static boolean isHeadEyePixel(int x, int y) {
        if (y < 11 || y > 12) return false;
        return (x >= 9 && x <= 10) || (x >= 13 && x <= 14);
    }

    /**
     * Computes the radiant glowing purple eye pixel value.
     */
    public static int computeGlowingEyePixel(int x, int y, int alpha) {
        // Inner pupil flare (X=10, Y=12) and (X=13, Y=12)
        if (y == 12 && (x == 10 || x == 13)) {
            // Radiant Lilac-White Pupil Core
            return (alpha << 24) | 0xE9D5FF;
        } else if (y == 12 && (x == 9 || x == 14)) {
            // Vibrant Violet Iris
            return (alpha << 24) | 0xA855F7;
        } else {
            // Brow / upper iris glow (Y=11)
            return (alpha << 24) | 0x8B32D6;
        }
    }

    /**
     * Accurately detects human skin tones across diverse skin colors (fair, tan, olive, dark).
     */
    public static boolean isHumanSkinTone(int r, int g, int b, int x, int y) {
        // Exclude outer layer regions where clothes/hats live unless transparent
        // Standard skin tone heuristic in RGB color space
        if (r < 45 || g < 25 || b < 15) return false;
        if (r <= g || g < b) return false;
        if ((r - g) < 8) return false;

        // HSV analysis for skin hue detection
        float[] hsv = Color.RGBtoHSB(r, g, b, null);
        float hue = hsv[0] * 360f; // 0..360
        float sat = hsv[1];
        float val = hsv[2];

        // Skin tones typically lie in Hue 0..50 degrees, moderate saturation
        boolean inHueRange = (hue >= 0f && hue <= 50f) || (hue >= 350f && hue <= 360f);
        boolean inSatRange = sat >= 0.12f && sat <= 0.75f;
        boolean inValRange = val >= 0.20f && val <= 0.98f;

        // If in head face region (X=8..15, Y=8..15), high confidence skin
        boolean isFaceRegion = (x >= 8 && x <= 15 && y >= 8 && y <= 15);
        if (isFaceRegion && inHueRange && val >= 0.25f) {
            return true;
        }

        return inHueRange && inSatRange && inValRange;
    }

    /**
     * Converts skin tones into a recognizable purple-tinted shadow hologram shade,
     * preserving facial contours, nose, mouth, and natural shading contrast.
     */
    public static int convertSkinToneToShadow(int r, int g, int b, int alpha) {
        // Blend original skin tone (48%) with Solo Leveling purple hologram tint (52%)
        // so facial features and shading remain clearly visible instead of a flat dark blob.
        double tintR = 138.0;
        double tintG = 52.0;
        double tintB = 215.0;

        double lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
        double shadeScale = 0.45 + lum * 0.55;

        int shadowR = (int) Math.round((r * 0.48) + (tintR * shadeScale * 0.52));
        int shadowG = (int) Math.round((g * 0.42) + (tintG * shadeScale * 0.45));
        int shadowB = (int) Math.round((b * 0.52) + (tintB * shadeScale * 0.58));

        shadowR = Math.max(0, Math.min(255, shadowR));
        shadowG = Math.max(0, Math.min(255, shadowG));
        shadowB = Math.max(0, Math.min(255, shadowB));

        return (alpha << 24) | (shadowR << 16) | (shadowG << 8) | shadowB;
    }

    /**
     * Converts clothing, hair, patterns, and armor into a purple-shaded hologram/shadow version
     * while keeping all original colors, stripes, and pixel-art details clearly recognizable.
     */
    public static int convertClothingToShadow(int r, int g, int b, int alpha) {
        double lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;

        // Preserve 58% of the original clothing/hair color & contrast,
        // and blend a rich violet-purple shadow hologram wash (42%) scaled by luminance.
        double hologramScale = 0.35 + lum * 0.65;
        double resR = (r * 0.55) + (125.0 * hologramScale * 0.45);
        double resG = (g * 0.45) + (35.0 * hologramScale * 0.35);
        double resB = (b * 0.60) + (210.0 * hologramScale * 0.50);

        int finalR = Math.max(0, Math.min(255, (int) Math.round(resR)));
        int finalG = Math.max(0, Math.min(255, (int) Math.round(resG)));
        int finalB = Math.max(0, Math.min(255, (int) Math.round(resB)));

        return (alpha << 24) | (finalR << 16) | (finalG << 8) | finalB;
    }

    /**
     * Ensures that if the player's outer head layer (hat/hair/glasses) covers the eyes,
     * the radiant glowing purple eye energy punches through so the eyes are visibly glowing.
     */
    public static void enhanceOuterHeadLayer(BufferedImage image) {
        // Outer Head Front: X in [40, 47], Y in [8, 15]
        // Corresponding eye positions on outer layer:
        // Left eye: X in [41, 42], Y in [11, 12]
        // Right eye: X in [45, 46], Y in [11, 12]
        int[] eyeOuterX = {41, 42, 45, 46};
        int[] eyeOuterY = {11, 12};

        for (int y : eyeOuterY) {
            for (int x : eyeOuterX) {
                int argb = image.getRGB(x, y);
                int alpha = (argb >> 24) & 0xFF;
                if (alpha > 0) {
                    // Blend glowing purple eye flare into outer layer pixel
                    int r = (argb >> 16) & 0xFF;
                    int g = (argb >> 8) & 0xFF;
                    int b = argb & 0xFF;

                    int blendedR = Math.min(255, (int) (r * 0.4 + 200 * 0.6));
                    int blendedG = Math.min(255, (int) (g * 0.4 + 110 * 0.6));
                    int blendedB = Math.min(255, (int) (b * 0.4 + 250 * 0.6));

                    image.setRGB(x, y, (alpha << 24) | (blendedR << 16) | (blendedG << 8) | blendedB);
                }
            }
        }
    }

    /**
     * Applies subtle dark violet highlights to selected silhouette edges and outer details.
     */
    public static void applySubtlePurpleHighlights(BufferedImage output, BufferedImage original, boolean isSlim) {
        int width = output.getWidth();
        int height = output.getHeight();

        for (int y = 1; y < height - 1; y++) {
            for (int x = 1; x < width - 1; x++) {
                int argb = output.getRGB(x, y);
                int alpha = (argb >> 24) & 0xFF;
                if (alpha == 0) continue;

                // Check if this pixel is on a silhouette edge (adjacent to a transparent pixel)
                boolean isEdge = ((output.getRGB(x + 1, y) >> 24) & 0xFF) == 0 ||
                                 ((output.getRGB(x - 1, y) >> 24) & 0xFF) == 0 ||
                                 ((output.getRGB(x, y + 1) >> 24) & 0xFF) == 0 ||
                                 ((output.getRGB(x, y - 1) >> 24) & 0xFF) == 0;

                // Add subtle dark violet highlight to outer layer edges
                if (isEdge && isOuterLayerPixel(x, y)) {
                    int r = (argb >> 16) & 0xFF;
                    int g = (argb >> 8) & 0xFF;
                    int b = argb & 0xFF;

                    // Blend with dark violet #5B21B6 (30% weight)
                    int hr = Math.min(255, (int) (r * 0.70 + 91 * 0.30));
                    int hg = Math.min(255, (int) (g * 0.70 + 33 * 0.30));
                    int hb = Math.min(255, (int) (b * 0.70 + 182 * 0.30));

                    output.setRGB(x, y, (alpha << 24) | (hr << 16) | (hg << 8) | hb);
                }
            }
        }
    }

    /**
     * Identifies whether coordinates belong to Minecraft outer skin layers.
     */
    public static boolean isOuterLayerPixel(int x, int y) {
        // Hat Layer: X in [32, 63], Y in [0, 15]
        if (x >= 32 && x <= 63 && y >= 0 && y <= 15) return true;
        // Jacket Layer: X in [16, 39], Y in [32, 47]
        if (x >= 16 && x <= 39 && y >= 32 && y <= 47) return true;
        // Right Arm Layer: X in [40, 55], Y in [32, 47]
        if (x >= 40 && x <= 55 && y >= 32 && y <= 47) return true;
        // Left Arm Layer: X in [48, 63], Y in [48, 63]
        if (x >= 48 && x <= 63 && y >= 48 && y <= 63) return true;
        // Right Leg Layer: X in [0, 15], Y in [32, 47]
        if (x >= 0 && x <= 15 && y >= 32 && y <= 47) return true;
        // Left Leg Layer: X in [0, 15], Y in [48, 63]
        if (x >= 0 && x <= 15 && y >= 48 && y <= 63) return true;

        return false;
    }

    /**
     * Creates a fallback default Shadow Soldier skin (Alex/Steve layout) if source is null.
     */
    public static BufferedImage createDefaultShadowSkin(String modelType) {
        BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();

        // Base dark charcoal humanoid shape
        g2.setColor(new Color(22, 17, 32));
        g2.fillRect(0, 0, 64, 64);

        // Fill head base
        g2.setColor(new Color(16, 12, 24));
        g2.fillRect(0, 0, 32, 16);

        // Front Head Eyes
        img.setRGB(9, 12, (255 << 24) | 0xA855F7);
        img.setRGB(10, 12, (255 << 24) | 0xE9D5FF);
        img.setRGB(13, 12, (255 << 24) | 0xE9D5FF);
        img.setRGB(14, 12, (255 << 24) | 0xA855F7);

        // Violet Highlights
        g2.setColor(new Color(91, 33, 182, 120));
        g2.drawRect(20, 20, 7, 11); // Torso contour
        g2.dispose();

        return img;
    }
}
