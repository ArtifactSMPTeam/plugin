package de.artifactsmp.structures;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Ein geplanter / gebauter Standort. x,z = Mitte des Hauptteils. */
final class Site {
    final String id;
    String world;
    int x, z;
    boolean built;
    boolean started;     // per Befehl zum Bauen in die Warteschlange gestellt (wird nach Neustart fortgesetzt)
    int goldX, goldY, goldZ;
    boolean hasGold;
    double score;
    long builtAt;
    int lootY0;
    java.util.List<Integer> pieceY0 = new java.util.ArrayList<>();   // Welt-y jedes Bauteils (fuer Werkzeuge/Rundflug)

    Site(String id) {
        this.id = id;
    }

    static Map<String, Site> load(File f) {
        Map<String, Site> out = new LinkedHashMap<>();
        if (!f.exists()) return out;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        ConfigurationSection s = y.getConfigurationSection("sites");
        if (s == null) return out;
        for (String id : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(id);
            if (c == null) continue;
            Site site = new Site(id);
            site.world = c.getString("world", "world");
            site.x = c.getInt("x"); site.z = c.getInt("z");
            site.built = c.getBoolean("built");
            site.started = c.getBoolean("started", false);
            site.score = c.getDouble("biome_score");
            site.builtAt = c.getLong("built_at");
            site.lootY0 = c.getInt("y0");
            site.pieceY0 = new java.util.ArrayList<>(c.getIntegerList("pieces_y0"));
            if (c.isConfigurationSection("gold")) {
                site.hasGold = true;
                site.goldX = c.getInt("gold.x"); site.goldY = c.getInt("gold.y"); site.goldZ = c.getInt("gold.z");
            }
            out.put(id, site);
        }
        return out;
    }

    static void save(File f, Map<String, Site> sites) {
        YamlConfiguration y = new YamlConfiguration();
        y.options().setHeader(java.util.List.of("Standorte der ArtifactSMP-Strukturen. Nicht von Hand aendern, ausser du weisst was du tust.",
                "built: true = schon gebaut (wird nie doppelt gebaut). Loeschen eines Eintrags baut die Struktur NICHT ab."));
        for (Site s : sites.values()) {
            String p = "sites." + s.id + ".";
            y.set(p + "world", s.world);
            y.set(p + "x", s.x);
            y.set(p + "z", s.z);
            y.set(p + "built", s.built);
            if (s.started && !s.built) y.set(p + "started", true);
            y.set(p + "biome_score", Math.round(s.score * 100) / 100.0);
            if (s.builtAt > 0) y.set(p + "built_at", s.builtAt);
            y.set(p + "y0", s.lootY0);
            if (!s.pieceY0.isEmpty()) y.set(p + "pieces_y0", s.pieceY0);
            if (s.hasGold) {
                y.set(p + "gold.x", s.goldX); y.set(p + "gold.y", s.goldY); y.set(p + "gold.z", s.goldZ);
            }
        }
        try {
            y.save(f);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
