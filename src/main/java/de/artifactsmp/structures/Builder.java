package de.artifactsmp.structures;

import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.MultipleFacing;
import org.bukkit.block.data.Waterlogged;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Baut eine Struktur auf der Arbeitskopie ({@link Canvas}): Hoehe bestimmen, Gelaende angleichen, Bloecke setzen, Tuerme,
 * Schaechte und Trichter, schwebende Reste entfernen. Laeuft komplett im Hintergrund und fasst die Welt nicht an.
 */
final class Builder {
    private final StructuresPlugin plugin;
    private final StructureDef def;
    private final Canvas cv;
    private final int ox, oz, minY, maxY;
    private final Random rnd;
    private final Map<String, Schem> files = new HashMap<>();
    /** Bereiche der Oberflaechen-Teile (x0,z0,x1,z1,y0,y1) fuer die Nachkontrolle */
    private final List<int[]> surface = new ArrayList<>();

    // Ergebnis
    final List<Integer> pieceY0 = new ArrayList<>();
    final List<String> notes = new ArrayList<>();
    int lootX, lootY, lootZ, rim;
    int goldX, goldY, goldZ;
    boolean goldFound;

    Builder(StructuresPlugin plugin, StructureDef def, Site site, Canvas cv, Random rnd) {
        this.plugin = plugin; this.def = def; this.cv = cv; this.rnd = rnd;
        ox = site.x - def.sizeX / 2;
        oz = site.z - def.sizeZ / 2;
        minY = cv.minY;
        maxY = cv.maxY;
    }

    private Schem schem(StructureDef.Piece p) {
        return files.computeIfAbsent(p.file, f -> plugin.schem(f).rotated(def.turns));
    }

    // ------------------------------------------------------------------ Planung
    /** Bauteile, deren Umgebung angepasst wird */
    private static boolean shaped(StructureDef.Piece p) { return "surface".equals(p.anchor) && p.shaft == null && p.blend > 0; }

    /** Reicht der geladene Rand nicht, um das Gelaende mit natuerlicher Neigung an die Struktur anzuschliessen? */
    boolean steep(int margin) {
        for (StructureDef.Piece p : def.pieces) {
            if (!shaped(p)) continue;
            Schem s = schem(p);
            int px = ox + p.dx, pz = oz + p.dz, base = surfaceY(s, px, pz), m = margin - 4;
            double ok = Terrain.slope(m, p.blend) * 0.75;
            for (int k = -m; k <= Math.max(s.w, s.l) + m; k += 3)
                if (Math.abs(Terrain.groundY(cv, px + k, pz - m) - base) > ok || Math.abs(Terrain.groundY(cv, px + k, pz + s.l + m) - base) > ok
                        || Math.abs(Terrain.groundY(cv, px - m, pz + k) - base) > ok || Math.abs(Terrain.groundY(cv, px + s.w + m, pz + k) - base) > ok) return true;
        }
        return false;
    }

    /** margin = so weit um die Struktur ist die Kopie geladen */
    void build(int margin) {
        int[] y0 = new int[def.pieces.size()], reach = new int[2];
        int[][] towers = new int[y0.length][];
        // erst alle Hoehen auf dem unveraenderten Gelaende bestimmen, dann bauen
        for (int i = 0; i < y0.length; i++) {
            StructureDef.Piece p = def.pieces.get(i);
            int px = ox + p.dx, pz = oz + p.dz;
            if (p.shaft != null && "surface".equals(p.anchor)) {      // Turm am Hang: Boden rundum folgt dem Gelaende
                towers[i] = measureTower(p, px, pz);
                y0[i] = towers[i][0];
            } else y0[i] = height(p, px, pz);
            pieceY0.add(y0[i]);
            if (i == 0) { lootX = px; lootY = y0[0]; lootZ = pz; }
        }
        double[] wob = new double[16];
        int[] broken = new int[16];
        boolean sinkhole = def.sinkhole != null, tower = sinkhole && def.sinkhole.containsKey("tower_r");
        if (sinkhole) for (int k = 0; k < 16; k++) wob[k] = rnd.nextDouble() * 2.5;
        if (tower) for (int k = 0; k < 16; k++) broken[k] = rnd.nextDouble() < 0.4 ? 1 + rnd.nextInt(6) : 0;

        for (int i = 0; i < y0.length; i++) {
            StructureDef.Piece p = def.pieces.get(i);
            if (towers[i] != null) buildTower(p, ox + p.dx, y0[i], oz + p.dz, towers[i][1], towers[i][2]);
            else buildPiece(p, ox + p.dx, y0[i], oz + p.dz, margin);
        }
        if (sinkhole) digSinkhole(wob);
        if (tower) {
            buildCentralTower(broken);
            infect();
        }
        if (!surface.isEmpty()) removeFloating();
        openSky();
    }

