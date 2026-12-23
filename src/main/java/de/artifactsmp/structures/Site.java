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
    int turns;           // Drehung in Vierteldrehungen im Uhrzeigersinn (0-3)
    int rotateTo = -1;   // Drehung laeuft: diese neue Ausrichtung ist das Ziel (wird nach einem Neustart fortgesetzt)
    boolean removing;    // Entfernen laeuft (wird nach einem Neustart fortgesetzt)
    boolean lootTaken;   // Drehen: Beutetruhen sind schon geleert, der Umbau hat begonnen
    int margin;          // so weit wurde das Gelaende rundum angepasst (fuer remove/rotate)
    ChunkSet changed;    // Chunks, die der Bau veraendert hat (nur die werden beim Entfernen/Drehen wiederhergestellt); null = aelterer Bau, unbekannt
    int altarTurns;      // so weit muessen Altaere am Goldblock nach dem Bau noch mitgedreht werden
    java.util.List<Integer> pieceY0 = new java.util.ArrayList<>();   // Welt-y jedes Bauteils (fuer Werkzeuge)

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
            site.margin = c.getInt("margin");
            site.changed = ChunkSet.decode(c.getString("chunks"));
            site.turns = Math.floorMod(c.getInt("rotation") / 90, 4);
            site.rotateTo = c.isInt("rotate_to") ? Math.floorMod(c.getInt("rotate_to") / 90, 4) : -1;
            site.removing = c.getBoolean("removing", false);
            site.lootTaken = c.getBoolean("loot_taken", false);
            site.altarTurns = Math.floorMod(c.getInt("altar_turns"), 4);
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
            if (s.margin != 0) y.set(p + "margin", s.margin);
            if (s.changed != null) y.set(p + "chunks", s.changed.encode());
            if (s.turns != 0) y.set(p + "rotation", s.turns * 90);
            if (s.rotateTo >= 0) y.set(p + "rotate_to", s.rotateTo * 90);
            if (s.removing) y.set(p + "removing", true);
            if (s.lootTaken) y.set(p + "loot_taken", true);
            if (s.altarTurns != 0) y.set(p + "altar_turns", s.altarTurns);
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
