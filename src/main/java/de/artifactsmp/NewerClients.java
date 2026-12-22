package de.artifactsmp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Beitritt mit neueren Minecraft-Versionen als der des Servers: Das uebersetzt ViaVersion (eigenes Plugin).
 * Fehlt es, wird einmal die neueste Release-Version geladen (Hangar, sonst GitHub), per SHA-256 geprueft und als
 * plugins/ViaVersion.jar abgelegt - aktiv nach dem naechsten Neustart. Eine vorhandene ViaVersion bleibt unangetastet.
 */
final class NewerClients {

    private static final String HANGAR = "https://hangar.papermc.io/api/v1/projects/ViaVersion";
    private static final String GITHUB = "https://api.github.com/repos/ViaVersion/ViaVersion/releases/latest";

    private record Download(String version, String url, String sha256) {}

    private final ArtifactSMP plugin;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    NewerClients(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    void start() {
        if (!plugin.getConfig().getBoolean("newer_clients.install_viaversion", true)) return;
        var via = plugin.getServer().getPluginManager().getPlugin("ViaVersion");
        if (via != null) {
            plugin.getLogger().info("Neuere Minecraft-Versionen: ViaVersion " + via.getPluginMeta().getVersion() + " ist installiert.");
            return;
        }
        File dir = plugin.getDataFolder().getAbsoluteFile().getParentFile();
        File[] jars = dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).matches("viaversion.*\\.jar"));
        if (jars != null && jars.length > 0) {
            plugin.getLogger().warning("Neuere Minecraft-Versionen: " + jars[0].getName() + " liegt in plugins/, ist aber nicht geladen - bitte den Server neu starten.");
            return;
        }
        plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> install(dir.toPath().resolve("ViaVersion.jar")));
    }

    private void install(Path target) {
        Exception last = null;
        for (int source = 0; source < 2; source++) {
            Path tmp = null;
            try {
                Download d = source == 0 ? hangar() : github();
                byte[] jar = get(d.url, HttpResponse.BodyHandlers.ofByteArray());
                String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar));
                if (!sha.equalsIgnoreCase(d.sha256)) throw new IOException("Pruefsumme stimmt nicht (" + d.url + ")");
                if (!isViaVersion(jar)) throw new IOException("keine ViaVersion-Jar (" + d.url + ")");
                tmp = Files.createTempFile(plugin.getDataFolder().toPath(), "viaversion", ".tmp");
                Files.write(tmp, jar);
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                plugin.getLogger().warning("ViaVersion " + d.version + " wurde installiert (plugins/ViaVersion.jar). "
                        + "Bitte den Server EINMAL NEU STARTEN, danach koennen Spieler auch mit neueren Minecraft-Versionen beitreten.");
                return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                last = e;
            } finally {
                if (tmp != null) try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
            }
        }
        plugin.getLogger().warning("ViaVersion konnte nicht geladen werden (" + last + "). Fuer neuere Minecraft-Versionen bitte von Hand nach plugins/ legen: "
                + "https://hangar.papermc.io/ViaVersion/ViaVersion");
    }

    private Download hangar() throws Exception {
        String v = get(HANGAR + "/latestrelease", HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).trim();
        JsonObject d = json(HANGAR + "/versions/" + v).getAsJsonObject("downloads").getAsJsonObject("PAPER");
        String sha = d.getAsJsonObject("fileInfo").get("sha256Hash").getAsString();
        JsonElement url = d.get("downloadUrl");
        return new Download(v, url == null || url.isJsonNull() ? HANGAR + "/versions/" + v + "/PAPER/download" : url.getAsString(), sha);
    }

    private Download github() throws Exception {
        JsonObject r = json(GITHUB);
        JsonArray assets = r.getAsJsonArray("assets");
        for (JsonElement el : assets) {
            JsonObject a = el.getAsJsonObject();
            String name = a.get("name").getAsString();
            if (!name.matches("ViaVersion-[0-9.]+\\.jar") || !a.has("digest") || a.get("digest").isJsonNull()) continue;
            return new Download(r.get("tag_name").getAsString(), a.get("browser_download_url").getAsString(),
                    a.get("digest").getAsString().replaceFirst("^sha256:", ""));
        }
        throw new IOException("keine passende Datei im GitHub-Release");
    }

    private JsonObject json(String url) throws Exception {
        return JsonParser.parseString(get(url, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))).getAsJsonObject();
    }

    private <T> T get(String url, HttpResponse.BodyHandler<T> as) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                .header("User-Agent", "ArtifactSMP-plugin/" + plugin.getPluginMeta().getVersion()).build();
        HttpResponse<T> res = http.send(req, as);
        if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode() + " von " + url);
        return res.body();
    }

    private static boolean isViaVersion(byte[] jar) throws IOException {
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (!e.getName().equals("plugin.yml") && !e.getName().equals("paper-plugin.yml")) continue;
                if (new String(z.readAllBytes(), StandardCharsets.UTF_8).matches("(?s).*\\bname:\\s*[\"']?ViaVersion\\b.*")) return true;
            }
        }
        return false;
    }
}
