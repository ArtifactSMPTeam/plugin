package de.artifactsmp;

import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Stellt das Resourcepack bereit (eingebauter Mini-Webserver oder eigene URL) und schickt es beim Beitritt. */
public final class ResourcePackManager implements Listener {

    private final ArtifactSMP plugin;
    private HttpServer server;
    private ExecutorService executor;
    private String url;
    private String hash;
    private UUID packId;
    private byte[] data;
    private String status = "nicht gestartet";

    public ResourcePackManager(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    public void start() {
        url = null;
        data = null;
        hash = "";
        status = "deaktiviert (config.yml)";
        FileConfiguration c = plugin.getConfig();
        if (!c.getBoolean("resourcepack.enabled", true)) return;
        try {
            File file = new File(plugin.getDataFolder(), "resourcepack.zip");
            boolean urlMode = "url".equalsIgnoreCase(c.getString("resourcepack.mode", "self_host"));
            if (file.isFile()) {
                data = Files.readAllBytes(file.toPath());
                hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(data));
            } else if (!urlMode) {
                status = "keine resourcepack.zip im Plugin-Ordner";
                plugin.getLogger().warning("Keine resourcepack.zip in " + plugin.getDataFolder().getPath()
                        + " gefunden - lege die Datei dort ab und nutze /load.");
                return;
            }

            if (urlMode) {
                url = c.getString("resourcepack.url", "");
                if (data == null) hash = c.getString("resourcepack.sha1", "");
                if (url == null || url.isBlank()) {
                    status = "mode: url, aber 'resourcepack.url' ist leer";
                    plugin.getLogger().warning("Resourcepack: mode ist 'url', aber 'resourcepack.url' ist leer.");
                    url = null;
                    return;
                }
            } else {
                String address = c.getString("resourcepack.public_address", "");
                if (address == null || address.isBlank()) address = plugin.getServer().getIp();
                if (address == null || address.isBlank()) {
                    status = "'resourcepack.public_address' in config.yml ist leer";
                    plugin.getLogger().warning("Resourcepack: 'resourcepack.public_address' in config.yml ist leer - "
                            + "trage die oeffentliche IP/Domain deines Servers ein und nutze /load.");
                    return;
                }
                int port = c.getInt("resourcepack.port", 8163);
                executor = Executors.newFixedThreadPool(2);
                server = HttpServer.create(new InetSocketAddress(c.getString("resourcepack.bind", "0.0.0.0"), port), 0);
                final byte[] served = data;
                server.createContext("/", exchange -> {
                    try {
                        exchange.getResponseHeaders().add("Content-Type", "application/zip");
                        exchange.sendResponseHeaders(200, served.length);
                        try (OutputStream os = exchange.getResponseBody()) {
                            os.write(served);
                        }
                    } finally {
                        exchange.close();
                    }
                });
                server.setExecutor(executor);
                server.start();
                url = "http://" + address + ":" + port + "/artifactsmp-" + hash.substring(0, 10) + ".zip";
            }
            packId = UUID.nameUUIDFromBytes(("artifactsmp:" + hash + url).getBytes(StandardCharsets.UTF_8));
            status = "bereit" + (data != null ? " (" + (data.length / 1024) + " KB)" : "") + " - " + url;
            plugin.getLogger().info("Resourcepack bereit: " + url + (hash.isEmpty() ? "" : " (SHA-1 " + hash + ")"));
        } catch (Exception ex) {
            status = "Fehler: " + ex.getMessage();
            plugin.getLogger().severe("Resourcepack konnte nicht bereitgestellt werden: " + ex.getMessage());
            url = null;
        }
    }

    public boolean ready() {
        return url != null && !url.isBlank();
    }

    public String status() {
        return status;
    }

    public String hash() {
        return hash;
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    public boolean send(Player p) {
        if (url == null || url.isBlank()) return false;
        FileConfiguration c = plugin.getConfig();
        ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(packId, URI.create(url), hash == null ? "" : hash);
        ResourcePackRequest req = ResourcePackRequest.resourcePackRequest()
                .packs(info)
                .required(c.getBoolean("resourcepack.required", true))
                .prompt(MiniMessage.miniMessage().deserialize(c.getString("resourcepack.prompt", "Bitte lade das Waffen-Resourcepack.")))
                .replace(false)
                .build();
        p.sendResourcePacks(req);
        return true;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) send(p);
        }, 20L);
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        if (e.getStatus() == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD) {
            e.getPlayer().sendMessage(Component.text("Das Waffen-Resourcepack konnte nicht geladen werden. Melde dich bei einem Admin.", NamedTextColor.RED));
        }
    }
}
