package com.roopkotha.soulstone.skin;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roopkotha.soulstone.SoulStonePlugin;
import com.roopkotha.soulstone.database.ExtractedSoul;
import com.roopkotha.soulstone.entities.ShadowSoldier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.profile.PlayerTextures;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Manages per-soldier skin capture, transformation, caching, and persistent disk storage.
 * Ensures every soldier's generated shadow appearance is permanently stored and available
 * across player disconnects, server restarts, despawns, and resummonings.
 */
public class ShadowSkinManager {

    private final SoulStonePlugin plugin;
    private final File skinDirectory;
    private final Map<UUID, BufferedImage> shadowSkinCache = new ConcurrentHashMap<>();
    private final Map<String, BufferedImage> downloadedSkinCache = new ConcurrentHashMap<>();

    public ShadowSkinManager(SoulStonePlugin plugin) {
        this.plugin = plugin;
        this.skinDirectory = new File(plugin.getDataFolder(), "shadow_skins");
        if (!this.skinDirectory.exists()) {
            this.skinDirectory.mkdirs();
        }
    }

    /**
     * Captures, transforms, and permanently stores a fallen player's skin as their Shadow Soldier skin.
     */
    public CompletableFuture<ExtractedSoul> processAndSaveSkin(Player victim, ExtractedSoul soul) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                UUID victimUUID = victim.getUniqueId();
                String victimName = victim.getName();

                // 1. Retrieve original skin and model type
                SkinCaptureResult capture = capturePlayerSkin(victim);
                String modelType = capture.modelType;
                String originalSource = capture.sourceIdentifier;

                // 2. Perform Shadow Skin Transformation
                BufferedImage shadowImage = ShadowSkinTransformer.transformPlayerSkin(capture.skinImage, modelType);
                shadowSkinCache.put(victimUUID, shadowImage);

                // 3. Save to disk permanently as PNG
                File skinFile = new File(skinDirectory, victimUUID.toString() + ".png");
                ImageIO.write(shadowImage, "PNG", skinFile);

                // 4. Encode as Base64 Minecraft texture payload
                String textureBase64 = encodeTexturePayload(victimUUID, victimName, shadowImage, modelType);

                // 5. Update ExtractedSoul record
                soul.setSkinTexture(textureBase64);
                soul.setModelType(modelType);
                soul.setOriginalSkinSource(originalSource);
                soul.setShadowSkinPath(skinFile.getAbsolutePath());
                soul.setTransformVersion(2);

                plugin.getLogger().info("[SoulStone] Successfully generated and saved permanent Shadow Skin for " + victimName + " (" + modelType + ").");

