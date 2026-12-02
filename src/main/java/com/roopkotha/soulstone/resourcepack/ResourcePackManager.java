package com.roopkotha.soulstone.resourcepack;

import com.roopkotha.soulstone.SoulStonePlugin;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Manages automatic and on-demand resource pack delivery for the Soul Stone artifact.
 * Supports external HTTPS URLs (e.g. mc-packs.net) as well as auto-matched virtual-host
 * delivery from the embedded HTTP server.
 */
public class ResourcePackManager implements Listener {

    private static final UUID SOULSTONE_PACK_UUID =
            UUID.nameUUIDFromBytes("SoulStone-ResourcePack-v1".getBytes(StandardCharsets.UTF_8));

    private final SoulStonePlugin plugin;
    private HttpServer internalServer;
    private byte[] internalPackBytes;
    private byte[] internalPackHash;

    public ResourcePackManager(SoulStonePlugin plugin) {
        this.plugin = plugin;
        initInternalServer();
    }

    private void initInternalServer() {
        boolean enabled = plugin.getConfig().getBoolean("resource-pack.internal-server.enabled", false);
        if (!enabled) return;

        int port = plugin.getConfig().getInt("resource-pack.internal-server.port", 8086);
        loadInternalPackBytes();
        try {
            internalServer = HttpServer.create(new InetSocketAddress(port), 0);
            internalServer.createContext("/soulstone.zip", new HttpHandler() {
                @Override
                public void handle(HttpExchange exchange) throws IOException {
                    byte[] payload = internalPackBytes;
                    if (payload == null || payload.length == 0) {
                        loadInternalPackBytes();
                        payload = internalPackBytes;
                    }
                    if (payload == null || payload.length == 0) {
                        String response = "Resource pack file not found on server.";
                        exchange.sendResponseHeaders(404, response.length());
                        try (OutputStream os = exchange.getResponseBody()) {
                            os.write(response.getBytes(StandardCharsets.UTF_8));
                        }
                        return;
                    }

                    exchange.getResponseHeaders().set("Content-Type", "application/zip");
                    exchange.sendResponseHeaders(200, payload.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(payload);
                    }
                }
            });
            internalServer.setExecutor(null);
            internalServer.start();
            plugin.getLogger().info("Internal Resource Pack HTTP server running on port " + port);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Failed to start internal Resource Pack HTTP server on port " + port + ": " + e.getMessage());
        }
    }

