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
    final int minY, maxY;
    int lootX, lootY, lootZ;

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
        if (!def.loot.isEmpty()) tasks.add(lootTask(lootX, lootY, lootZ));      // ganz am Ende, damit nichts die Truhen ueberschreibt
        tasks.add(skyTask());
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
                    if (topB.isLiquid()) continue;
                    double t = Math.min(1.0, Math.max(0.0, (d + (noise(x, z) - 0.5) * m * 0.6) / (double) m));
                    t = t * t * (3 - 2 * t);
                    int target = (int) Math.round(base + (top - base) * t);
                    Material surf = surfaceOf(topB.getType());
                    Material fill = fillerOf(surf);
                    if (target < top) {
                        for (int y = Math.min(maxY, top + 2); y > target; y--) world.getBlockAt(x, y, z).setType(Material.AIR, false);
                        world.getBlockAt(x, target, z).setType(surf, false);
                    } else if (target > top) {
                        for (int y = top; y < target; y++) world.getBlockAt(x, y, z).setType(fill, false);
                        world.getBlockAt(x, target, z).setType(surf, false);
                    }
                    // Pflanzen/Baumreste darueber entfernen, damit nichts schwebt
                    for (int y = target + 1; y <= Math.min(maxY, target + 2); y++) {
                        Block b = world.getBlockAt(x, y, z);
                        if (!b.isEmpty() && b.isReplaceable()) b.setType(Material.AIR, false);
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
        final BlockData water = Material.WATER.createBlockData();
        final int total = s.w * s.h * s.l;
        final int wl = s.w * s.l;
        return new Task() {
            int i = 0;

            public boolean run(long deadline) {
                for (; i < total; i++) {
                    if ((i & 511) == 0 && System.nanoTime() > deadline) return false;
                    int v = s.data[i] & 0xFFFF;
                    if (v == Schem.VOID) continue;
                    int layer = i / wl;
                    int y = y0 + layer;
                    if (y < minY || y > maxY) continue;
                    int r = i - layer * wl;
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
        Material[] wall = {Material.DEEPSLATE_BRICKS, Material.DEEPSLATE_BRICKS, Material.CRACKED_DEEPSLATE_BRICKS, Material.DEEPSLATE_TILES, Material.POLISHED_DEEPSLATE};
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
                            if (below && d <= r + 0.35 && d > r - 1.3) b.setType(wall[rnd.nextInt(wall.length)], false);
                            else if (below && d <= r - 1.3) b.setType(Material.AIR, false);
                            else if (below && d <= r + 1.4 && b.isLiquid()) b.setType(Material.DEEPSLATE, false);
                        }
                    }
                    double a = y * step;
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

    // ------------------------------------------------------------------ eingebrochene Hoehlendecke ueber dem Platz (Uralte Stadt)
    private Task sinkholeTask() {
        Map<?, ?> sh = def.sinkhole;
        int cx = originX() + StructureDef.num(sh.get("x"), 0), cz = originZ() + StructureDef.num(sh.get("z"), 0);
        int r = StructureDef.num(sh.get("r"), 10);
        int fromY = StructureDef.num(sh.get("from_y"), 0);
        double[] wob = new double[16];
        for (int k = 0; k < 16; k++) wob[k] = rnd.nextDouble() * 2.5;
        return new Task() {
            int i = 0;
            final int R = r + 4;
            final int n = (2 * R + 1) * (2 * R + 1);

            public boolean run(long deadline) {
                for (; i < n; i++) {
                    if (System.nanoTime() > deadline) return false;
                    int dx = i % (2 * R + 1) - R, dz = i / (2 * R + 1) - R;
                    double ang = Math.atan2(dz, dx);
                    int k = (int) ((ang + Math.PI) / (2 * Math.PI) * 16) & 15;
                    double d = Math.sqrt(dx * dx + dz * dz);
                    int x = cx + dx, z = cz + dz;
                    int top = Math.min(maxY, world.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE) + 1);
                    for (int y = Math.max(minY, fromY); y <= top; y++) {
                        // nach oben weiter werdender Trichter
                        double rad = r + wob[k] + Math.max(0, (y - fromY)) * 0.04;
                        Block b = world.getBlockAt(x, y, z);
                        if (d <= rad) {
                            if (!b.isEmpty()) { b.setType(Material.AIR, false); placed++; }
                        } else if (d <= rad + 1.5 && b.isLiquid()) {
                            b.setType(y < 0 ? Material.COBBLED_DEEPSLATE : Material.STONE, false);
                        }
                    }
                }
                return true;
            }
        };
    }

    // ------------------------------------------------------------------ Beutetruhen mit Vanilla-Beutetabellen fuellen (Inhalt entsteht beim ersten Oeffnen)
    private Task lootTask(int px, int y0, int pz) {
        return deadline -> {
            int ok = 0;
            for (Object o : def.loot) {
                if (!(o instanceof List<?> l) || l.size() < 4) continue;
                int x = px + ((Number) l.get(0)).intValue(), y = y0 + ((Number) l.get(1)).intValue(), z = pz + ((Number) l.get(2)).intValue();
                String key = String.valueOf(l.get(3));
                org.bukkit.block.BlockState st = world.getBlockAt(x, y, z).getState();
                if (key.startsWith("artifactsmp:") && st instanceof org.bukkit.block.Container cont) {
                    plugin.loot().fill(cont.getInventory(), key.substring("artifactsmp:".length()), rnd);
                    ok++;
                    continue;
                }
                org.bukkit.loot.LootTable table = org.bukkit.Bukkit.getLootTable(org.bukkit.NamespacedKey.fromString(key));
                if (table != null && st instanceof org.bukkit.loot.Lootable lt) {
                    lt.setLootTable(table, rnd.nextLong());
                    st.update(true, false);
                    ok++;
                } else {
                    plugin.getLogger().warning(def.name + ": Beutetruhe bei " + x + " " + y + " " + z + " nicht gesetzt (" + key + ")");
                }
            }
            plugin.getLogger().info(def.name + ": " + ok + " Beutetruhen gefuellt.");
            return true;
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

    private void finish() {
        phase = Phase.DONE;
        release();
        site.built = true;
        site.builtAt = System.currentTimeMillis();
        if (goldFound) {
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
