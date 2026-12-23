package de.artifactsmp.structures;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.ChunkSnapshot;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Ein Auftrag: Struktur bauen, entfernen oder drehen. Ablauf ueber viele Ticks verteilt:
 * <ol>
 * <li>Chunks laden (mehrere gleichzeitig) und kopieren, beim Entfernen/Drehen dazu das natuerliche Gelaende aus der Hilfswelt</li>
 * <li>im Hintergrund auf der Kopie rechnen ({@link Canvas}, {@link Builder})</li>
 * <li>auf dem Haupt-Thread nur die Bloecke setzen, die sich wirklich aendern</li>
 * </ol>
 * Beim Drehen wird direkt von der alten auf die neue Ausrichtung umgebaut, das Gelaende dazwischen steht nie in der Welt.
 */
final class StructureJob {
    enum Kind { BUILD, REMOVE, ROTATE }

    private enum Stage { START, LOAD, CALC, APPLY }

    /** Rand, der um den wiederhergestellten Bereich zusaetzlich geladen wird (Laub von Baeumen auf der Grenze) */
    private static final int EDGE = 7;

    private static final class Request {
        final int cx, cz;
        final boolean natural;
        final AtomicInteger open;
        volatile Chunk real, nat;

        Request(int cx, int cz, boolean natural) {
            this.cx = cx; this.cz = cz; this.natural = natural;
            open = new AtomicInteger(natural ? 2 : 1);
        }
    }

    final Kind kind;
    /** die Struktur, um die es geht: beim Bauen und Drehen in der neuen Ausrichtung */
    final StructureDef def;
    private final StructureDef old;
    final Site site;
    private final StructuresPlugin plugin;
    private final World world;
    private final Runnable after;
    private final Random rnd;

    private Stage stage = Stage.START;
    private volatile String error;
    private volatile Throwable cause;
    private World nature;
    /** diese Chunks bekommen ihr natuerliches Gelaende zurueck (Entfernen, Drehen) */
    private ChunkSet restore;
    private int margin = -1;
    private final List<Request> requests = new ArrayList<>();
    private final ChunkSet wanted = new ChunkSet();
    private int next;
    private final AtomicInteger inFlight = new AtomicInteger();
    private final Queue<Request> arrived = new ConcurrentLinkedQueue<>();
    private final Set<Long> tickets = new HashSet<>();

    private Canvas canvas;            // gehoert dem Rechen-Thread
    private Builder builder;
    private boolean edgeDone;
    private ChunkSet changed;         // vom Bau veraenderte Chunks
    private CompletableFuture<Runnable> calc;

    private final Queue<Canvas.Patch> patches = new ConcurrentLinkedQueue<>();
    private Canvas.Patch patch;
    private int patchPos;
    private boolean touched;
    private final AtomicInteger total = new AtomicInteger();
    private int applied;

    /** Inhalt der Beutetruhen vor dem Drehen (gleiche Reihenfolge wie def.loot, null = neu fuellen) */
    private final boolean keepLoot;
    private List<ItemStack[]> loot;

    private long startedAt, busy, longest;
    private Stage longestAt;

    /**
     * @param old      steht dort schon (Entfernen, Drehen), sonst null
     * @param def      soll dort stehen (Bauen, Drehen), sonst null
     * @param keepLoot beim Drehen den Inhalt der Beutetruhen mitnehmen (sonst werden sie neu gefuellt)
     * @param after    nach dem erfolgreichen Entfernen
     */
    StructureJob(StructuresPlugin plugin, StructureDef old, StructureDef def, Site site, World world, boolean keepLoot, Runnable after) {
        this.plugin = plugin; this.old = old; this.site = site; this.world = world; this.keepLoot = keepLoot; this.after = after;
        this.kind = old == null ? Kind.BUILD : def == null ? Kind.REMOVE : Kind.ROTATE;
        this.def = def == null ? old : def;
        this.rnd = new Random(world.getSeed() ^ this.def.id.hashCode());
    }

    String error() { return error; }

    /** Wurde schon etwas in der Welt veraendert? */
    boolean touched() { return touched; }