    private void loadInternalPackBytes() {
        File[] candidates = new File[]{
                new File(plugin.getDataFolder(), "SoulStone-ResourcePack.zip"),
                new File(plugin.getDataFolder().getParentFile().getParentFile(), "SoulStone-ResourcePack.zip"),
                new File("SoulStone-ResourcePack.zip")
        };
        for (File f : candidates) {
            if (f.exists() && f.isFile()) {
                try (FileInputStream fis = new FileInputStream(f)) {
                    internalPackBytes = readAllBytes(fis);
                    internalPackHash = sha1(internalPackBytes);
                    return;
                } catch (IOException ignored) {}
            }
        }
        try (InputStream res = plugin.getResource("SoulStone-ResourcePack.zip")) {
            if (res != null) {
                internalPackBytes = readAllBytes(res);
                internalPackHash = sha1(internalPackBytes);
            }
        } catch (IOException ignored) {}
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            baos.write(buf, 0, n);
        }
        return baos.toByteArray();
    }

    private static byte[] sha1(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-1").digest(data);
        } catch (Exception e) {
            return null;
        }
    }

    public void shutdown() {
        if (internalServer != null) {
            try {
                internalServer.stop(0);
                plugin.getLogger().info("Internal Resource Pack HTTP server stopped.");
            } catch (Exception ignored) {}
            internalServer = null;
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        boolean enabled = plugin.getConfig().getBoolean("resource-pack.enabled", true);
        if (!enabled) return;

        long delayTicks = plugin.getConfig().getLong("resource-pack.delay_ticks", 60L);
        Player player = event.getPlayer();

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                sendResourcePack(player);
            }
        }, delayTicks);
    }

    /**
     * Sends the Soul Stone custom texture pack to the specified player.
     */
    public void sendResourcePack(Player player) {
        if (player == null || !player.isOnline()) return;

        String url = plugin.getConfig().getString("resource-pack.external-url", "");
        if (url == null || url.trim().isEmpty()) {
            url = plugin.getConfig().getString("resource-pack.url", "https://files.catbox.moe/4ycpd1.zip");
        }

        byte[] hashBytes = null;
        if (url == null || url.trim().isEmpty()) {
            boolean internal = plugin.getConfig().getBoolean("resource-pack.internal-server.enabled", false);
            if (internal && internalServer != null) {
                int port = plugin.getConfig().getInt("resource-pack.internal-server.port", 8086);
                String host = resolvePlayerHost(player);
                url = "http://" + host + ":" + port + "/soulstone.zip";
                hashBytes = internalPackHash;
            }
        }

        if (url == null || url.trim().isEmpty()) {
            player.sendMessage(ChatColor.RED + "[SoulStone] Resource pack download URL is not configured.");
            return;
        }

        if (hashBytes == null) {
            String hashStr = plugin.getConfig().getString("resource-pack.hash", "8afe287e081085912a922c19cbd88a0c8648d973");
            hashBytes = parseHex(hashStr);
        }

        boolean required = plugin.getConfig().getBoolean("resource-pack.required", false);
        String prompt = plugin.getConfig().getString("resource-pack.prompt",
                "§6§l✦ SOUL STONE ARTIFACT ✦§r\n§7Please accept the resource pack to see the glowing fiery Soul Stone crystal!");

        try {
            plugin.getLogger().info("Sending Soul Stone resource pack to " + player.getName() + " -> " + url.trim());
            if (hashBytes != null && hashBytes.length == 20) {
                try {
                    player.addResourcePack(SOULSTONE_PACK_UUID, url.trim(), hashBytes, prompt, required);
                } catch (NoSuchMethodError | UnsupportedOperationException legacy) {
                    player.setResourcePack(url.trim(), hashBytes, prompt, required);
                }
            } else {
                player.setResourcePack(url.trim());
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Failed to send resource pack to " + player.getName() + ": " + e.getMessage());
        }
    }

    @EventHandler
    public void onResourcePackStatus(PlayerResourcePackStatusEvent event) {
        try {
            if (event.getID() != null && !SOULSTONE_PACK_UUID.equals(event.getID())) {
                return;
            }
        } catch (Throwable ignored) {}
        Player player = event.getPlayer();
        PlayerResourcePackStatusEvent.Status status = event.getStatus();

        switch (status) {
            case SUCCESSFULLY_LOADED:
                player.sendMessage(ChatColor.GOLD + "[SoulStone] " + ChatColor.GREEN + "✦ Soul Stone artifact texture successfully loaded!");
                break;
            case DECLINED:
                boolean required = plugin.getConfig().getBoolean("resource-pack.required", false);
                if (required) {
                    player.kickPlayer(ChatColor.RED + "You must accept the Soul Stone resource pack to play on this server!");
                } else {
                    player.sendMessage(ChatColor.GOLD + "[SoulStone] " + ChatColor.YELLOW + "Resource pack declined. Run " + ChatColor.WHITE + "/soulstone pack " + ChatColor.YELLOW + "anytime to load it!");
                }
                break;
            case FAILED_DOWNLOAD:
                player.sendMessage(ChatColor.GOLD + "[SoulStone] " + ChatColor.RED + "Failed to download Soul Stone resource pack. Please check connection or run " + ChatColor.WHITE + "/soulstone pack" + ChatColor.RED + ".");
                break;
            default:
                break;
        }
    }

    private String resolvePlayerHost(Player player) {
        try {
            InetSocketAddress vhost = player.getVirtualHost();
            if (vhost != null && vhost.getHostString() != null && !vhost.getHostString().isEmpty()) {
                return vhost.getHostString();
            }
        } catch (Throwable ignored) {}
        String host = Bukkit.getIp();
        if (host == null || host.isEmpty() || host.equals("0.0.0.0")) {
            return "127.0.0.1";
        }
        return host;
    }

    private byte[] parseHex(String hex) {
        if (hex == null || hex.length() != 40) return null;
        try {
            byte[] bytes = new byte[20];
            for (int i = 0; i < 40; i += 2) {
                bytes[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
                        + Character.digit(hex.charAt(i + 1), 16));
            }
            return bytes;
        } catch (Exception e) {
            return null;
        }
    }
}
