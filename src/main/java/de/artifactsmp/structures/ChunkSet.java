package de.artifactsmp.structures;

import java.util.HashSet;
import java.util.Set;

/** Menge von Chunks, als kurzer Text speicherbar ("x0 z0 Breite Laenge Bits"). */
final class ChunkSet {
    private final Set<Long> keys = new HashSet<>();

    static long key(int cx, int cz) { return (long) cx << 32 ^ cz & 0xFFFFFFFFL; }

    static int x(long key) { return (int) (key >> 32); }

    static int z(long key) { return (int) key; }

    /** Rechteck, Grenzen in Chunks (einschliesslich) */
    static ChunkSet rect(int x0, int z0, int x1, int z1) {
        ChunkSet s = new ChunkSet();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) s.add(x, z);
        return s;
    }

    boolean add(int cx, int cz) { return keys.add(key(cx, cz)); }

    ChunkSet addAll(ChunkSet o) {
        keys.addAll(o.keys);
        return this;
    }

    boolean has(int cx, int cz) { return keys.contains(key(cx, cz)); }

    /** gehoeren auch alle acht Nachbarn dazu? */
    boolean inside(int cx, int cz) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (!has(cx + dx, cz + dz)) return false;
        return true;
    }

    /** dieselbe Menge und ein Chunk ringsum */
    ChunkSet grown() {
        ChunkSet s = new ChunkSet();
        for (long k : keys) for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) s.add(x(k) + dx, z(k) + dz);
        return s;
    }

    Set<Long> keys() { return keys; }

    int size() { return keys.size(); }

    String encode() {
        if (keys.isEmpty()) return "";
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (long k : keys) {
            x0 = Math.min(x0, x(k)); x1 = Math.max(x1, x(k));
            z0 = Math.min(z0, z(k)); z1 = Math.max(z1, z(k));
        }
        int w = x1 - x0 + 1, l = z1 - z0 + 1;
        StringBuilder b = new StringBuilder(x0 + " " + z0 + " " + w + " " + l + " ");
        for (int i = 0; i < w * l; i += 4) {
            int v = 0;
            for (int k = i; k < Math.min(w * l, i + 4); k++) if (has(x0 + k % w, z0 + k / w)) v |= 1 << k - i;
            b.append(Character.forDigit(v, 16));
        }
        return b.toString();
    }

    /** @return null wenn der Text fehlt oder nicht stimmt */
    static ChunkSet decode(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            String[] p = text.split(" ");
            int x0 = Integer.parseInt(p[0]), z0 = Integer.parseInt(p[1]), w = Integer.parseInt(p[2]), l = Integer.parseInt(p[3]);
            if (p[4].length() != (w * l + 3) / 4) return null;
            ChunkSet s = new ChunkSet();
            for (int k = 0; k < w * l; k++) if ((Character.digit(p[4].charAt(k / 4), 16) >> k % 4 & 1) != 0) s.add(x0 + k % w, z0 + k / w);
            return s.keys.isEmpty() ? null : s;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
