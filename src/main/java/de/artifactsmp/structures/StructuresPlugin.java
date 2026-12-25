package de.artifactsmp.structures;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Strukturen-Teil von ArtifactSMP (frueher ein eigenes Plugin). Wird vom Haupt-Plugin gestartet; eigene Config und
 * Daten liegen in plugins/ArtifactSMP-plugin/structures/. Strukturen werden nur von Hand gebaut
 * (/astructure place <id> [x z]) oder alle zusammen mit /astructure place auto.
 */
public final class StructuresPlugin implements TabExecutor {
    final JavaPlugin host;
    private final java.util.logging.Logger log;
    private final File dataFolder;
    private YamlConfiguration config;

    public StructuresPlugin(JavaPlugin host) {
        this.host = host;
        this.dataFolder = new File(host.getDataFolder(), "structures");
        this.log = new java.util.logging.Logger("ArtifactSMP-Structures", null) {
            @Override
            public void log(java.util.logging.LogRecord r) {
                r.setLoggerName("ArtifactSMP-Structures");     // Server-Log zeigt dann [ArtifactSMP-Structures] ...
                host.getLogger().log(r);
            }
        };
        this.log.setParent(host.getLogger());
        this.log.setUseParentHandlers(false);
    }

    Plugin host() { return host; }

    public java.util.logging.Logger getLogger() { return log; }

    File getDataFolder() { return dataFolder; }

    InputStream getResource(String name) { return host.getResource(name); }

    public YamlConfiguration getConfig() {
        if (config == null) reloadConfig();
        return config;
    }

    void reloadConfig() {
        File f = new File(dataFolder, "config.yml");
        config = de.artifactsmp.FastConfig.read(f);
        try (InputStream in = host.getResource("structures-config.yml")) {
            if (in != null) {
                YamlConfiguration def = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
                config.setDefaults(def);
                // fehlende Werte aus den Standards uebernehmen (nur im Speicher). Sonst liefern Abschnitte, die nur in den
                // Standards stehen (z. B. loot_pools nach dem Update), bei getInt(pfad, ersatz) den Ersatzwert statt des Standards.
                for (String k : def.getKeys(true)) {
                    Object v = def.get(k);
                    if (v instanceof org.bukkit.configuration.ConfigurationSection || config.get(k, null) != null) continue;
                    boolean ok = true;
                    for (int i = k.indexOf('.'); i > 0 && ok; i = k.indexOf('.', i + 1)) {
                        Object up = config.get(k.substring(0, i), null);
                        if (up != null && !(up instanceof org.bukkit.configuration.ConfigurationSection)) ok = false;
                    }
                    if (ok) config.set(k, v);
                }
            }
        } catch (java.io.IOException ignored) {
        }
    }

    static final int LOOT_VERSION = 7;

