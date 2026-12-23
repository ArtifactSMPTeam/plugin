package de.artifactsmp.structures;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Entfernt eine Struktur und stellt das natuerliche Gelaende wieder her: Eine Hilfswelt mit demselben Seed und
 * Generator erzeugt die Original-Chunks, die Bloecke werden Spalte fuer Spalte zurueckkopiert (nur wo sie sich
 * unterscheiden). Danach wird die Hilfswelt wieder geloescht.
 */
final class RestoreJob {
    final StructuresPlugin plugin;
    final StructureDef def;
    final Site site;
    final World world;
    final Runnable onDone;
    World temp;
    final List<int[]> chunks = new ArrayList<>();
    final AtomicInteger pending = new AtomicInteger();
    int chunkIdx;
    int column;
    ChunkSnapshot snapSrc, snapDst;
    long changed;
    boolean started, finished, requested;
    /** direkt bevor der erste Block geaendert wird / wenn es fehlschlaegt */
    Runnable onStart, onError;
    String error;

    RestoreJob(StructuresPlugin plugin, StructureDef def, Site site, World world, Runnable onDone) {
        this.plugin = plugin; this.def = def; this.site = site; this.world = world; this.onDone = onDone;
    }

    /** Die Hilfswelt braucht keinen Spawnpunkt: Die Suche danach haelt den Server sonst sekundenlang an (API erst ab 1.21.9). */
    private void noSpawnSearch(WorldCreator wc) {
        try {
            Class<?> pos = Class.forName("io.papermc.paper.math.Position");
            Object p = pos.getMethod("block", int.class, int.class, int.class).invoke(null, site.x, 100, site.z);
            WorldCreator.class.getMethod("forcedSpawnPosition", pos, float.class, float.class).invoke(wc, p, 0f, 0f);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // aeltere Server: normale Suche
        }
    }

    static String tempName(World w) {
        return w.getName() + "_astruct_restore";
    }

    private void start() {
        started = true;
        temp = Bukkit.getWorld(tempName(world));
        if (temp == null) {
            WorldCreator wc = new WorldCreator(tempName(world)).copy(world);
            noSpawnSearch(wc);
            temp = wc.createWorld();
        }
        if (temp == null) { error = "Hilfswelt konnte nicht erstellt werden"; return; }
        int[] e = def.extent();
        int ox = site.x - def.sizeX / 2, oz = site.z - def.sizeZ / 2;
        int m = Math.max(def.blend + 14, site.margin + 6);
        for (int cx = (ox + e[0] - m) >> 4; cx <= (ox + e[2] + m) >> 4; cx++)
            for (int cz = (oz + e[1] - m) >> 4; cz <= (oz + e[3] + m) >> 4; cz++)
                chunks.add(new int[]{cx, cz});
        if (onStart != null) onStart.run();
        plugin.getLogger().info(def.name + " wird entfernt: " + chunks.size() + " Chunks werden aus der natuerlichen Generierung wiederhergestellt ...");
    }

    /** @return true wenn fertig */
    boolean tick(long deadline) {
        if (finished) return true;
        if (!started) start();
        if (error != null) return finish();
        while (System.nanoTime() < deadline) {
            if (!ready()) {
                if (pending.get() > 0) return false;
                if (requested) { error = "Chunk " + chunks.get(chunkIdx)[0] + "," + chunks.get(chunkIdx)[1] + " konnte nicht geladen werden"; return finish(); }
                if (chunkIdx >= chunks.size()) {
                    if (!edge(deadline)) return false;
                    return finish();
                }
                int[] c = chunks.get(chunkIdx);
                pending.set(2);
                requested = true;
                temp.getChunkAtAsync(c[0], c[1], true).whenComplete((Chunk ch, Throwable t) -> {
                    if (ch != null) snapSrcPending = ch.getChunkSnapshot(false, false, false);
                    pending.decrementAndGet();
                });
                world.getChunkAtAsync(c[0], c[1], true).whenComplete((Chunk ch, Throwable t) -> {
                    if (ch != null) { ch.addPluginChunkTicket(plugin.host()); snapDstPending = ch.getChunkSnapshot(false, false, false); }
                    pending.decrementAndGet();
                });
                return false;
            }
            int[] c = chunks.get(chunkIdx);
            int minY = world.getMinHeight(), maxY = world.getMaxHeight();
            for (; column < 256; column++) {
                if (System.nanoTime() > deadline) return false;
                int x = column & 15, z = column >> 4;
                // Luft direkt unter Wasser gibt es in natuerlicher Welt nicht (Wasser wuerde hineinfliessen) - falls die
                // Hilfswelt dort Luft liefert (z.B. andere Hoehlen-/Aquifer-Daten), wird sie mit Wasser gefuellt
                boolean[] waterAbove = new boolean[maxY - minY + 1];
                boolean wa = false;
                for (int y = maxY - 1; y >= minY; y--) {
                    BlockData b = snapSrc.getBlockData(x, y, z);
                    org.bukkit.Material mt = b.getMaterial();
                    if (mt == org.bukkit.Material.WATER) wa = true;
                    else if (!mt.isAir()) wa = false;
                    waterAbove[y - minY] = wa && mt.isAir();
                }
                for (int y = minY; y < maxY; y++) {
                    BlockData want = snapSrc.getBlockData(x, y, z);
                    if (waterAbove[y - minY] && y < world.getSeaLevel()) want = org.bukkit.Material.WATER.createBlockData();
                    if (!want.equals(snapDst.getBlockData(x, y, z))) {
                        world.getBlockAt((c[0] << 4) + x, y, (c[1] << 4) + z).setBlockData(want, false);
                        changed++;
                    }
                }
            }
            world.removePluginChunkTicket(c[0], c[1], plugin.host());
            snapSrc = null; snapDst = null; column = 0; chunkIdx++; requested = false;
        }
        return false;
    }

