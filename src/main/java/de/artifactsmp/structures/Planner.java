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
        String note;
    }

    /** Bereichs-Test fuer ein Rechteck [x0,x1]x[z0,z1] (Weltkoordinaten). */
    boolean inArea(int x0, int z0, int x1, int z1) {
        return inArea(plugin.area(), x0, z0, x1, z1);
    }

    boolean inArea(Area a, int x0, int z0, int x1, int z1) {
        double hiMax = a.max / 2.0, loMin = a.min / 2.0;
        if (x0 < a.cx - hiMax || x1 > a.cx + hiMax || z0 < a.cz - hiMax || z1 > a.cz + hiMax) return false;
        // darf das innere Quadrat (um den Spawn) nicht beruehren
        boolean overlapX = x1 > a.mx() - loMin && x0 < a.mx() + loMin;
        boolean overlapZ = z1 > a.mz() - loMin && z0 < a.mz() + loMin;
        return !(overlapX && overlapZ);
    }

    long salt;

    Choice choose(World world, StructureDef def, Collection<Site> others) {
        Area a = plugin.area();
        // 1) streng im Bereich, 2) kleinere Biom-Flecken im Bereich, 3) bis zur World Border (ausserhalb des inneren Quadrats)
        Choice c = choose(world, def, others, a, def.minBiomeScore);
        if (c == null) {
            c = choose(world, def, others, a, Math.min(def.minBiomeScore, 0.25));
            if (c != null) c.note = "kleiner Biom-Fleck";
        }
        if (c == null && plugin.getConfig().getBoolean("generation.search_beyond_area", true)) {
            double border = world.getWorldBorder().getSize() - 64;
            Area big = new Area(world.getWorldBorder().getCenter().getX(), world.getWorldBorder().getCenter().getZ(), a.min(), Math.max(a.max(), border), a.mx(), a.mz());
            c = choose(world, def, others, big, Math.min(def.minBiomeScore, 0.25));
            if (c != null) c.note = "ausserhalb von max_area, aber innerhalb der World Border";
        }
        return c;
    }

    Choice choose(World world, StructureDef def, Collection<Site> others, Area a, double minScore) {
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
        Random rnd = new Random(world.getSeed() ^ def.id.hashCode() * 0x9E3779B97F4A7C15L ^ salt);
        Choice best = null;
        int tries = plugin.getConfig().getInt("generation.search_tries", 40000);
        for (int i = 0; i < tries; i++) {
            int x = (int) (a.cx + (rnd.nextDouble() - 0.5) * a.max);
            int z = (int) (a.cz + (rnd.nextDouble() - 0.5) * a.max);
            if (!inArea(a, x - halfW, z - halfL, x + halfW, z + halfL)) continue;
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
                String key = bp.getBiome(world, x, biomeY(world, def, ocean), z).getKey().getKey();
                if (!wanted.containsKey(key)) { if (strict) continue; score = 0; }
                else score = score(world, bp, x, z, halfW, halfL, wanted, ocean, biomeY(world, def, ocean));
            }
            if (strict && score < minScore) continue;
            if (best == null || score > best.score) {
                if (!farFromVanilla(world, def, x, z)) continue;
                best = new Choice();
                best.x = x; best.z = z; best.score = score;
            }
            if (score >= 0.92) break;
        }
        return best;
    }

    private static int biomeY(World world, StructureDef def, boolean ocean) {
        if (def.biomeY != null) return def.biomeY;
        return ocean ? world.getSeaLevel() - 4 : world.getSeaLevel() + 8;
    }

    /** Abstand zu Vanilla-Strukturen derselben Art (z.B. echte Uralte Staedte), damit sich nichts ueberlappt. */
    private boolean farFromVanilla(World world, StructureDef def, int x, int z) {
        if (def.avoidVanilla == null || def.avoidDistance <= 0) return true;
        try {
            org.bukkit.generator.structure.Structure st = org.bukkit.Registry.STRUCTURE.get(org.bukkit.NamespacedKey.minecraft(def.avoidVanilla));
            if (st == null) return true;
            var res = world.locateNearestStructure(new org.bukkit.Location(world, x, 0, z), st, def.avoidDistance / 16 + 2, false);
            if (res == null) return true;
            org.bukkit.Location l = res.getLocation();
            return Math.hypot(l.getX() - x, l.getZ() - z) >= def.avoidDistance;
        } catch (Throwable t) {
            plugin.getLogger().warning("Suche nach Vanilla-Struktur fehlgeschlagen: " + t);
            return true;
        }
    }

    private double score(World world, BiomeProvider bp, int x, int z, int hw, int hl, java.util.Map<String, Double> wanted, boolean ocean, int y) {
        double good = 0;
        int n = 0;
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

    record Area(double cx, double cz, double min, double max, double mx, double mz) {
        Area(double cx, double cz, double min, double max) {
            this(cx, cz, min, max, cx, cz);
        }
    }
}