                // 6. Asynchronously upload to Mineskin for authentic Mojang cryptographic signature
                if (soul.getSkinSignature() == null || soul.getSkinSignature().isEmpty()) {
                    uploadToMineskin(shadowImage, modelType).thenAccept(result -> {
                        if (result != null && result.value != null && !result.value.isEmpty()) {
                            soul.setSkinTexture(result.value);
                            soul.setSkinSignature(result.signature);
                            if (plugin.getDatabaseManager() != null) {
                                plugin.getDatabaseManager().saveDatabase();
                            }
                            plugin.getLogger().info("[SoulStone] Retrieved genuine Mojang-signed texture for " + victimName + " (" + result.url + ").");

                            // Live update active world entity if summoned
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                if (plugin.getSoldierManager() != null) {
                                    ShadowSoldier activeSoldier = plugin.getSoldierManager().getByVictim(victimUUID);
                                    if (activeSoldier != null && activeSoldier.getEntity() != null && activeSoldier.getEntity().isValid()) {
                                        plugin.getModelManager().updateSoldierSkin(activeSoldier.getEntity(), soul);
                                    }
                                }
                            });
                        }
                    });
                }
            } catch (Throwable t) {
                plugin.getLogger().log(Level.WARNING, "Failed to transform shadow skin for " + victim.getName() + ": " + t.getMessage(), t);
                // Fallback default shadow skin
                BufferedImage fallback = ShadowSkinTransformer.createDefaultShadowSkin("classic");
                shadowSkinCache.put(soul.getVictimUUID(), fallback);
                soul.setModelType("classic");
                soul.setTransformVersion(2);
            }
            return soul;
        });
    }

    /**
     * Immediately applies a local transformed shadow skin to ensure the soul has a valid
     * skin texture payload before any same-tick summon command executes.
     */
    public void applyImmediateLocalSkin(Player victim, ExtractedSoul soul) {
        if (victim == null || soul == null) return;
        try {
            UUID victimUUID = victim.getUniqueId();
            String victimName = victim.getName();

            // Detect model type from PlayerTextures without blocking network calls
            String modelType = "classic";
            try {
                PlayerProfile profile = victim.getPlayerProfile();
                if (profile.getTextures() != null && profile.getTextures().getSkinModel() == PlayerTextures.SkinModel.SLIM) {
                    modelType = "slim";
                }
            } catch (Throwable ignored) {}

            BufferedImage img = shadowSkinCache.get(victimUUID);
            if (img == null) {
                File skinFile = new File(skinDirectory, victimUUID.toString() + ".png");
                if (skinFile.exists()) {
                    try {
                        img = ImageIO.read(skinFile);
                    } catch (Throwable ignored) {}
                }
            }
            if (img == null) {
                img = ShadowSkinTransformer.createDefaultShadowSkin(modelType);
                shadowSkinCache.put(victimUUID, img);
            }

            String texturePayload = encodeTexturePayload(victimUUID, victimName, img, modelType);
            soul.setSkinTexture(texturePayload);
            soul.setModelType(modelType);
            soul.setTransformVersion(2);
        } catch (Throwable t) {
            plugin.getLogger().warning("Error applying immediate local skin: " + t.getMessage());
        }
    }

    /**
     * Loads a permanently saved shadow skin from disk, or transforms and caches it if missing.
     */
    public BufferedImage getOrLoadShadowSkin(ExtractedSoul soul) {
        UUID uuid = soul.getVictimUUID();
        BufferedImage cached = shadowSkinCache.get(uuid);
        if (cached != null) return cached;

        File skinFile = new File(skinDirectory, uuid.toString() + ".png");
        if (skinFile.exists()) {
            try {
                BufferedImage loaded = ImageIO.read(skinFile);
                if (loaded != null) {
                    shadowSkinCache.put(uuid, loaded);
                    return loaded;
                }
            } catch (IOException e) {
                plugin.getLogger().warning("Could not read saved shadow skin for " + uuid + ": " + e.getMessage());
            }
        }

        // Generate and save if file was missing
        BufferedImage generated = ShadowSkinTransformer.createDefaultShadowSkin(soul.getModelType());
        try {
            ImageIO.write(generated, "PNG", skinFile);
        } catch (IOException ignored) {}

        shadowSkinCache.put(uuid, generated);
        return generated;
    }

    /**
     * Captures a live player's skin image and detects model type (classic vs slim).
     */
    public SkinCaptureResult capturePlayerSkin(Player player) {
        String modelType = "classic";
        String sourceId = "default";
        BufferedImage skinImage = null;

        try {
            PlayerProfile profile = player.getPlayerProfile();
            PlayerTextures textures = profile.getTextures();

            if (textures != null && textures.getSkinModel() != null) {
                if (textures.getSkinModel() == PlayerTextures.SkinModel.SLIM) {
                    modelType = "slim";
                }
            }

            // Method A: Download skin via PlayerTextures URL
            if (textures != null && textures.getSkin() != null) {
                URL skinUrl = textures.getSkin();
                sourceId = skinUrl.toString();
                skinImage = downloadSkin(skinUrl);
            }

            // Method B: Parse from textures Property Base64
            if (skinImage == null) {
                for (ProfileProperty prop : profile.getProperties()) {
                    if ("textures".equals(prop.getName())) {
                        String json = new String(Base64.getDecoder().decode(prop.getValue()), StandardCharsets.UTF_8);
                        sourceId = prop.getValue();
                        if (json.contains("\"model\":\"slim\"")) {
                            modelType = "slim";
                        }
                        String url = extractUrlFromJson(json);
                        if (url != null) {
                            skinImage = downloadSkin(new URL(url));
                        }
                        break;
                    }
                }
            }
            // Method C: SkinsRestorer plugin API (reflection, zero hard dependency)
            if (skinImage == null && Bukkit.getPluginManager().getPlugin("SkinsRestorer") != null) {
                try {
                    Class<?> providerCls = Class.forName("net.skinsrestorer.api.SkinsRestorerProvider");
                    Object api = providerCls.getMethod("get").invoke(null);
                    Object playerStorage = api.getClass().getMethod("getPlayerStorage").invoke(api);
                    Object optSkinProp = playerStorage.getClass().getMethod("getSkinForPlayer", UUID.class, String.class)
                            .invoke(playerStorage, player.getUniqueId(), player.getName());
                    if (optSkinProp instanceof java.util.Optional<?> opt && opt.isPresent()) {
                        Object skinProp = opt.get();
                        String value = (String) skinProp.getClass().getMethod("getValue").invoke(skinProp);
                        if (value != null && !value.isEmpty()) {
                            String json = new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
                            sourceId = "skinsrestorer:" + player.getName();
                            if (json.contains("\"model\":\"slim\"")) modelType = "slim";
                            String url = extractUrlFromJson(json);
                            if (url != null) {
                                skinImage = downloadSkin(new URL(url));
                            }
                        }
                    }
                } catch (Throwable srEx) {
                    plugin.getLogger().fine("SkinsRestorer lookup skipped: " + srEx.getMessage());
                }
            }

            // Method D: Mojang / Minotar Username Lookup (supports offline-mode / cracked servers with real usernames)
            if (skinImage == null) {
                skinImage = downloadSkinByUsername(player.getName());
                if (skinImage != null) {
                    sourceId = "username:" + player.getName();
                }
            }

            // Method E: Official Default Steve Texture fallback (so even offline bots get real clothing/face details)
            if (skinImage == null) {
                skinImage = downloadSkin(new URL("https://textures.minecraft.net/texture/31f477eb1a7beee631c2ca64d06f8f68fa93a3386d04452ab27f43acdf1b60cb"));
                if (skinImage != null) {
                    sourceId = "mojang-default-steve";
                }
            }
        } catch (Throwable t) {
            plugin.getLogger().warning("Skin capture exception for " + player.getName() + ": " + t.getMessage());
        }

        if (skinImage == null) {
            skinImage = ShadowSkinTransformer.createDefaultShadowSkin(modelType);
        }

        return new SkinCaptureResult(skinImage, modelType, sourceId);
    }

    /**
     * Fetches a player's real skin PNG by Minecraft username via Mojang API / Minotar.
     */
    private BufferedImage downloadSkinByUsername(String username) {
        if (username == null || username.isEmpty()) return null;
        try {
            URL minotarUrl = new URL("https://minotar.net/skin/" + java.net.URLEncoder.encode(username, StandardCharsets.UTF_8));
            BufferedImage img = downloadSkin(minotarUrl);
            if (img != null && img.getWidth() == 64 && (img.getHeight() == 64 || img.getHeight() == 32)) {
                return img;
            }
        } catch (Throwable ignored) {}

        try {
            URL profileLookup = new URL("https://api.mojang.com/users/profiles/minecraft/" + java.net.URLEncoder.encode(username, StandardCharsets.UTF_8));
            HttpURLConnection conn = (HttpURLConnection) profileLookup.openConnection();
            conn.setRequestProperty("User-Agent", "SoulStone-ShadowMonarch/1.0");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            if (conn.getResponseCode() == 200) {
                String body = new String(conn.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                JsonObject obj = JsonParser.parseString(body).getAsJsonObject();
                if (obj.has("id")) {
                    String id = obj.get("id").getAsString();
                    URL sessionUrl = new URL("https://sessionserver.mojang.com/session/minecraft/profile/" + id);
                    HttpURLConnection sConn = (HttpURLConnection) sessionUrl.openConnection();
                    sConn.setRequestProperty("User-Agent", "SoulStone-ShadowMonarch/1.0");
                    sConn.setConnectTimeout(4000);
                    sConn.setReadTimeout(4000);
                    if (sConn.getResponseCode() == 200) {
                        String sBody = new String(sConn.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                        JsonObject sObj = JsonParser.parseString(sBody).getAsJsonObject();
                        if (sObj.has("properties")) {
                            for (var el : sObj.getAsJsonArray("properties")) {
                                JsonObject prop = el.getAsJsonObject();
                                if ("textures".equals(prop.get("name").getAsString())) {
                                    String json = new String(Base64.getDecoder().decode(prop.get("value").getAsString()), StandardCharsets.UTF_8);
                                    String url = extractUrlFromJson(json);
                                    if (url != null) {
                                        return downloadSkin(new URL(url));
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /**
     * Downloads skin image bytes from Mojang textures server with timeout and error handling.
     */
    private BufferedImage downloadSkin(URL url) {
        if (url == null) return null;
        String key = url.toString();
        BufferedImage cached = downloadedSkinCache.get(key);
        if (cached != null) return cached;

        try {
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestProperty("User-Agent", "SoulStone-ShadowMonarch/1.0");
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(5000);
            conn.connect();

            if (conn.getResponseCode() == 200) {
                try (InputStream in = conn.getInputStream()) {
                    BufferedImage downloaded = ImageIO.read(in);
                    if (downloaded != null) {
                        downloadedSkinCache.put(key, downloaded);
                        return downloaded;
                    }
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Could not download skin from " + url + ": " + e.getMessage());
        }
        return null;
    }

    /**
     * Encodes a transformed skin image as a valid Base64 Minecraft texture payload.
     */
    public String encodeTexturePayload(UUID uuid, String name, BufferedImage image, String modelType) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, "PNG", baos);
            String imageBase64 = Base64.getEncoder().encodeToString(baos.toByteArray());

            // Create JSON texture specification with data URI
            boolean isSlim = "slim".equalsIgnoreCase(modelType);
            String json = "{\"timestamp\":" + System.currentTimeMillis() + ","
                    + "\"profileId\":\"" + uuid.toString().replace("-", "") + "\","
                    + "\"profileName\":\"" + name + "\","
                    + "\"textures\":{\"SKIN\":{\"url\":\"data:image/png;base64," + imageBase64 + "\""
                    + (isSlim ? ",\"metadata\":{\"model\":\"slim\"}" : "")
                    + "}}}";

            return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return "";
        }
    }

    private String extractUrlFromJson(String json) {
        int idx = json.indexOf("\"url\":\"");
        if (idx != -1) {
            int start = idx + 7;
            int end = json.indexOf("\"", start);
            if (end != -1) {
                return json.substring(start, end);
            }
        }
        return null;
    }

    public static class MineskinResult {
        public final String value;
        public final String signature;
        public final String url;

        public MineskinResult(String value, String signature, String url) {
            this.value = value;
            this.signature = signature;
            this.url = url;
        }
    }

    /**
     * Uploads the transformed skin to the Mineskin API asynchronously to obtain
     * genuine Mojang-signed texture payload and RSA signature.
     */
    public CompletableFuture<MineskinResult> uploadToMineskin(BufferedImage image, String modelType) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ImageIO.write(image, "PNG", baos);
                byte[] imgBytes = baos.toByteArray();

                String boundary = "----MineskinBoundary" + System.currentTimeMillis();
                URL uploadUrl = new URL("https://api.mineskin.org/generate/upload");
                HttpURLConnection conn = (HttpURLConnection) uploadUrl.openConnection();
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", "SoulStone-ShadowMonarch/1.0");
                conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);

                String modelParam = "slim".equalsIgnoreCase(modelType) ? "slim" : "steve";

                ByteArrayOutputStream bodyStream = new ByteArrayOutputStream();
                // 1. file part
                bodyStream.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                bodyStream.write(("Content-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\n").getBytes(StandardCharsets.UTF_8));
                bodyStream.write(("Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                bodyStream.write(imgBytes);
                bodyStream.write(("\r\n").getBytes(StandardCharsets.UTF_8));

                // 2. visibility part (0 = unlisted)
                bodyStream.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                bodyStream.write(("Content-Disposition: form-data; name=\"visibility\"\r\n\r\n0\r\n").getBytes(StandardCharsets.UTF_8));

                // 3. model part
                bodyStream.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
                bodyStream.write(("Content-Disposition: form-data; name=\"model\"\r\n\r\n" + modelParam + "\r\n").getBytes(StandardCharsets.UTF_8));

                // end boundary
                bodyStream.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

                byte[] bodyBytes = bodyStream.toByteArray();
                conn.setFixedLengthStreamingMode(bodyBytes.length);

                try (java.io.OutputStream os = conn.getOutputStream()) {
                    os.write(bodyBytes);
                    os.flush();
                }

                int responseCode = conn.getResponseCode();
                if (responseCode >= 200 && responseCode < 300) {
                    try (InputStream is = conn.getInputStream()) {
                        String jsonResp = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                        JsonObject root = JsonParser.parseString(jsonResp).getAsJsonObject();
                        if (root.has("data") && root.getAsJsonObject("data").has("texture")) {
                            JsonObject tex = root.getAsJsonObject("data").getAsJsonObject("texture");
                            String val = tex.get("value").getAsString();
                            String sig = tex.has("signature") ? tex.get("signature").getAsString() : null;
                            String url = tex.has("url") ? tex.get("url").getAsString() : null;
                            return new MineskinResult(val, sig, url);
                        }
                    }
                } else {
                    plugin.getLogger().warning("[SoulStone] Mineskin upload returned HTTP " + responseCode);
                }
            } catch (Throwable t) {
                plugin.getLogger().info("[SoulStone] Notice: Mineskin online signing unavailable (" + t.getMessage() + "), using local shadow skin.");
            }
            return null;
        });
    }

    public static class SkinCaptureResult {
        public final BufferedImage skinImage;
        public final String modelType;
        public final String sourceIdentifier;

        public SkinCaptureResult(BufferedImage skinImage, String modelType, String sourceIdentifier) {
            this.skinImage = skinImage;
            this.modelType = modelType;
            this.sourceIdentifier = sourceIdentifier;
        }
    }
}