    private int height(StructureDef.Piece p, int px, int pz) {
        Schem s = schem(p);
        if ("absolute".equals(p.anchor)) return p.shaft == null ? p.absY : Math.max(p.absY, StructureDef.num(p.shaft.get("to_y"), minY) + 1);
        int y0 = "sea".equals(p.anchor) ? cv.sea - p.ground : surfaceY(s, px, pz) + 1 - p.ground;
        y0 = Math.max(minY, Math.min(y0, maxY - s.h + 1));   // nicht ueber die Bauhoehe hinaus
        return p.shaft == null ? y0 : Math.max(y0, StructureDef.num(p.shaft.get("to_y"), minY) + 1);   // Turmspitze nie in die Stadt darunter
    }

    private void buildPiece(StructureDef.Piece p, int px, int y0, int pz, int margin) {
        Schem s = schem(p);
        boolean fixed = "absolute".equals(p.anchor);
        int m = shaped(p) ? margin - 4 : p.blend;
        int[] area = {px - m - 4, pz - m - 4, px + s.w + m + 4, pz + s.l + m + 4, y0 - 6, y0 + s.h + 12};
        if (!fixed) surface.add(area);
        if (shaped(p)) {
            Terrain t = new Terrain(cv, s, px, y0, pz, p.ground, p.blend, m);
            t.run();
            rim = Math.max(rim, m);
            area[4] = Math.max(minY + 1, Math.min(area[4], t.lowest - 3));
            area[5] = Math.min(maxY, Math.max(area[5], t.highest + 30));
            notes.add("Gelaende im Umkreis von " + m + " Bloecken angepasst (" + t.changed + " Bloecke).");
        }
        if (!fixed) foundation(s, px, y0, pz, p.ground);
        if ("surface".equals(p.anchor)) clearPlants(s, px, y0, pz, p.ground);
        place(s, px, y0, pz, "sea".equals(p.anchor) ? p.ground : Integer.MIN_VALUE, null);
        if (!fixed) cleanPlants(px - m - 2, pz - m - 2, s.w + 2 * m + 4, s.l + 2 * m + 4, area[4], area[5]);
        if (p.shaft != null) digShaft(p, px, y0, pz);
    }

    /** Boden (ohne Baeume, Pflanzen, Schnee, Wasser) in dieser Spalte */
    private int groundY(int x, int z) {
        int y = Math.min(maxY, cv.top(x, z, Canvas.Height.MOTION_NO_LEAVES));
        while (y > minY && cv.is(x, y, z, Mats.NATURAL)) y--;
        return y;
    }

    private int surfaceY(Schem s, int px, int pz) {
        List<Integer> hs = new ArrayList<>();
        for (int x = 0; x < s.w; x += 2) {
            for (int z = 0; z < s.l; z += 2) {
                boolean any = false;
                for (int y = 0; y < s.h && !any; y += 3) any = s.at(x, y, z) != Schem.VOID;
                if (!any) continue;
                // Boden ohne Baeume; im Wasser zaehlt die Wasseroberflaeche
                int g = Terrain.groundY(cv, px + x, pz + z);
                hs.add(g < cv.sea && cv.is(px + x, cv.sea, pz + z, Mats.LIQUID) ? cv.sea : g);
            }
        }
        if (hs.isEmpty()) return cv.top(px + s.w / 2, pz + s.l / 2, Canvas.Height.MOTION_NO_LEAVES);
        hs.sort(Integer::compare);
        return hs.get((int) (hs.size() * 0.45));
    }

    // ------------------------------------------------------------------ Bauteil setzen

    /** skip: Spalten (x + z * w), die nicht gesetzt werden */
    private void place(Schem s, int px, int y0, int pz, int waterTop, boolean[] skip) {
        int n = s.palette.length;
        int[] dry = new int[n], wet = new int[n];
        for (int v = Schem.AIR; v < n; v++) {
            dry[v] = wet[v] = cv.id(s.palette[v]);
            if (v == Schem.AIR) wet[v] = cv.id(Material.WATER);
            else if (s.palette[v] instanceof Waterlogged) {
                Waterlogged w = (Waterlogged) s.palette[v].clone();
                w.setWaterlogged(true);
                wet[v] = cv.id(w);
            }
        }
        for (int layer = 0; layer < s.h; layer++) {
            int y = y0 + layer;
            if (y < minY || y > maxY) continue;
            int[] ids = layer <= waterTop ? wet : dry;
            for (int z = 0; z < s.l; z++)
                for (int x = 0; x < s.w; x++) {
                    int v = s.at(x, layer, z);
                    if (v == Schem.VOID || skip != null && skip[x + z * s.w]) continue;
                    cv.set(px + x, y, pz + z, ids[v]);
                    if (v == s.goldIndex) { goldX = px + x; goldY = y; goldZ = pz + z; goldFound = true; }
                }
        }
    }

