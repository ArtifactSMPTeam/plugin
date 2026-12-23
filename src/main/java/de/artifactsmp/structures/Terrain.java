package de.artifactsmp.structures;

import org.bukkit.Material;
import org.bukkit.block.data.type.Leaves;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Passt das Gelaende rund um eine Struktur an, damit sie auch am Hang, an der Kueste oder im Meer natuerlich steht:
 * Neben der Struktur darf der Boden hoechstens so weit von ihrer Bodenhoehe abweichen, wie es ein natuerlicher Hang tut
 * (zuerst flach, dann etwa 45 Grad, mit Unregelmaessigkeiten). Zu tiefes Gelaende wird aufgeschuettet, zu hohes abgetragen,
 * alles andere bleibt unveraendert. Baeume, Pflanzen und Schnee wandern mit dem Boden mit. In der Grundflaeche selbst wird
 * alles entfernt, was ueber dem Boden der Struktur steht (Bergreste, Baeume).
 */
final class Terrain {
    static final int MAX = 64;         // so weit reicht die Anpassung hoechstens
    private static final int[][] SIDES = {{0, -1}, {0, 1}, {1, 0}, {-1, 0}};
    static final int[][] FACES = {{0, 1, 0}, {0, -1, 0}, {0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}};

    /** ein Baumblock, der wieder hingestellt wird; foot = steht auf dem Boden (Stamm, kein Ast) */
    private record Part(int x, int y, int z, int id, boolean foot) {
    }

    private final Canvas cv;
    private final Schem s;
    private final int px, y0, pz, ground, blend, m, w, l, base, minY, maxY, sea;
    private final long seed;
    private final double[] dist;       // Abstand zur Grundflaeche (0 = Struktur)
    private final int[] low;           // unterste Schicht der Struktur je Spalte (-1 = keine Grundflaeche)
    private final int[] oldY, newY;
    private final boolean[] wet;
    private final List<Part> trees = new ArrayList<>();
    private final Set<Long> treeSeen = new HashSet<>();
    private Material land = Material.GRASS_BLOCK;
    long changed;
    int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;

    Terrain(Canvas cv, Schem s, int px, int y0, int pz, int ground, int blend, int margin) {
        this.cv = cv; this.s = s; this.px = px; this.y0 = y0; this.pz = pz; this.ground = ground; this.blend = blend; this.m = margin;
        w = s.w + 2 * m; l = s.l + 2 * m;
        base = y0 + ground - 1;
        minY = cv.minY; maxY = cv.maxY; sea = cv.sea;
        seed = cv.seed ^ 0x7E22A1L;
        dist = new double[w * l]; low = new int[w * l]; oldY = new int[w * l]; newY = new int[w * l]; wet = new boolean[w * l];
        Arrays.fill(dist, 1e9);
        Arrays.fill(low, -1);
        for (int z = 0; z < s.l; z++)
            for (int x = 0; x < s.w; x++) {
                if (!s.stands(x, z, ground)) continue;
                int c = x + m + (z + m) * w;
                dist[c] = 0;
                low[c] = s.lowest(x, z);
            }
        // Abstand (Chamfer, fast euklidisch)
        for (int z = 0; z < l; z++) for (int x = 0; x < w; x++) { near(x, z, -1, 0, 1); near(x, z, 0, -1, 1); near(x, z, -1, -1, 1.4142); near(x, z, 1, -1, 1.4142); }
        for (int z = l - 1; z >= 0; z--) for (int x = w - 1; x >= 0; x--) { near(x, z, 1, 0, 1); near(x, z, 0, 1, 1); near(x, z, 1, 1, 1.4142); near(x, z, -1, 1, 1.4142); }
    }

    private void near(int x, int z, int dx, int dz, double d) {
        int nx = x + dx, nz = z + dz;
        if (nx < 0 || nz < 0 || nx >= w || nz >= l) return;
        dist[x + z * w] = Math.min(dist[x + z * w], dist[nx + nz * w] + d);
    }

    /** erlaubter Hoehenunterschied zum Strukturboden in diesem Abstand */
    static double slope(double d, int blend) {
        if (d <= 2) return 0.25 * d;
        double soft = Math.min(d, blend);
        return 0.5 + (soft - 2) * 0.42 + Math.max(0, d - Math.max(2, blend));
    }

