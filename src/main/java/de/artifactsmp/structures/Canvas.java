package de.artifactsmp.structures;

import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Arbeitskopie eines Weltausschnitts. Strukturen und Gelaende werden im Hintergrund auf dieser Kopie gebaut; auf dem
 * Haupt-Thread werden danach nur die Bloecke gesetzt, die sich wirklich geaendert haben ({@link Patch}).
 * Gehoert immer genau einem Thread (dem Rechen-Thread), die Welt selbst wird hier nie angefasst.
 */
final class Canvas {
    static final int AIR = 0;
    /** ausserhalb der Kopie: zaehlt als fester Block, Schreiben wird ignoriert */
    private static final int OUTSIDE = 1;
    /** zusaetzliches Bit je Blockzustand: Heightmap MOTION_BLOCKING (fest oder mit Fluessigkeit) */
    private static final int MOTION = 1 << 30;

    /** Die Aenderungen eines Chunks: pos = (y - minY) << 8 | z << 4 | x */
    record Patch(int cx, int cz, int[] pos, BlockData[] data) {
    }

    enum Height { SURFACE, MOTION, MOTION_NO_LEAVES }

    private static final class Column {
        final int cx, cz;
        ChunkSnapshot base;             // Ausgangslage: die Welt selbst oder das natuerliche Gelaende
        ChunkSnapshot real;             // steht gerade in der Welt (nur wenn die Ausgangslage eine andere ist)
        final short[][] cur, orig;      // je 16er-Abschnitt: Inhalt / Inhalt vor der ersten Aenderung
        int x0 = 16, z0 = 16, x1 = -1, z1 = -1;   // veraenderter Bereich im Chunk
        int top;                        // hoechster Abschnitt, der nicht leer ist

        Column(int cx, int cz, int sections) {
            this.cx = cx; this.cz = cz;
            cur = new short[sections][];
            orig = new short[sections][];
        }
    }

    final int minY, maxY, sea, sections;
    final long seed;
    private final Map<Long, Column> columns = new HashMap<>();
    private Column last;
    private final List<BlockData> states = new ArrayList<>();
    private Material[] mats = new Material[512];
    private int[] bits = new int[512];
    private final Map<BlockData, Integer> ids = new HashMap<>();
    private final int[] byMaterial = new int[Material.values().length];

    Canvas(World w) {
        minY = w.getMinHeight();
        maxY = w.getMaxHeight() - 1;
        sea = w.getSeaLevel() - 1;
        seed = w.getSeed();
        sections = (maxY + 1 - minY) >> 4;
        intern(Material.AIR.createBlockData());
        intern(Material.BEDROCK.createBlockData());
    }

    // ------------------------------------------------------------------ Blockzustaende als Nummern

    private int intern(BlockData d) {
        Integer have = ids.get(d);
        if (have != null) return have;
        Material m = d.getMaterial();
        int f = Mats.of(m), id = states.size();
        if ((f & Mats.AIR) != 0 && id > 0) {           // Hoehlenluft und Leere zaehlen als normale Luft
            ids.put(d, AIR);
            return AIR;
        }
        if (id > 0xFFFF) throw new IllegalStateException("zu viele Blockzustaende");
        boolean wet = (f & Mats.LIQUID) != 0 || d instanceof Waterlogged w && w.isWaterlogged()
                || m == Material.KELP || m == Material.KELP_PLANT || m == Material.SEAGRASS || m == Material.TALL_SEAGRASS;
        if (wet || (f & Mats.SOLID) != 0) f |= MOTION;
        if (id == mats.length) {
            mats = Arrays.copyOf(mats, id * 2);
            bits = Arrays.copyOf(bits, id * 2);
        }
        states.add(d);
        mats[id] = m;
        bits[id] = f;
        ids.put(d, id);
        return id;
    }

    int id(BlockData d) {
        return intern(d);
    }

    int id(Material m) {
        int k = byMaterial[m.ordinal()];
        if (k == 0) byMaterial[m.ordinal()] = k = intern(m.createBlockData()) + 1;
        return k - 1;
    }

    // ------------------------------------------------------------------ Chunks

