package de.artifactsmp;

import com.sun.net.httpserver.HttpServer;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.ConfigurationSection;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Stellt die Resourcepacks bereit (eingebauter Mini-Webserver oder eigene URL) und schickt sie beim Beitritt.
 * Normal bekommt jeder resourcepack.zip; unter resourcepack.player_packs kann ein Spieler ein eigenes Pack
 * bekommen (statt des normalen), z. B. ConNite: ArtifactSMP-ConNite.zip.
 */
public final class ResourcePackManager implements Listener {

    /** Ein bereitgestelltes Pack. */
    private static final class Pack {
        String file;
        byte[] data;
        String hash = "";
        String url;
        UUID id;
    }

    private final ArtifactSMP plugin;
    private HttpServer server;
    private ExecutorService executor;
    private Pack main;
    private final Map<String, Pack> perPlayer = new HashMap<>();   // Spielername (klein) -> Pack
    private Pack worthyPack;                                        // fuer worthy_players des Blutmond-Katanas
    private String status = "not started";

    public ResourcePackManager(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    private Pack load(File file) throws Exception {
        Pack p = new Pack();
        p.file = file.getName();
        p.data = Files.readAllBytes(file.toPath());
        p.hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(p.data));
        return p;
    }

    public void start() {
        main = null;
        worthyPack = null;
        perPlayer.clear();
        status = "disabled (config.yml)";
        FileConfiguration c = plugin.getConfig();
        if (!c.getBoolean("resourcepack.enabled", true)) return;
        try {
            File file = new File(plugin.getDataFolder(), "resourcepack.zip");
            boolean urlMode = "url".equalsIgnoreCase(c.getString("resourcepack.mode", "self_host"));
            if (file.isFile()) {
                main = load(file);
            } else if (!urlMode) {
                status = "no resourcepack.zip in the plugin folder";
                plugin.getLogger().warning("Keine resourcepack.zip in " + plugin.getDataFolder().getPath()
                        + " gefunden - lege die Datei dort ab und nutze /artifact load.");
                return;
            } else {
                main = new Pack();
                main.file = "resourcepack.zip";
            }

            // Eigene Packs fuer einzelne Spieler
            Map<String, Pack> byFile = new HashMap<>();
            ConfigurationSection pp = c.getConfigurationSection("resourcepack.player_packs");
            if (pp != null) {
                for (String name : pp.getKeys(false)) {
                    Pack pack = resolve(pp.getString(name, ""), name, byFile);
                    if (pack != null) perPlayer.put(name.toLowerCase(Locale.ROOT), pack);
                }
            }
            // Pack fuer die "worthy_players" aus blutmond_katana.yml
            worthyPack = resolve(c.getString("resourcepack.worthy_pack", ""), "worthy_players", byFile);

            if (urlMode) {
                main.url = c.getString("resourcepack.url", "");
                if (main.data == null) main.hash = c.getString("resourcepack.sha1", "");
                if (main.url == null || main.url.isBlank()) {
                    status = "mode: url, but 'resourcepack.url' is empty";
                    plugin.getLogger().warning("Resourcepack: mode ist 'url', aber 'resourcepack.url' ist leer.");
                    main = null;
                    return;
                }
                for (Pack pack : byFile.values()) {
                    if (pack.url == null) {
                        plugin.getLogger().warning("Resourcepack " + pack.file + ": bei mode 'url' bitte direkt den Link eintragen.");
                    }
                }
                perPlayer.values().removeIf(pk -> pk.url == null);
                if (worthyPack != null && worthyPack.url == null) worthyPack = null;
            } else {
                String address = c.getString("resourcepack.public_address", "");
                if (address == null || address.isBlank()) address = plugin.getServer().getIp();
                if (address == null || address.isBlank()) {
                    status = "'resourcepack.public_address' in config.yml is empty";
                    plugin.getLogger().warning("Resourcepack: 'resourcepack.public_address' in config.yml ist leer - "
                            + "trage die oeffentliche IP/Domain deines Servers ein und nutze /artifact load.");
                    main = null;
                    return;
                }
                int port = c.getInt("resourcepack.port", 8163);
                Map<String, byte[]> served = new HashMap<>();
                List<Pack> all = new ArrayList<>(byFile.values());
                all.add(main);
                for (Pack pack : all) {
                    if (pack.data == null) continue;
                    String path = "/artifactsmp-" + pack.hash.substring(0, 10) + ".zip";
                    pack.url = "http://" + address + ":" + port + path;
                    served.put(path, pack.data);
                }
                // genug Threads: langsame Downloads duerfen andere Spieler nicht blockieren (sonst Timeout beim Beitritt)
                executor = Executors.newCachedThreadPool();
                server = HttpServer.create(new InetSocketAddress(c.getString("resourcepack.bind", "0.0.0.0"), port), 64);
                final byte[] fallback = main.data;
                server.createContext("/", exchange -> {
                    try {
                        byte[] body = served.getOrDefault(exchange.getRequestURI().getPath(), fallback);
                        exchange.getResponseHeaders().add("Content-Type", "application/zip");
                        exchange.getResponseHeaders().add("Cache-Control", "no-cache");
                        if ("HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
                            exchange.sendResponseHeaders(200, -1);
                            return;
                        }
                        exchange.sendResponseHeaders(200, body.length);
                        try (OutputStream os = exchange.getResponseBody()) {
                            os.write(body);
                        } catch (java.io.IOException ignored) {
                            // Spieler hat den Download abgebrochen
                        }
                    } finally {
                        exchange.close();
                    }
                });
                server.setExecutor(executor);
                server.start();
            }
            List<Pack> all = new ArrayList<>(byFile.values());
            all.add(main);
            for (Pack pack : all) {
                pack.id = UUID.nameUUIDFromBytes(("artifactsmp:" + pack.hash + pack.url).getBytes(StandardCharsets.UTF_8));
            }
            status = "ready" + (main.data != null ? " (" + (main.data.length / 1024) + " KB)" : "") + " - " + main.url
                    + (perPlayer.isEmpty() ? "" : " | " + perPlayer.size() + " player pack(s)")
                    + (worthyPack == null ? "" : " | worthy: " + worthyPack.file + " -> " + String.join(", ", worthyNames()));
            plugin.getLogger().info("Resourcepack bereit: " + main.url + (main.hash.isEmpty() ? "" : " (SHA-1 " + main.hash + ")"));
            for (Map.Entry<String, Pack> en : perPlayer.entrySet()) {
                plugin.getLogger().info("Eigenes Resourcepack fuer " + en.getKey() + ": " + en.getValue().file + " -> " + en.getValue().url);
            }
        } catch (Exception ex) {
            status = "error: " + ex.getMessage();
            plugin.getLogger().severe("Resourcepack konnte nicht bereitgestellt werden: " + ex.getMessage());
            main = null;
        }
    }