    String progress() {
        return switch (stage) {
            case START -> "startet";
            case LOAD -> "Chunks " + (next - inFlight.get()) + "/" + requests.size();
            case CALC -> "wird berechnet";
            case APPLY -> (total.get() == 0 ? 100 : (int) (applied * 100L / total.get())) + "%";
        };
    }

    /** Der Server stoppt: Ist alles berechnet, die letzten Bloecke sofort setzen. @return true wenn der Auftrag damit fertig ist */
    boolean finishNow() {
        return stage == Stage.APPLY && tick(Long.MAX_VALUE) && error == null;
    }

    // ------------------------------------------------------------------ Ablauf

    /** @return true wenn der Auftrag beendet ist (fertig oder fehlgeschlagen, siehe {@link #error}) */
    boolean tick(long deadline) {
        long t = System.nanoTime();
        Stage at = stage;
        try {
            return step(deadline);
        } catch (RuntimeException ex) {
            cause = ex;
            error = ex.toString();
            return fail();
        } finally {
            t = System.nanoTime() - t;
            busy += t;
            if (t > longest) { longest = t; longestAt = at; }
        }
    }

    private boolean step(long deadline) {
        if (stage == Stage.START) {
            start();
            if (error == null) stage = Stage.LOAD;
        }
        if (error != null) return fail();
        if (stage == Stage.LOAD) {
            boolean all = load(deadline);
            if (kind == Kind.REMOVE) apply(deadline);          // fertige Chunks gleich zuruecksetzen
            if (error != null) return fail();
            if (!all) return false;
            stage = Stage.CALC;
            calc = switch (kind) {
                case REMOVE -> background(this::finishRemoval);
                default -> background(this::plan);
            };
        }
        if (stage == Stage.CALC) {
            if (kind == Kind.REMOVE) apply(deadline);
            if (!calc.isDone()) return false;
            try {
                calc.join().run();       // entscheidet, wie es weitergeht (mehr laden oder setzen)
            } catch (CompletionException ex) {
                cause = ex.getCause();
                error = String.valueOf(cause);
                return fail();
            }
            return false;
        }
        if (stage == Stage.APPLY) {
            if (!apply(deadline)) return false;
            finish();
            return true;
        }
        return false;
    }

    private <T> CompletableFuture<T> background(Supplier<T> work) {
        Executor ex = plugin.worker();
        return CompletableFuture.supplyAsync(work, ex);
    }

    private int originX(StructureDef d) { return site.x - d.sizeX / 2; }

    private int originZ(StructureDef d) { return site.z - d.sizeZ / 2; }

    private void start() {
        startedAt = System.nanoTime();
        Mats.load();
        canvas = new Canvas(world);
        if (old != null) {
            nature = plugin.nature().open(world, site.x, site.z);
            if (nature == null) { error = "Hilfswelt konnte nicht erstellt werden"; return; }
            // was der Bau veraendert hat; bei Bauten aelterer Versionen unbekannt: alles im Umkreis
            restore = site.changed != null ? site.changed : area(old, Math.max(old.blend + 14, site.margin + 6));
            // Rand mitladen: dort stehen evtl. Baeume, die halb im wiederhergestellten Bereich liegen
            request(restore.grown());
        }
        if (kind != Kind.REMOVE) surround(def.blend + 12);
        plugin.getLogger().info(switch (kind) {
            case BUILD -> "Baue " + def.name + " bei " + site.x + ", " + site.z + " ...";
            case REMOVE -> def.name + " wird entfernt: " + restore.size() + " Chunks werden aus der natuerlichen Generierung wiederhergestellt ...";
            case ROTATE -> def.name + " wird auf " + def.turns * 90 + " Grad gedreht ...";
        });
    }

    /** Chunks um die Struktur */
    private ChunkSet area(StructureDef d, int m) {
        int[] e = d.extent();
        return ChunkSet.rect((originX(d) + e[0] - m) >> 4, (originZ(d) + e[1] - m) >> 4, (originX(d) + e[2] + m) >> 4, (originZ(d) + e[3] + m) >> 4);
    }

    /** so viel Umgebung der neuen Struktur laden */
    private void surround(int m) {
        margin = m;
        request(area(def, m));
    }

    private boolean restored(int cx, int cz) { return restore != null && restore.has(cx, cz); }

