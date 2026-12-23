package de.artifactsmp.structures;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.structure.StructureRotation;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;

/** Struktur-Datei (.sgz): Palette + Paletten-Index je Block. Index 0 = Gelaende behalten, 1 = Luft. */
final class Schem {
    static final int VOID = 0, AIR = 1;
    final int w, h, l;
    final String[] names;
    final BlockData[] palette;
    final boolean[] solid;      // Block ist fest (fuer Fundamente)
    private final short[] data; // immer ungedreht, gedrehte Ansichten teilen sich die Daten (siehe at)
    private int turns;          // Vierteldrehungen im Uhrzeigersinn (von oben gesehen)
    int invalid;
    int goldIndex = -1;

    private Schem(int w, int h, int l, String[] names, short[] data) {
        this.w = w; this.h = h; this.l = l; this.names = names; this.data = data;
        this.palette = new BlockData[names.length];
        this.solid = new boolean[names.length];
    }

    int at(int x, int y, int z) {
        int sx = x, sz = z;
        switch (turns) {
            case 1 -> { sx = z; sz = w - 1 - x; }
            case 2 -> { sx = w - 1 - x; sz = l - 1 - z; }
            case 3 -> { sx = l - 1 - z; sz = x; }
            default -> { }
        }
        return data[sx + sz * ((turns & 1) == 0 ? w : l) + y * w * l] & 0xFFFF;
    }

    /** Steht die Struktur in dieser Spalte auf dem Boden (ground = Schicht der Bodenhoehe)? */
    boolean stands(int x, int z, int ground) {
        for (int y = Math.max(0, ground - 1); y < Math.min(h, ground + 2); y++) if (at(x, y, z) != VOID) return true;
        return false;
    }

    /** unterste belegte Schicht dieser Spalte, -1 = Spalte ist leer */
    int lowest(int x, int z) {
        for (int y = 0; y < h; y++) if (at(x, y, z) != VOID) return y;
        return -1;
    }

    /** nur die Groesse {Breite, Hoehe, Laenge} lesen, ohne die Bloecke zu laden */
    static int[] size(InputStream raw) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(raw, 512))) {
            in.skipNBytes(5);
            return new int[]{in.readInt(), in.readInt(), in.readInt()};
        }
    }

    /** Dieselbe Struktur um t Vierteldrehungen im Uhrzeigersinn gedreht (Bloecke wie Treppen und Truhen drehen sich mit). */
    Schem rotated(int t) {
        if (turns != 0) throw new IllegalStateException("schon gedreht");
        if ((t & 3) == 0) return this;
        Schem s = (t & 1) == 0 ? new Schem(w, h, l, names, data) : new Schem(l, h, w, names, data);
        s.turns = t & 3;
        s.invalid = invalid;
        s.goldIndex = goldIndex;
        StructureRotation rot = StructureRotation.values()[t & 3];   // NONE, CLOCKWISE_90, CLOCKWISE_180, COUNTERCLOCKWISE_90
        for (int i = 0; i < palette.length; i++) {
            s.solid[i] = solid[i];
            if (palette[i] == null) continue;
            s.palette[i] = palette[i].clone();
            s.palette[i].rotate(rot);
        }
        return s;
    }

    static Schem load(InputStream raw, Logger log, boolean shriekersSummon) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(raw, 1 << 16))) {
            byte[] magic = new byte[5];
            in.readFully(magic);
            if (!"ASTR1".equals(new String(magic, StandardCharsets.US_ASCII))) throw new IOException("kein ASTR1");
            int w = in.readInt(), h = in.readInt(), l = in.readInt(), n = in.readInt();
            String[] names = new String[n];
            for (int i = 0; i < n; i++) {
                int len = in.readUnsignedShort();
                byte[] b = new byte[len];
                in.readFully(b);
                names[i] = new String(b, StandardCharsets.UTF_8);
            }
            int total = w * h * l;
            short[] data = new short[total];
            byte[] buf = new byte[total * 2];
            in.readFully(buf);
            for (int i = 0; i < total; i++) data[i] = (short) ((buf[2 * i] & 0xFF) | ((buf[2 * i + 1] & 0xFF) << 8));
            Schem s = new Schem(w, h, l, names, data);
            for (int i = 0; i < n; i++) {
                String name = names[i];
                if (i == VOID) continue;
                // "minecraft:gold_block#treasure": normaler Block, aber nicht der Altar-Goldblock (z. B. Schatzkammer)
                boolean marked = name.indexOf('#') > 0;
                if (marked) name = name.substring(0, name.indexOf('#'));
                if (name.startsWith("minecraft:sculk_shrieker") && !shriekersSummon) name = name.replace("can_summon=true", "can_summon=false");
                BlockData bd;
                try {
                    bd = Bukkit.createBlockData(name);
                } catch (IllegalArgumentException e) {
                    s.invalid++;
                    String base = name.contains("[") ? name.substring(0, name.indexOf('[')) : name;
                    try {
                        bd = Bukkit.createBlockData(base);
                        log.warning("Blockzustand nicht erkannt, ohne Zusatzwerte benutzt: " + name);
                    } catch (IllegalArgumentException e2) {
                        bd = Material.STONE.createBlockData();
                        log.warning("Block nicht erkannt, Stein benutzt: " + name);
                    }
                }
                s.palette[i] = bd;
                Material m = bd.getMaterial();
                s.solid[i] = m.isSolid() && m.isOccluding();
                if (m == Material.GOLD_BLOCK && !marked) s.goldIndex = i;
            }
            return s;
        }
    }
}