    /** Fundamente bis zum Boden */
    private void foundation(Schem s, int px, int y0, int pz, int ground) {
        for (int z = 0; z < s.l; z++)
            for (int x = 0; x < s.w; x++) {
                int ly = s.lowest(x, z);
                if (ly < 0 || ly > ground) continue;      // Ueberhang (Dreizack, Bruecke, Dach ...) -> keine Stuetze bis zum Boden
                int v = s.at(x, ly, z);
                if (v == Schem.AIR || !s.solid[v]) continue;
                int id = cv.id(s.palette[v]);
                for (int y = y0 + ly - 1, n = 0; y >= minY && n < 80 && cv.is(px + x, y, pz + z, Mats.NATURAL); y--, n++) cv.set(px + x, y, pz + z, id);
            }
    }

    /** Baeume und Pflanzen auf der Flaeche entfernen (sonst wachsen sie durch die Struktur) */
    private void clearPlants(Schem s, int px, int y0, int pz, int ground) {
        int from = Math.max(minY, y0 + ground), to = Math.min(maxY, y0 + s.h + 24);
        for (int z = 0; z < s.l; z++)
            for (int x = 0; x < s.w; x++) {
                if (!s.stands(x, z, ground)) continue;
                for (int y = from; y <= to; y++) {
                    if (y - y0 < s.h && s.at(x, y - y0, z) != Schem.VOID) continue;
                    int id = cv.get(px + x, y, pz + z);
                    if (id == Canvas.AIR) continue;
                    if ((cv.bitsOf(id) & (Mats.LEAVES | Mats.LOGS | Mats.REPLACEABLE)) != 0 || switch (cv.type(px + x, y, pz + z)) {
                        case BAMBOO, VINE, SNOW, BEE_NEST, MANGROVE_ROOTS, MOSS_CARPET -> true;
                        default -> false;
                    }) cv.set(px + x, y, pz + z, Canvas.AIR);
                }
            }
    }

    /** schwebende Pflanzen (Gras, Blumen, Schnee ...) ohne passenden Boden entfernen */
    private void cleanPlants(int x0, int z0, int w, int l, int from, int to) {
        for (int z = z0; z < z0 + l; z++)
            for (int x = x0; x < x0 + w; x++)
                for (int y = Math.max(minY + 1, from); y <= Math.min(maxY, Math.min(to, cv.top(x, z, Canvas.Height.SURFACE) + 1)); y++) {
                    int f = cv.bits(x, y, z);
                    if ((f & (Mats.AIR | Mats.LIQUID)) != 0 || (f & Mats.REPLACEABLE) == 0) continue;
                    Material m = cv.type(x, y, z), below = cv.type(x, y - 1, z);
                    int fb = cv.bits(x, y - 1, z);
                    boolean ok;
                    if (m == Material.DEAD_BUSH) ok = below == Material.SAND || below == Material.RED_SAND || below.name().endsWith("TERRACOTTA") || (fb & Mats.SOIL) != 0;
                    else if (m == Material.SNOW) ok = (fb & Mats.SOLID) != 0 && (fb & Mats.OCCLUDING) != 0;
                    else if (m == Material.TALL_GRASS || m == Material.LARGE_FERN) ok = below == m || (fb & Mats.SOIL) != 0;      // below == m: obere Haelfte
                    else if (m == Material.SHORT_GRASS || m == Material.FERN || m == Material.PINK_PETALS || (f & (Mats.FLOWER | Mats.SAPLING)) != 0)
                        ok = (fb & Mats.SOIL) != 0 || (f & Mats.FLOWER) != 0 && below == m;
                    else continue;
                    if (!ok) cv.set(x, y, z, Canvas.AIR);
                }
    }

    // ------------------------------------------------------------------ Eingestuerzte kleine Tuerme ueber einem Schacht (Verschlungene Stadt)

    private static boolean[] around(StructureDef.Piece p, Schem s) {
        int cx = StructureDef.num(p.shaft.get("x"), 0), cz = StructureDef.num(p.shaft.get("z"), 0), r = StructureDef.num(p.shaft.get("r"), 6);
        boolean[] out = new boolean[s.w * s.l];
        for (int z = 0; z < s.l; z++) for (int x = 0; x < s.w; x++) out[x + z * s.w] = Math.hypot(x - cx, z - cz) > r + 0.8;
        return out;
    }