    /** noch nicht angeforderte Chunks in Reihen nacheinander laden (Nachbarn teilen sich bei der Erzeugung die Vorarbeit) */
    private void request(ChunkSet chunks) {
        List<Long> keys = new ArrayList<>(chunks.keys());
        keys.sort((a, b) -> ChunkSet.x(a) != ChunkSet.x(b) ? Integer.compare(ChunkSet.x(a), ChunkSet.x(b)) : Integer.compare(ChunkSet.z(a), ChunkSet.z(b)));
        for (long k : keys) {
            int cx = ChunkSet.x(k), cz = ChunkSet.z(k);
            if (wanted.add(cx, cz)) requests.add(new Request(cx, cz, restored(cx, cz)));
        }
    }

    // ------------------------------------------------------------------ Chunks laden

    private boolean load(long deadline) {
        int window = plugin.parallelChunks();
        while (next < requests.size() && inFlight.get() < window) fetch(requests.get(next++));
        for (Request r; System.nanoTime() < deadline && (r = arrived.poll()) != null; ) copy(r);
        return next == requests.size() && inFlight.get() == 0 && arrived.isEmpty();
    }

    private void fetch(Request r) {
        inFlight.incrementAndGet();
        world.getChunkAtAsync(r.cx, r.cz, true).whenComplete((ch, t) -> arrived(r, r.real = ch, t));
        if (r.natural) nature.getChunkAtAsync(r.cx, r.cz, true).whenComplete((ch, t) -> arrived(r, r.nat = ch, t));
    }

    private void arrived(Request r, Chunk ch, Throwable t) {
        if (ch == null) error = "Chunk " + r.cx + "," + r.cz + " konnte nicht geladen werden" + (t == null ? "" : ": " + t);
        else ch.addPluginChunkTicket(plugin.host());
        if (r.open.decrementAndGet() > 0) return;
        if (error == null) arrived.add(r);
        inFlight.decrementAndGet();
    }

    private void copy(Request r) {
        tickets.add(ChunkSet.key(r.cx, r.cz));
        ChunkSnapshot real = r.real.getChunkSnapshot(false, false, false), nat = null;
        if (r.natural) {
            nat = r.nat.getChunkSnapshot(false, false, false);
            r.nat.removePluginChunkTicket(plugin.host());
        }
        r.real = r.nat = null;
        ChunkSnapshot base = nat == null ? real : nat, other = nat == null ? null : real;
        plugin.worker().execute(() -> {
            try {
                canvas.add(r.cx, r.cz, base, other);
                if (kind != Kind.REMOVE) return;
                push(canvas.diff(r.cx, r.cz));
                // nur der Rand wird spaeter noch gebraucht
                if (restore.inside(r.cx, r.cz)) canvas.drop(r.cx, r.cz);
            } catch (RuntimeException ex) {
                cause = ex;
                error = ex.toString();
            }
        });
    }

    private void push(Canvas.Patch p) {
        if (p == null) return;
        total.addAndGet(p.pos().length);
        patches.add(p);
    }

    // ------------------------------------------------------------------ im Hintergrund rechnen

    /** Zwischenergebnis: reicht die geladene Umgebung? Dann gleich fertig bauen. @return was danach auf dem Haupt-Thread passiert */
    private Runnable plan() {
        if (restore != null && !edgeDone) {
            trimEdge();
            canvas.forgetEdits();
            edgeDone = true;
        }
        if (builder == null) builder = new Builder(plugin, def, site, canvas, rnd);
        if (margin < Terrain.MAX + 4 && builder.steep(margin))
            return () -> {                                       // steiler Bauplatz: mehr Umgebung anpassen
                surround(Terrain.MAX + 4);
                stage = Stage.LOAD;
            };
        builder.build(margin);
        changed = canvas.edits();
        for (Canvas.Patch p : canvas.diff()) push(p);
        canvas = null;
        return this::beginBuilding;
    }

    private Runnable finishRemoval() {
        trimEdge();
        for (Canvas.Patch p : canvas.diff()) push(p);
        canvas = null;
        return () -> stage = Stage.APPLY;
    }

