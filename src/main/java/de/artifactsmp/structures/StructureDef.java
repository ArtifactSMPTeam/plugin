package de.artifactsmp.structures;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Eine Struktur aus structures.json (wird vom Generator in tools/structures/gen erzeugt). */
final class StructureDef {
    final String id, name, weapon, anchor;
    final int ground, absY, blend, seaLayer;
    final int sizeX, sizeY, sizeZ;
    final List<String> biomes;
    final double minBiomeScore;
    final Integer biomeY;
    final String avoidVanilla;
    final int avoidDistance;
    final List<?> loot;
    final List<Piece> pieces = new ArrayList<>();
    final Map<?, ?> sinkhole;

    /** Vierteldrehungen im Uhrzeigersinn gegenueber der Datei */
    final int turns;
    private int[] extent;

    static final class Piece {
        String file, anchor;
        int dx, dz, ground, absY, blend;
        int w, h, l;        // Groesse in dieser Ausrichtung; die Bloecke selbst werden erst zum Bauen geladen
        Map<?, ?> shaft;
    }

    StructureDef(String id, ConfigurationSection s) {
        this.id = id;
        this.turns = 0;
        this.name = s.getString("name", id);
        this.weapon = s.getString("weapon", id);
        this.anchor = s.getString("anchor", "surface");
        this.ground = s.getInt("ground", 0);
        this.absY = s.getInt("y", 0);
        this.blend = s.getInt("blend", 0);
        this.seaLayer = s.getInt("sea_level_layer", ground + 1);
        List<Integer> size = s.getIntegerList("size");
        this.sizeX = size.get(0); this.sizeY = size.get(1); this.sizeZ = size.get(2);
        this.biomes = s.getStringList("biomes");
        this.minBiomeScore = s.getDouble("min_biome_score", 0.5);
        this.biomeY = s.isInt("biome_y") ? s.getInt("biome_y") : null;
        this.avoidVanilla = s.getString("avoid_vanilla", null);
        this.avoidDistance = s.getInt("avoid_distance", 0);
        this.loot = s.getList("loot", List.of());
        ConfigurationSection sh = s.getConfigurationSection("sinkhole");
        this.sinkhole = sh == null ? null : sh.getValues(false);
        for (Map<?, ?> m : s.getMapList("pieces")) {
            Piece p = new Piece();
            p.file = String.valueOf(m.get("file"));
            p.dx = num(m.get("dx"), 0);
            p.dz = num(m.get("dz"), 0);
            p.anchor = m.containsKey("anchor") ? String.valueOf(m.get("anchor")) : anchor;
            p.ground = num(m.get("ground"), ground);
            p.absY = num(m.get("y"), absY);
            p.blend = num(m.get("blend"), blend);
            Object sf = m.get("shaft");
            p.shaft = sf instanceof Map<?, ?> mm ? mm : (sf instanceof ConfigurationSection cs ? cs.getValues(false) : null);
            pieces.add(p);
        }
    }

    /** um t Vierteldrehungen im Uhrzeigersinn (von oben gesehen) gedrehte Kopie; die Groessen der Bauteile muessen bekannt sein */
    StructureDef rotated(int t) {
        return (t & 3) == 0 ? this : new StructureDef(this, t & 3);
    }

    private StructureDef(StructureDef o, int t) {
        turns = t;
        id = o.id; name = o.name; weapon = o.weapon; anchor = o.anchor;
        ground = o.ground; absY = o.absY; blend = o.blend; seaLayer = o.seaLayer;
        sizeX = (t & 1) == 0 ? o.sizeX : o.sizeZ; sizeY = o.sizeY; sizeZ = (t & 1) == 0 ? o.sizeZ : o.sizeX;
        biomes = o.biomes; minBiomeScore = o.minBiomeScore; biomeY = o.biomeY;
        avoidVanilla = o.avoidVanilla; avoidDistance = o.avoidDistance;
        for (Piece q : o.pieces) {
            Piece p = new Piece();
            p.file = q.file; p.anchor = q.anchor; p.ground = q.ground; p.absY = q.absY; p.blend = q.blend;
            p.w = (t & 1) == 0 ? q.w : q.l; p.h = q.h; p.l = (t & 1) == 0 ? q.l : q.w;
            int[] c = turn(q.dx, q.dz, o.sizeX - q.w + 1, o.sizeZ - q.l + 1, t);   // Ecke des Bauteils
            p.dx = c[0]; p.dz = c[1];
            if (q.shaft != null) {
                p.shaft = turnCenter(q.shaft, q.w, q.l, t);
            }
            pieces.add(p);
        }
        // Truhen liegen relativ zum ersten Bauteil
        int lw = o.pieces.isEmpty() ? o.sizeX : o.pieces.get(0).w, ll = o.pieces.isEmpty() ? o.sizeZ : o.pieces.get(0).l;
        List<Object> chests = new ArrayList<>();
        for (Object e : o.loot) {
            if (!(e instanceof List<?> l) || l.size() < 4) { chests.add(e); continue; }
            int[] c = turn(num(l.get(0), 0), num(l.get(2), 0), lw, ll, t);
            List<Object> n = new ArrayList<>(l);
            n.set(0, c[0]); n.set(2, c[1]);
            chests.add(n);
        }
        loot = chests;
        sinkhole = o.sinkhole == null ? null : turnCenter(o.sinkhole, o.sizeX, o.sizeZ, t);
    }

    /** Position (x,z) in einer Flaeche w x l nach t Vierteldrehungen im Uhrzeigersinn */
    static int[] turn(int x, int z, int w, int l, int t) {
        return switch (t & 3) {
            case 1 -> new int[]{l - 1 - z, x};
            case 2 -> new int[]{w - 1 - x, l - 1 - z};
            case 3 -> new int[]{z, w - 1 - x};
            default -> new int[]{x, z};
        };
    }

    /** Schacht/Trichter mitdrehen: Mitte x,z, Startwinkel der Wendeltreppe (phase) und Tore (tower_doors) */
    private static Map<String, Object> turnCenter(Map<?, ?> m, int w, int l, int t) {
        Map<String, Object> out = new java.util.HashMap<>();
        m.forEach((k, v) -> out.put(String.valueOf(k), v));
        int[] c = turn(num(m.get("x"), 0), num(m.get("z"), 0), w, l, t);
        out.put("x", c[0]); out.put("z", c[1]);
        out.put("phase", t * Math.PI / 2);
        if (m.get("tower_doors") instanceof List<?> doors) {
            List<Object> d = new ArrayList<>();
            for (Object o : doors) d.add((dnum(o, 0) + 90 * t) % 360);
            out.put("tower_doors", d);
        }
        return out;
    }

    static int num(Object o, int def) {
        return o instanceof Number n ? n.intValue() : def;
    }

    static double dnum(Object o, double def) {
        return o instanceof Number n ? n.doubleValue() : def;
    }

    /** Ausdehnung ueber alle Teile {x0, z0, x1, z1} (relativ zur Ecke des Hauptteils). Nicht veraendern. */
    int[] extent() {
        if (extent != null) return extent;
        int x0 = 0, z0 = 0, x1 = sizeX, z1 = sizeZ;
        for (Piece p : pieces) {
            x0 = Math.min(x0, p.dx); z0 = Math.min(z0, p.dz);
            x1 = Math.max(x1, p.dx + p.w); z1 = Math.max(z1, p.dz + p.l);
        }
        return extent = new int[]{x0, z0, x1, z1};
    }
}