    /** Datei (im Plugin-Ordner) oder Link -> Pack; gleiche Datei wird nur einmal geladen. */
    private Pack resolve(String value, String who, Map<String, Pack> byFile) throws Exception {
        if (value == null || value.isBlank()) return null;
        Pack pack = byFile.get(value);
        if (pack != null) return pack;
        if (value.startsWith("http://") || value.startsWith("https://")) {
            pack = new Pack();
            pack.file = value;
            pack.url = value;
        } else {
            File f = new File(plugin.getDataFolder(), value);
            if (!f.isFile()) {
                plugin.getLogger().warning("Resourcepack fuer " + who + ": " + value + " fehlt in "
                        + plugin.getDataFolder().getPath() + " - es wird das normale Pack geschickt.");
                return null;
            }
            pack = load(f);
        }
        byFile.put(value, pack);
        return pack;
    }

    private List<String> worthyNames() {
        WeaponConfig k = plugin.config(WeaponType.BLUTMOND_KATANA);
        return k == null ? List.of() : k.yaml().getStringList("worthy_players");
    }

    public boolean ready() {
        return main != null && main.url != null && !main.url.isBlank();
    }

    public String status() {
        return status;
    }

    /** Pruefsumme ueber alle Packs (fuer "hat sich etwas geaendert?"). */
    public String hash() {
        if (main == null) return "";
        StringBuilder sb = new StringBuilder(main.hash);
        perPlayer.keySet().stream().sorted().forEach(k -> sb.append('|').append(k).append('=').append(perPlayer.get(k).hash));
        if (worthyPack != null) sb.append("|worthy=").append(worthyPack.hash).append(worthyNames());
        return sb.toString();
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

    /** Welches Pack bekommt dieser Spieler? */
    private Pack packFor(Player p) {
        Pack own = perPlayer.get(p.getName().toLowerCase(Locale.ROOT));
        if (own != null) return own;
        if (worthyPack != null) {
            for (String n : worthyNames()) if (n.equalsIgnoreCase(p.getName())) return worthyPack;
        }
        return main;
    }

    public boolean send(Player p) {
        if (!ready()) return false;
        Pack pack = packFor(p);
        if (pack == null || pack.url == null || pack.url.isBlank()) return false;
        FileConfiguration c = plugin.getConfig();
        ResourcePackInfo info = ResourcePackInfo.resourcePackInfo(pack.id, URI.create(pack.url), pack.hash == null ? "" : pack.hash);
        ResourcePackRequest req = ResourcePackRequest.resourcePackRequest()
                .packs(info)
                .required(c.getBoolean("resourcepack.required", true))
                .prompt(MiniMessage.miniMessage().deserialize(c.getString("resourcepack.prompt", "Bitte lade das Waffen-Resourcepack.")))
                .replace(true)
                .build();
        p.sendResourcePacks(req);
        return true;
    }

    /** Letzter Pack-Status je Spieler und wie oft schon neu gesendet wurde. */
    private final Map<UUID, PlayerResourcePackStatusEvent.Status> lastStatus = new HashMap<>();
    private final Map<UUID, Integer> retries = new HashMap<>();

    /** Schickt das Pack und prueft spaeter, ob der Client geantwortet hat; sonst noch einmal senden. */
    private void sendChecked(Player p, int attempt) {
        if (!p.isOnline()) return;
        if (!ready()) {   // Pack wird gerade (neu) geladen -> gleich nochmal versuchen
            if (attempt < 10) plugin.getServer().getScheduler().runTaskLater(plugin, () -> sendChecked(p, attempt + 1), 40L);
            return;
        }
        lastStatus.remove(p.getUniqueId());
        if (!send(p)) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            if (lastStatus.get(p.getUniqueId()) == null && attempt < 3) {
                plugin.getLogger().info("Resourcepack: keine Antwort von " + p.getName() + " - sende erneut (" + (attempt + 1) + ")");
                sendChecked(p, attempt + 1);
            }
        }, 200L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        retries.remove(p.getUniqueId());
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> sendChecked(p, 0), 20L);
    }

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        lastStatus.remove(e.getPlayer().getUniqueId());
        retries.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        Player p = e.getPlayer();
        PlayerResourcePackStatusEvent.Status st = e.getStatus();
        lastStatus.put(p.getUniqueId(), st);
        switch (st) {
            case FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED -> {
                int n = retries.merge(p.getUniqueId(), 1, Integer::sum);
                plugin.getLogger().warning("Resourcepack bei " + p.getName() + ": " + st + " (Versuch " + n + ")");
                if (n <= 2) {
                    plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                        if (p.isOnline()) send(p);
                    }, 60L);
                } else {
                    p.sendMessage(Component.text(Messages.t(plugin.languages().of(p), "pack_failed"), NamedTextColor.RED));
                }
            }
            case DECLINED -> plugin.getLogger().info("Resourcepack von " + p.getName() + " abgelehnt.");
            default -> {
            }
        }
    }
}