    /** Baeume, die genau auf der Grenze des wiederhergestellten Bereichs stehen: Laub ohne Stamm entfernen. */
    private void trimEdge() {
        for (long key : restore.grown().keys()) {
            int cx = ChunkSet.x(key), cz = ChunkSet.z(key);
            if (restore.inside(cx, cz)) continue;
            for (int q = 0; q < 256; q++) {
                int x = cx << 4 | q & 15, z = cz << 4 | q >> 4;
                if (!nearEdge(x, z)) continue;
                for (int y = canvas.top(x, z, Canvas.Height.SURFACE), n = 0; y > canvas.minY && n < 60 && canvas.is(x, y, z, Mats.LOOSE); y--, n++) {
                    if (!canvas.is(x, y, z, Mats.LEAVES)) continue;
                    if (!(canvas.data(x, y, z) instanceof Leaves lv) || lv.isPersistent() || held(x, y, z, lv.getDistance())) continue;
                    if (canvas.type(x, y + 1, z) == Material.SNOW) canvas.set(x, y + 1, z, Canvas.AIR);
                    canvas.set(x, y, z, Canvas.AIR);
                }
            }
        }
    }

    /** liegt hoechstens EDGE Bloecke entfernt ein Chunk, der anders behandelt wird als dieser? */
    private boolean nearEdge(int x, int z) {
        boolean here = restore.has(x >> 4, z >> 4);
        for (int dx = -EDGE; dx <= EDGE; dx += EDGE)
            for (int dz = -EDGE; dz <= EDGE; dz += EDGE) if (restore.has(x + dx >> 4, z + dz >> 4) != here) return true;
        return false;
    }