    private void saveDefaultConfig() {
        dataFolder.mkdirs();
        // Uebernahme aus dem frueheren eigenen Plugin (plugins/ArtifactSMP-Structures)
        File old = new File(host.getDataFolder().getParentFile(), "ArtifactSMP-Structures");
        for (String n : new String[]{"config.yml", "sites.yml"}) {
            File src = new File(old, n), dst = new File(dataFolder, n);
            if (src.isFile() && !dst.exists()) {
                try {
                    java.nio.file.Files.copy(src.toPath(), dst.toPath());
                    log.info(n + " aus plugins/ArtifactSMP-Structures uebernommen.");
                } catch (java.io.IOException e) {
                    log.warning(n + " konnte nicht uebernommen werden: " + e.getMessage());
                }
            }
        }
        File f = new File(dataFolder, "config.yml");
        // Beutepools auf Version 2 (PvP-taugliche Beute): alte, gespeicherte Pools sichern und entfernen -> neue Standards gelten
        if (f.exists()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
            if (y.getInt("loot_version", 1) < LOOT_VERSION) {
                if (y.isConfigurationSection("loot_pools")) {
                    try {
                        File bak = new File(dataFolder, "config.loot-v" + y.getInt("loot_version", 1) + ".yml.bak");
                        java.nio.file.Files.copy(f.toPath(), bak.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    } catch (java.io.IOException ignored) {
                    }
                    y.set("loot_pools", null);
                    log.info("Beutepools auf Version " + LOOT_VERSION + " aktualisiert (alte Pools gesichert: config.loot-v*.yml.bak).");
                }
                y.set("loot_version", LOOT_VERSION);
                try {
                    y.save(f);
                } catch (java.io.IOException e) {
                    log.warning("Strukturen-Config konnte nicht gespeichert werden: " + e.getMessage());
                }
            }
        }
        if (!f.exists()) {
            try (InputStream in = host.getResource("structures-config.yml")) {
                if (in != null) java.nio.file.Files.copy(in, f.toPath());
            } catch (java.io.IOException e) {
                log.warning("Strukturen-Config konnte nicht angelegt werden: " + e.getMessage());
            }
        }
        reloadConfig();
    }
    private final Map<String, StructureDef> defs = new LinkedHashMap<>();
    private Map<String, Site> sites = new LinkedHashMap<>();
    private final Deque<StructureJob> jobs = new ArrayDeque<>();
    private StructureJob current;
    private final NaturalWorld nature = new NaturalWorld();
    private ExecutorService worker;
    private File sitesFile;
    private LootPools loot;

    LootPools loot() { return loot; }

    java.util.Collection<Site> sites() { return sites.values(); }

    /** Grundriss einer gebauten (oder gerade entstehenden) Struktur und ihr geschuetzter Altarplatz */
    private record Zone(String world, int x0, int z0, int x1, int z1, boolean altar, int goldX, int goldY, int goldZ) {
    }

    private Zone[] zones = {};
    private int altarRadius;

    /** nach jeder Aenderung an Standorten oder Config: Bereiche fuer die Block-Events vorberechnen */
    private void updateZones() {
        altarRadius = getConfig().getInt("protection.radius", 7);
        List<Zone> out = new ArrayList<>();
        for (Site s : sites.values()) {
            StructureDef d = s.built || s.started ? def(s) : null;
            if (d == null) continue;
            int[] e = d.extent();
            int ox = s.x - d.sizeX / 2, oz = s.z - d.sizeZ / 2, m = 3;
            out.add(new Zone(s.world, ox + e[0] - m, oz + e[1] - m, ox + e[2] + m, oz + e[3] + m, s.built && s.hasGold, s.goldX, s.goldY, s.goldZ));
        }
        zones = out.toArray(new Zone[0]);
    }

    /**
     * Liegt der Block im Grundriss einer gebauten (oder gerade entstehenden) Struktur? Gilt fuer alle Hoehen,
     * damit z. B. auch der Turm ueber der Verschlungenen Stadt dazugehoert.
     */
    public boolean inStructure(org.bukkit.block.Block b) {
        int x = b.getX(), z = b.getZ();
        for (Zone q : zones) if (x >= q.x0 && x < q.x1 && z >= q.z0 && z < q.z1 && b.getWorld().getName().equals(q.world)) return true;
        return false;
    }

    /** Liegt der Block im geschuetzten Umkreis eines Altarplatzes (Goldblock)? */
    boolean nearAltar(org.bukkit.block.Block b) {
        return nearAltar(b.getWorld(), b.getX(), b.getY(), b.getZ());
    }

    boolean nearAltar(World w, int x, int y, int z) {
        int r = altarRadius;
        if (r <= 0) return false;
        for (Zone q : zones)
            if (q.altar && Math.abs(x - q.goldX) <= r && Math.abs(z - q.goldZ) <= r && Math.abs(y - q.goldY) <= r && w.getName().equals(q.world)) return true;
        return false;
    }

    NaturalWorld nature() { return nature; }

    /** Rechen-Thread fuer Strukturen: einer reicht, niedrige Prioritaet, damit der Server Vorrang hat */
    synchronized ExecutorService worker() {
        if (worker == null) worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "ArtifactSMP-Strukturen");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            return t;
        });
        return worker;
    }

    /** so viele Chunks werden beim Bauen und Entfernen gleichzeitig geladen */
    int parallelChunks() {
        return Math.max(1, Math.min(64, getConfig().getInt("generation.parallel_chunks", 16)));
    }

    public void enable() {
        saveDefaultConfig();
        sitesFile = new File(getDataFolder(), "sites.yml");
        sites = Site.load(sitesFile);
        loadDefinitions();
        updateZones();
        Mats.load();              // laedt auch die Blockzustaende von Minecraft vor: beim Start stoert das niemanden
        Material.STONE.createBlockData();
        loot = new LootPools(this);
        host.getServer().getPluginManager().registerEvents(new GoldProtection(this), host);
        var cmd = host.getCommand("astructure");
        if (cmd != null) { cmd.setExecutor(this); cmd.setTabCompleter(this); }
        // nach dem Laden der Welten: nur Bereich pruefen - gebaut wird ausschliesslich per Befehl
        Bukkit.getScheduler().runTaskLater(host, () -> {
            Plugin legacy = Bukkit.getPluginManager().getPlugin("ArtifactSMP-Structures");
            if (legacy != null) {
                log.severe("Das alte Plugin ArtifactSMP-Structures ist noch installiert - die Strukturen sind jetzt in ArtifactSMP enthalten. "
                        + "Es wird deaktiviert; bitte die Datei aus plugins/ loeschen.");
                Bukkit.getPluginManager().disablePlugin(legacy);
                var c = host.getCommand("astructure");
                if (c != null) { c.setExecutor(this); c.setTabCompleter(this); }
            }
            World w = world();
            if (w == null) { getLogger().severe("Welt '" + getConfig().getString("world.name") + "' nicht gefunden."); return; }
            checkBorder(w);
            long open = defs.keySet().stream().filter(id -> enabled(id) && (!sites.containsKey(id) || !sites.get(id).built)).count();
            if (open > 0) getLogger().info(open + " Strukturen noch nicht gebaut. Bauen: /astructure place <id> [x z] oder alle automatisch: /astructure place auto");
            queueUnfinished();
            rerollOnce();
        }, 100L);
    }

    /** Einmalige Neuverteilung der Beute (bei einem Update gewuenscht), gemerkt in structures/migrations.yml. */
    private static final String[][] REROLLS = {{"shadow_blade", "shadow_blade_reroll_2_0_30"}};

    private void rerollOnce() {
        File f = new File(dataFolder, "migrations.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
        boolean changed = false;
        for (String[] r : REROLLS) {
            if (y.getBoolean(r[1], false)) continue;
            Site s = sites.get(r[0]);
            if (s != null && s.built && defs.containsKey(r[0])) {
                int n = reroll(def(s), s);
                getLogger().info(defs.get(r[0]).name + ": Beute einmalig neu ausgewuerfelt (" + n + " Truhen).");
            }
            y.set(r[1], true);
            changed = true;
        }
        if (changed) {
            try { y.save(f); } catch (java.io.IOException e) { log.warning("migrations.yml konnte nicht gespeichert werden: " + e.getMessage()); }
        }
    }

    /** Alle Beutetruhen einer gebauten Struktur leeren und neu fuellen. */
    int reroll(StructureDef d, Site s) {
        World sw = Bukkit.getWorld(s.world);
        if (sw == null) return 0;
        int px = s.x - d.sizeX / 2 + (d.pieces.isEmpty() ? 0 : d.pieces.get(0).dx);
        int pz = s.z - d.sizeZ / 2 + (d.pieces.isEmpty() ? 0 : d.pieces.get(0).dz);
        return loot.fillStructure(sw, d, px, baseY(s, d), pz, new java.util.Random(), new LootPools.State());
    }

    /** Strukturen, deren Bau beim letzten Stopp unterbrochen wurde (geplant per Befehl, aber nicht fertig), weiterbauen. */
    private void queueUnfinished() {
        for (Site s : sites.values()) {
            if (isQueued(s.id)) continue;       // laeuft schon (Befehl direkt nach dem Start)
            if (s.built && s.removing && defs.containsKey(s.id) && Bukkit.getWorld(s.world) != null) {
                getLogger().info(defs.get(s.id).name + ": Entfernen wurde beim letzten Stopp unterbrochen und wird fortgesetzt.");
                start(new StructureJob(this, def(s), null, s, Bukkit.getWorld(s.world), false, () -> removed(null, s)));
                continue;
            }
            // Drehen wurde durch einen Neustart unterbrochen: noch einmal von vorn (Gelaende wiederherstellen, gedreht bauen)
            if (s.built && s.rotateTo >= 0 && defs.containsKey(s.id) && Bukkit.getWorld(s.world) != null) {
                getLogger().info(defs.get(s.id).name + ": Drehen wurde beim letzten Stopp unterbrochen und wird fortgesetzt.");
                startRotation(s, Bukkit.getWorld(s.world), !s.lootTaken);
                continue;
            }
            if (s.built || !s.started || !defs.containsKey(s.id) || !enabled(s.id) || isQueued(s.id)) continue;
            World w = Bukkit.getWorld(s.world);
            if (w == null) continue;
            enqueue(def(s), s, w);
            getLogger().info(defs.get(s.id).name + " wurde beim letzten Stopp nicht fertig und wird weitergebaut.");
        }
    }

    public void disable() {
        if (current != null && !current.finishNow())
            getLogger().warning(current.def.name + " war noch in Arbeit und wird beim naechsten Start fortgesetzt.");
        if (worker != null) worker.shutdownNow();
        try {
            nature.close(true);
        } catch (RuntimeException e) {
            getLogger().warning("Hilfswelt konnte nicht geschlossen werden: " + e);
        }
        saveSites();
    }

    // ------------------------------------------------------------------ Laden
    /** Nur Bauplaene und Groessen: Die Bloecke (rund 40 MB) werden erst zum Bauen geladen und danach wieder freigegeben. */
    private void loadDefinitions() {
        defs.clear();
        turned.clear();
        try (InputStream in = getResource("structures/structures.json")) {
            if (in == null) { getLogger().severe("structures.json fehlt im Plugin"); return; }
            YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String id : y.getKeys(false)) {
                StructureDef d = new StructureDef(id, y.getConfigurationSection(id));
                for (StructureDef.Piece p : d.pieces) {
                    try (InputStream s = getResource("structures/" + p.file)) {
                        if (s == null) throw new IllegalStateException("Datei fehlt: " + p.file);
                        int[] size = Schem.size(s);
                        p.w = size[0]; p.h = size[1]; p.l = size[2];
                    }
                }
                defs.put(id, d);
            }
            getLogger().info(defs.size() + " Strukturen geladen");
        } catch (Exception e) {
            getLogger().log(java.util.logging.Level.SEVERE, "Strukturen konnten nicht geladen werden", e);
        }
    }

    /** Bloecke eines Bauteils laden (ungedreht) */
    Schem schem(String file) {
        try (InputStream s = getResource("structures/" + file)) {
            if (s == null) throw new IllegalStateException("Datei fehlt: " + file);
            return Schem.load(s, getLogger(), getConfig().getBoolean("structures.shadow_blade.warden_shriekers", true));
        } catch (java.io.IOException e) {
            throw new IllegalStateException(file + " ist nicht lesbar", e);
        }
    }

    /** fuer Tests: Blockzustaende in den Bauplaenen, die dieser Server nicht kennt */
    private int invalidStates() {
        java.util.Set<String> files = new java.util.TreeSet<>();
        for (StructureDef d : defs.values()) for (StructureDef.Piece p : d.pieces) files.add(p.file);
        int n = 0;
        for (String f : files) n += schem(f).invalid;
        return n;
    }

    World world() {
        String name = getConfig().getString("world.name", "world");
        World w = Bukkit.getWorld(name);
        if (w == null && !Bukkit.getWorlds().isEmpty()) w = Bukkit.getWorlds().get(0);
        return w;
    }

    Planner.Area area() {
        double size = getConfig().getDouble("world.world_size", 4000);
        double max = Math.min(getConfig().getDouble("world.max_area", 3500), size);
        double min = Math.min(getConfig().getDouble("world.min_area", 1000), max - 200);
        double mx = getConfig().getDouble("world.center_x", 0), mz = getConfig().getDouble("world.center_z", 0);
        if ("spawn".equalsIgnoreCase(getConfig().getString("world.min_center", "spawn")) && world() != null) {
            mx = world().getSpawnLocation().getX(); mz = world().getSpawnLocation().getZ();
        }
        return new Planner.Area(getConfig().getDouble("world.center_x", 0), getConfig().getDouble("world.center_z", 0), min, max, mx, mz);
    }

    private void checkBorder(World w) {
        double border = w.getWorldBorder().getSize();
        double cfg = getConfig().getDouble("world.world_size", 4000);
        Planner.Area a = area();
        getLogger().info("Strukturbereich: von " + (int) (a.min() / 2) + " bis " + (int) (a.max() / 2) + " Bloecke vom Zentrum ("
                + (int) a.cx() + ", " + (int) a.cz() + "), Weltgroesse laut Config " + (int) cfg + ", World Border im Spiel " + (int) border + ".");
        if (border < a.max())
            getLogger().warning("Die World Border (" + (int) border + ") ist kleiner als world.max_area (" + (int) a.max() + ") - Strukturen koennten ausserhalb liegen! Bitte config.yml pruefen.");
    }

    void saveSites() {
        updateZones();
        Site.save(sitesFile, sites);
    }

    // ------------------------------------------------------------------ Planen + Bauen
    private boolean enabled(String id) {
        return getConfig().getBoolean("structures." + id + ".enabled", true);
    }

    /** laufende Standortsuche: was danach auf dem Haupt-Thread passieren soll; null = es laeuft keine */
    private List<Runnable> afterPlan;

    /** Fuer alle noch nicht geplanten Strukturen im Hintergrund einen Platz suchen, danach then ausfuehren. */
    private void planAll(World w, CommandSender who, Runnable then) {
        if (afterPlan != null) {
            afterPlan.add(then);
            return;
        }
        afterPlan = new ArrayList<>(List.of(then));
        Planner planner = new Planner(this, w, 0);
        List<Site> others = new ArrayList<>(sites.values());
        List<StructureDef> open = new ArrayList<>();
        for (String id : Planner.order(defs.values())) if (enabled(id) && !sites.containsKey(id)) open.add(defs.get(id));
        CompletableFuture.runAsync(() -> {
            for (StructureDef d : open) {
                Planner.Choice c = planner.choose(d, others);
                Site s = c == null ? null : new Site(d.id);
                if (s != null) {
                    s.world = w.getName(); s.x = c.x; s.z = c.z; s.score = c.score;
                    others.add(s);
                }
                onMain(() -> planned(who, d, s, c));
            }
        }, worker()).whenComplete((v, t) -> onMain(() -> {
            if (t != null) getLogger().log(java.util.logging.Level.SEVERE, "Standortsuche fehlgeschlagen", t);
            saveSites();
            List<Runnable> next = afterPlan;
            afterPlan = null;
            next.forEach(Runnable::run);
        }));
    }

    private void planned(CommandSender who, StructureDef d, Site s, Planner.Choice c) {
        if (sites.containsKey(d.id)) return;               // inzwischen von Hand platziert
        if (s == null) {
            msg(who, ChatColor.RED + d.name + ": kein passendes Biom (" + String.join(", ", d.biomes) + ") gefunden - weder im Bereich noch bis zur World Border. Wird nicht gebaut."
                    + " (Von Hand: /astructure place " + d.id + " <x> <z>)");
            return;
        }
        sites.put(d.id, s);
        msg(who, ChatColor.GRAY + d.name + " geplant bei " + c.x + ", " + c.z + " (Biom-Treffer " + Math.round(c.score * 100) + "%"
                + (c.note == null ? "" : ", " + c.note) + ")");
    }

    private void onMain(Runnable r) {
        if (host.isEnabled()) Bukkit.getScheduler().runTask(host, r);
    }

    /** nach /astructure relocate: im Hintergrund einen neuen Platz suchen und dort bauen */
    private void moveElsewhere(CommandSender who, StructureDef d, Site from, World w) {
        Planner planner = new Planner(this, w, System.nanoTime());
        List<Site> others = new ArrayList<>(sites.values());
        others.add(from);         // nicht wieder an dieselbe Stelle
        CompletableFuture.supplyAsync(() -> planner.choose(d, others), worker()).whenComplete((c, t) -> onMain(() -> {
            if (sites.containsKey(d.id)) return;           // inzwischen von Hand platziert
            if (c == null) { msg(who, ChatColor.RED + d.name + ": kein neuer Platz gefunden." + (t == null ? "" : " (" + t + ")")); return; }
            Site s = new Site(d.id);
            s.world = w.getName(); s.x = c.x; s.z = c.z; s.score = c.score; s.turns = from.turns;
            sites.put(d.id, s);
            enqueue(d, s, w);
            msg(who, ChatColor.YELLOW + d.name + " wird neu gebaut bei " + c.x + ", " + c.z + ".");
        }));
    }

    void queueAll(CommandSender who) {
        for (Site s : sites.values()) {
            if (s.built || !defs.containsKey(s.id) || !enabled(s.id)) continue;
            if (isQueued(s.id)) continue;
            World w = Bukkit.getWorld(s.world);
            if (w == null) continue;
            enqueue(def(s), s, w);
            msg(who, ChatColor.GRAY + defs.get(s.id).name + " wird gebaut ...");
        }
    }

    private void enqueue(StructureDef d, Site s, World w) {
        s.started = true;
        saveSites();
        start(new StructureJob(this, null, d, s, w, false, null));
    }

    private final Map<String, StructureDef> turned = new java.util.HashMap<>();

    /** Bauplan in der Ausrichtung dieses Standorts (gedrehte Kopien teilen sich die Blockdaten). */
    StructureDef def(Site s) {
        StructureDef d = defs.get(s.id);
        if (d == null || s.turns == 0) return d;
        return turned.computeIfAbsent(s.id + "@" + s.turns, k -> d.rotated(s.turns));
    }

    /** /astructure rotate <id> <grad>: von der jetzigen Ausrichtung aus im Uhrzeigersinn drehen (negativ = dagegen). */
    private void rotate(CommandSender who, String[] args) {
        if (args.length < 3 || !defs.containsKey(args[1])) {
            who.sendMessage(ChatColor.RED + "/a struktur rotate <id> <90|180|270|-90>  (IDs: " + String.join(", ", defs.keySet()) + ")");
            return;
        }
        int deg;
        try { deg = Integer.parseInt(args[2].replace("°", "").replace("+", "")); }
        catch (NumberFormatException e) { who.sendMessage(ChatColor.RED + "'" + args[2] + "' ist keine ganze Zahl. Moeglich: 90, 180, 270, -90"); return; }
        if (deg % 90 != 0) { who.sendMessage(ChatColor.RED + "Minecraft-Bloecke lassen sich nur in 90-Grad-Schritten drehen: 90, 180, 270 oder -90."); return; }
        int by = Math.floorMod(deg / 90, 4);
        String name = defs.get(args[1]).name;
        if (by == 0) { who.sendMessage(ChatColor.YELLOW + "Das ist eine volle Drehung - " + name + " bleibt, wie sie ist."); return; }
        Site s = sites.get(args[1]);
        if (s == null) { who.sendMessage(ChatColor.RED + name + " ist nicht gebaut oder geplant. Zuerst: /astructure place " + args[1] + " [x z]"); return; }
        if (isQueued(s.id)) { who.sendMessage(ChatColor.RED + name + " wird gerade gebaut, entfernt oder gedreht - bitte warten."); return; }
        int target = (s.turns + by) & 3;
        if (!s.built) {
            s.turns = target;
            saveSites();
            who.sendMessage(ChatColor.GREEN + name + " ist noch nicht gebaut und wird mit " + target * 90 + " Grad Drehung gebaut.");
            return;
        }
        World w = Bukkit.getWorld(s.world);
        if (w == null) { who.sendMessage(ChatColor.RED + "Welt '" + s.world + "' nicht gefunden."); return; }
        s.rotateTo = target;
        saveSites();
        startRotation(s, w, true);
        who.sendMessage(ChatColor.YELLOW + name + " wird um " + by * 90 + " Grad im Uhrzeigersinn gedreht (neue Ausrichtung " + target * 90
                + " Grad). Das dauert etwas - Stand: /astructure status. Bitte so lange niemand in die Struktur lassen.");
    }

    /** Die Struktur an derselben Stelle in die neue Ausrichtung umbauen; Truheninhalt und Altar kommen mit.
     *  keepLoot = false nach einem Neustart mitten im Umbau: Die Truhen waren da schon geleert und werden neu gefuellt. */
    private void startRotation(Site s, World w, boolean keepLoot) {
        int now = s.turns;
        StructureDef old = def(s);
        s.turns = s.rotateTo;
        StructureDef turnedDef = def(s);
        s.turns = now;
        start(new StructureJob(this, old, turnedDef, s, w, keepLoot, null));
    }

    /** Altaere am Goldblock wandern beim Drehen mit. */
    void turnAltars(World w, int ox, int oy, int oz, int nx, int ny, int nz, int turns) {
        if (host instanceof de.artifactsmp.ArtifactSMP smp) smp.altars().moveWithStructure(w, ox, oy, oz, nx, ny, nz, turns);
    }

    private void removed(CommandSender who, Site s) {
        sites.remove(s.id);
        saveSites();
        msg(who, ChatColor.GREEN + defs.get(s.id).name + " entfernt, Gelaende ist wieder natuerlich.");
    }

    private boolean isQueued(String id) {
        if (current != null && current.def.id.equals(id)) return true;
        for (StructureJob j : jobs) if (j.def.id.equals(id)) return true;
        return false;
    }

    private org.bukkit.scheduler.BukkitTask builder;       // laeuft nur, solange es etwas zu bauen gibt

    private void start(StructureJob j) {
        jobs.add(j);
        if (builder != null) return;
        lastTick = System.nanoTime();
        builder = Bukkit.getScheduler().runTaskTimer(host, this::tickBuilder, 1L, 1L);
    }

    private long budget, lastTick;

    /** Rechenzeit fuer diesen Tick: hoechstens generation.ms_per_tick; kommt der Server nicht nach, schnell weniger, sonst langsam wieder mehr */
    private long budget(long now) {
        long max = Math.max(1, getConfig().getLong("generation.ms_per_tick", 25)) * 1_000_000L;
        boolean late = now - lastTick > 56_000_000L;
        budget = budget == 0 ? max : late ? Math.max(Math.min(max, 4_000_000L), budget / 2) : Math.min(max, budget + 1_000_000L);
        return budget;
    }

    private void tickBuilder() {
        long now = System.nanoTime();
        if (current == null && (current = jobs.poll()) == null) {
            lastTick = now;
            if (!nature.idle()) return;
            builder.cancel();
            builder = null;
            return;
        }
        boolean done = current.tick(now + budget(now));
        lastTick = now;
        if (!done) return;
        StructureJob j = current;
        current = null;
        if (j.error() != null) {
            j.site.removing = false;
            if (j.kind == StructureJob.Kind.ROTATE && !j.touched()) { j.site.rotateTo = -1; j.site.lootTaken = false; }     // nichts passiert: bleibt, wie sie ist
            saveSites();
            announce(ChatColor.RED + j.def.name + ": " + j.error());
            return;
        }
        if (j.kind == StructureJob.Kind.REMOVE) return;
        saveSites();
        String where = j.site.hasGold ? j.site.goldX + " " + j.site.goldY + " " + j.site.goldZ : "?";
        String text = j.def.name + " (" + j.def.weapon + ") fertig gebaut. Goldblock fuer den Altar: " + where;
        getLogger().info(text);
        announce(ChatColor.YELLOW + text);
        if (jobs.isEmpty()) getLogger().info("Alle Strukturen fertig.");
    }

    private void announce(String text) {
        if (!getConfig().getBoolean("generation.announce_to_ops", true)) return;
        for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission("artifactsmp.structures.admin")) p.sendMessage(ChatColor.GOLD + "[Strukturen] " + text);
    }

    private static void msg(CommandSender who, String text) {
        if (who != null) who.sendMessage(text);
        Bukkit.getLogger().info("[ArtifactSMP-Structures] " + ChatColor.stripColor(text));
    }

    /** Name fuer die Loot-Statistik: Item + Trank + Verzauberungen (zufaellige Verzauberungen als "verzaubert"). */
    private static String lootKey(org.bukkit.inventory.ItemStack it) {
        String k = it.getType().getKey().getKey();
        if (it.getItemMeta() instanceof org.bukkit.inventory.meta.PotionMeta pm && pm.getBasePotionType() != null)
            k += "(" + pm.getBasePotionType().getKey().getKey() + ")";
        if (it.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta es && es.hasStoredEnchants()) {
            List<String> n = new ArrayList<>();
            es.getStoredEnchants().forEach((e, lv) -> n.add(e.getKey().getKey()));
            java.util.Collections.sort(n);
            k += "(" + String.join("+", n) + ")";
        } else if (!it.getEnchantments().isEmpty()) {
            List<String> n = new ArrayList<>();
            it.getEnchantments().forEach((e, lv) -> n.add(e.getKey().getKey()));
            java.util.Collections.sort(n);
            k += "(" + String.join("+", n) + ")";
        }
        return k;
    }

    // ------------------------------------------------------------------ Befehle
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("artifactsmp.structures.admin")) { sender.sendMessage(ChatColor.RED + "Keine Berechtigung."); return true; }
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        if (args.length > 1) {
            String want = args[1].toLowerCase(Locale.ROOT).replace("-", "_");
            for (String id : defs.keySet()) if (id.equalsIgnoreCase(want) || id.replace("_", "").equalsIgnoreCase(want.replace("_", ""))) args[1] = id;
        }
        World w = world();
        switch (sub) {
            case "list" -> {
                sender.sendMessage(ChatColor.GOLD + "Strukturen (" + defs.size() + "):");
                for (StructureDef d : defs.values()) {
                    Site s = sites.get(d.id);
                    String st = !enabled(d.id) ? ChatColor.DARK_GRAY + "aus" : s == null ? ChatColor.GRAY + "nicht geplant"
                            : s.built ? ChatColor.GREEN + "gebaut" : isQueued(d.id) ? ChatColor.YELLOW + "im Bau" : ChatColor.YELLOW + "geplant";
                    String pos = s == null ? "" : ChatColor.WHITE + " Mitte " + s.x + " " + s.z + (s.hasGold ? ChatColor.GOLD + " Gold " + s.goldX + " " + s.goldY + " " + s.goldZ : "")
                            + (s == null || s.turns == 0 ? "" : ChatColor.GRAY + " gedreht " + s.turns * 90 + " Grad");
                    sender.sendMessage(ChatColor.AQUA + " " + d.id + ChatColor.GRAY + " (" + d.name + ", " + d.weapon + "): " + st + pos);
                }
            }
            case "status" -> {
                if (afterPlan != null) sender.sendMessage(ChatColor.YELLOW + "Standortsuche laeuft ...");
                else if (current == null && jobs.isEmpty()) sender.sendMessage(ChatColor.GREEN + "Nichts im Bau. Fertig: " + sites.values().stream().filter(s -> s.built).count() + "/" + defs.size());
                else sender.sendMessage(ChatColor.YELLOW + (current == null ? "Im Bau: -" : switch (current.kind) {
                    case BUILD -> "Im Bau: ";
                    case REMOVE -> "Entfernen laeuft: ";
                    case ROTATE -> "Drehen laeuft: ";
                } + current.def.name + " (" + current.progress() + ")") + ", wartend: " + jobs.size());
            }
            case "plan" -> { if (w != null) planAll(w, sender, () -> { }); }
            case "build" -> {
                if (args.length > 1 && !args[1].equalsIgnoreCase("all")) {
                    Site s = sites.get(args[1]);
                    if (s == null) { sender.sendMessage(ChatColor.RED + "Nicht geplant. Erst /astructure plan oder place."); return true; }
                    if (s.built && !(args.length > 2 && args[2].equalsIgnoreCase("force"))) { sender.sendMessage(ChatColor.RED + "Schon gebaut. Mit 'force' nochmal bauen."); return true; }
                    s.built = false;
                }
                if (afterPlan != null) afterPlan.add(() -> queueAll(sender));      // Standortsuche laeuft noch
                else queueAll(sender);
            }
            case "place" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("auto")) {
                    if (w == null) { sender.sendMessage(ChatColor.RED + "Welt nicht gefunden (world.name in structures/config.yml)."); return true; }
                    sender.sendMessage(ChatColor.YELLOW + "Alle noch nicht gebauten Strukturen bekommen einen Platz im passenden Biom und werden gebaut ...");
                    planAll(w, sender, () -> queueAll(sender));
                    return true;
                }
                if (args.length < 2 || !defs.containsKey(args[1])) { sender.sendMessage(ChatColor.RED + "/astructure place <id> [x z]  oder  /astructure place auto  (IDs: " + String.join(", ", defs.keySet()) + ")"); return true; }
                if (isQueued(args[1])) { sender.sendMessage(ChatColor.RED + defs.get(args[1]).name + " wird gerade gebaut, entfernt oder gedreht - bitte warten."); return true; }
                int x, z; World pw = w;
                if (args.length >= 4) { x = Integer.parseInt(args[2]); z = Integer.parseInt(args[3]); }
                else if (sender instanceof Player p) { x = p.getLocation().getBlockX(); z = p.getLocation().getBlockZ(); pw = p.getWorld(); }
                else { sender.sendMessage(ChatColor.RED + "Koordinaten angeben."); return true; }
                Site there = sites.get(args[1]);
                StructureDef pd = defs.get(args[1]);
                if (there != null && there.built && there.world.equals(pw.getName()) && Math.abs(there.x - x) < pd.sizeX && Math.abs(there.z - z) < pd.sizeZ) {
                    // sonst wuerde die neue Struktur auf die alte gesetzt
                    sender.sendMessage(ChatColor.RED + pd.name + " steht dort schon (" + there.x + ", " + there.z + "). Neu bauen: /a struktur rotate " + args[1] + " 90, abreissen: /a struktur remove " + args[1]);
                    return true;
                }
                Site s = new Site(args[1]);
                s.world = pw.getName(); s.x = x; s.z = z; s.score = -1;
                sites.put(args[1], s);
                saveSites();
                enqueue(defs.get(args[1]), s, pw);
                sender.sendMessage(ChatColor.YELLOW + defs.get(args[1]).name + " wird bei " + x + ", " + z + " gebaut.");
            }
            case "remove", "relocate" -> {
                if (args.length < 2 || !sites.containsKey(args[1])) { sender.sendMessage(ChatColor.RED + "/astructure " + sub + " <id>  (nur geplante/gebaute Strukturen)"); return true; }
                if (isQueued(args[1])) { sender.sendMessage(ChatColor.RED + "Die Struktur wird gerade gebaut, entfernt oder gedreht - bitte warten."); return true; }
                Site s = sites.get(args[1]);
                StructureDef d = def(s);
                World sw = Bukkit.getWorld(s.world);
                boolean move = sub.equals("relocate");
                Runnable after = () -> {
                    removed(sender, s);
                    if (move && sw != null) moveElsewhere(sender, d, s, sw);
                };
                if (!s.built || sw == null) { after.run(); return true; }
                s.removing = true;
                saveSites();
                start(new StructureJob(this, d, null, s, sw, false, after));
                sender.sendMessage(ChatColor.YELLOW + d.name + " wird entfernt und durch die natuerliche Generierung ersetzt ...");
            }
            case "rotate", "drehen" -> rotate(sender, args);
            case "tp" -> {
                if (!(sender instanceof Player p) || args.length < 2) { sender.sendMessage(ChatColor.RED + "/astructure tp <id>  (IDs: " + String.join(", ", defs.keySet()) + ")"); return true; }
                if (!defs.containsKey(args[1])) { sender.sendMessage(ChatColor.RED + "Unbekannte ID '" + args[1] + "'. IDs: " + String.join(", ", defs.keySet())); return true; }
                if (!sites.containsKey(args[1])) { sender.sendMessage(ChatColor.RED + defs.get(args[1]).name + " ist (noch) nicht geplant - siehe /astructure plan (Konsole sagt, welches Biom fehlt)."); return true; }
                Site s = sites.get(args[1]);
                World sw = Bukkit.getWorld(s.world);
                if (s.hasGold) p.teleport(new Location(sw, s.goldX + 0.5, s.goldY + 1, s.goldZ + 2.5));
                else p.teleport(new Location(sw, s.x + 0.5, sw.getHighestBlockYAt(s.x, s.z) + 1, s.z + 0.5));
            }
            case "check" -> {
                // fuer Tests und Admins: liegt der Goldblock da, ist der Himmel frei, liegt die Struktur im Bereich?
                for (StructureDef plan : defs.values()) {
                    if (args.length > 1 && !args[1].equals(plan.id)) continue;
                    Site s = sites.get(plan.id);
                    if (s == null || !s.built || !s.hasGold) { sender.sendMessage("CHECK " + plan.id + " nicht gebaut"); continue; }
                    StructureDef d = def(s);
                    World sw = Bukkit.getWorld(s.world);
                    boolean gold = sw.getBlockAt(s.goldX, s.goldY, s.goldZ).getType() == Material.GOLD_BLOCK;
                    boolean sky = true;
                    for (int y = s.goldY + 1; y < sw.getMaxHeight(); y++) if (!sw.getBlockAt(s.goldX, y, s.goldZ).isEmpty()) { sky = false; break; }
                    int[] e = d.extent();
                    int ox = s.x - d.sizeX / 2, oz = s.z - d.sizeZ / 2;
                    boolean inArea = new Planner(this, sw, 0).inArea(ox + e[0], oz + e[1], ox + e[2], oz + e[3]);
                    int lootOk = 0, opApples = 0, opChests = 0;
                    String firstLoot = "";
                    for (Object o : d.loot) {
                        if (!(o instanceof List<?> l) || l.size() < 4) continue;
                        int lx = ox + ((Number) l.get(0)).intValue(), ly = baseY(s, d) + ((Number) l.get(1)).intValue(), lz = oz + ((Number) l.get(2)).intValue();
                        org.bukkit.block.BlockState st = sw.getBlockAt(lx, ly, lz).getState();
                        boolean filled = st instanceof org.bukkit.loot.Lootable lt && lt.getLootTable() != null;
                        if (!filled && st instanceof org.bukkit.block.Container cont) filled = !cont.getInventory().isEmpty();
                        if (st instanceof org.bukkit.block.Container cont) {
                            int op = 0;
                            for (org.bukkit.inventory.ItemStack it : cont.getInventory().getContents())
                                if (it != null && it.getType() == Material.ENCHANTED_GOLDEN_APPLE) op += it.getAmount();
                            opApples += op;
                            if (op > 0) opChests++;
                        }
                        if (filled) {
                            lootOk++;
                            if (firstLoot.isEmpty()) firstLoot = " chest " + lx + " " + ly + " " + lz;
                        }
                    }
                    sender.sendMessage("CHECK " + d.id + " gold=" + gold + " sky=" + sky + " area=" + (s.score < 0 ? "manual" : inArea)
                            + " loot=" + lootOk + "/" + d.loot.size() + " op=" + opApples + "/" + opChests + firstLoot + " at " + s.goldX + " " + s.goldY + " " + s.goldZ);
                }
                sender.sendMessage("CHECK invalid_states=" + invalidStates() + " protection_radius=" + getConfig().getInt("protection.radius", 7));
            }
            case "loottest" -> {
                // /astructure loottest <pool> [anzahl]: fuellt Test-Truhen (nicht in der Welt) und zaehlt, was drin war.
                // Die Truhen werden in Strukturen so gross wie die echte gruppiert (Obergrenzen/Bonus gelten je Struktur).
                String pool = args.length > 1 ? args[1] : "shadow_blade";
                if (getConfig().getConfigurationSection("loot_pools." + pool) == null) { sender.sendMessage(ChatColor.RED + "Beutepool '" + pool + "' gibt es nicht."); return true; }
                int n = 100;
                try { if (args.length > 2) n = Math.max(1, Math.min(10000, Integer.parseInt(args[2]))); } catch (NumberFormatException ignored) { }
                int per = 0;
                for (StructureDef d : defs.values())
                    for (Object o : d.loot)
                        if (o instanceof List<?> l && l.size() >= 4 && ("artifactsmp:" + pool).equals(String.valueOf(l.get(3)))) per++;
                if (per <= 0) per = n;
                java.util.Random r = new java.util.Random();
                Map<String, int[]> stat = new java.util.TreeMap<>();   // [Truhen mit dem Item, Gesamtanzahl]
                Map<String, Integer> ench = new java.util.TreeMap<>();  // hoechste Stufe je Verzauberung
                long slots = 0, items = 0;
                int minS = Integer.MAX_VALUE, maxS = 0, gapChestMax = 0;
                LootPools.State st = new LootPools.State();
                java.util.Set<Integer> spec = java.util.Set.of();
                for (int i = 0; i < n; i++) {
                    if (i % per == 0) { st = new LootPools.State(); spec = loot.pickGuaranteed(pool, per, r); }
                    org.bukkit.inventory.Inventory inv = Bukkit.createInventory(null, 27);
                    loot.fill(inv, pool, r, st, spec.contains(i % per));
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    int used = 0, gaps = 0;
                    for (org.bukkit.inventory.ItemStack it : inv.getContents()) {
                        if (it == null || it.getType().isAir()) continue;
                        used++;
                        items += it.getAmount();
                        if (it.getType() == Material.GOLDEN_APPLE || it.getType() == Material.ENCHANTED_GOLDEN_APPLE) gaps += it.getAmount();
                        String k = lootKey(it);
                        int[] v = stat.computeIfAbsent(k, x -> new int[2]);
                        v[1] += it.getAmount();
                        if (seen.add(k)) v[0]++;
                        Map<org.bukkit.enchantments.Enchantment, Integer> em = it.getItemMeta() instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta es
                                ? es.getStoredEnchants() : it.getEnchantments();
                        em.forEach((e, lv) -> ench.merge(e.getKey().getKey(), lv, Math::max));
                    }
                    slots += used;
                    minS = Math.min(minS, used);
                    maxS = Math.max(maxS, used);
                    gapChestMax = Math.max(gapChestMax, gaps);
                }
                // ganze Strukturen: Goldaepfel je Struktur
                int runs = Math.max(40, Math.min(300, 4000 / per)), gapStructMax = 0;
                int opMin = Integer.MAX_VALUE, opMax = 0, opChestMin = Integer.MAX_VALUE, opChestMax = 0;
                long gapSum = 0;
                for (int k = 0; k < runs; k++) {
                    LootPools.State s2 = new LootPools.State();
                    java.util.Set<Integer> sp2 = loot.pickGuaranteed(pool, per, r);
                    int g = 0, op = 0, opChests = 0;
                    for (int i = 0; i < per; i++) {
                        org.bukkit.inventory.Inventory inv = Bukkit.createInventory(null, 27);
                        loot.fill(inv, pool, r, s2, sp2.contains(i));
                        boolean hasOp = false;
                        for (org.bukkit.inventory.ItemStack it : inv.getContents()) {
                            if (it != null && (it.getType() == Material.GOLDEN_APPLE || it.getType() == Material.ENCHANTED_GOLDEN_APPLE)) g += it.getAmount();
                            if (it != null && it.getType() == Material.ENCHANTED_GOLDEN_APPLE) { op += it.getAmount(); hasOp = true; }
                        }
                        if (hasOp) opChests++;
                    }
                    opMin = Math.min(opMin, op); opMax = Math.max(opMax, op);
                    opChestMin = Math.min(opChestMin, opChests); opChestMax = Math.max(opChestMax, opChests);
                    gapSum += g;
                    gapStructMax = Math.max(gapStructMax, g);
                }
                List<Map.Entry<String, int[]>> rows = new ArrayList<>(stat.entrySet());
                rows.sort((x, y) -> y.getValue()[1] - x.getValue()[1]);
                msg(sender, "LOOTTEST " + pool + " truhen=" + n + " truhen_je_struktur=" + per + " slots_avg=" + String.format(Locale.ROOT, "%.1f", slots / (double) n)
                        + " slots_min=" + minS + " slots_max=" + maxS + " items_avg=" + String.format(Locale.ROOT, "%.1f", items / (double) n)
                        + " gaps_truhe_max=" + gapChestMax + " gaps_struktur_avg=" + String.format(Locale.ROOT, "%.1f", gapSum / (double) runs)
                        + " gaps_struktur_max=" + gapStructMax + " op_struktur_min=" + opMin + " op_struktur_max=" + opMax
                        + " op_truhen_min=" + opChestMin + " op_truhen_max=" + opChestMax);
                StringBuilder eb = new StringBuilder("LOOTENCH " + pool);
                ench.forEach((k, lv) -> eb.append(' ').append(k).append('=').append(lv));
                msg(sender, eb.toString());
                for (Map.Entry<String, int[]> e : rows)
                    msg(sender, "LOOT " + e.getKey() + " gesamt=" + e.getValue()[1] + " in_truhen=" + e.getValue()[0]
                            + " schnitt=" + String.format(Locale.ROOT, "%.2f", e.getValue()[1] / (double) n));
            }
            case "reroll" -> {
                // /astructure reroll <id>: Beute der gebauten Struktur neu auswuerfeln (alte Truheninhalte werden ersetzt)
                if (args.length < 2 || !defs.containsKey(args[1])) { sender.sendMessage(ChatColor.RED + "/astructure reroll <id>"); return true; }
                Site s = sites.get(args[1]);
                if (s == null || !s.built) { sender.sendMessage(ChatColor.RED + defs.get(args[1]).name + " ist noch nicht gebaut."); return true; }
                int n = reroll(def(s), s);
                sender.sendMessage(ChatColor.GREEN + defs.get(args[1]).name + ": Beute in " + n + " Truhen neu ausgewuerfelt.");
            }
            case "reload" -> {
                reloadConfig();
                loadDefinitions();
                updateZones();
                sender.sendMessage(ChatColor.GREEN + "Config und Strukturen neu geladen.");
            }
            default -> sender.sendMessage(ChatColor.GRAY + "/astructure list | status | plan | build [id|all] [force] | place <id> [x z] | remove <id> | relocate <id> | rotate <id> <90|180|270|-90> | tp <id> | check [id] | reload | reroll <id> | loottest <pool> [anzahl]");
        }
        return true;
    }

    /** Welt-y der untersten Schicht des Hauptteils (nur fuer absolute Strukturen bekannt, sonst ueber den Goldblock). */
    static int baseY(Site s, StructureDef d) {
        if ("absolute".equals(d.anchor)) return d.absY;
        return s.lootY0;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("list", "status", "plan", "build", "place", "remove", "relocate", "rotate", "tp", "check", "reload", "reroll", "loottest"))
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 2 && !args[0].equalsIgnoreCase("list")) {
            for (String id : defs.keySet()) if (id.startsWith(args[1])) out.add(id);
            if (args[0].equalsIgnoreCase("build")) out.add("all");
            if (args[0].equalsIgnoreCase("place") && "auto".startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(0, "auto");
        } else if (args.length == 3 && (args[0].equalsIgnoreCase("rotate") || args[0].equalsIgnoreCase("drehen"))) {
            for (String g : List.of("90", "180", "270", "-90")) if (g.startsWith(args[2])) out.add(g);
        }
        return out;
    }
}
