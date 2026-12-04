package kr.woodhaven.core;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import com.sun.net.httpserver.HttpServer;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * 리소스팩(plugins/WoodhavenCore/pack.zip)을 작은 HTTP 서버로 직접 배포하고, 접속한 플레이어에게 보낸다.
 * 주소는 플레이어가 서버에 접속할 때 쓴 주소(localhost, 하마치 25.x.x.x 등)를 그대로 쓴다.
 */
final class PackServer implements Listener {

    static final UUID PACK_ID = UUID.nameUUIDFromBytes("woodhaven-pack".getBytes());

    private final WoodhavenPlugin plugin;
    private final int port;
    /** 설정에 주소가 있으면 그것을, 비어 있으면 플레이어가 접속한 주소를 쓴다 */
    private final String fixedHost;
    private HttpServer http;
    private byte[] data;
    private byte[] sha1;
    private String sha1Hex;

    PackServer(WoodhavenPlugin plugin, int port, String fixedHost) {
        this.plugin = plugin;
        this.port = port;
        this.fixedHost = fixedHost == null ? "" : fixedHost.trim();
    }

    boolean start() {
        File f = new File(plugin.getDataFolder(), "pack.zip");
        if (!f.exists()) {
            plugin.getLogger().warning("pack.zip not found; resource pack disabled");
            return false;
        }
        try {
            data = Files.readAllBytes(f.toPath());
            sha1 = MessageDigest.getInstance("SHA-1").digest(data);
            sha1Hex = HexFormat.of().formatHex(sha1);
            http = HttpServer.create(new InetSocketAddress(port), 0);
            http.createContext("/pack.zip", ex -> {
                ex.getResponseHeaders().add("Content-Type", "application/zip");
                ex.sendResponseHeaders(200, data.length);
                try (OutputStream os = ex.getResponseBody()) {
                    os.write(data);
                }
            });
            http.start();
            plugin.getLogger().info("Resource pack served on port " + port + " (sha1 " + sha1Hex + ")");
            return true;
        } catch (IOException | java.security.NoSuchAlgorithmException e) {
            plugin.getLogger().severe("Resource pack server failed: " + e);
            return false;
        }
    }

    void stop() {
        if (http != null) http.stop(0);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        InetSocketAddress vh = p.getVirtualHost();
        String host = !fixedHost.isEmpty() ? fixedHost : vh == null ? "localhost" : vh.getHostString();
        String url = "http://" + host + ":" + port + "/pack.zip?v=" + sha1Hex.substring(0, 8);
        p.setResourcePack(PACK_ID, url, sha1,
                Component.text("우드헤이븐 작물·요리·무기 그림이 담긴 리소스팩입니다", NamedTextColor.GREEN), false);
    }
}