    /** Boden ohne Baeume, Pflanzen, Schnee und Wasser */
    static int groundY(Canvas cv, int x, int z) {
        int y = Math.min(cv.maxY, cv.top(x, z, Canvas.Height.MOTION));
        while (y > cv.minY && cv.is(x, y, z, Mats.LOOSE)) y--;
        return y;
    }

    // ------------------------------------------------------------------ Ablauf
    void run() {
        int n = w * l;
        for (int c = 0; c < n; c++) measure(c);
        land = commonSurface();
        for (int c = 0; c < n; c++) fell(c);
        for (int c = 0; c < n; c++) shape(c);
        for (Part t : trees) replant(t);
        for (int c = 0; c < n; c++) seal(c);
    }

    /** haeufigster Boden an Land im Umkreis */
    private Material commonSurface() {
        java.util.Map<Material, Integer> n = new java.util.HashMap<>();
        for (int c = 0; c < w * l; c += 7) {
            if (wet[c] || oldY[c] <= sea) continue;
            Material t = surfaceOf(cv.type(wx(c), oldY[c], wz(c)));
            if (t != Material.GRAVEL && t != Material.STONE) n.merge(t, 1, Integer::sum);
        }
        return n.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(Material.GRASS_BLOCK);
    }

    private int wx(int c) { return px - m + c % w; }

    private int wz(int c) { return pz - m + c / w; }

    private void measure(int c) {
        int x = wx(c), z = wz(c);
        int g = groundY(cv, x, z);
        oldY[c] = newY[c] = g;
        wet[c] = g < sea && wetAt(x, g + 1, z);
        double d = dist[c];
        if (d == 0) {
            // Struktur beginnt erst ueber dem Boden (Stufe, Platte ...): darunter auffuellen
            if (low[c] >= ground && g < y0 + low[c] - 1) newY[c] = y0 + low[c] - 1;
        } else if (d <= m) {
            double rough = 0.75 + 0.6 * Noise.fbm(x / 22.0, z / 22.0, seed);           // Hangneigung 0.75 - 1.35
            double bump = (Noise.fbm(x / 7.0, z / 7.0, seed + 5) - 0.5) * Math.min(4, d * 0.25);
            double f = slope(d, blend);
            double lo = base - f * rough + bump, hi = base + f * (rough + 0.15) + bump;
            if (g < lo) newY[c] = (int) Math.round(lo);
            else if (g > hi) newY[c] = (int) Math.round(hi);
        }
        newY[c] = Math.max(minY + 1, Math.min(maxY - 1, newY[c]));
        if (newY[c] != g || d == 0) {
            lowest = Math.min(lowest, Math.min(g, newY[c]));
            highest = Math.max(highest, Math.max(g, newY[c]));
        }
    }

    private boolean wetAt(int x, int y, int z) {
        return y <= sea && switch (cv.type(x, y, z)) {
            case WATER, ICE, FROSTED_ICE, KELP, KELP_PLANT, SEAGRASS, TALL_SEAGRASS, SEA_PICKLE -> true;
            default -> false;
        };
    }

    static long key(int x, int y, int z) {
        return ((long) (x + 30_000_000) << 38) | ((long) (z + 30_000_000) << 12) | (y + 2048);
    }