    // ------------------------------------------------------------------ Rand
    private static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
    private static final int EDGE = 7;
    private int edgeIdx;

    /** Baeume, die genau auf der Grenze des wiederhergestellten Bereichs stehen: Laub ohne Stamm entfernen. @return true wenn fertig */
    private boolean edge(long deadline) {
        if (chunks.isEmpty()) return true;
        int[] a = chunks.get(0), b = chunks.get(chunks.size() - 1);
        int x0 = (a[0] << 4) - EDGE, z0 = (a[1] << 4) - EDGE, x1 = (b[0] << 4) + 15 + EDGE, z1 = (b[1] << 4) + 15 + EDGE;
        int w = x1 - x0 + 1, l = z1 - z0 + 1;
        for (; edgeIdx < w * l; edgeIdx++) {
            int dx = edgeIdx % w, dz = edgeIdx / w;
            if (dx >= 2 * EDGE && dz >= 2 * EDGE && dx < w - 2 * EDGE && dz < l - 2 * EDGE) continue;
            if (System.nanoTime() > deadline) return false;
            int x = x0 + dx, z = z0 + dz;
            for (int y = world.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE), n = 0; y > world.getMinHeight() && n < 60; y--, n++) {
                Block k = world.getBlockAt(x, y, z);
                if (!Terrain.loose(k.getType())) break;
                if (k.getBlockData() instanceof Leaves lv && !lv.isPersistent() && !held(k, lv.getDistance())) {
                    Block up = k.getRelative(BlockFace.UP);
                    if (up.getType() == Material.SNOW) up.setType(Material.AIR, false);
                    k.setType(Material.AIR, false);
                    changed++;
                }
            }
        }
        return true;
    }

    /** fuehrt die Kette der Laubabstaende bis zu einem Stamm? */
    private static boolean held(Block k, int distance) {
        for (BlockFace f : FACES) {
            Block o = k.getRelative(f);
            if (Terrain.log(o.getType())) return true;
            if (distance > 1 && o.getBlockData() instanceof Leaves lv && lv.getDistance() < distance && held(o, lv.getDistance())) return true;
        }
        return false;
    }

    // Ergebnis der asynchronen Chunk-Ladung (wird im naechsten Tick uebernommen)
    volatile ChunkSnapshot snapSrcPending, snapDstPending;

    boolean ready() {
        if (snapSrc == null && pending.get() == 0 && snapSrcPending != null && snapDstPending != null) {
            snapSrc = snapSrcPending; snapDst = snapDstPending;
            snapSrcPending = null; snapDstPending = null;
        }
        return snapSrc != null;
    }

    private boolean finish() {
        finished = true;
        if (temp != null) {
            File folder = temp.getWorldFolder();
            boolean ok = Bukkit.unloadWorld(temp, false);
            if (ok) deleteFolder(folder.toPath());
        }
        if (error != null) plugin.getLogger().severe(def.name + " konnte nicht entfernt werden: " + error);
        else plugin.getLogger().info(def.name + " entfernt, " + changed + " Bloecke auf natuerliches Gelaende zurueckgesetzt.");
        if (error == null && onDone != null) onDone.run();
        if (error != null && onError != null) onError.run();
        return true;
    }

    private static void deleteFolder(Path p) {
        try (Stream<Path> s = Files.walk(p)) {
            s.sorted(Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
        } catch (IOException ignored) {
        }
    }
}
