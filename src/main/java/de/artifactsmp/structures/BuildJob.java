package de.artifactsmp.structures;

import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

/** Baut eine Struktur ueber mehrere Ticks: Chunks laden, Hoehe bestimmen, Gelaende angleichen, Bloecke setzen. */
final class BuildJob {
    enum Phase { LOAD, PLACE, DONE, FAILED }

    interface Task {
        /** @return true wenn fertig */
        boolean run(long deadline);
    }

    final StructuresPlugin plugin;
    final StructureDef def;
    final Site site;
    final World world;
    Phase phase = Phase.LOAD;
    String error;
    final AtomicInteger pending = new AtomicInteger();
    final List<long[]> chunks = new ArrayList<>();
    final List<Task> tasks = new ArrayList<>();
    int taskIdx;
    long placed;
    long totalEstimate;
    int goldX, goldY, goldZ;
    boolean goldFound;
    final Random rnd;
    /** Bereiche der Oberflaechen-Teile (x0,z0,x1,z1,y0,y1) fuer die Nachkontrolle */
    private final List<int[]> pieceSurface = new ArrayList<>();
    private int floatingRemoved;
    final int minY, maxY;
    int lootX, lootY, lootZ;
    /** Inhalt der Beutetruhen vor dem Drehen (gleiche Reihenfolge wie def.loot, null = neu fuellen) */
    List<org.bukkit.inventory.ItemStack[]> keepLoot;

    BuildJob(StructuresPlugin plugin, StructureDef def, Site site, World world) {
        this.plugin = plugin; this.def = def; this.site = site; this.world = world;
        this.rnd = new Random(world.getSeed() ^ def.id.hashCode());
        this.minY = world.getMinHeight();
        this.maxY = world.getMaxHeight() - 1;
    }

    int originX() { return site.x - def.sizeX / 2; }

    int originZ() { return site.z - def.sizeZ / 2; }

