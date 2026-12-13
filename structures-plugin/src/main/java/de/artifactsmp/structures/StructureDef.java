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

    static final class Piece {
        String file, anchor;
        int dx, dz, ground, absY, blend;
        Map<?, ?> shaft;
        Schem schem;
    }

    StructureDef(String id, ConfigurationSection s) {
        this.id = id;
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

    static int num(Object o, int def) {
        return o instanceof Number n ? n.intValue() : def;
    }

    static double dnum(Object o, double def) {
        return o instanceof Number n ? n.doubleValue() : def;
    }

    /** Ausdehnung ueber alle Teile (relativ zur Ecke des Hauptteils). */
    int[] extent() {
        int x0 = 0, z0 = 0, x1 = sizeX, z1 = sizeZ;
        for (Piece p : pieces) {
            if (p.schem == null) continue;
            x0 = Math.min(x0, p.dx); z0 = Math.min(z0, p.dz);
            x1 = Math.max(x1, p.dx + p.schem.w); z1 = Math.max(z1, p.dz + p.schem.l);
        }
        return new int[]{x0, z0, x1, z1};
    }
}
