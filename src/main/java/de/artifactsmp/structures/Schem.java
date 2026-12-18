package de.artifactsmp.structures;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;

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
    final short[] data;
    int invalid;
    int goldIndex = -1;

    private Schem(int w, int h, int l, String[] names, short[] data) {
        this.w = w; this.h = h; this.l = l; this.names = names; this.data = data;
        this.palette = new BlockData[names.length];
        this.solid = new boolean[names.length];
    }

    int at(int x, int y, int z) {
        return data[x + z * w + y * w * l] & 0xFFFF;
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
