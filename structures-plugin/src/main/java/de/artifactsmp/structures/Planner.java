package de.artifactsmp.structures;

import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.generator.BiomeProvider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/** Waehlt Standorte nach Biom (ohne Chunks zu laden) innerhalb des konfigurierten Bereichs. */
final class Planner {
    private final StructuresPlugin plugin;

    Planner(StructuresPlugin plugin) {
        this.plugin = plugin;
    }

    static final class Choice {
        int x, z;          // Mitte
        double score;
    }

    /** Bereichs-Test fuer ein Rechteck [x0,x1]x[z0,z1] (Weltkoordinaten). */
    boolean inArea(int x0, int z0, int x1, int z1) {
        Area a = plugin.area();
        double hiMax = a.max / 2.0, loMin = a.min / 2.0;
        if (x0 < a.cx - hiMax || x1 > a.cx + hiMax || z0 < a.cz - hiMax || z1 > a.cz + hiMax) return false;
        // darf das innere Quadrat nicht beruehren
        boolean overlapX = x1 > a.cx - loMin && x0 < a.cx + loMin;
        boolean overlapZ = z1 > a.cz - loMin && z0 < a.cz + loMin;
        return !(overlapX && overlapZ);
    }

    Choice choose(World world, StructureDef def, Collection<Site> others) {
        Area a = plugin.area();
        int[] ext = def.extent();
        int halfW = (ext[2] - ext[0]) / 2 + def.blend + 4, halfL = (ext[3] - ext[1]) / 2 + def.blend + 4;
        // Biome mit Gewicht ("snowy_taiga:1.0"): bevorzugte Biome zaehlen mehr
        java.util.Map<String, Double> wanted = new java.util.HashMap<>();
        for (String b : def.biomes) {
            String n = b.toLowerCase(Locale.ROOT).replace("minecraft:", "");
            double w = 1.0;
            int c = n.indexOf(':');
            if (c > 0) { w = Double.parseDouble(n.substring(c + 1)); n = n.substring(0, c); }
            wanted.put(n, w);
        }
        boolean strict = plugin.getConfig().getBoolean("generation.strict_biomes", true);
        boolean ocean = "sea".equals(def.anchor);
        BiomeProvider bp = null;
        try {
            bp = world.vanillaBiomeProvider();
        } catch (Throwable t) {
            plugin.getLogger().warning("Biom-Abfrage ohne Chunks nicht moeglich, Standorte werden ohne Biom gewaehlt: " + t);
        }
        Random rnd = new Random(world.getSeed() ^ def.id.hashCode() * 0x9E3779B97F4A7C15L);
        Choice best = null;
        int tries = plugin.getConfig().getInt("generation.search_tries", 40000);
        for (int i = 0; i < tries; i++) {
            int x = (int) (a.cx + (rnd.nextDouble() - 0.5) * a.max);
            int z = (int) (a.cz + (rnd.nextDouble() - 0.5) * a.max);
            if (!inArea(x - halfW, z - halfL, x + halfW, z + halfL)) continue;
            boolean tooClose = false;
            for (Site o : others) {
                if (o.id.equals(def.id) || !o.world.equals(world.getName())) continue;
                double need = plugin.getConfig().getInt("world.min_distance", 350);
                if (Math.hypot(o.x - x, o.z - z) < need) { tooClose = true; break; }
            }
            if (tooClose) continue;
            double score;
            if (bp == null) score = 0;
            else {
                // schneller Vorab-Test: liegt die Mitte im richtigen Biom?
                String key = bp.getBiome(world, x, ocean ? world.getSeaLevel() - 4 : world.getSeaLevel() + 8, z).getKey().getKey();
                if (!wanted.containsKey(key)) { if (strict) continue; score = 0; }
                else score = score(world, bp, x, z, halfW, halfL, wanted, ocean);
            }
            if (strict && score < def.minBiomeScore) continue;
            if (best == null || score > best.score) {
                best = new Choice();
                best.x = x; best.z = z; best.score = score;
            }
            if (score >= 0.92) break;
        }
        return best;
    }

    private double score(World world, BiomeProvider bp, int x, int z, int hw, int hl, java.util.Map<String, Double> wanted, boolean ocean) {
        double good = 0;
        int n = 0;
        int y = ocean ? world.getSeaLevel() - 4 : world.getSeaLevel() + 8;
        boolean centerOk = false;
        for (int ix = -2; ix <= 2; ix++) {
            for (int iz = -2; iz <= 2; iz++) {
                int sx = x + ix * hw / 2, sz = z + iz * hl / 2;
                Biome b = bp.getBiome(world, sx, y, sz);
                String key = b.getKey().getKey();
                boolean ok = wanted.containsKey(key);
                if (!ocean && (key.contains("ocean") || key.equals("river"))) ok = false;
                if (ok) good += wanted.get(key);
                if (ix == 0 && iz == 0) centerOk = ok;
                n++;
            }
        }
        double s = good / (double) n;
        return centerOk ? s : s * 0.5;
    }

    static List<String> order(Collection<StructureDef> defs) {
        // seltene Biome zuerst (Kirschhain, Meer, Wueste, Eis), dann der Rest
        List<String> out = new ArrayList<>();
        for (String id : new String[]{"blood_moon_katana", "poseidons_trident", "chronos_zepter", "frost_scythe", "dragons_crossbow", "bergspalter", "thunder_hammer", "shadow_blade"})
            for (StructureDef d : defs) if (d.id.equals(id)) out.add(id);
        for (StructureDef d : defs) if (!out.contains(d.id)) out.add(d.id);
        return out;
    }

    record Area(double cx, double cz, double min, double max) {
    }
}