    /** @return {Hoehe der untersten Schicht, tiefster, hoechster Boden im Umkreis} */
    private int[] measureTower(StructureDef.Piece p, int px, int pz) {
        Schem s = schem(p);
        int cx = StructureDef.num(p.shaft.get("x"), 0), cz = StructureDef.num(p.shaft.get("z"), 0), r = StructureDef.num(p.shaft.get("r"), 6);
        List<Integer> hs = new ArrayList<>();
        int lo = maxY, hi = minY;
        for (int z = 0; z < s.l; z++)
            for (int x = 0; x < s.w; x++) {
                int g = groundY(px + x, pz + z);
                lo = Math.min(lo, g);
                hi = Math.max(hi, g);
                if (Math.hypot(x - cx, z - cz) <= r + 1.5) hs.add(g);
            }
        hs.sort(Integer::compare);
        int y0 = hs.get((int) (hs.size() * 0.45)) + 1 - p.ground;
        y0 = Math.max(y0, hs.get(hs.size() - 1) + 8 - s.h);                               // Spitze schaut auch am Steilhang heraus
        y0 = Math.max(minY, Math.min(y0, maxY - s.h + 1));
        return new int[]{Math.max(y0, StructureDef.num(p.shaft.get("to_y"), minY) + 1), lo, hi};     // Turmspitze nie in die Stadt darunter
    }

    /** Der Turm selbst steht fest, Truemmer und Sculk ringsum legen sich auf das Gelaende. */
    private void buildTower(StructureDef.Piece p, int px, int y0, int pz, int lo, int hi) {
        Schem s = schem(p);
        int cx = StructureDef.num(p.shaft.get("x"), 0), cz = StructureDef.num(p.shaft.get("z"), 0), r = StructureDef.num(p.shaft.get("r"), 6);
        boolean[] around = around(p, s);
        int top = Math.max(hi + 12, y0 + s.h + 2);
        surface.add(new int[]{px - 4, pz - 4, px + s.w + 4, pz + s.l + 4, Math.min(lo, y0) - 6, Math.min(maxY, top + 10)});
        drape(s, px, pz, p.ground, around);
        place(s, px, y0, pz, Integer.MIN_VALUE, around);
        cleanPlants(px - 2, pz - 2, s.w + 4, s.l + 4, Math.min(lo, y0) - 2, top);
        digShaft(p, px, y0, pz);
        // Sculk waechst auch an den kleinen Tuermen hoch: unten dicht, oben noch Flecken
        long seed = cv.seed ^ ((px + cx) * 31L + pz + cz);
        for (int y = 0; y < s.h && y0 + y <= maxY; y++)
            for (int c = 0; c < around.length; c++) {
                int dx = c % s.w - cx, dz = c / s.w - cz;
                if (around[c] || Math.hypot(dx, dz) < r - 1.3) continue;
                if (WALL.contains(cv.type(px + cx + dx, y0 + y, pz + cz + dz)) && wallMat(dx, y0 + y, dz, 0.42 - 0.22 * y / s.h, seed) == Material.SCULK)
                    cv.set(px + cx + dx, y0 + y, pz + cz + dz, Material.SCULK);
            }
    }

    /** Die Spalten in around auf den jeweiligen Boden legen: unterste Schicht ersetzt den Bodenblock, der Rest steht darauf. */
    private void drape(Schem s, int px, int pz, int ground, boolean[] around) {
        int first = Math.max(0, ground - 1);
        for (int c = 0; c < around.length; c++) {
            if (!around[c]) continue;
            int x = c % s.w, z = c / s.w, bx = px + x, bz = pz + z;
            boolean any = false;
            for (int k = first; k < s.h && !any; k++) any = s.at(x, k, z) > Schem.AIR;
            if (!any) continue;
            int g = groundY(bx, bz);
            if (g <= minY || cv.is(bx, g + 1, bz, Mats.LIQUID)) continue;
            // Baum, Pflanzen und Schnee auf dieser Spalte weg
            int top = Math.min(maxY, Math.max(g + 2, cv.top(bx, bz, Canvas.Height.SURFACE)));
            for (int y = g + 1; y <= top; y++) if (cv.is(bx, y, bz, Mats.NATURAL)) cv.set(bx, y, bz, Canvas.AIR);
            for (int k = first; k < s.h; k++) {
                int v = s.at(x, k, z);
                if (v > Schem.AIR) cv.set(bx, g + k - (ground - 1), bz, cv.id(s.palette[v]));
            }
        }
    }