    /** fuehrt die Kette der Laubabstaende bis zu einem Stamm? */
    private boolean held(int x, int y, int z, int distance) {
        for (int[] f : Terrain.FACES) {
            int ox = x + f[0], oy = y + f[1], oz = z + f[2], b = canvas.bits(ox, oy, oz);
            if ((b & Mats.TRUNK) != 0) return true;
            if (distance > 1 && (b & Mats.LEAVES) != 0 && canvas.data(ox, oy, oz) instanceof Leaves lv && lv.getDistance() < distance
                    && held(ox, oy, oz, lv.getDistance())) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ Bloecke setzen

    /** direkt vor dem ersten Block */
    private void beginBuilding() {
        for (String n : builder.notes) plugin.getLogger().info(def.name + ": " + n);
        // der veraenderte Bereich steht schon jetzt in sites.yml: bricht der Server mitten im Umbau ab, wird er ganz wiederhergestellt
        site.margin = Math.max(site.margin, builder.rim);
        if (kind == Kind.BUILD) site.changed = site.changed == null ? changed : changed.addAll(site.changed);      // evtl. schon halb gebaut
        else if (site.changed != null) site.changed = new ChunkSet().addAll(site.changed).addAll(changed);
        site.lootTaken = kind == Kind.ROTATE;
        plugin.saveSites();
        if (kind == Kind.ROTATE && keepLoot) {
            StructureDef.Piece p = old.pieces.get(0);
            loot = plugin.loot().takeOut(world, old, originX(old) + p.dx, StructuresPlugin.baseY(site, old), originZ(old) + p.dz);
        }
        stage = Stage.APPLY;
    }

    /** @return true wenn alles bisher Berechnete gesetzt ist */
    private boolean apply(long deadline) {
        while (true) {
            if (patch == null) {
                patch = patches.poll();
                patchPos = 0;
                if (patch == null) return true;
                touched = true;
            }
            int x0 = patch.cx() << 4, z0 = patch.cz() << 4, minY = world.getMinHeight();
            int[] pos = patch.pos();
            BlockData[] data = patch.data();
            while (patchPos < pos.length) {
                if ((patchPos & 31) == 0 && System.nanoTime() > deadline) return false;
                int p = pos[patchPos];
                world.getBlockAt(x0 | p & 15, minY + (p >> 8), z0 | p >> 4 & 15).setBlockData(data[patchPos], false);
                patchPos++;
                applied++;
            }
            patch = null;
        }
    }

    // ------------------------------------------------------------------ Ende

    private void finish() {
        if (kind == Kind.REMOVE) {
            release();
            plugin.getLogger().info(def.name + " entfernt, " + applied + " Bloecke auf natuerliches Gelaende zurueckgesetzt (" + timing() + ").");
            if (after != null) after.run();
            return;
        }
        Builder b = builder;
        builder = null;
        LootPools.State state = new LootPools.State();
        if (!def.loot.isEmpty()) {
            int ok = plugin.loot().fillStructure(world, def, b.lootX, b.lootY, b.lootZ, rnd, state);
            if (loot != null) plugin.loot().putBack(world, def, b.lootX, b.lootY, b.lootZ, loot);
            plugin.getLogger().info(def.name + ": " + ok + " Beutetruhen gefuellt" + (state.bonusGiven > 0 ? ", davon " + state.bonusGiven + " mit Bonus-Beute." : "."));
        }
        int items = clearItems();
        if (items > 0) plugin.getLogger().info(def.name + ": " + items + " herumliegende Items entfernt.");
        // spaet abfallende Items (Physik nach dem Bauen) ein paar Sekunden spaeter noch einmal einsammeln
        if (plugin.host().isEnabled()) Bukkit.getScheduler().runTaskLater(plugin.host(), () -> {
            int n = clearItems();
            if (n > 0) plugin.getLogger().info(def.name + ": " + n + " weitere Items nach dem Bau entfernt.");
        }, 100L);
        release();
        if (kind == Kind.ROTATE) {
            site.altarTurns = (site.altarTurns + def.turns - site.turns) & 3;
            site.turns = def.turns;
            site.rotateTo = -1;
            site.lootTaken = false;
            site.changed = changed;
        }
        site.pieceY0 = b.pieceY0;
        site.lootY0 = b.lootY;
        site.margin = kind == Kind.ROTATE ? b.rim : Math.max(site.margin, b.rim);
        site.built = true;
        site.builtAt = System.currentTimeMillis();
        if (b.goldFound) {
            if (site.hasGold && site.altarTurns != 0) plugin.turnAltars(world, site.goldX, site.goldY, site.goldZ, b.goldX, b.goldY, b.goldZ, site.altarTurns);
            site.altarTurns = 0;
            site.hasGold = true;
            site.goldX = b.goldX; site.goldY = b.goldY; site.goldZ = b.goldZ;
        }
        plugin.getLogger().info(def.name + ": " + applied + " Bloecke gesetzt (" + timing() + ").");
    }

    private boolean fail() {
        if (loot != null && !touched) {
            StructureDef.Piece p = old.pieces.get(0);
            plugin.loot().putBack(world, old, originX(old) + p.dx, StructuresPlugin.baseY(site, old), originZ(old) + p.dz, loot);
        }
        release();
        canvas = null;
        patches.clear();
        if (cause != null) plugin.getLogger().log(java.util.logging.Level.SEVERE, "Fehler bei " + def.id, cause);
        plugin.getLogger().severe(def.name + " konnte nicht " + (kind == Kind.BUILD ? "gebaut" : kind == Kind.REMOVE ? "entfernt" : "gedreht") + " werden: " + error);
        return true;
    }

    private String timing() {
        return String.format(Locale.ROOT, "%.1f s, davon %.1f s auf dem Haupt-Thread, laengster Tick %d ms bei %s",
                (System.nanoTime() - startedAt) / 1e9, busy / 1e9, longest / 1_000_000, longestAt);
    }

    private void release() {
        for (long k : tickets) world.removePluginChunkTicket(ChunkSet.x(k), ChunkSet.z(k), plugin.host());
        if (nature != null) {
            nature.removePluginChunkTickets(plugin.host());
            plugin.nature().used();
        }
    }

    /** herumliegende Items im Baubereich entfernen (Fackeln, Blumen, Setzlinge ... die beim Bauen abgefallen sind) */
    private int clearItems() {
        int n = 0;
        for (long k : tickets) {
            if (!world.isChunkLoaded(ChunkSet.x(k), ChunkSet.z(k))) continue;
            for (Entity e : world.getChunkAt(ChunkSet.x(k), ChunkSet.z(k)).getEntities()) if (e instanceof Item) { e.remove(); n++; }
        }
        return n;
    }
}