    /** real = null: die Ausgangslage ist die Welt selbst */
    void add(int cx, int cz, ChunkSnapshot base, ChunkSnapshot real) {
        Column c = new Column(cx, cz, sections);
        c.base = base;
        c.real = real;
        c.top = sections - 1;
        while (c.top > 0 && base.isSectionEmpty(c.top)) c.top--;
        columns.put(ChunkSet.key(cx, cz), c);
        last = null;
        if (real != null) closeWaterGaps(c);
    }

    private Column column(int x, int z) {
        int cx = x >> 4, cz = z >> 4;
        Column c = last;
        if (c != null && c.cx == cx && c.cz == cz) return c;
        c = columns.get(ChunkSet.key(cx, cz));
        if (c != null) last = c;
        return c;
    }

    private short[] section(Column c, int s) {
        short[] a = c.cur[s];
        if (a == null) c.cur[s] = a = decode(c.base, s);
        return a;
    }

    private short[] decode(ChunkSnapshot snap, int s) {
        short[] a = new short[4096];
        if (snap == null || snap.isSectionEmpty(s)) return a;
        int y0 = minY + (s << 4), i = 0;
        BlockData prev = null;
        short id = 0;
        for (int y = 0; y < 16; y++)
            for (int z = 0; z < 16; z++)
                for (int x = 0; x < 16; x++, i++) {
                    BlockData d = snap.getBlockData(x, y0 + y, z);
                    if (!d.equals(prev)) { id = (short) intern(d); prev = d; }
                    a[i] = id;
                }
        return a;
    }

    /** Luft direkt unter Wasser gibt es in natuerlicher Welt nicht (es wuerde hineinfliessen): unter dem Meeresspiegel mit Wasser fuellen */
    private void closeWaterGaps(Column c) {
        int water = id(Material.WATER);
        boolean[] under = new boolean[256];
        boolean any = false;
        for (int s = c.top; s >= 0; s--) {
            if (!any && c.base.isSectionEmpty(s)) continue;
            short[] a = section(c, s);
            for (int y = 15; y >= 0; y--) {
                boolean fill = minY + (s << 4) + y <= sea;
                for (int q = 0; q < 256; q++) {
                    int i = y << 8 | q, id = a[i] & 0xFFFF;
                    if (id == AIR) { if (under[q] && fill) a[i] = (short) water; }
                    else under[q] = mats[id] == Material.WATER;
                }
            }
            any = false;
            for (boolean b : under) if (b) { any = true; break; }
        }
    }

    // ------------------------------------------------------------------ Lesen und Schreiben

    int get(int x, int y, int z) {
        if (y < minY || y > maxY) return AIR;
        Column c = column(x, z);
        if (c == null) return OUTSIDE;
        int s = (y - minY) >> 4;
        if (s > c.top) return AIR;
        return section(c, s)[((y - minY) & 15) << 8 | (z & 15) << 4 | x & 15] & 0xFFFF;
    }

    Material type(int x, int y, int z) { return mats[get(x, y, z)]; }

    /** gemeinsames Objekt: vor dem Aendern klonen */
    BlockData data(int x, int y, int z) { return states.get(get(x, y, z)); }

    /** Eigenschaften nach {@link Mats} */
    int bits(int x, int y, int z) { return bits[get(x, y, z)]; }

    boolean is(int x, int y, int z, int mask) { return (bits[get(x, y, z)] & mask) != 0; }

    boolean empty(int x, int y, int z) { return get(x, y, z) == AIR; }

    /** Blockzustand mit dieser Nummer: Eigenschaften */
    int bitsOf(int id) { return bits[id]; }

    void set(int x, int y, int z, int id) {
        if (y < minY || y > maxY) return;
        Column c = column(x, z);
        if (c == null) return;
        int s = (y - minY) >> 4, i = ((y - minY) & 15) << 8 | (z & 15) << 4 | x & 15;
        short[] a = section(c, s);
        if ((a[i] & 0xFFFF) == id) return;
        if (c.real == null && c.orig[s] == null) c.orig[s] = a.clone();
        a[i] = (short) id;
        if (s > c.top) c.top = s;
        c.x0 = Math.min(c.x0, x & 15); c.x1 = Math.max(c.x1, x & 15);
        c.z0 = Math.min(c.z0, z & 15); c.z1 = Math.max(c.z1, z & 15);
    }