    /** Baeume auf Boden, der sich aendert, vollstaendig abnehmen (in der Grundflaeche: weg, sonst spaeter wieder hinstellen) */
    private void fell(int c) {
        if (newY[c] == oldY[c] && dist[c] > 0) return;
        int x = wx(c), z = wz(c), y = oldY[c] + 1, f = cv.bits(x, y, z);
        while (y < oldY[c] + 3 && (f & (Mats.TRUNK | Mats.AIR)) == 0 && (f & Mats.LOOSE) != 0) f = cv.bits(x, ++y, z);
        if ((f & Mats.TRUNK) == 0 || treeSeen.contains(key(x, y, z))) return;
        List<int[]> logs = new ArrayList<>(), parts = new ArrayList<>();
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[]{x, y, z});
        treeSeen.add(key(x, y, z));
        while (!q.isEmpty() && logs.size() < 900) {
            int[] k = q.poll();
            logs.add(k);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                int ox = k[0] + dx, oy = k[1] + dy, oz = k[2] + dz;
                if (!cv.is(ox, oy, oz, Mats.TRUNK) || Math.abs(ox - x) > 14 || Math.abs(oz - z) > 14 || oy < y - 3) continue;
                if (treeSeen.add(key(ox, oy, oz))) q.add(new int[]{ox, oy, oz});
            }
        }
        // Laub: nur was zu diesem Baum gehoert (kein anderer Stamm naeher)
        List<int[]> ring = new ArrayList<>(logs);
        for (int depth = 1; depth <= 8 && !ring.isEmpty(); depth++) {
            List<int[]> next = new ArrayList<>();
            for (int[] k : ring)
                for (int[] d : FACES) {
                    int[] o = {k[0] + d[0], k[1] + d[1], k[2] + d[2]};
                    Material t = cv.type(o[0], o[1], o[2]);
                    boolean vine = t == Material.VINE || t == Material.COCOA;
                    if (!vine) {
                        if (!cv.is(o[0], o[1], o[2], Mats.CROWN)) continue;
                        if (cv.data(o[0], o[1], o[2]) instanceof Leaves lv && lv.getDistance() < depth) continue;   // Hut eines Riesenpilzes: bis in die Ecken
                    }
                    if (!treeSeen.add(key(o[0], o[1], o[2]))) continue;
                    parts.add(o);
                    if (!vine) next.add(o);
                }
            ring = next;
        }
        int shift = newY[c] - oldY[c];
        logs.addAll(parts);
        if (dist[c] > 3) for (int[] k : logs) {
            int kc = column(k[0], k[2]);
            trees.add(new Part(k[0], k[1] + shift, k[2], cv.get(k[0], k[1], k[2]), kc >= 0 && k[1] <= oldY[kc] + 1));
        }
        for (int[] k : logs) cv.set(k[0], k[1], k[2], Canvas.AIR);
        changed += logs.size();
    }

    private int column(int x, int z) {
        int cx = x - px + m, cz = z - pz + m;
        return cx < 0 || cz < 0 || cx >= w || cz >= l ? -1 : cx + cz * w;
    }

    private void replant(Part t) {
        int c = column(t.x, t.z);
        if (c >= 0 && dist[c] < 2 || t.y <= minY || t.y > maxY) return;
        int there = cv.bits(t.x, t.y, t.z);
        if ((there & Mats.LIQUID) != 0 || (there & (Mats.AIR | Mats.REPLACEABLE)) == 0 && cv.type(t.x, t.y, t.z) != Material.SNOW) return;
        cv.set(t.x, t.y, t.z, t.id);
        // Stamm, unter dem der Boden tiefer liegt: Erde bis zum Stamm
        if (c >= 0 && t.foot && (cv.bitsOf(t.id) & Mats.TRUNK) != 0)
            for (int y = t.y - 1; y > newY[c]; y--) if (cv.empty(t.x, y, t.z)) cv.set(t.x, y, t.z, Material.DIRT);
    }

    private static Material surfaceOf(Material m) {
        return switch (m) {
            case GRASS_BLOCK, PODZOL, MYCELIUM, COARSE_DIRT, MOSS_BLOCK, SAND, RED_SAND, SNOW_BLOCK, GRAVEL, MUD, STONE, ANDESITE, DIORITE, GRANITE, CALCITE,
                 TUFF, DEEPSLATE, PACKED_ICE -> m;
            default -> m.name().endsWith("TERRACOTTA") ? m : Material.GRASS_BLOCK;
        };
    }

    /** Meeresboden: Sand, Kies, Ton, Schlamm bleiben, alles andere wird Sand */
    private static Material seabedOf(Material m) {
        return switch (m) {
            case SAND, GRAVEL, CLAY, MUD, RED_SAND -> m;
            default -> Material.SAND;
        };
    }

    private static Material fillerOf(Material surf) {
        return switch (surf) {
            case GRASS_BLOCK, PODZOL, MYCELIUM, COARSE_DIRT, MOSS_BLOCK, MUD -> Material.DIRT;
            case SAND -> Material.SANDSTONE;
            case RED_SAND -> Material.RED_SANDSTONE;
            case SNOW_BLOCK -> Material.SNOW_BLOCK;
            case GRAVEL -> Material.STONE;
            default -> surf;
        };
    }

    private void shape(int c) {
        int x = wx(c), z = wz(c), g = oldY[c], t = newY[c];
        if (dist[c] == 0) {
            // Grundflaeche: alles ueber dem Strukturboden weg, wo die Struktur selbst nichts setzt
            int top = Math.min(maxY, cv.top(x, z, Canvas.Height.SURFACE));
            for (int y = top; y > base; y--) if (!cv.empty(x, y, z)) { cv.set(x, y, z, Canvas.AIR); changed++; }
            if (t <= g) return;
        }
        if (t == g) return;
        Material topM = cv.type(x, g, z);
        // aus dem Wasser aufgeschuettet: unten Meeresboden, am Ufer Sand, darueber der Boden der Umgebung
        Material surf = !wet[c] ? surfaceOf(topM) : t < sea ? seabedOf(topM) : t <= sea + 1 ? (land == Material.RED_SAND ? land : Material.SAND) : land;
        Material fill = fillerOf(surf);
        // Pflanzen und Schnee merken, sie kommen auf den neuen Boden
        List<Integer> plants = new ArrayList<>();
        int py = g + 1;
        if (!wet[c]) for (; py < g + 22 && py <= maxY; py++) {
            int f = cv.bits(x, py, z);
            if ((f & (Mats.AIR | Mats.LIQUID | Mats.TRUNK | Mats.CROWN)) != 0 || (f & Mats.LOOSE) == 0 || cv.type(x, py, z) == Material.VINE) break;
            plants.add(cv.get(x, py, z));
        }
        if (t < g) {
            for (int y = Math.max(py - 1, g); y > t; y--) {
                boolean water = y <= sea && (wet[c] || touchesWater(x, y, z));
                cv.set(x, y, z, water ? Material.WATER : Material.AIR);
                changed++;
            }
            cv.set(x, t, z, surf);
            for (int y = t - 1; y >= t - 3 && y > minY; y--)
                if (fill == Material.DIRT || fill == Material.SNOW_BLOCK || cv.is(x, y, z, Mats.AIR | Mats.LIQUID)) cv.set(x, y, z, fill);
        } else {
            for (int y = Math.max(g, minY + 1); y < t; y++) {
                Material f = y >= t - 4 ? fill : fill == Material.DIRT || fill == Material.SNOW_BLOCK || fill == Material.SANDSTONE && wet[c] ? (y < 0 ? Material.DEEPSLATE : Material.STONE) : fill;
                cv.set(x, y, z, f);
                changed++;
            }
            cv.set(x, t, z, surf);
            // frueheres Wasser oder Pflanzen direkt darueber
            for (int y = t + 1; y <= Math.max(py, t + 2) && y <= maxY; y++) {
                int f = cv.bits(x, y, z);
                if ((f & Mats.LIQUID) != 0 ? y > sea : !wet[c] && (f & Mats.LOOSE) != 0 && (f & (Mats.AIR | Mats.TRUNK | Mats.CROWN)) == 0) cv.set(x, y, z, Canvas.AIR);
            }
        }
        if (dist[c] == 0) return;
        for (int k = 0; k < plants.size() && t + 1 + k <= maxY; k++) {
            if (!cv.empty(x, t + 1 + k, z)) break;
            cv.set(x, t + 1 + k, z, plants.get(k));
        }
    }

    private boolean touchesWater(int x, int y, int z) {
        for (int[] f : SIDES) if (cv.type(x + f[0], y, z + f[1]) == Material.WATER) return true;
        return cv.type(x, y + 1, z) == Material.WATER;
    }

    /** angeschnittene Wasser- und Lavaadern im Hang verschliessen */
    private void seal(int c) {
        boolean foot = dist[c] == 0;
        int hi = foot ? oldY[c] : oldY[c] + 1, lo = foot ? base + 1 : newY[c] + 1;
        if (lo > hi || !foot && newY[c] >= oldY[c]) return;
        int x = wx(c), z = wz(c);
        for (int y = Math.max(lo, sea + 1); y <= Math.min(maxY, hi); y++)
            for (int[] f : SIDES)
                if (cv.is(x + f[0], y, z + f[1], Mats.LIQUID) && !cv.is(x, y, z, Mats.LIQUID)) { cv.set(x + f[0], y, z + f[1], Material.STONE); changed++; }
        if (!foot && !wet[c] && lo - 1 > sea && cv.is(x, lo - 1, z, Mats.LIQUID)) cv.set(x, lo - 1, z, Material.STONE);
    }
}