    void start() {
        int[] e = def.extent();
        int margin = def.blend + 12;
        int cx0 = (originX() + e[0] - margin) >> 4, cx1 = (originX() + e[2] + margin) >> 4;
        int cz0 = (originZ() + e[1] - margin) >> 4, cz1 = (originZ() + e[3] + margin) >> 4;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                pending.incrementAndGet();
                chunks.add(new long[]{cx, cz});
                world.getChunkAtAsync(cx, cz, true).whenComplete((Chunk ch, Throwable t) -> {
                    if (ch != null) ch.addPluginChunkTicket(plugin.host());
                    if (t != null) error = "Chunk konnte nicht geladen werden: " + t;
                    pending.decrementAndGet();
                });
            }
        }
    }

    /** @return true wenn der Auftrag beendet ist (fertig oder fehlgeschlagen). */
    boolean tick(long deadline) {
        try {
            if (phase == Phase.LOAD) {
                if (error != null) return fail(error);
                if (pending.get() > 0) return false;
                plan();
                phase = Phase.PLACE;
            }
            if (phase == Phase.PLACE) {
                while (taskIdx < tasks.size()) {
                    if (System.nanoTime() > deadline) return false;
                    if (tasks.get(taskIdx).run(deadline)) taskIdx++;
                    else return false;
                }
                finish();
                return true;
            }
            return true;
        } catch (RuntimeException ex) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Fehler beim Bauen von " + def.id, ex);
            return fail(ex.toString());
        }
    }

    private boolean fail(String why) {
        error = why;
        phase = Phase.FAILED;
        release();
        plugin.getLogger().severe(def.name + " konnte nicht gebaut werden: " + why);
        return true;
    }

    private void release() {
        for (long[] c : chunks) world.removePluginChunkTicket((int) c[0], (int) c[1], plugin.host());
    }

    // ------------------------------------------------------------------ Planung
    private void plan() {
        int ox = originX(), oz = originZ();
        boolean first = true;
        site.pieceY0.clear();
        for (StructureDef.Piece p : def.pieces) {
            Schem s = p.schem;
            int px = ox + p.dx, pz = oz + p.dz;
            if (p.shaft != null && "surface".equals(p.anchor)) {      // Turm am Hang: Boden rundum folgt dem Gelaende
                int fy = planTower(p, px, pz);
                if (first) { site.lootY0 = fy; lootX = px; lootY = fy; lootZ = pz; }
                first = false;
                continue;
            }
            int y0;
            switch (p.anchor) {
                case "absolute" -> y0 = p.absY;
                case "sea" -> y0 = world.getSeaLevel() - 1 - p.ground;
                default -> y0 = surfaceY(s, px, pz) + 1 - p.ground;
            }
            if (!"absolute".equals(p.anchor)) y0 = Math.max(minY, Math.min(y0, maxY - s.h + 1));   // nicht ueber die Bauhoehe hinaus
            if (p.shaft != null) y0 = Math.max(y0, StructureDef.num(p.shaft.get("to_y"), minY) + 1);   // Turmspitze nie in die Stadt darunter
            totalEstimate += (long) s.w * s.h * s.l / 3;
            final int fy0 = y0;
            site.pieceY0.add(fy0);
            if (!"absolute".equals(p.anchor)) pieceSurface.add(new int[]{px - p.blend - 4, pz - p.blend - 4, px + s.w + p.blend + 4, pz + s.l + p.blend + 4, fy0 - 6, fy0 + s.h + 12});
            if (!"absolute".equals(p.anchor) && p.blend > 0) tasks.add(blendTask(s, px, fy0, pz, p.ground, p.blend));
            if (!"absolute".equals(p.anchor)) tasks.add(foundationTask(s, px, fy0, pz, p.ground));
            if ("surface".equals(p.anchor)) tasks.add(clearPlantsTask(s, px, fy0, pz, p.ground));
            tasks.add(placeTask(s, px, fy0, pz, "sea".equals(p.anchor) ? p.ground : Integer.MIN_VALUE));
            if (!"absolute".equals(p.anchor)) tasks.add(plantCleanupTask(px - p.blend - 2, pz - p.blend - 2, s.w + 2 * p.blend + 4, s.l + 2 * p.blend + 4, fy0 - 2, fy0 + s.h + 2));
            if (p.shaft != null) tasks.add(shaftTask(p, px, fy0, pz));
            if (first) {
                site.lootY0 = fy0;
                lootX = px; lootY = fy0; lootZ = pz;
            }
            first = false;
        }
        if (def.sinkhole != null) tasks.add(sinkholeTask());
        if (def.sinkhole != null && def.sinkhole.containsKey("tower_r")) {
            tasks.add(towerTask());
            tasks.add(infectTask());
        }
        if (!pieceSurface.isEmpty()) tasks.add(floatingTask());
        if (!def.loot.isEmpty()) tasks.add(lootTask(lootX, lootY, lootZ));      // ganz am Ende, damit nichts die Truhen ueberschreibt
        tasks.add(skyTask());
    }

    /** Boden (ohne Baeume, Pflanzen, Schnee, Wasser) in dieser Spalte */
    private int groundY(int x, int z) {
        int y = Math.min(maxY, world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES));
        while (y > minY && natural(world.getBlockAt(x, y, z))) y--;
        return y;
    }

    /** Eingestuerzter Turm ueber einem Schacht: Der Turm selbst steht fest, Truemmer und Sculk ringsum legen sich auf das Gelaende. */
    private int planTower(StructureDef.Piece p, int px, int pz) {
        Schem s = p.schem;
        int cx = StructureDef.num(p.shaft.get("x"), 0), cz = StructureDef.num(p.shaft.get("z"), 0), r = StructureDef.num(p.shaft.get("r"), 6);
        boolean[] around = new boolean[s.w * s.l];
        List<Integer> hs = new ArrayList<>();
        int lo = maxY, hi = minY;
        for (int z = 0; z < s.l; z++)
            for (int x = 0; x < s.w; x++) {
                double d = Math.hypot(x - cx, z - cz);
                around[x + z * s.w] = d > r + 0.8;
                int g = groundY(px + x, pz + z);
                lo = Math.min(lo, g);
                hi = Math.max(hi, g);
                if (d <= r + 1.5) hs.add(g);
            }
        hs.sort(Integer::compare);
        int y0 = hs.get((int) (hs.size() * 0.45)) + 1 - p.ground;
        y0 = Math.max(y0, hs.get(hs.size() - 1) + 8 - s.h);                               // Spitze schaut auch am Steilhang heraus
        y0 = Math.max(minY, Math.min(y0, maxY - s.h + 1));
        y0 = Math.max(y0, StructureDef.num(p.shaft.get("to_y"), minY) + 1);               // Turmspitze nie in die Stadt darunter
        totalEstimate += (long) s.w * s.h * s.l / 3;
        site.pieceY0.add(y0);
        int top = Math.max(hi + 12, y0 + s.h + 2);
        pieceSurface.add(new int[]{px - 4, pz - 4, px + s.w + 4, pz + s.l + 4, Math.min(lo, y0) - 6, Math.min(maxY, top + 10)});
        tasks.add(drapeTask(s, px, pz, p.ground, around));
        tasks.add(placeTask(s, px, y0, pz, Integer.MIN_VALUE, around));
        tasks.add(plantCleanupTask(px - 2, pz - 2, s.w + 4, s.l + 4, Math.min(lo, y0) - 2, top));
        tasks.add(shaftTask(p, px, y0, pz));
        // Sculk waechst auch an den kleinen Tuermen hoch: unten dicht, oben noch Flecken
        final int fy = y0;
        final long seed = world.getSeed() ^ ((px + cx) * 31L + pz + cz);
        tasks.add(deadline -> {
            for (int y = 0; y < s.h && fy + y <= maxY; y++)
                for (int c = 0; c < around.length; c++) {
                    int dx = c % s.w - cx, dz = c / s.w - cz;
                    if (around[c] || Math.hypot(dx, dz) < r - 1.3) continue;
                    Block b = world.getBlockAt(px + cx + dx, fy + y, pz + cz + dz);
                    if (WALL.contains(b.getType()) && wallMat(dx, fy + y, dz, 0.42 - 0.22 * y / s.h, seed) == Material.SCULK) b.setType(Material.SCULK, false);
                }
            return true;
        });
        return y0;
    }

    /** Die Spalten in around auf den jeweiligen Boden legen: unterste Schicht ersetzt den Bodenblock, der Rest steht darauf. */
    private Task drapeTask(Schem s, int px, int pz, int ground, boolean[] around) {
        return new Task() {
            int c = 0;

            public boolean run(long deadline) {
                for (; c < around.length; c++) {
                    if (System.nanoTime() > deadline) return false;
                    if (!around[c]) continue;
                    int x = c % s.w, z = c / s.w;
                    boolean any = false;
                    for (int k = Math.max(0, ground - 1); k < s.h && !any; k++) any = s.at(x, k, z) > Schem.AIR;
                    if (!any) continue;
                    int g = groundY(px + x, pz + z);
                    if (g <= minY || world.getBlockAt(px + x, g + 1, pz + z).isLiquid()) continue;
                    // Baum, Pflanzen und Schnee auf dieser Spalte weg
                    int top = Math.min(maxY, Math.max(g + 2, world.getHighestBlockYAt(px + x, pz + z, HeightMap.WORLD_SURFACE)));
                    for (int y = g + 1; y <= top; y++) {
                        Block b = world.getBlockAt(px + x, y, pz + z);
                        if (!b.isEmpty() && natural(b)) b.setType(Material.AIR, false);
                    }
                    for (int k = Math.max(0, ground - 1); k < s.h; k++) {
                        int v = s.at(x, k, z);
                        int y = g + k - (ground - 1);
                        if (v <= Schem.AIR || y > maxY) continue;
                        world.getBlockAt(px + x, y, pz + z).setBlockData(s.palette[v], false);
                        placed++;
                    }
                }
                return true;
            }
        };
    }

    private int surfaceY(Schem s, int px, int pz) {
        List<Integer> hs = new ArrayList<>();
        for (int x = 0; x < s.w; x += 2) {
            for (int z = 0; z < s.l; z += 2) {
                boolean any = false;
                for (int y = 0; y < s.h && !any; y += 3) any = s.at(x, y, z) != Schem.VOID;
                if (!any) continue;
                hs.add(world.getHighestBlockYAt(px + x, pz + z, HeightMap.MOTION_BLOCKING_NO_LEAVES));
            }
        }
        if (hs.isEmpty()) return world.getHighestBlockYAt(px + s.w / 2, pz + s.l / 2, HeightMap.MOTION_BLOCKING_NO_LEAVES);
        hs.sort(Integer::compare);
        return hs.get((int) (hs.size() * 0.45));
    }

    static boolean natural(Block b) {
        if (b.isEmpty() || b.isLiquid() || b.isReplaceable()) return true;
        Material m = b.getType();
        return Tag.LEAVES.isTagged(m) || Tag.LOGS.isTagged(m) || m == Material.SNOW || m == Material.POWDER_SNOW
                || m == Material.BAMBOO || m == Material.CACTUS || m == Material.SUGAR_CANE || Tag.FLOWERS.isTagged(m);
    }

    // ------------------------------------------------------------------ Gelaende weich anpassen (Rand um die Struktur)
    private Task blendTask(Schem s, int px, int y0, int pz, int ground, int m) {
        int W = s.w + 2 * m, L = s.l + 2 * m;
        int[] dist = new int[W * L];
        Arrays.fill(dist, Integer.MAX_VALUE);
        int[] queue = new int[W * L];
        int qh = 0, qt = 0;
        for (int x = 0; x < s.w; x++)
            for (int z = 0; z < s.l; z++) {
                boolean foot = false;
                for (int y = Math.max(0, ground - 1); y < Math.min(s.h, ground + 2) && !foot; y++) foot = s.at(x, y, z) != Schem.VOID;
                if (foot) {
                    int i = (x + m) + (z + m) * W;
                    dist[i] = 0;
                    queue[qt++] = i;
                }
            }
        while (qh < qt) {
            int i = queue[qh++];
            int x = i % W, z = i / W;
            int[][] nb = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] d : nb) {
                int nx = x + d[0], nz = z + d[1];
                if (nx < 0 || nz < 0 || nx >= W || nz >= L) continue;
                int j = nx + nz * W;
                if (dist[j] > dist[i] + 1) {
                    dist[j] = dist[i] + 1;
                    queue[qt++] = j;
                }
            }
        }
        final int base = y0 + ground - 1;
        return new Task() {
            int i = 0;

            public boolean run(long deadline) {
                for (; i < W * L; i++) {
                    if ((i & 63) == 0 && System.nanoTime() > deadline) return false;
                    int d = dist[i];
                    if (d == 0 || d > m) continue;
                    int x = px - m + i % W, z = pz - m + i / W;
                    int top = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                    Block topB = world.getBlockAt(x, top, z);
                    boolean wet = false;
                    if (topB.isLiquid()) {
                        if (topB.getType() != Material.WATER) continue;
                        // unter Wasser: Meeresboden angleichen, darueber bleibt Wasser
                        top = world.getHighestBlockYAt(x, z, HeightMap.OCEAN_FLOOR);
                        topB = world.getBlockAt(x, top, z);
                        wet = true;
                    }
                    double t = Math.min(1.0, Math.max(0.0, (d + (noise(x, z) - 0.5) * m * 0.6) / (double) m));
                    t = t * t * (3 - 2 * t);
                    int target = (int) Math.round(base + (top - base) * t);
                    Material surf = wet ? seabedOf(topB.getType()) : surfaceOf(topB.getType());
                    Material fill = wet ? (surf == Material.SAND ? Material.SANDSTONE : surf) : fillerOf(surf);
                    if (target < top) {
                        Material clear = Material.AIR;
                        for (int y = Math.min(maxY, top + 2); y > target; y--) {
                            Block b = world.getBlockAt(x, y, z);
                            // unter Wasser oder neben Wasser: mit Wasser auffuellen statt Luftloch
                            b.setType(wet || y <= world.getSeaLevel() - 1 && touchesWater(b) ? Material.WATER : clear, false);
                        }
                        world.getBlockAt(x, target, z).setType(surf, false);
                    } else if (target > top) {
                        for (int y = top; y < target; y++) world.getBlockAt(x, y, z).setType(fill, false);
                        world.getBlockAt(x, target, z).setType(surf, false);
                    }
                    // Pflanzen/Baumreste darueber entfernen, damit nichts schwebt
                    for (int y = target + 1; y <= Math.min(maxY, target + 2); y++) {
                        Block b = world.getBlockAt(x, y, z);
                        if (!b.isEmpty() && b.isReplaceable() && b.getType() != Material.WATER) b.setType(wet ? Material.WATER : Material.AIR, false);
                    }
                    placed += Math.abs(target - top) + 1;
                }
                return true;
            }
        };
    }

    /** einfaches, glattes Wertrauschen (0..1) fuer unregelmaessige Raender */
    private double noise(int x, int z) {
        double fx = x / 9.0, fz = z / 9.0;
        int x0 = (int) Math.floor(fx), z0 = (int) Math.floor(fz);
        double tx = fx - x0, tz = fz - z0;
        tx = tx * tx * (3 - 2 * tx); tz = tz * tz * (3 - 2 * tz);
        double a = hash(x0, z0), b = hash(x0 + 1, z0), c = hash(x0, z0 + 1), d = hash(x0 + 1, z0 + 1);
        return a + (b - a) * tx + (c - a) * tz + (a - b - c + d) * tx * tz;
    }

    private double hash(int x, int z) {
        long h = x * 341873128712L + z * 132897987541L + world.getSeed();
        h = (h ^ (h >>> 13)) * 0x5DEECE66DL;
        return ((h >>> 20) & 0xFFFF) / 65535.0;
    }

    static Material surfaceOf(Material m) {
        String n = m.name();
        if (m == Material.GRASS_BLOCK || m == Material.PODZOL || m == Material.MYCELIUM || m == Material.DIRT || m == Material.COARSE_DIRT
                || m == Material.ROOTED_DIRT || m == Material.MOSS_BLOCK || m == Material.DIRT_PATH) return Material.GRASS_BLOCK;
        if (m == Material.SAND || m == Material.RED_SAND || m == Material.SNOW_BLOCK || m == Material.GRAVEL || m == Material.MUD
                || n.endsWith("TERRACOTTA") || m == Material.STONE || m == Material.ANDESITE || m == Material.DIORITE || m == Material.GRANITE
                || m == Material.CALCITE || m == Material.TUFF || m == Material.DEEPSLATE || m == Material.PACKED_ICE) return m;
        return Material.GRASS_BLOCK;
    }

    /** Meeresboden: Sand, Kies, Ton, Schlamm bleiben, alles andere wird Sand */
    static Material seabedOf(Material m) {
        if (m == Material.SAND || m == Material.GRAVEL || m == Material.CLAY || m == Material.MUD || m == Material.RED_SAND) return m;
        return Material.SAND;
    }

    private static boolean touchesWater(Block b) {
        for (org.bukkit.block.BlockFace f : new org.bukkit.block.BlockFace[]{org.bukkit.block.BlockFace.NORTH, org.bukkit.block.BlockFace.SOUTH,
                org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST, org.bukkit.block.BlockFace.UP})
            if (b.getRelative(f).getType() == Material.WATER) return true;
        return false;
    }

    static Material fillerOf(Material surf) {
        return switch (surf) {
            case GRASS_BLOCK -> Material.DIRT;
            case SAND -> Material.SANDSTONE;
            case RED_SAND -> Material.RED_SANDSTONE;
            case SNOW_BLOCK -> Material.SNOW_BLOCK;
            case GRAVEL -> Material.STONE;
            case MUD -> Material.MUD;
            default -> surf;
        };
    }

    // ------------------------------------------------------------------ Baeume/Pflanzen auf der Flaeche entfernen (sonst wachsen sie durch die Struktur)
    private Task clearPlantsTask(Schem s, int px, int y0, int pz, int ground) {
        return new Task() {
            int c = 0;

            public boolean run(long deadline) {
                for (; c < s.w * s.l; c++) {
                    if ((c & 31) == 0 && System.nanoTime() > deadline) return false;
                    int x = c % s.w, z = c / s.w;
                    boolean foot = false;
                    for (int y = Math.max(0, ground - 1); y < Math.min(s.h, ground + 2) && !foot; y++) foot = s.at(x, y, z) != Schem.VOID;
                    if (!foot) continue;
                    int top = Math.min(maxY, y0 + s.h + 24);
                    for (int y = Math.max(minY, y0 + ground); y <= top; y++) {
                        int ly = y - y0;
                        if (ly < s.h && s.at(x, ly, z) != Schem.VOID) continue;
                        Block b = world.getBlockAt(px + x, y, pz + z);
                        if (b.isEmpty()) continue;
                        Material m = b.getType();
                        if (Tag.LEAVES.isTagged(m) || Tag.LOGS.isTagged(m) || b.isReplaceable() || m == Material.BAMBOO || m == Material.VINE
                                || m == Material.SNOW || m == Material.BEE_NEST || m == Material.MANGROVE_ROOTS || m == Material.MOSS_CARPET) {
                            b.setType(Material.AIR, false);
                            placed++;
                        }
                    }
                }
                return true;
            }
        };
    }

    // ------------------------------------------------------------------ schwebende Pflanzen (Gras, Blumen, Schnee ...) ohne passenden Boden entfernen
    static boolean soil(Material m) {
        return m == Material.GRASS_BLOCK || m == Material.DIRT || m == Material.PODZOL || m == Material.COARSE_DIRT || m == Material.ROOTED_DIRT
                || m == Material.MOSS_BLOCK || m == Material.MUD || m == Material.MUDDY_MANGROVE_ROOTS || m == Material.MYCELIUM || m == Material.FARMLAND;
    }

    private Task plantCleanupTask(int x0, int z0, int w, int l, int ylo, int yhi) {
        return new Task() {
            int c = 0;

            public boolean run(long deadline) {
                for (; c < w * l; c++) {
                    if ((c & 31) == 0 && System.nanoTime() > deadline) return false;
                    int x = x0 + c % w, z = z0 + c / w;
                    for (int y = Math.max(minY + 1, ylo); y <= Math.min(maxY, yhi); y++) {
                        Block b = world.getBlockAt(x, y, z);
                        if (b.isEmpty() || b.isLiquid() || !b.isReplaceable()) continue;
                        Material m = b.getType();
                        if (m == Material.WATER || m == Material.LAVA || m == Material.FIRE || m == Material.SOUL_FIRE) continue;
                        Material below = world.getBlockAt(x, y - 1, z).getType();
                        boolean ok;
                        if (m == Material.DEAD_BUSH) ok = below == Material.SAND || below == Material.RED_SAND || below.name().endsWith("TERRACOTTA") || soil(below);
                        else if (m == Material.SNOW) ok = below.isSolid() && below.isOccluding();
                        else if (m == Material.SHORT_GRASS || m == Material.TALL_GRASS || m == Material.FERN || m == Material.LARGE_FERN
                                || m == Material.PINK_PETALS || Tag.FLOWERS.isTagged(m) || Tag.SAPLINGS.isTagged(m)) ok = soil(below) || (Tag.FLOWERS.isTagged(m) && below == m);
                        else continue;
                        if (m == Material.TALL_GRASS || m == Material.LARGE_FERN) {
                            if (below == m) continue;      // obere Haelfte einer hohen Pflanze
                        }
                        if (!ok) { b.setType(Material.AIR, false); placed++; }
                    }
                }
                return true;
            }
        };
    }

    // ------------------------------------------------------------------ Fundamente bis zum Boden
    private Task foundationTask(Schem s, int px, int y0, int pz, int ground) {
        return new Task() {
            int c = 0;

            public boolean run(long deadline) {
                for (; c < s.w * s.l; c++) {
                    if ((c & 63) == 0 && System.nanoTime() > deadline) return false;
                    int x = c % s.w, z = c / s.w;
                    int ly = -1;
                    for (int y = 0; y < s.h; y++) if (s.at(x, y, z) != Schem.VOID) { ly = y; break; }
                    if (ly < 0 || ly > ground) continue;      // Ueberhang (Dreizack, Bruecke, Dach ...) -> keine Stuetze bis zum Boden
                    int idx = s.at(x, ly, z);
                    if (idx == Schem.AIR || !s.solid[idx]) continue;
                    BlockData bd = s.palette[idx];
                    for (int y = y0 + ly - 1, n = 0; y >= minY && n < 80; y--, n++) {
                        Block b = world.getBlockAt(px + x, y, pz + z);
                        if (!natural(b)) break;
                        b.setBlockData(bd, false);
                        placed++;
                    }
                }
                return true;
            }
        };
    }

    // ------------------------------------------------------------------ Bloecke setzen
    private Task placeTask(Schem s, int px, int y0, int pz, int waterTop) {
        return placeTask(s, px, y0, pz, waterTop, null);
    }

    /** skip: Spalten (x + z * w), die nicht gesetzt werden */
    private Task placeTask(Schem s, int px, int y0, int pz, int waterTop, boolean[] skip) {
        final BlockData water = Material.WATER.createBlockData();
        final int total = s.w * s.h * s.l;
        final int wl = s.w * s.l;
        return new Task() {
            int i = 0;

            public boolean run(long deadline) {
                for (; i < total; i++) {
                    if ((i & 511) == 0 && System.nanoTime() > deadline) return false;
                    int layer = i / wl;
                    int r = i - layer * wl;
                    if (skip != null && skip[r]) continue;
                    int v = s.at(r % s.w, layer, r / s.w);
                    if (v == Schem.VOID) continue;
                    int y = y0 + layer;
                    if (y < minY || y > maxY) continue;
                    int x = px + r % s.w, z = pz + r / s.w;
                    BlockData bd = s.palette[v];
                    if (layer <= waterTop) {
                        if (v == Schem.AIR) bd = water;
                        else if (bd instanceof Waterlogged w0) {
                            Waterlogged w = (Waterlogged) w0.clone();
                            w.setWaterlogged(true);
                            bd = w;
                        }
                    }
                    world.getBlockAt(x, y, z).setBlockData(bd, false);
                    placed++;
                    if (v == s.goldIndex) {
                        goldX = x; goldY = y; goldZ = z; goldFound = true;
                    }
                }
                return true;
            }
        };
    }

    // ------------------------------------------------------------------ Turmschacht mit Wendeltreppe (Uralte Stadt)
    private Task shaftTask(StructureDef.Piece p, int px, int y0, int pz) {
        Map<?, ?> sh = p.shaft;
        int cx = px + StructureDef.num(sh.get("x"), 0), cz = pz + StructureDef.num(sh.get("z"), 0);
        int r = StructureDef.num(sh.get("r"), 6);
        int toY = StructureDef.num(sh.get("to_y"), minY);
        double step = StructureDef.dnum(sh.get("step"), Math.PI / 8);
        final long seed = world.getSeed() ^ (cx * 31L + cz);
        double phase = StructureDef.dnum(sh.get("phase"), 0);
        int stairsTop = y0 + p.ground + 6;      // Stufen bis kurz ueber den Boden im Turmstumpf
        return new Task() {
            int y = stairsTop;

            public boolean run(long deadline) {
                for (; y > toY; y--) {
                    if (System.nanoTime() > deadline) return false;
                    if (y < minY || y > maxY) continue;
                    boolean below = y < y0;
                    for (int dx = -r - 1; dx <= r + 1; dx++) {
                        for (int dz = -r - 1; dz <= r + 1; dz++) {
                            double d = Math.sqrt(dx * dx + dz * dz);
                            Block b = world.getBlockAt(cx + dx, y, cz + dz);
                            if (below && d <= r + 0.35 && d > r - 1.3) b.setType(wallMat(dx, y, dz, 0.42, seed), false);
                            else if (below && d <= r - 1.3) b.setType(Material.AIR, false);
                            else if (below && d <= r + 1.4 && b.isLiquid()) b.setType(Material.DEEPSLATE, false);
                        }
                    }
                    double a = y * step + phase;
                    for (double rr : new double[]{r - 2.0, r - 1.2}) {
                        for (double da : new double[]{0, step * 0.5}) {
                            int x = (int) Math.round(cx + Math.cos(a + da) * rr), z = (int) Math.round(cz + Math.sin(a + da) * rr);
                            world.getBlockAt(x, y, z).setType(Material.POLISHED_DEEPSLATE, false);
                        }
                    }
                    placed += 4L * r * r;
                }
                return true;
            }
        };
    }

    /** Turm- und Trichterwand: Deepslate mit Sculk-Flecken (Anteil etwa p) */
    private static Material wallMat(int dx, int y, int dz, double p, long seed) {
        double u = (Math.atan2(dz, dx) + Math.PI) * Math.max(6, Math.hypot(dx, dz)) / 5.0;
        if (fbm(u, y / 5.0, seed) < p) return Material.SCULK;
        return TOWER_MAT[(int) (h01(dx, y * 31 + dz, seed) * TOWER_MAT.length)];
    }

    // ------------------------------------------------------------------ eingebrochene Hoehlendecke ueber dem Platz (Uralte Stadt)
    private Task sinkholeTask() {
        Map<?, ?> sh = def.sinkhole;
        int cx = originX() + StructureDef.num(sh.get("x"), 0), cz = originZ() + StructureDef.num(sh.get("z"), 0);
        int r = StructureDef.num(sh.get("r"), 10);
        int fromY = StructureDef.num(sh.get("from_y"), 0);
        double[] wob = new double[16];
        for (int k = 0; k < 16; k++) wob[k] = rnd.nextDouble() * 2.5;
        final long seed = world.getSeed() ^ 0x3A11L;
        final double thick = 2.6;       // Wandstaerke
        return new Task() {
            int i = 0, R, n = -1;

            public boolean run(long deadline) {
                if (n < 0) {
                    towerHeights();     // vor dem Graben messen
                    int rimLo = maxY, rimHi = fromY;
                    R = (int) Math.ceil(r + 2.5 + Math.max(0, towerTop - fromY) * 0.04 + thick) + 1;
                    n = (2 * R + 1) * (2 * R + 1);
                    for (int k = 0; k < 32; k++) {
                        int g = groundY(cx + (int) Math.round(Math.cos(k * Math.PI / 16) * R), cz + (int) Math.round(Math.sin(k * Math.PI / 16) * R));
                        rimLo = Math.min(rimLo, g);
                        rimHi = Math.max(rimHi, g);
                    }
                    pieceSurface.add(new int[]{cx - R - 6, cz - R - 6, cx + R + 6, cz + R + 6, rimLo - 6, Math.min(maxY, rimHi + 30)});
                }
                for (; i < n; i++) {
                    if (System.nanoTime() > deadline) return false;
                    int dx = i % (2 * R + 1) - R, dz = i / (2 * R + 1) - R;
                    double ang = Math.atan2(dz, dx);
                    double kf = (ang + Math.PI) / (2 * Math.PI) * 16;
                    int k = (int) kf & 15;
                    double wb = wob[k] + (wob[(k + 1) & 15] - wob[k]) * (kf - Math.floor(kf));     // fliessender Rand ohne Spruenge
                    double d = Math.sqrt(dx * dx + dz * dz);
                    int x = cx + dx, z = cz + dz;
                    int ground = groundY(x, z);
                    int top = Math.min(maxY, world.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE) + 1);
                    for (int y = Math.max(minY, fromY); y <= top; y++) {
                        // nach oben weiter werdender Trichter
                        double rad = r + wb + Math.max(0, (y - fromY)) * 0.04;
                        Block b = world.getBlockAt(x, y, z);
                        if (d <= rad) {
                            if (!b.isEmpty()) { b.setType(Material.AIR, false); placed++; }
                        } else if (d <= rad + thick && y <= ground) {
                            // geschlossene Wand vom Dach der Stadt bis zum Gelaende: verdeckt Stein, Hoehlen und Wasser
                            double hh = (y - fromY) / (double) Math.max(1, towerSurf - fromY);
                            b.setType(wallMat(dx, y, dz, 0.60 - 0.18 * Math.min(1, hh), seed), false);
                            placed++;
                        }
                    }
                }
                return true;
            }
        };
    }

    // ------------------------------------------------------------------ Riesenturm in der Mitte der Verschlungenen Stadt
    // steht auf dem Platz, ragt durch den eingebrochenen Trichter weit ueber die Oberflaeche, oben offen (Licht faellt auf
    // den Altar). Sculk waechst von unten bis zur Spitze hoch; Tore an den Strassen.
    private static final Material[] TOWER_MAT = {
            Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_BRICKS,
            Material.CRACKED_DEEPSLATE_BRICKS, Material.CRACKED_DEEPSLATE_BRICKS, Material.DEEPSLATE_TILES, Material.DEEPSLATE_TILES,
            Material.DEEPSLATE_TILES, Material.CRACKED_DEEPSLATE_TILES, Material.POLISHED_DEEPSLATE, Material.COBBLED_DEEPSLATE};

    private static final java.util.EnumSet<Material> NATURAL = java.util.EnumSet.of(
            Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.PODZOL, Material.MYCELIUM,
            Material.MOSS_BLOCK, Material.STONE, Material.DEEPSLATE, Material.COBBLED_DEEPSLATE, Material.TUFF, Material.ANDESITE,
            Material.DIORITE, Material.GRANITE, Material.GRAVEL, Material.SAND, Material.RED_SAND, Material.SANDSTONE, Material.CLAY,
            Material.CALCITE, Material.DRIPSTONE_BLOCK, Material.SNOW_BLOCK, Material.MUD, Material.PACKED_MUD, Material.COBBLESTONE,
            Material.DIRT_PATH, Material.SMOOTH_BASALT, Material.TERRACOTTA, Material.POWDER_SNOW);

    private static final java.util.EnumSet<Material> WALL = java.util.EnumSet.copyOf(Arrays.asList(TOWER_MAT));

    private int towerTop = Integer.MIN_VALUE, towerSurf;

    /** glattes Wertrauschen 0..1 */
    private static double vnoise(double u, double v, long seed) {
        int iu = (int) Math.floor(u), iv = (int) Math.floor(v);
        double fu = u - iu, fv = v - iv;
        fu = fu * fu * (3 - 2 * fu); fv = fv * fv * (3 - 2 * fv);
        double a = h01(iu, iv, seed), b = h01(iu + 1, iv, seed), c = h01(iu, iv + 1, seed), d = h01(iu + 1, iv + 1, seed);
        return (a + (b - a) * fu) * (1 - fv) + (c + (d - c) * fu) * fv;
    }

    private static double h01(int x, int y, long seed) {
        long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 31; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 29; h *= 0x94D049BB133111EBL; h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }

    private static double fbm(double u, double v, long seed) {
        return vnoise(u, v, seed) * 0.65 + vnoise(u * 2.3, v * 2.3, seed + 7) * 0.35;
    }

    private int towerCx() { return originX() + StructureDef.num(def.sinkhole.get("x"), 0); }

    private int towerCz() { return originZ() + StructureDef.num(def.sinkhole.get("z"), 0); }

    /** hoechste Oberflaeche rings um den Trichter, daraus die Turmhoehe */
    private void towerHeights() {
        if (towerTop != Integer.MIN_VALUE) return;
        int cx = towerCx(), cz = towerCz();
        int fromY = StructureDef.num(def.sinkhole.get("from_y"), 0);
        int r = StructureDef.num(def.sinkhole.get("r"), 10);
        int hi = fromY, sum = 0, n = 0;
        for (int k = 0; k < 32; k++) {
            double a = k * Math.PI / 16;
            int rr = r + 9;
            int y = world.getHighestBlockYAt(cx + (int) Math.round(Math.cos(a) * rr), cz + (int) Math.round(Math.sin(a) * rr), HeightMap.MOTION_BLOCKING_NO_LEAVES);
            hi = Math.max(hi, y); sum += y; n++;
        }
        towerSurf = sum / n;
        towerTop = Math.min(maxY - 8, hi + StructureDef.num(def.sinkhole.get("tower_above"), 24));
    }

    private Task towerTask() {
        Map<?, ?> sh = def.sinkhole;
        final double rB = StructureDef.dnum(sh.get("tower_r"), 9.5), rT = StructureDef.dnum(sh.get("tower_r_top"), 8.0);
        final int baseY = StructureDef.num(sh.get("tower_base_y"), 0);
        final List<Double> doors = new ArrayList<>();
        if (sh.get("tower_doors") instanceof List<?> l) for (Object o : l) doors.add(Math.toRadians(StructureDef.dnum(o, 0)));
        final long seed = world.getSeed() ^ 0x5C0F7L;
        final int R = (int) Math.ceil(rB) + 3;
        final int side = 2 * R + 1;
        final int[] broken = new int[16];
        for (int k = 0; k < 16; k++) broken[k] = rnd.nextDouble() < 0.4 ? 1 + rnd.nextInt(6) : 0;
        return new Task() {
            int y = Integer.MIN_VALUE, i = 0;

            public boolean run(long deadline) {
                towerHeights();
                int cx = towerCx(), cz = towerCz();
                if (y == Integer.MIN_VALUE) y = baseY;
                for (; y <= towerTop + 2; y++, i = 0) {
                    double hh = (y - baseY) / (double) Math.max(1, towerTop - baseY);
                    double ro = rB + (rT - rB) * Math.min(1, hh);
                    if (y < baseY + 4) ro += (baseY + 4 - y) * 0.45;          // breiter Sockel
                    double ri = ro - 2.0;
                    int rel = y - baseY;
                    boolean band = rel > 6 && rel % 18 == 0;
                    double p = 0.66 - 0.36 * hh;                                // Sculk-Anteil: unten dicht, oben noch Flecken
                    for (; i < side * side; i++) {
                        if ((i & 63) == 0 && System.nanoTime() > deadline) return false;
                        int dx = i % side - R, dz = i / side - R;
                        double d = Math.sqrt(dx * dx + dz * dz);
                        double outer = band ? ro + 1.0 : ro;
                        if (d > outer || d <= ri) continue;
                        double ang = Math.atan2(dz, dx);
                        int seg = (int) ((ang + Math.PI) / (2 * Math.PI) * 16) & 15;
                        int colTop = towerTop + (seg % 2 == 0 ? 2 : 0) - broken[seg];
                        if (y > colTop) continue;
                        Block b = world.getBlockAt(cx + dx, y, cz + dz);
                        // Tore an den Strassen: spitzbogig, 5 breit, 10 hoch
                        boolean door = false, frame = false;
                        for (double da : doors) {
                            double diff = Math.abs(Math.atan2(Math.sin(ang - da), Math.cos(ang - da))) * d;
                            double w = rel < 6 ? 2.6 : 2.6 - (rel - 6) * 0.65;
                            if (rel >= 0 && rel <= 10 && diff <= w) door = true;
                            else if (rel >= 0 && rel <= 11 && diff <= w + 1.2) frame = true;
                        }
                        if (door) { if (!b.isEmpty()) { b.setType(Material.AIR, false); placed++; } continue; }
                        // schmale Fensterschlitze
                        if (rel > 14 && rel % 14 < 3 && y < towerTop - 3) {
                            double off = (rel / 14) % 2 == 0 ? 0 : Math.PI / 8;
                            double m = ((ang + off) % (Math.PI / 4) + Math.PI / 4) % (Math.PI / 4);
                            if (Math.min(m, Math.PI / 4 - m) * d < 0.55 && d > ri + 0.3) {
                                if (!b.isEmpty()) b.setType(Material.AIR, false);
                                continue;
                            }
                        }
                        double u = (ang + Math.PI) * 9.0 / 4.5, v = y / 4.5;
                        double n = fbm(u, v, seed);
                        Material mt;
                        if (frame) mt = rel == 11 || n < 0.3 ? Material.REINFORCED_DEEPSLATE : Material.POLISHED_DEEPSLATE;
                        else if (n < p) mt = Material.SCULK;
                        else if (band) mt = d > ro ? Material.POLISHED_DEEPSLATE : Material.CHISELED_DEEPSLATE;
                        else if (y >= colTop - 1 && seg % 2 == 0) mt = Material.DEEPSLATE_TILES;
                        else mt = TOWER_MAT[(int) (h01(cx + dx, y * 31 + cz + dz, seed) * TOWER_MAT.length)];
                        b.setType(mt, false);
                        placed++;
                        // Sculk-Adern auf der Aussenseite rund um die Flecken
                        if (mt != Material.SCULK && !band && d > ro - 1.0 && n < p + 0.12) {
                            int sx = Math.abs(dx) >= Math.abs(dz) ? Integer.signum(dx) : 0, sz = sx == 0 ? Integer.signum(dz) : 0;
                            double dn = Math.sqrt((dx + sx) * (dx + sx) + (dz + sz) * (dz + sz));
                            Block o = world.getBlockAt(cx + dx + sx, y, cz + dz + sz);
                            if (dn > ro + 0.01 && o.isEmpty()) {
                                org.bukkit.block.data.MultipleFacing vein = (org.bukkit.block.data.MultipleFacing) Material.SCULK_VEIN.createBlockData();
                                vein.setFace(sx > 0 ? org.bukkit.block.BlockFace.WEST : sx < 0 ? org.bukkit.block.BlockFace.EAST
                                        : sz > 0 ? org.bukkit.block.BlockFace.NORTH : org.bukkit.block.BlockFace.SOUTH, true);
                                o.setBlockData(vein, false);
                            }
                        }
                    }
                }
                // Sculk-Katalysatoren auf einigen Zinnen
                for (int k = 0; k < 16; k += 4) {
                    double a = (k + 0.5) / 16.0 * 2 * Math.PI - Math.PI;
                    double rr = rT - 1.0;
                    int x = cx + (int) Math.round(Math.cos(a) * rr), z = cz + (int) Math.round(Math.sin(a) * rr);
                    int top = towerTop + (k % 2 == 0 ? 2 : 0) - broken[k];
                    world.getBlockAt(x, top + 1, z).setType(Material.SCULK_CATALYST, false);
                }
                plugin.getLogger().info(def.name + ": Turm in der Mitte bis y=" + towerTop + " gebaut (Oberflaeche ~" + towerSurf + ").");
                return true;
            }
        };
    }

    /** Sculk breitet sich vom Turm aus: Trichterwaende hoch bis zur Oberflaeche, oben ein unregelmaessiger Ring Sculk. */
    private Task infectTask() {
        Map<?, ?> sh = def.sinkhole;
        final int r = StructureDef.num(sh.get("r"), 10);
        final int fromY = StructureDef.num(sh.get("from_y"), 0);
        final int spread = StructureDef.num(sh.get("infect"), 18);
        final double rTower = StructureDef.dnum(sh.get("tower_r"), 9.5);
        final long seed = world.getSeed() ^ 0x1AFEC7L;
        return new Task() {
            int i = 0, n = -1, RI, side;
            double rSurf;
            int count;

            public boolean run(long deadline) {
                towerHeights();
                if (n < 0) {
                    rSurf = r + 2.5 + Math.max(0, towerSurf - fromY) * 0.04;
                    RI = (int) Math.ceil(rSurf + spread + 4);
                    side = 2 * RI + 1;
                    n = side * side;
                }
                int cx = towerCx(), cz = towerCz();
                for (; i < n; i++) {
                    if ((i & 15) == 0 && System.nanoTime() > deadline) return false;
                    int dx = i % side - RI, dz = i / side - RI;
                    double d = Math.sqrt(dx * dx + dz * dz);
                    if (d <= rTower + 1.5 || d > RI) continue;
                    int x = cx + dx, z = cz + dz;
                    double ang = Math.atan2(dz, dx);
                    int top = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                    // Trichterwand
                    if (d <= rSurf + 4) {
                        for (int y = fromY; y <= top; y++) {
                            Block b = world.getBlockAt(x, y, z);
                            if (!NATURAL.contains(b.getType())) continue;
                            if (!(b.getRelative(1, 0, 0).isEmpty() || b.getRelative(-1, 0, 0).isEmpty() || b.getRelative(0, 0, 1).isEmpty()
                                    || b.getRelative(0, 0, -1).isEmpty() || b.getRelative(0, 1, 0).isEmpty())) continue;
                            double hh = (y - fromY) / (double) Math.max(1, towerSurf - fromY);
                            double p = 0.72 - 0.38 * Math.min(1, hh);
                            if (fbm((ang + Math.PI) * d / 5.0, y / 5.0, seed) < p) { b.setType(Material.SCULK, false); count++; }
                        }
                    }
                    // Oberflaeche rund um den Trichter: Flecken, nach aussen immer weniger
                    double t = (d - (rSurf - 2)) / (spread + 4);
                    if (t < 0 || t > 1) continue;
                    double p = 0.85 * Math.pow(1 - t, 1.4);
                    Block b = world.getBlockAt(x, top, z);
                    if (!NATURAL.contains(b.getType())) continue;
                    double nz = fbm(x / 6.0, z / 6.0, seed + 3) * 0.8 + rnd.nextDouble() * 0.2;
                    Block above = b.getRelative(0, 1, 0);
                    if (nz < p) {
                        b.setType(rnd.nextDouble() < p * 0.012 ? Material.SCULK_CATALYST : Material.SCULK, false);
                        count++;
                        Material am = above.getType();
                        if (!am.isAir() && !am.isSolid() && (Tag.REPLACEABLE.isTagged(am) || Tag.FLOWERS.isTagged(am))) above.setType(Material.AIR, false);
                        if (above.isEmpty()) {
                            double q = rnd.nextDouble();
                            if (q < p * 0.03) above.setType(Material.SCULK_SENSOR, false);
                            else if (q < p * 0.04) above.setType(Material.SCULK_SHRIEKER, false);
                        }
                    } else if (nz < p + 0.1 && (above.isEmpty() || Tag.REPLACEABLE.isTagged(above.getType()))) {
                        org.bukkit.block.data.MultipleFacing vein = (org.bukkit.block.data.MultipleFacing) Material.SCULK_VEIN.createBlockData();
                        vein.setFace(org.bukkit.block.BlockFace.DOWN, true);
                        above.setBlockData(vein, false);
                    }
                }
                plugin.getLogger().info(def.name + ": Sculk um den Trichter verbreitet (" + count + " Bloecke).");
                return true;
            }
        };
    }

    // ------------------------------------------------------------------ Beutetruhen mit Vanilla-Beutetabellen fuellen (Inhalt entsteht beim ersten Oeffnen)
    /** Zustand der Beute ueber alle Truhen dieser Struktur (Bonus-Chance, Obergrenzen wie max. 8 Goldaepfel). */
    private final LootPools.State lootState = new LootPools.State();

    private Task lootTask(int px, int y0, int pz) {
        return deadline -> {
            int ok = plugin.loot().fillStructure(world, def, px, y0, pz, rnd, lootState);
            if (keepLoot != null) plugin.loot().putBack(world, def, px, y0, pz, keepLoot);
            plugin.getLogger().info(def.name + ": " + ok + " Beutetruhen gefuellt" + (lootState.bonusGiven > 0 ? ", davon " + lootState.bonusGiven + " mit Bonus-Beute." : "."));
            return true;
        };
    }

    // ------------------------------------------------------------------ Nachkontrolle: schwebende Gelaende-Reste entfernen
    // (abgeschnittene Baumkronen, Erd-/Steinbrocken ohne Verbindung zum Boden). Bloecke der Struktur selbst bleiben.
    static boolean looseNatural(Material m) {
        if (Tag.LEAVES.isTagged(m) || Tag.LOGS.isTagged(m)) return true;
        return switch (m) {
            case GRASS_BLOCK, DIRT, COARSE_DIRT, ROOTED_DIRT, PODZOL, MYCELIUM, MOSS_BLOCK, MUD, SAND, RED_SAND, GRAVEL, CLAY, SNOW_BLOCK,
                 STONE, ANDESITE, DIORITE, GRANITE, TUFF, CALCITE, DEEPSLATE, SANDSTONE, RED_SANDSTONE, TERRACOTTA, WHITE_TERRACOTTA,
                 ORANGE_TERRACOTTA, YELLOW_TERRACOTTA, RED_TERRACOTTA, BROWN_TERRACOTTA, LIGHT_GRAY_TERRACOTTA, ICE, PACKED_ICE,
                 POWDER_SNOW, DRIPSTONE_BLOCK, SMOOTH_BASALT, MANGROVE_ROOTS, MUDDY_MANGROVE_ROOTS, BEE_NEST -> true;
            default -> false;
        };
    }

    private Task floatingTask() {
        return new Task() {
            int r = 0, x = Integer.MIN_VALUE, z, y;
            final java.util.HashSet<Long> seen = new java.util.HashSet<>();

            long key(int bx, int by, int bz) {
                return ((long) (bx + 30_000_000) << 38) | ((long) (bz + 30_000_000) << 12) | (by + 2048);
            }

            public boolean run(long deadline) {
                for (; r < pieceSurface.size(); r++, x = Integer.MIN_VALUE) {
                    int[] b = pieceSurface.get(r);
                    if (x == Integer.MIN_VALUE) { x = b[0]; z = b[1]; }
                    for (; x <= b[2]; x++, z = b[1]) {
                        for (; z <= b[3]; z++) {
                            if (System.nanoTime() > deadline) return false;
                            int top = Math.min(b[5], world.getHighestBlockYAt(x, z));
                            for (y = Math.max(b[4], minY + 1); y <= top; y++) {
                                Block bl = world.getBlockAt(x, y, z);
                                if (!looseNatural(bl.getType())) continue;
                                Material below = world.getBlockAt(x, y - 1, z).getType();
                                if (!(below.isAir() || below == Material.WATER || below == Material.CAVE_AIR)) continue;
                                long k = key(x, y, z);
                                if (seen.contains(k)) continue;
                                checkCluster(bl);
                            }
                        }
                    }
                }
                if (floatingRemoved > 0) plugin.getLogger().info(def.name + ": " + floatingRemoved + " schwebende Gelaendebloecke entfernt.");
                return true;
            }

            /** zusammenhaengende lose Bloecke einsammeln; ohne Halt (nur Luft/Wasser rundum) -> entfernen */
            void checkCluster(Block start) {
                java.util.ArrayDeque<Block> q = new java.util.ArrayDeque<>();
                List<Block> cluster = new ArrayList<>();
                java.util.HashSet<Long> mine = new java.util.HashSet<>();
                q.add(start);
                seen.add(key(start.getX(), start.getY(), start.getZ()));
                mine.add(key(start.getX(), start.getY(), start.getZ()));
                boolean anchored = false;
                org.bukkit.block.BlockFace[] faces = {org.bukkit.block.BlockFace.DOWN, org.bukkit.block.BlockFace.UP, org.bukkit.block.BlockFace.NORTH,
                        org.bukkit.block.BlockFace.SOUTH, org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST};
                while (!q.isEmpty()) {
                    Block c = q.poll();
                    cluster.add(c);
                    if (cluster.size() > 300 || c.getY() <= minY + 1) { anchored = true; break; }
                    for (org.bukkit.block.BlockFace f : faces) {
                        Block n = c.getRelative(f);
                        Material m = n.getType();
                        if (m.isAir() || m == Material.WATER || m == Material.LAVA || !m.isSolid() && !Tag.LEAVES.isTagged(m)) continue;
                        if (!looseNatural(m)) { anchored = true; break; }       // liegt an Struktur oder festem Fels an
                        long k = key(n.getX(), n.getY(), n.getZ());
                        if (mine.contains(k)) continue;
                        // schon von einer frueheren Gruppe erfasst und noch da = diese Gruppe hatte Halt (entfernte sind jetzt Luft).
                        // Frueher wurde der Block hier einfach uebersprungen: dann fehlte z. B. einem schraegen Baumstamm die
                        // Verbindung zum Boden und er wurde mitten aus der Struktur geloescht.
                        if (!seen.add(k)) { anchored = true; break; }
                        mine.add(k);
                        q.add(n);
                    }
                    if (anchored) break;
                }
                if (anchored) return;
                for (Block c : cluster) {
                    boolean wet = false;
                    for (org.bukkit.block.BlockFace f : faces) if (c.getRelative(f).getType() == Material.WATER) { wet = true; break; }
                    c.setType(wet ? Material.WATER : Material.AIR, false);
                    // Pflanzen obendrauf mit entfernen
                    Block up = c.getRelative(org.bukkit.block.BlockFace.UP);
                    if (!up.isEmpty() && up.isReplaceable() && up.getType() != Material.WATER) up.setType(Material.AIR, false);
                    floatingRemoved++;
                }
            }
        };
    }

    // ------------------------------------------------------------------ freier Himmel ueber dem Goldblock sicherstellen
    private Task skyTask() {
        return deadline -> {
            if (!goldFound) return true;
            int cleared = 0;
            for (int y = goldY + 1; y <= maxY; y++) {
                Block b = world.getBlockAt(goldX, y, goldZ);
                if (!b.isEmpty()) { b.setType(Material.AIR, false); cleared++; }
            }
            if (cleared > 0) plugin.getLogger().info(def.name + ": " + cleared + " Bloecke ueber dem Goldblock entfernt (freier Himmel).");
            return true;
        };
    }

    /** herumliegende Items im Baubereich entfernen (Fackeln, Blumen, Setzlinge ... die beim Bauen abgefallen sind) */
    int clearItems() {
        int n = 0;
        for (long[] c : chunks) {
            if (!world.isChunkLoaded((int) c[0], (int) c[1])) continue;
            for (org.bukkit.entity.Entity e : world.getChunkAt((int) c[0], (int) c[1]).getEntities()) {
                if (e instanceof org.bukkit.entity.Item) { e.remove(); n++; }
            }
        }
        return n;
    }

    private void finish() {
        phase = Phase.DONE;
        int items = clearItems();
        if (items > 0) plugin.getLogger().info(def.name + ": " + items + " herumliegende Items entfernt.");
        // spaet abfallende Items (Physik nach dem Bauen) ein paar Sekunden spaeter noch einmal einsammeln
        final List<long[]> cs = new ArrayList<>(chunks);
        org.bukkit.Bukkit.getScheduler().runTaskLater(plugin.host(), () -> {
            int n = 0;
            for (long[] c : cs) {
                if (!world.isChunkLoaded((int) c[0], (int) c[1])) continue;
                for (org.bukkit.entity.Entity e : world.getChunkAt((int) c[0], (int) c[1]).getEntities())
                    if (e instanceof org.bukkit.entity.Item) { e.remove(); n++; }
            }
            if (n > 0) plugin.getLogger().info(def.name + ": " + n + " weitere Items nach dem Bau entfernt.");
        }, 100L);
        release();
        site.built = true;
        site.builtAt = System.currentTimeMillis();
        if (goldFound) {
            if (site.hasGold && site.altarTurns != 0) plugin.turnAltars(world, site.goldX, site.goldY, site.goldZ, goldX, goldY, goldZ, site.altarTurns);
            site.altarTurns = 0;
            site.hasGold = true;
            site.goldX = goldX; site.goldY = goldY; site.goldZ = goldZ;
        }
    }

    int progressPercent() {
        if (phase == Phase.LOAD) return 0;
        if (totalEstimate <= 0) return 0;
        return (int) Math.min(99, placed * 100 / totalEstimate);
    }
}
