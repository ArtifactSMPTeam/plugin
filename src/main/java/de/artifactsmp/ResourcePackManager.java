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
                        + " gefunden - lege die Datei dort ab und nutze /a load.");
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
                            + "trage die oeffentliche IP/Domain deines Servers ein und nutze /a load.");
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
                    long t0 = System.nanoTime();
                    String path = exchange.getRequestURI().getPath();
                    String who = exchange.getRemoteAddress() == null ? "?" : exchange.getRemoteAddress().getAddress().getHostAddress();
                    String ua = exchange.getRequestHeaders().getFirst("User-Agent");
                    lastRequest.put(who, System.currentTimeMillis());
                    int code = 200;
                    long sent = 0;
                    String err = null;
                    try {
                        byte[] body = served.get(path);
                        if (body == null) {
                            body = fallback;
                            dbg("HTTP: unbekannter Pfad " + path + " von " + who + " -> liefere Haupt-Pack");
                        }
                        exchange.getResponseHeaders().add("Content-Type", "application/zip");
                        exchange.getResponseHeaders().add("Cache-Control", "no-cache");
                        if ("HEAD".equalsIgnoreCase(exchange.getRequestMethod())) {
                            exchange.sendResponseHeaders(200, -1);
                            return;
                        }
                        exchange.sendResponseHeaders(200, body.length);
                        try (OutputStream os = exchange.getResponseBody()) {
                            os.write(body);
                            sent = body.length;
                        } catch (java.io.IOException ex) {
                            err = "Download abgebrochen: " + ex.getMessage();
                        }
                    } catch (Throwable ex) {
                        code = 500;
                        err = ex.getClass().getSimpleName() + ": " + ex.getMessage();
                    } finally {
                        exchange.close();
                        dbg("HTTP " + exchange.getRequestMethod() + " " + path + " von " + who + " (" + (ua == null ? "kein User-Agent" : ua) + ") -> "
                                + code + ", " + sent + " Bytes in " + (System.nanoTime() - t0) / 1_000_000 + " ms" + (err == null ? "" : " | FEHLER " + err));
                    }
                });
                server.setExecutor(executor);
                server.start();
                dbg("HTTP-Server laeuft auf " + c.getString("resourcepack.bind", "0.0.0.0") + ":" + port + " (oeffentlich: " + address + ")");
                final String addr = address;
                plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        java.net.InetAddress[] ips = java.net.InetAddress.getAllByName(addr);
                        StringBuilder sb = new StringBuilder();
                        for (java.net.InetAddress ip : ips) sb.append(sb.length() > 0 ? ", " : "").append(ip.getHostAddress());
                        dbg("DNS: " + addr + " -> " + sb);
                    } catch (Exception ex) {
                        plugin.getLogger().warning("Resourcepack: Die Adresse '" + addr + "' (resourcepack.public_address) laesst sich nicht aufloesen. "
                                + "Hat sie nur einen SRV-Eintrag fuer Minecraft, aber keinen A-Eintrag? Dann kann kein Spieler das Pack laden. "
                                + "Trage die IP des Servers (oder eine Domain mit A-Eintrag) ein und nutze /a load.");
                    }
                });
                selfTest(port, main);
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
            for (Pack pk : all) {
                if (pk.data != null) dbg(pk.file + ": " + pk.data.length + " Bytes, SHA-1 " + pk.hash + ", id " + pk.id + ", pack.mcmeta = " + mcmeta(pk.data));
            }
            for (Map.Entry<String, Pack> en : perPlayer.entrySet()) {
                plugin.getLogger().info("Eigenes Resourcepack fuer " + en.getKey() + ": " + en.getValue().file + " -> " + en.getValue().url);
            }
        } catch (Exception ex) {
            status = "error: " + ex.getMessage();
            plugin.getLogger().severe("Resourcepack konnte nicht bereitgestellt werden: " + ex.getMessage());
            main = null;
        }
    }

    // ------------------------------------------------------------------ Debug

    /** Debug-Ausgaben an? (config.yml: debug.resourcepack, live umschaltbar mit /a debug) */
    boolean debug() {
        return plugin.getConfig().getBoolean("debug.resourcepack", true);
    }

    private void dbg(String msg) {
        if (debug()) plugin.getLogger().info("[Pack-Debug] " + msg);
    }

    /** pack.mcmeta aus dem Zip lesen (fuer die Debug-Ausgabe). */
    private static String mcmeta(byte[] zip) {
        try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            java.util.zip.ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if (e.getName().equals("pack.mcmeta")) return new String(z.readAllBytes(), StandardCharsets.UTF_8).replaceAll("\\s+", " ");
            }
            return "FEHLT (kein pack.mcmeta im Zip-Hauptordner!)";
        } catch (Exception ex) {
            return "nicht lesbar: " + ex.getMessage();
        }
    }

    /** Laedt das Pack einmal ueber localhost und vergleicht die Pruefsumme. */
    private void selfTest(int port, Pack pack) {
        if (!debug() || pack == null || pack.data == null || pack.url == null) return;
        String local = pack.url.replaceFirst("^http://[^/]+", "http://127.0.0.1:" + port);
        String pub = pack.url;
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
            for (String u : new String[]{local, pub}) {
                long t0 = System.nanoTime();
                try {
                    java.net.HttpURLConnection con = (java.net.HttpURLConnection) URI.create(u).toURL().openConnection();
                    con.setConnectTimeout(5000);
                    con.setReadTimeout(10000);
                    byte[] got;
                    try (java.io.InputStream in = con.getInputStream()) {
                        got = in.readAllBytes();
                    }
                    String h = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(got));
                    dbg("Selbsttest " + u + ": HTTP " + con.getResponseCode() + ", " + got.length + " Bytes, SHA-1 "
                            + (h.equals(pack.hash) ? "stimmt" : "FALSCH (" + h + ")") + ", " + (System.nanoTime() - t0) / 1_000_000 + " ms");
                } catch (Exception ex) {
                    dbg("Selbsttest " + u + ": FEHLER " + ex.getClass().getSimpleName() + ": " + ex.getMessage()
                            + (u.equals(pub) ? " (von innen evtl. normal - wichtig ist, dass Spieler die URL erreichen)" : ""));
                }
            }
        });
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
        String name = plugin.apostles().realName(p);
        Pack own = perPlayer.get(name.toLowerCase(Locale.ROOT));
        if (own != null) return own;
        if (worthyPack != null) {
            for (String n : worthyNames()) if (n.equalsIgnoreCase(name)) return worthyPack;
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
        sentAt.put(p.getUniqueId(), System.currentTimeMillis());
        dbg("Sende an " + p.getName() + " (Client-Protokoll " + clientInfo(p) + "): " + pack.file + " -> " + pack.url + " SHA-1 " + pack.hash
                + " id " + pack.id + (c.getBoolean("resourcepack.required", true) ? " (Pflicht)" : ""));
        return true;
    }

    private final Map<UUID, Long> sentAt = new HashMap<>();
    /** Letzte HTTP-Anfrage je IP (zeigt, ob ein Spieler den Pack-Server ueberhaupt erreicht). */
    private final Map<String, Long> lastRequest = new java.util.concurrent.ConcurrentHashMap<>();

    private static String clientInfo(Player p) {
        try {
            return p.getProtocolVersion() + (p.getClientBrandName() == null ? "" : ", " + p.getClientBrandName());
        } catch (Throwable t) {
            return "?";
        }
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
        Long t = sentAt.get(p.getUniqueId());
        dbg("Status von " + p.getName() + ": " + st + " (Pack " + e.getID() + ")" + (t == null ? "" : " nach " + (System.currentTimeMillis() - t) + " ms"));
        switch (st) {
            case FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED -> {
                int n = retries.merge(p.getUniqueId(), 1, Integer::sum);
                if (st == PlayerResourcePackStatusEvent.Status.FAILED_DOWNLOAD && p.getAddress() != null) {
                    String ip = p.getAddress().getAddress().getHostAddress();
                    Long req = lastRequest.get(ip);
                    Long sent = sentAt.get(p.getUniqueId());
                    if (req == null || sent == null || req < sent) {
                        plugin.getLogger().warning("Resourcepack: " + p.getName() + " (" + ip + ") hat den Pack-Server gar nicht erreicht (keine Anfrage angekommen). "
                                + "Ursache liegt im Netzwerk: Adresse '" + plugin.getConfig().getString("resourcepack.public_address", "")
                                + "' nicht aufloesbar (nur SRV-Eintrag?) oder Port " + plugin.getConfig().getInt("resourcepack.port", 8163) + " beim Hoster nicht freigegeben.");
                    }
                }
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