    /** Turmschacht mit Wendeltreppe */
    private void digShaft(StructureDef.Piece p, int px, int y0, int pz) {
        Map<?, ?> sh = p.shaft;
        int cx = px + StructureDef.num(sh.get("x"), 0), cz = pz + StructureDef.num(sh.get("z"), 0);
        int r = StructureDef.num(sh.get("r"), 6);
        int toY = StructureDef.num(sh.get("to_y"), minY);
        double step = StructureDef.dnum(sh.get("step"), Math.PI / 8);
        long seed = cv.seed ^ (cx * 31L + cz);
        double phase = StructureDef.dnum(sh.get("phase"), 0);
        for (int y = Math.min(maxY, y0 + p.ground + 6); y > toY && y >= minY; y--) {      // Stufen bis kurz ueber den Boden im Turmstumpf
            if (y < y0) for (int dx = -r - 1; dx <= r + 1; dx++)
                for (int dz = -r - 1; dz <= r + 1; dz++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d <= r - 1.3) cv.set(cx + dx, y, cz + dz, Canvas.AIR);
                    else if (d <= r + 0.35) cv.set(cx + dx, y, cz + dz, wallMat(dx, y, dz, 0.42, seed));
                    else if (d <= r + 1.4 && cv.is(cx + dx, y, cz + dz, Mats.LIQUID)) cv.set(cx + dx, y, cz + dz, Material.DEEPSLATE);
                }
            double a = y * step + phase;
            for (double rr : new double[]{r - 2.0, r - 1.2})
                for (double da : new double[]{0, step * 0.5})
                    cv.set((int) Math.round(cx + Math.cos(a + da) * rr), y, (int) Math.round(cz + Math.sin(a + da) * rr), Material.POLISHED_DEEPSLATE);
        }
    }

    /** Turm- und Trichterwand: Deepslate mit Sculk-Flecken (Anteil etwa p) */
    private static Material wallMat(int dx, int y, int dz, double p, long seed) {
        double u = (Math.atan2(dz, dx) + Math.PI) * Math.max(6, Math.hypot(dx, dz)) / 5.0;
        if (Noise.fbm(u, y / 5.0, seed) < p) return Material.SCULK;
        return TOWER_MAT[(int) (Noise.at(dx, y * 31 + dz, seed) * TOWER_MAT.length)];
    }

    // ------------------------------------------------------------------ Riesenturm in der Mitte der Verschlungenen Stadt
    // steht auf dem Platz, ragt durch den eingebrochenen Trichter weit ueber die Oberflaeche, oben offen (Licht faellt auf
    // den Altar). Sculk waechst von unten bis zur Spitze hoch; Tore an den Strassen.
    private static final Material[] TOWER_MAT = {
            Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_BRICKS,
            Material.CRACKED_DEEPSLATE_BRICKS, Material.CRACKED_DEEPSLATE_BRICKS, Material.DEEPSLATE_TILES, Material.DEEPSLATE_TILES,
            Material.DEEPSLATE_TILES, Material.CRACKED_DEEPSLATE_TILES, Material.POLISHED_DEEPSLATE, Material.COBBLED_DEEPSLATE};

    /** Gelaende, auf das sich der Sculk ausbreitet */
    private static final EnumSet<Material> ROCK = EnumSet.of(
            Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.PODZOL, Material.MYCELIUM,
            Material.MOSS_BLOCK, Material.STONE, Material.DEEPSLATE, Material.COBBLED_DEEPSLATE, Material.TUFF, Material.ANDESITE,
            Material.DIORITE, Material.GRANITE, Material.GRAVEL, Material.SAND, Material.RED_SAND, Material.SANDSTONE, Material.CLAY,
            Material.CALCITE, Material.DRIPSTONE_BLOCK, Material.SNOW_BLOCK, Material.MUD, Material.PACKED_MUD, Material.COBBLESTONE,
            Material.DIRT_PATH, Material.SMOOTH_BASALT, Material.TERRACOTTA, Material.POWDER_SNOW);

    private static final EnumSet<Material> WALL = EnumSet.copyOf(Arrays.asList(TOWER_MAT));

    private int towerTop, towerSurf;

    private int hole(String key, int d) { return StructureDef.num(def.sinkhole.get(key), d); }

    private int holeX() { return ox + hole("x", 0); }

    private int holeZ() { return oz + hole("z", 0); }

    /** hoechste Oberflaeche rings um den Trichter, daraus die Turmhoehe */
    private void measureSurface() {
        int cx = holeX(), cz = holeZ(), fromY = hole("from_y", 0), rr = hole("r", 10) + 9;
        int hi = fromY, sum = 0;
        for (int k = 0; k < 32; k++) {
            double a = k * Math.PI / 16;
            int y = cv.top(cx + (int) Math.round(Math.cos(a) * rr), cz + (int) Math.round(Math.sin(a) * rr), Canvas.Height.MOTION_NO_LEAVES);
            hi = Math.max(hi, y);
            sum += y;
        }
        towerSurf = sum / 32;
        towerTop = Math.min(maxY - 8, hi + hole("tower_above", 24));
    }

    /** eingebrochene Hoehlendecke ueber dem Platz */
    private void digSinkhole(double[] wob) {
        measureSurface();     // vor dem Graben messen
        int cx = holeX(), cz = holeZ(), r = hole("r", 10), fromY = hole("from_y", 0);
        long seed = cv.seed ^ 0x3A11L;
        double thick = 2.6;       // Wandstaerke
        int rimLo = maxY, rimHi = fromY;
        int R = (int) Math.ceil(r + 2.5 + Math.max(0, towerTop - fromY) * 0.04 + thick) + 1;
        for (int k = 0; k < 32; k++) {
            int g = groundY(cx + (int) Math.round(Math.cos(k * Math.PI / 16) * R), cz + (int) Math.round(Math.sin(k * Math.PI / 16) * R));
            rimLo = Math.min(rimLo, g);
            rimHi = Math.max(rimHi, g);
        }
        surface.add(new int[]{cx - R - 6, cz - R - 6, cx + R + 6, cz + R + 6, rimLo - 6, Math.min(maxY, rimHi + 30)});
        for (int dz = -R; dz <= R; dz++)
            for (int dx = -R; dx <= R; dx++) {
                double ang = Math.atan2(dz, dx);
                double kf = (ang + Math.PI) / (2 * Math.PI) * 16;
                int k = (int) kf & 15;
                double wb = wob[k] + (wob[(k + 1) & 15] - wob[k]) * (kf - Math.floor(kf));     // fliessender Rand ohne Spruenge
                double d = Math.sqrt(dx * dx + dz * dz);
                int x = cx + dx, z = cz + dz;
                int ground = groundY(x, z);
                int top = Math.min(maxY, cv.top(x, z, Canvas.Height.SURFACE) + 1);
                for (int y = Math.max(minY, fromY); y <= top; y++) {
                    double rad = r + wb + Math.max(0, (y - fromY)) * 0.04;         // nach oben weiter werdender Trichter
                    if (d <= rad) cv.set(x, y, z, Canvas.AIR);
                    else if (d <= rad + thick && y <= ground) {
                        // geschlossene Wand vom Dach der Stadt bis zum Gelaende: verdeckt Stein, Hoehlen und Wasser
                        double hh = (y - fromY) / (double) Math.max(1, towerSurf - fromY);
                        cv.set(x, y, z, wallMat(dx, y, dz, 0.60 - 0.18 * Math.min(1, hh), seed));
                    }
                }
            }
    }

    private void buildCentralTower(int[] broken) {
        Map<?, ?> sh = def.sinkhole;
        double rB = StructureDef.dnum(sh.get("tower_r"), 9.5), rT = StructureDef.dnum(sh.get("tower_r_top"), 8.0);
        int baseY = hole("tower_base_y", 0), cx = holeX(), cz = holeZ(), R = (int) Math.ceil(rB) + 3;
        List<Double> doors = new ArrayList<>();
        if (sh.get("tower_doors") instanceof List<?> l) for (Object o : l) doors.add(Math.toRadians(StructureDef.dnum(o, 0)));
        long seed = cv.seed ^ 0x5C0F7L;
        for (int y = baseY; y <= towerTop + 2; y++) {
            double hh = (y - baseY) / (double) Math.max(1, towerTop - baseY);
            double ro = rB + (rT - rB) * Math.min(1, hh);
            if (y < baseY + 4) ro += (baseY + 4 - y) * 0.45;          // breiter Sockel
            double ri = ro - 2.0;
            int rel = y - baseY;
            boolean band = rel > 6 && rel % 18 == 0;
            double p = 0.66 - 0.36 * hh;                                // Sculk-Anteil: unten dicht, oben noch Flecken
            for (int dz = -R; dz <= R; dz++)
                for (int dx = -R; dx <= R; dx++) {
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d > (band ? ro + 1.0 : ro) || d <= ri) continue;
                    double ang = Math.atan2(dz, dx);
                    int seg = (int) ((ang + Math.PI) / (2 * Math.PI) * 16) & 15;
                    int colTop = towerTop + (seg % 2 == 0 ? 2 : 0) - broken[seg];
                    if (y > colTop) continue;
                    int x = cx + dx, z = cz + dz;
                    // Tore an den Strassen: spitzbogig, 5 breit, 10 hoch
                    boolean door = false, frame = false;
                    for (double da : doors) {
                        double diff = Math.abs(Math.atan2(Math.sin(ang - da), Math.cos(ang - da))) * d;
                        double w = rel < 6 ? 2.6 : 2.6 - (rel - 6) * 0.65;
                        if (rel >= 0 && rel <= 10 && diff <= w) door = true;
                        else if (rel >= 0 && rel <= 11 && diff <= w + 1.2) frame = true;
                    }
                    if (door) { cv.set(x, y, z, Canvas.AIR); continue; }
                    // schmale Fensterschlitze
                    if (rel > 14 && rel % 14 < 3 && y < towerTop - 3) {
                        double off = (rel / 14) % 2 == 0 ? 0 : Math.PI / 8;
                        double m = ((ang + off) % (Math.PI / 4) + Math.PI / 4) % (Math.PI / 4);
                        if (Math.min(m, Math.PI / 4 - m) * d < 0.55 && d > ri + 0.3) { cv.set(x, y, z, Canvas.AIR); continue; }
                    }
                    double n = Noise.fbm((ang + Math.PI) * 9.0 / 4.5, y / 4.5, seed);
                    Material mt;
                    if (frame) mt = rel == 11 || n < 0.3 ? Material.REINFORCED_DEEPSLATE : Material.POLISHED_DEEPSLATE;
                    else if (n < p) mt = Material.SCULK;
                    else if (band) mt = d > ro ? Material.POLISHED_DEEPSLATE : Material.CHISELED_DEEPSLATE;
                    else if (y >= colTop - 1 && seg % 2 == 0) mt = Material.DEEPSLATE_TILES;
                    else mt = TOWER_MAT[(int) (Noise.at(x, y * 31 + z, seed) * TOWER_MAT.length)];
                    cv.set(x, y, z, mt);
                    // Sculk-Adern auf der Aussenseite rund um die Flecken
                    if (mt != Material.SCULK && !band && d > ro - 1.0 && n < p + 0.12) {
                        int sx = Math.abs(dx) >= Math.abs(dz) ? Integer.signum(dx) : 0, sz = sx == 0 ? Integer.signum(dz) : 0;
                        double dn = Math.sqrt((dx + sx) * (dx + sx) + (dz + sz) * (dz + sz));
                        if (dn > ro + 0.01 && cv.empty(x + sx, y, z + sz))
                            cv.set(x + sx, y, z + sz, vein(sx > 0 ? BlockFace.WEST : sx < 0 ? BlockFace.EAST : sz > 0 ? BlockFace.NORTH : BlockFace.SOUTH));
                    }
                }
        }
        // Sculk-Katalysatoren auf einigen Zinnen
        for (int k = 0; k < 16; k += 4) {
            double a = (k + 0.5) / 16.0 * 2 * Math.PI - Math.PI;
            double rr = rT - 1.0;
            int top = towerTop + (k % 2 == 0 ? 2 : 0) - broken[k];
            cv.set(cx + (int) Math.round(Math.cos(a) * rr), top + 1, cz + (int) Math.round(Math.sin(a) * rr), Material.SCULK_CATALYST);
        }
        notes.add("Turm in der Mitte bis y=" + towerTop + " gebaut (Oberflaeche ~" + towerSurf + ").");
    }

    private final Map<BlockFace, Integer> veins = new java.util.EnumMap<>(BlockFace.class);

    private int vein(BlockFace side) {
        return veins.computeIfAbsent(side, f -> {
            MultipleFacing v = (MultipleFacing) Material.SCULK_VEIN.createBlockData();
            v.setFace(f, true);
            return cv.id((BlockData) v);
        });
    }

    /** Sculk breitet sich vom Turm aus: Trichterwaende hoch bis zur Oberflaeche, oben ein unregelmaessiger Ring Sculk. */
    private void infect() {
        int r = hole("r", 10), fromY = hole("from_y", 0), spread = hole("infect", 18), cx = holeX(), cz = holeZ(), count = 0;
        double rTower = StructureDef.dnum(def.sinkhole.get("tower_r"), 9.5);
        long seed = cv.seed ^ 0x1AFEC7L;
        double rSurf = r + 2.5 + Math.max(0, towerSurf - fromY) * 0.04;
        int R = (int) Math.ceil(rSurf + spread + 4);
        for (int dz = -R; dz <= R; dz++)
            for (int dx = -R; dx <= R; dx++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d <= rTower + 1.5 || d > R) continue;
                int x = cx + dx, z = cz + dz;
                double ang = Math.atan2(dz, dx);
                int top = cv.top(x, z, Canvas.Height.MOTION_NO_LEAVES);
                // Trichterwand
                if (d <= rSurf + 4) {
                    for (int y = fromY; y <= top; y++) {
                        if (!ROCK.contains(cv.type(x, y, z))) continue;
                        if (!(cv.empty(x + 1, y, z) || cv.empty(x - 1, y, z) || cv.empty(x, y, z + 1) || cv.empty(x, y, z - 1) || cv.empty(x, y + 1, z))) continue;
                        double hh = (y - fromY) / (double) Math.max(1, towerSurf - fromY);
                        double p = 0.72 - 0.38 * Math.min(1, hh);
                        if (Noise.fbm((ang + Math.PI) * d / 5.0, y / 5.0, seed) < p) { cv.set(x, y, z, Material.SCULK); count++; }
                    }
                }
                // Oberflaeche rund um den Trichter: Flecken, nach aussen immer weniger
                double t = (d - (rSurf - 2)) / (spread + 4);
                if (t < 0 || t > 1) continue;
                double p = 0.85 * Math.pow(1 - t, 1.4);
                if (!ROCK.contains(cv.type(x, top, z))) continue;
                double nz = Noise.fbm(x / 6.0, z / 6.0, seed + 3) * 0.8 + rnd.nextDouble() * 0.2;
                int above = cv.bits(x, top + 1, z);
                if (nz < p) {
                    cv.set(x, top, z, rnd.nextDouble() < p * 0.012 ? Material.SCULK_CATALYST : Material.SCULK);
                    count++;
                    if ((above & (Mats.AIR | Mats.SOLID)) == 0 && (above & (Mats.REPLACEABLE | Mats.FLOWER)) != 0) cv.set(x, top + 1, z, Canvas.AIR);
                    if (cv.empty(x, top + 1, z)) {
                        double q = rnd.nextDouble();
                        if (q < p * 0.03) cv.set(x, top + 1, z, Material.SCULK_SENSOR);
                        else if (q < p * 0.04) cv.set(x, top + 1, z, Material.SCULK_SHRIEKER);
                    }
                } else if (nz < p + 0.1 && (above & (Mats.AIR | Mats.REPLACEABLE)) != 0) cv.set(x, top + 1, z, vein(BlockFace.DOWN));
            }
        notes.add("Sculk um den Trichter verbreitet (" + count + " Bloecke).");
    }

    // ------------------------------------------------------------------ Nachkontrolle

    /** schwebende Gelaende-Reste entfernen (Baumkronen, Erd-/Steinbrocken ohne Verbindung zum Boden). Die Struktur selbst bleibt. */
    private void removeFloating() {
        HashSet<Long> seen = new HashSet<>();
        int removed = 0;
        for (int[] b : surface)
            for (int x = b[0]; x <= b[2]; x++)
                for (int z = b[1]; z <= b[3]; z++) {
                    int top = Math.min(b[5], cv.top(x, z, Canvas.Height.MOTION));
                    for (int y = Math.max(b[4], minY + 1); y <= top; y++) {
                        if (!cv.is(x, y, z, Mats.CRUMBLY)) continue;
                        if (!cv.empty(x, y - 1, z) && cv.type(x, y - 1, z) != Material.WATER) continue;
                        if (!seen.contains(Terrain.key(x, y, z))) removed += checkCluster(x, y, z, seen);
                    }
                }
        if (removed > 0) notes.add(removed + " schwebende Gelaendebloecke entfernt.");
    }

    /** zusammenhaengende lose Bloecke einsammeln; ohne Halt (nur Luft/Wasser rundum) -> entfernen */
    private int checkCluster(int x, int y, int z, HashSet<Long> seen) {
        ArrayDeque<int[]> q = new ArrayDeque<>();
        List<int[]> cluster = new ArrayList<>();
        HashSet<Long> mine = new HashSet<>();
        q.add(new int[]{x, y, z});
        seen.add(Terrain.key(x, y, z));
        mine.add(Terrain.key(x, y, z));
        while (!q.isEmpty()) {
            int[] c = q.poll();
            cluster.add(c);
            if (cluster.size() > 300 || c[1] <= minY + 1) return 0;
            for (int[] f : CLUSTER_FACES) {
                int nx = c[0] + f[0], ny = c[1] + f[1], nz = c[2] + f[2], b = cv.bits(nx, ny, nz);
                if ((b & (Mats.AIR | Mats.LIQUID)) != 0 || (b & (Mats.SOLID | Mats.LEAVES)) == 0) continue;
                if ((b & Mats.CRUMBLY) == 0) return 0;       // liegt an Struktur oder festem Fels an
                long k = Terrain.key(nx, ny, nz);
                if (mine.contains(k)) continue;
                // schon von einer frueheren Gruppe erfasst und noch da = diese Gruppe hatte Halt (entfernte sind jetzt Luft)
                if (!seen.add(k)) return 0;
                mine.add(k);
                q.add(new int[]{nx, ny, nz});
            }
        }
        for (int[] c : cluster) {
            boolean wet = false;
            for (int[] f : CLUSTER_FACES) if (cv.type(c[0] + f[0], c[1] + f[1], c[2] + f[2]) == Material.WATER) { wet = true; break; }
            cv.set(c[0], c[1], c[2], wet ? Material.WATER : Material.AIR);
            // Pflanzen obendrauf mit entfernen
            if (cv.is(c[0], c[1] + 1, c[2], Mats.REPLACEABLE) && cv.type(c[0], c[1] + 1, c[2]) != Material.WATER) cv.set(c[0], c[1] + 1, c[2], Canvas.AIR);
        }
        return cluster.size();
    }

    private static final int[][] CLUSTER_FACES = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {1, 0, 0}, {-1, 0, 0}};

    /** freier Himmel ueber dem Goldblock */
    private void openSky() {
        if (!goldFound) return;
        int cleared = 0;
        for (int y = goldY + 1; y <= maxY; y++) if (!cv.empty(goldX, y, goldZ)) { cv.set(goldX, y, goldZ, Canvas.AIR); cleared++; }
        if (cleared > 0) notes.add(cleared + " Bloecke ueber dem Goldblock entfernt (freier Himmel).");
    }
}
