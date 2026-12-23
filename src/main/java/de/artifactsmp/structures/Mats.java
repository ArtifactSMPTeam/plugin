package de.artifactsmp.structures;

import org.bukkit.Material;
import org.bukkit.Tag;

/** Eigenschaften der Bloecke als Bits, einmal vorberechnet (Tag-Abfragen waeren millionenfach zu langsam). */
final class Mats {
    static final int AIR = 1, LIQUID = 2, REPLACEABLE = 4, LEAVES = 8, LOGS = 16, FLOWER = 32, SAPLING = 64, SOLID = 128, OCCLUDING = 256;
    /** Baumteil: Stamm / Laub, Riesenpilze eingeschlossen */
    static final int TRUNK = 512, CROWN = 1024;
    /** gehoert nicht zum Boden: Luft, Wasser, Pflanzen, Baeume, Schnee, Eis auf Wasser */
    static final int LOOSE = 2048;
    /** Luft, Fluessigkeit, Pflanzen, Baeume, Schnee: Fundamente und Tuerme gehen hindurch */
    static final int NATURAL = 4096;
    /** natuerliches Gelaende, das nicht in der Luft haengen bleiben soll */
    static final int CRUMBLY = 8192;
    static final int SOIL = 16384;

    private static int[] bits;

    private Mats() {
    }

    static int of(Material m) {
        return bits[m.ordinal()];
    }

    /** auf dem Haupt-Thread aufrufen, bevor gerechnet wird */
    static void load() {
        if (bits != null) return;
        int[] b = new int[Material.values().length];
        for (Material m : Material.values()) if (!m.isLegacy() && m.isBlock()) b[m.ordinal()] = compute(m);
        bits = b;
    }

    private static int compute(Material m) {
        int f = 0;
        if (m.isAir()) f |= AIR;
        if (m == Material.WATER || m == Material.LAVA || m == Material.BUBBLE_COLUMN) f |= LIQUID;
        if (Tag.REPLACEABLE.isTagged(m)) f |= REPLACEABLE;
        if (Tag.LEAVES.isTagged(m)) f |= LEAVES;
        if (Tag.LOGS.isTagged(m)) f |= LOGS;
        if (Tag.FLOWERS.isTagged(m)) f |= FLOWER;
        if (Tag.SAPLINGS.isTagged(m)) f |= SAPLING;
        if (m.isSolid()) f |= SOLID;
        if (m.isOccluding()) f |= OCCLUDING;
        if ((f & LOGS) != 0 || m == Material.MUSHROOM_STEM || m == Material.MANGROVE_ROOTS) f |= TRUNK;
        if ((f & LEAVES) != 0 || m == Material.BROWN_MUSHROOM_BLOCK || m == Material.RED_MUSHROOM_BLOCK || m == Material.BEE_NEST) f |= CROWN;
        if ((f & (AIR | LIQUID | TRUNK | CROWN | REPLACEABLE | FLOWER | SAPLING)) != 0 || plant(m)) f |= LOOSE;
        if ((f & (AIR | LIQUID | REPLACEABLE | LEAVES | LOGS | FLOWER)) != 0 || m == Material.SNOW || m == Material.POWDER_SNOW
                || m == Material.BAMBOO || m == Material.CACTUS || m == Material.SUGAR_CANE) f |= NATURAL;
        if ((f & (LEAVES | LOGS)) != 0 || crumbly(m)) f |= CRUMBLY;
        if (soil(m)) f |= SOIL;
        return f;
    }

    private static boolean plant(Material m) {
        return switch (m) {
            case SNOW, POWDER_SNOW, BAMBOO, BAMBOO_SAPLING, CACTUS, SUGAR_CANE, KELP, KELP_PLANT, SEAGRASS, TALL_SEAGRASS, SEA_PICKLE, ICE, FROSTED_ICE,
                 SWEET_BERRY_BUSH, BROWN_MUSHROOM, RED_MUSHROOM, PUMPKIN, MELON, MOSS_CARPET, COCOA, VINE, LILY_PAD, BIG_DRIPLEAF, BIG_DRIPLEAF_STEM,
                 SMALL_DRIPLEAF, AZALEA, FLOWERING_AZALEA, MANGROVE_PROPAGULE -> true;
            default -> false;
        };
    }

    private static boolean crumbly(Material m) {
        return switch (m) {
            case GRASS_BLOCK, DIRT, COARSE_DIRT, ROOTED_DIRT, PODZOL, MYCELIUM, MOSS_BLOCK, MUD, SAND, RED_SAND, GRAVEL, CLAY, SNOW_BLOCK,
                 STONE, ANDESITE, DIORITE, GRANITE, TUFF, CALCITE, DEEPSLATE, SANDSTONE, RED_SANDSTONE, TERRACOTTA, WHITE_TERRACOTTA,
                 ORANGE_TERRACOTTA, YELLOW_TERRACOTTA, RED_TERRACOTTA, BROWN_TERRACOTTA, LIGHT_GRAY_TERRACOTTA, ICE, PACKED_ICE,
                 POWDER_SNOW, DRIPSTONE_BLOCK, SMOOTH_BASALT, MANGROVE_ROOTS, MUDDY_MANGROVE_ROOTS, BEE_NEST -> true;
            default -> false;
        };
    }

    private static boolean soil(Material m) {
        return switch (m) {
            case GRASS_BLOCK, DIRT, PODZOL, COARSE_DIRT, ROOTED_DIRT, MOSS_BLOCK, MUD, MUDDY_MANGROVE_ROOTS, MYCELIUM, FARMLAND -> true;
            default -> false;
        };
    }
}