    void set(int x, int y, int z, Material m) { set(x, y, z, id(m)); }

    /** hoechster Block dieser Art in der Spalte (wie die Heightmaps der Welt), minY - 1 wenn es keinen gibt */
    int top(int x, int z, Height kind) {
        Column c = column(x, z);
        if (c == null) return minY - 1;
        int q = (z & 15) << 4 | x & 15;
        for (int s = c.top; s >= 0; s--) {
            if (c.cur[s] == null && c.base.isSectionEmpty(s)) continue;
            short[] a = section(c, s);
            for (int y = 15; y >= 0; y--) {
                int id = a[y << 8 | q] & 0xFFFF;
                if (id == AIR) continue;
                int f = bits[id];
                if (kind == Height.SURFACE || (f & MOTION) != 0 && (kind == Height.MOTION || (f & Mats.LEAVES) == 0)) return minY + (s << 4) + y;
            }
        }
        return minY - 1;
    }

    // ------------------------------------------------------------------ Ergebnis

    /** Unterschiede dieses Chunks zur Welt, null = keine. Danach gilt die Kopie als uebernommen. */
    Patch diff(int cx, int cz) {
        Column c = columns.get(ChunkSet.key(cx, cz));
        return c == null ? null : diff(c);
    }

    private Patch diff(Column c) {
        int[] pos = new int[1024];
        BlockData[] data = new BlockData[1024];
        int n = 0;
        for (int s = 0; s < sections; s++) {
            short[] have;
            if (c.real != null) {
                if (c.cur[s] == null && c.base.isSectionEmpty(s) && c.real.isSectionEmpty(s)) continue;
                have = decode(c.real, s);
            } else {
                have = c.orig[s];
                if (have == null) continue;
            }
            short[] want = section(c, s);
            for (int i = 0; i < 4096; i++) {
                if (want[i] == have[i]) continue;
                if (n == pos.length) {
                    pos = Arrays.copyOf(pos, n * 2);
                    data = Arrays.copyOf(data, n * 2);
                }
                pos[n] = s << 12 | i;
                data[n++] = states.get(want[i] & 0xFFFF);
            }
            c.orig[s] = null;
        }
        c.real = null;
        return n == 0 ? null : new Patch(c.cx, c.cz, Arrays.copyOf(pos, n), Arrays.copyOf(data, n));
    }

    /** alle Chunks, von einer Seite zur anderen */
    List<Patch> diff() {
        List<Column> all = new ArrayList<>(columns.values());
        all.sort((a, b) -> a.cx != b.cx ? Integer.compare(a.cx, b.cx) : Integer.compare(a.cz, b.cz));
        List<Patch> out = new ArrayList<>();
        for (Column c : all) {
            Patch p = diff(c);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** ab hier neu merken, was veraendert wird */
    void forgetEdits() {
        for (Column c : columns.values()) { c.x0 = c.z0 = 16; c.x1 = c.z1 = -1; }
    }

    /** Chunks, in denen seit {@link #forgetEdits} etwas veraendert wurde, und Nachbarn, an die es bis auf 4 Bloecke heranreicht (fliessendes Wasser, Lava) */
    ChunkSet edits() {
        ChunkSet out = new ChunkSet();
        for (Column c : columns.values()) {
            if (c.x1 < 0) continue;
            for (int dx = c.x0 < 4 ? -1 : 0; dx <= (c.x1 > 11 ? 1 : 0); dx++)
                for (int dz = c.z0 < 4 ? -1 : 0; dz <= (c.z1 > 11 ? 1 : 0); dz++) out.add(c.cx + dx, c.cz + dz);
        }
        return out;
    }

    /** Chunk wird nicht mehr gebraucht (gibt Speicher frei) */
    void drop(int cx, int cz) {
        columns.remove(ChunkSet.key(cx, cz));
        last = null;
    }
}
