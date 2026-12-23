package de.artifactsmp.structures;

import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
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
final class Terrain implements BuildJob.Task {
    static final int MAX = 64;         // so weit reicht die Anpassung hoechstens
    private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};

    private final World world;
    private final Schem s;
    private final int px, y0, pz, ground, blend, m, w, l, base, minY, maxY, sea;
    private final long seed;
    private final double[] dist;       // Abstand zur Grundflaeche (0 = Struktur)
    private final int[] low;           // unterste Schicht der Struktur je Spalte (-1 = keine Grundflaeche)
    private final int[] oldY, newY;
    private final boolean[] wet;
    private final List<Object[]> trees = new ArrayList<>();      // {int[] pos, BlockData}
    private final Set<Long> treeSeen = new HashSet<>();
    private Material land = Material.GRASS_BLOCK;
    private int stage, i;
    long changed;
    int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;

    Terrain(World world, Schem s, int px, int y0, int pz, int ground, int blend, int margin) {
        this.world = world; this.s = s; this.px = px; this.y0 = y0; this.pz = pz; this.ground = ground; this.blend = blend; this.m = margin;
        w = s.w + 2 * m; l = s.l + 2 * m;
        base = y0 + ground - 1;
        minY = world.getMinHeight(); maxY = world.getMaxHeight() - 1; sea = world.getSeaLevel() - 1;
        seed = world.getSeed() ^ 0x7E22A1L;
        dist = new double[w * l]; low = new int[w * l]; oldY = new int[w * l]; newY = new int[w * l]; wet = new boolean[w * l];
        Arrays.fill(dist, 1e9);
        Arrays.fill(low, -1);
        for (int z = 0; z < s.l; z++)
            for (int x = 0; x < s.w; x++) {
                boolean foot = false;
                for (int y = Math.max(0, ground - 1); y < Math.min(s.h, ground + 2) && !foot; y++) foot = s.at(x, y, z) != Schem.VOID;
                if (!foot) continue;
                int c = x + m + (z + m) * w;
                dist[c] = 0;
                for (int y = 0; y < s.h; y++) if (s.at(x, y, z) != Schem.VOID) { low[c] = y; break; }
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

    // ------------------------------------------------------------------ Boden erkennen
    static boolean log(Material m) {
        return Tag.LOGS.isTagged(m) || m == Material.MUSHROOM_STEM || m == Material.MANGROVE_ROOTS;
    }

    static boolean leaf(Material m) {
        return Tag.LEAVES.isTagged(m) || m == Material.BROWN_MUSHROOM_BLOCK || m == Material.RED_MUSHROOM_BLOCK || m == Material.BEE_NEST;
    }

    /** gehoert nicht zum Boden: Luft, Wasser, Pflanzen, Baeume, Schnee, Eis auf Wasser */
    static boolean loose(Material m) {
        if (m.isAir() || BuildJob.LOOSE_LIQUID.contains(m) || log(m) || leaf(m) || Tag.REPLACEABLE.isTagged(m) || Tag.FLOWERS.isTagged(m) || Tag.SAPLINGS.isTagged(m)) return true;
        return switch (m) {
            case SNOW, POWDER_SNOW, BAMBOO, BAMBOO_SAPLING, CACTUS, SUGAR_CANE, KELP, KELP_PLANT, SEAGRASS, TALL_SEAGRASS, SEA_PICKLE, ICE, FROSTED_ICE,
                 SWEET_BERRY_BUSH, BROWN_MUSHROOM, RED_MUSHROOM, PUMPKIN, MELON, MOSS_CARPET, COCOA, VINE, LILY_PAD, BIG_DRIPLEAF, BIG_DRIPLEAF_STEM,
                 SMALL_DRIPLEAF, AZALEA, FLOWERING_AZALEA, MANGROVE_PROPAGULE -> true;
            default -> false;
        };
    }

    static int groundY(World world, int x, int z) {
        int y = Math.min(world.getMaxHeight() - 1, world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING)), min = world.getMinHeight();
        while (y > min && loose(world.getBlockAt(x, y, z).getType())) y--;
        return y;
    }

    // ------------------------------------------------------------------ Ablauf
    @Override
    public boolean run(long deadline) {
        int n = w * l;
        while (true) {
            if (System.nanoTime() > deadline) return false;
            switch (stage) {
                case 0 -> { if (i < n) measure(i); }
                case 1 -> { if (i < n) fell(i); }
                case 2 -> { if (i < n) shape(i); }
                case 3 -> { if (i < trees.size()) replant(trees.get(i)); }
                case 4 -> { if (i < n) seal(i); }
                default -> { return true; }
            }
            i++;
            if (i >= (stage == 3 ? trees.size() : n)) {
                if (stage == 0) land = commonSurface();
                i = 0; stage++;
            }
        }
    }

    /** haeufigster Boden an Land im Umkreis */
    private Material commonSurface() {
        java.util.Map<Material, Integer> n = new java.util.HashMap<>();
        for (int c = 0; c < w * l; c += 7) {
            if (wet[c] || oldY[c] <= sea) continue;
            Material t = surfaceOf(world.getBlockAt(wx(c), oldY[c], wz(c)).getType());
            if (t != Material.GRAVEL && t != Material.STONE) n.merge(t, 1, Integer::sum);
        }
        return n.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(Material.GRASS_BLOCK);
    }

    private int wx(int c) { return px - m + c % w; }

    private int wz(int c) { return pz - m + c / w; }

    private void measure(int c) {
        int x = wx(c), z = wz(c);
        int g = groundY(world, x, z);
        oldY[c] = newY[c] = g;
        Block above = world.getBlockAt(x, g + 1, z);
        wet[c] = g < sea && wetAt(x, g + 1, z);
        double d = dist[c];
        if (d == 0) {
            // Struktur beginnt erst ueber dem Boden (Stufe, Platte ...): darunter auffuellen
            if (low[c] >= ground && g < y0 + low[c] - 1) newY[c] = y0 + low[c] - 1;
        } else if (d <= m) {
            double rough = 0.75 + 0.6 * BuildJob.fbm(x / 22.0, z / 22.0, seed);           // Hangneigung 0.75 - 1.35
            double bump = (BuildJob.fbm(x / 7.0, z / 7.0, seed + 5) - 0.5) * Math.min(4, d * 0.25);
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
        for (int k = y; k <= Math.min(sea, y + 60); k++) {
            Material t = world.getBlockAt(x, k, z).getType();
            if (t == Material.WATER || t == Material.ICE || t == Material.FROSTED_ICE) return true;
            if (t != Material.KELP && t != Material.KELP_PLANT && t != Material.SEAGRASS && t != Material.TALL_SEAGRASS && t != Material.SEA_PICKLE) return false;
            return true;
        }
        return false;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x + 30_000_000) << 38) | ((long) (z + 30_000_000) << 12) | (y + 2048);
    }

    /** Baeume auf Boden, der sich aendert, vollstaendig abnehmen (in der Grundflaeche: weg, sonst spaeter wieder hinstellen) */
    private void fell(int c) {
        if (newY[c] == oldY[c] && dist[c] > 0) return;
        int x = wx(c), z = wz(c), y = oldY[c] + 1;
        Block b = world.getBlockAt(x, y, z);
        while (y < oldY[c] + 3 && !log(b.getType()) && loose(b.getType()) && !b.isEmpty()) b = world.getBlockAt(x, ++y, z);
        if (!log(b.getType()) || treeSeen.contains(key(x, y, z))) return;
        List<Block> logs = new ArrayList<>(), parts = new ArrayList<>();
        ArrayDeque<Block> q = new ArrayDeque<>();
        q.add(b);
        treeSeen.add(key(x, y, z));
        while (!q.isEmpty() && logs.size() < 900) {
            Block k = q.poll();
            logs.add(k);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dy == 0 && dz == 0) continue;
                Block o = k.getRelative(dx, dy, dz);
                if (!log(o.getType()) || Math.abs(o.getX() - x) > 14 || Math.abs(o.getZ() - z) > 14 || o.getY() < y - 3) continue;
                if (treeSeen.add(key(o.getX(), o.getY(), o.getZ()))) q.add(o);
            }
        }
        // Laub: nur was zu diesem Baum gehoert (kein anderer Stamm naeher)
        List<Block> ring = new ArrayList<>(logs);
        for (int depth = 1; depth <= 8 && !ring.isEmpty(); depth++) {
            List<Block> next = new ArrayList<>();
            for (Block k : ring)
                for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
                    Block o = k.getRelative(f);
                    Material t = o.getType();
                    boolean mine;
                    if (t == Material.VINE || t == Material.COCOA || t == Material.BEE_NEST) mine = true;
                    else if (!leaf(t)) continue;
                    else if (o.getBlockData() instanceof Leaves lv) mine = lv.getDistance() >= depth;
                    else mine = true;                                    // Hut eines Riesenpilzes: bis in die Ecken
                    if (!mine || !treeSeen.add(key(o.getX(), o.getY(), o.getZ()))) continue;
                    parts.add(o);
                    if (t != Material.VINE && t != Material.COCOA) next.add(o);
                }
            ring = next;
        }
        int shift = newY[c] - oldY[c];
        boolean keep = dist[c] > 3;
        logs.addAll(parts);
        for (Block k : logs) {
            if (!keep) continue;
            int kc = column(k.getX(), k.getZ());
            boolean foot = kc >= 0 && k.getY() <= oldY[kc] + 1;      // steht auf dem Boden (Stamm, kein Ast)
            trees.add(new Object[]{new int[]{k.getX(), k.getY() + shift, k.getZ()}, k.getBlockData(), foot});
        }
        for (Block k : logs) k.setType(Material.AIR, false);
        changed += logs.size();
    }

    private int column(int x, int z) {
        int cx = x - px + m, cz = z - pz + m;
        return cx < 0 || cz < 0 || cx >= w || cz >= l ? -1 : cx + cz * w;
    }

    private void replant(Object[] t) {
        int[] p = (int[]) t[0];
        BlockData bd = (BlockData) t[1];
        int c = column(p[0], p[2]);
        if (c >= 0 && dist[c] < 2 || p[1] <= minY || p[1] > maxY) return;
        Block b = world.getBlockAt(p[0], p[1], p[2]);
        if (!b.isEmpty() && !Tag.REPLACEABLE.isTagged(b.getType()) && b.getType() != Material.SNOW) return;
        if (b.isLiquid()) return;
        b.setBlockData(bd, false);
        // Stamm, unter dem der Boden tiefer liegt: Erde bis zum Stamm
        if (c >= 0 && (boolean) t[2] && log(bd.getMaterial()) && p[1] - 1 > newY[c])
            for (int y = p[1] - 1; y > newY[c]; y--) {
                Block u = world.getBlockAt(p[0], y, p[2]);
                if (u.isEmpty()) u.setType(Material.DIRT, false);
            }
    }

    static Material surfaceOf(Material m) {
        return switch (m) {
            case GRASS_BLOCK, PODZOL, MYCELIUM, COARSE_DIRT, MOSS_BLOCK, SAND, RED_SAND, SNOW_BLOCK, GRAVEL, MUD, STONE, ANDESITE, DIORITE, GRANITE, CALCITE,
                 TUFF, DEEPSLATE, PACKED_ICE -> m;
            default -> m.name().endsWith("TERRACOTTA") ? m : Material.GRASS_BLOCK;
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
            int top = Math.min(maxY, world.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE));
            for (int y = top; y > base; y--) {
                Block b = world.getBlockAt(x, y, z);
                if (!b.isEmpty()) { b.setType(Material.AIR, false); changed++; }
            }
            if (t <= g) return;
        }
        if (t == g) return;
        Material topM = world.getBlockAt(x, g, z).getType();
        // aus dem Wasser aufgeschuettet: unten Meeresboden, am Ufer Sand, darueber der Boden der Umgebung
        Material surf = !wet[c] ? surfaceOf(topM) : t < sea ? BuildJob.seabedOf(topM) : t <= sea + 1 ? (land == Material.RED_SAND ? land : Material.SAND) : land;
        Material fill = fillerOf(surf);
        // Pflanzen und Schnee merken, sie kommen auf den neuen Boden
        List<BlockData> plants = new ArrayList<>();
        int py = g + 1;
        if (!wet[c]) for (; py < g + 22 && py <= maxY; py++) {
            Block b = world.getBlockAt(x, py, z);
            Material bm = b.getType();
            if (b.isEmpty() || b.isLiquid() || !loose(bm) || log(bm) || leaf(bm) || bm == Material.VINE) break;
            plants.add(b.getBlockData());
        }
        if (t < g) {
            for (int y = Math.max(py - 1, g); y > t; y--) {
                Block b = world.getBlockAt(x, y, z);
                boolean water = wet[c] ? y <= sea : y <= sea && touchesWater(b);
                b.setType(water ? Material.WATER : Material.AIR, false);
                changed++;
            }
            world.getBlockAt(x, t, z).setType(surf, false);
            for (int y = t - 1; y >= t - 3 && y > minY; y--) {
                Block b = world.getBlockAt(x, y, z);
                if (fill == Material.DIRT || fill == Material.SNOW_BLOCK || b.isEmpty() || b.isLiquid()) b.setType(fill, false);
            }
        } else {
            for (int y = Math.max(g, minY + 1); y < t; y++) {
                Block b = world.getBlockAt(x, y, z);
                Material f = y >= t - 4 ? fill : fill == Material.DIRT || fill == Material.SNOW_BLOCK || fill == Material.SANDSTONE && wet[c] ? (y < 0 ? Material.DEEPSLATE : Material.STONE) : fill;
                b.setType(f, false);
                changed++;
            }
            world.getBlockAt(x, t, z).setType(surf, false);
            // frueheres Wasser oder Pflanzen direkt darueber
            for (int y = t + 1; y <= Math.max(py, t + 2) && y <= maxY; y++) {
                Block b = world.getBlockAt(x, y, z);
                if (b.isLiquid() ? y > sea : !wet[c] && !b.isEmpty() && loose(b.getType()) && !log(b.getType()) && !leaf(b.getType())) b.setType(Material.AIR, false);
            }
        }
        if (dist[c] == 0) return;
        for (int k = 0; k < plants.size() && t + 1 + k <= maxY; k++) {
            Block b = world.getBlockAt(x, t + 1 + k, z);
            if (!b.isEmpty()) break;
            b.setBlockData(plants.get(k), false);
        }
    }

    private static boolean touchesWater(Block b) {
        for (BlockFace f : SIDES) if (b.getRelative(f).getType() == Material.WATER) return true;
        return b.getRelative(BlockFace.UP).getType() == Material.WATER;
    }

    /** angeschnittene Wasser- und Lavaadern im Hang verschliessen */
    private void seal(int c) {
        boolean foot = dist[c] == 0;
        int hi = foot ? oldY[c] : oldY[c] + 1, lo = foot ? base + 1 : newY[c] + 1;
        if (lo > hi || !foot && newY[c] >= oldY[c]) return;
        int x = wx(c), z = wz(c);
        for (int y = Math.max(lo, sea + 1); y <= Math.min(maxY, hi); y++)
            for (BlockFace f : SIDES) {
                Block o = world.getBlockAt(x + f.getModX(), y, z + f.getModZ());
                if (o.isLiquid() && !world.getBlockAt(x, y, z).isLiquid()) { o.setType(Material.STONE, false); changed++; }
            }
        Block under = world.getBlockAt(x, lo - 1, z);
        if (!foot && !wet[c] && lo - 1 > sea && under.isLiquid()) under.setType(Material.STONE, false);
    }
}
