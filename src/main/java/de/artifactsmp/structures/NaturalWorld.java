package de.artifactsmp.structures;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Hilfswelt mit demselben Seed und Generator: liefert das natuerliche Gelaende unter einer Struktur. Das Anlegen kostet den
 * Haupt-Thread etwas Zeit, deshalb bleibt sie fuer weitere Auftraege noch eine Weile offen und wird dann geloescht.
 */
final class NaturalWorld {
    private static final long KEEP_NANOS = TimeUnit.MINUTES.toNanos(3);

    private World temp;
    private String of;
    private long lastUse;
    private CompletableFuture<Void> deleting = CompletableFuture.completedFuture(null);

    /** @return null wenn die Welt nicht angelegt werden konnte */
    World open(World world, int x, int z) {
        lastUse = System.nanoTime();
        if (temp != null && world.getName().equals(of)) return temp;
        close(false);
        deleting.join();
        String name = world.getName() + "_astruct_restore";
        World w = Bukkit.getWorld(name);
        if (w == null) {
            WorldCreator wc = new WorldCreator(name).copy(world);
            noSpawnSearch(wc, x, z);
            w = wc.createWorld();
        }
        if (w == null) return null;
        w.setAutoSave(false);
        temp = w;
        of = world.getName();
        return w;
    }

    /** Die Hilfswelt braucht keinen Spawnpunkt: Die Suche danach haelt den Server sonst sekundenlang an (API erst ab 1.21.9). */
    private static void noSpawnSearch(WorldCreator wc, int x, int z) {
        try {
            Class<?> pos = Class.forName("io.papermc.paper.math.Position");
            Object p = pos.getMethod("block", int.class, int.class, int.class).invoke(null, x, 100, z);
            WorldCreator.class.getMethod("forcedSpawnPosition", pos, float.class, float.class).invoke(wc, p, 0f, 0f);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // aeltere Server: normale Suche
        }
    }

    void used() {
        lastUse = System.nanoTime();
    }

    /** Jeden Tick ohne Auftrag: nach einer Weile schliessen. true = ist zu */
    boolean idle() {
        if (temp != null && System.nanoTime() - lastUse > KEEP_NANOS) close(false);
        return temp == null;
    }

    void close(boolean wait) {
        if (temp != null) {
            Path folder = temp.getWorldFolder().toPath();
            if (Bukkit.unloadWorld(temp, false)) {
                if (wait) delete(folder);
                else deleting = CompletableFuture.runAsync(() -> delete(folder));
            }
            temp = null;
        }
        if (wait) deleting.join();
    }

    private static void delete(Path p) {
        if (!Files.exists(p)) return;
        try (Stream<Path> s = Files.walk(p)) {
            s.sorted(Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
        } catch (IOException ignored) {
        }
    }
}
