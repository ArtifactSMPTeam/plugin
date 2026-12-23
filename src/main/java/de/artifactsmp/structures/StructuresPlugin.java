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
        config = YamlConfiguration.loadConfiguration(f);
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
    private final Deque<BuildJob> queue = new ArrayDeque<>();
    private BuildJob current;
    private final Deque<RestoreJob> restores = new ArrayDeque<>();
    private RestoreJob currentRestore;
    private int invalidStates;
    private File sitesFile;
    private LootPools loot;

    LootPools loot() { return loot; }

    java.util.Collection<Site> sites() { return sites.values(); }

    /**
     * Liegt der Block im Grundriss einer gebauten (oder gerade entstehenden) Struktur? Gilt fuer alle Hoehen,
     * damit z. B. auch der Turm ueber der Verschlungenen Stadt dazugehoert.
     */
    public boolean inStructure(org.bukkit.block.Block b) {
        if (sites.isEmpty()) return false;
        String wn = b.getWorld().getName();
        int bx = b.getX(), bz = b.getZ();
        for (Site s : sites.values()) {
            if (!(s.built || s.started) || !wn.equals(s.world)) continue;
            StructureDef d = def(s);
            if (d == null) continue;
            int[] e = d.extent();
            int ox = s.x - d.sizeX / 2, oz = s.z - d.sizeZ / 2, m = 3;
            if (bx >= ox + e[0] - m && bx < ox + e[2] + m && bz >= oz + e[1] - m && bz < oz + e[3] + m) return true;
        }
        return false;
    }

    public void enable() {
        saveDefaultConfig();
        sitesFile = new File(getDataFolder(), "sites.yml");
        sites = Site.load(sitesFile);
        loadDefinitions();
        loot = new LootPools(this);
        host.getServer().getPluginManager().registerEvents(new GoldProtection(this), host);
        var cmd = host.getCommand("astructure");
        if (cmd != null) { cmd.setExecutor(this); cmd.setTabCompleter(this); }
        Bukkit.getScheduler().runTaskTimer(host, this::tickBuilder, 40L, 1L);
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
        return loot.fillStructure(sw, d, px, j0(s, d), pz, new java.util.Random(), new LootPools.State());
    }

    /** Strukturen, deren Bau beim letzten Stopp unterbrochen wurde (geplant per Befehl, aber nicht fertig), weiterbauen. */
    private void queueUnfinished() {
        for (Site s : sites.values()) {
            if (isQueued(s.id) || isRestoring(s.id)) continue;       // laeuft schon (Befehl direkt nach dem Start)
            // Drehen wurde durch einen Neustart unterbrochen: noch einmal von vorn (Gelaende wiederherstellen, gedreht bauen)
            if (s.built && s.rotateTo >= 0 && defs.containsKey(s.id) && Bukkit.getWorld(s.world) != null) {
                getLogger().info(defs.get(s.id).name + ": Drehen wurde beim letzten Stopp unterbrochen und wird fortgesetzt.");
                startRotation(null, s, Bukkit.getWorld(s.world), false);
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
        if (current != null && current.phase != BuildJob.Phase.DONE)
            getLogger().warning(current.def.name + " war noch im Bau und wird beim naechsten Start neu gebaut.");
        saveSites();
    }

    // ------------------------------------------------------------------ Laden
    private void loadDefinitions() {
        defs.clear();
        turned.clear();
        invalidStates = 0;
        try (InputStream in = getResource("structures/structures.json")) {
            if (in == null) { getLogger().severe("structures.json fehlt im Plugin"); return; }
            YamlConfiguration y = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            boolean summon = getConfig().getBoolean("structures.shadow_blade.warden_shriekers", true);
            for (String id : y.getKeys(false)) {
                StructureDef d = new StructureDef(id, y.getConfigurationSection(id));
                for (StructureDef.Piece p : d.pieces) {
                    try (InputStream s = getResource("structures/" + p.file)) {
                        if (s == null) throw new IllegalStateException("Datei fehlt: " + p.file);
                        p.schem = Schem.load(s, getLogger(), summon);
                        invalidStates += p.schem.invalid;
                    }
                }
                defs.put(id, d);
            }
            getLogger().info(defs.size() + " Strukturen geladen, ungueltige Blockzustaende: " + invalidStates);
        } catch (Exception e) {
            getLogger().log(java.util.logging.Level.SEVERE, "Strukturen konnten nicht geladen werden", e);
        }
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
        Site.save(sitesFile, sites);
    }

    // ------------------------------------------------------------------ Planen + Bauen
    private boolean enabled(String id) {
        return getConfig().getBoolean("structures." + id + ".enabled", true);
    }

    void planAll(World w, CommandSender who) {
        Planner planner = new Planner(this);
        for (String id : Planner.order(defs.values())) {
            if (!enabled(id) || sites.containsKey(id)) continue;
            StructureDef d = defs.get(id);
            Planner.Choice c = planner.choose(w, d, sites.values());
            if (c == null) {
                msg(who, ChatColor.RED + d.name + ": kein passendes Biom (" + String.join(", ", d.biomes) + ") gefunden - weder im Bereich noch bis zur World Border. Wird nicht gebaut."
                        + " (Von Hand: /astructure place " + d.id + " <x> <z>)");
                continue;
            }
            Site s = new Site(id);
            s.world = w.getName(); s.x = c.x; s.z = c.z; s.score = c.score;
            sites.put(id, s);
            msg(who, ChatColor.GRAY + d.name + " geplant bei " + c.x + ", " + c.z + " (Biom-Treffer " + Math.round(c.score * 100) + "%"
                    + (c.note == null ? "" : ", " + c.note) + ")");
        }
        saveSites();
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

    private BuildJob enqueue(StructureDef d, Site s, World w) {
        s.started = true;
        saveSites();
        BuildJob j = new BuildJob(this, d, s, w);
        queue.add(j);
        return j;
    }

    private final Map<String, StructureDef> turned = new java.util.HashMap<>();

    /** Bauplan in der Ausrichtung dieses Standorts (gedrehte Kopien teilen sich die Blockdaten). */
    StructureDef def(Site s) {
        StructureDef d = defs.get(s.id);
        if (d == null || s.turns == 0) return d;
        return turned.computeIfAbsent(s.id + "@" + s.turns, k -> d.rotated(s.turns));
    }

    private boolean isRestoring(String id) {
        if (currentRestore != null && currentRestore.def.id.equals(id)) return true;
        for (RestoreJob r : restores) if (r.def.id.equals(id)) return true;
        return false;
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
        if (isQueued(s.id) || isRestoring(s.id)) { who.sendMessage(ChatColor.RED + name + " wird gerade gebaut, entfernt oder gedreht - bitte warten."); return; }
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
        startRotation(who, s, w, true);
        who.sendMessage(ChatColor.YELLOW + name + " wird um " + by * 90 + " Grad im Uhrzeigersinn gedreht (neue Ausrichtung " + target * 90
                + " Grad). Das dauert etwas - Stand: /astructure status. Bitte so lange niemand in die Struktur lassen.");
    }

    /** Gelaende wiederherstellen und die Struktur an derselben Stelle in der neuen Ausrichtung bauen; Truheninhalt und Altar kommen mit.
     *  keepLoot = false nach einem Neustart: Die Truhen waren da schon geleert und werden neu gefuellt. */
    private void startRotation(CommandSender who, Site s, World w, boolean keepLoot) {
        StructureDef old = def(s);
        int px = s.x - old.sizeX / 2 + (old.pieces.isEmpty() ? 0 : old.pieces.get(0).dx);
        int pz = s.z - old.sizeZ / 2 + (old.pieces.isEmpty() ? 0 : old.pieces.get(0).dz);
        int y0 = j0(s, old);
        List<List<org.bukkit.inventory.ItemStack[]>> chests = new ArrayList<>();
        RestoreJob r = new RestoreJob(this, old, s, w, () -> {
            s.altarTurns = (s.altarTurns + s.rotateTo - s.turns) & 3;
            s.turns = s.rotateTo;
            s.rotateTo = -1;
            s.built = false;
            BuildJob j = enqueue(def(s), s, w);
            if (!chests.isEmpty()) j.keepLoot = chests.get(0);
        });
        if (keepLoot) r.onStart = () -> chests.add(loot.takeOut(w, old, px, y0, pz));
        r.onError = () -> {
            if (r.changed == 0) {
                s.rotateTo = -1;
                saveSites();
                if (!chests.isEmpty()) loot.putBack(w, old, px, y0, pz, chests.get(0));
            }
            msg(who, ChatColor.RED + old.name + " konnte nicht gedreht werden: " + r.error);
        };
        restores.add(r);
    }

    /** Altaere am Goldblock wandern beim Drehen mit. */
    void turnAltars(World w, int ox, int oy, int oz, int nx, int ny, int nz, int turns) {
        if (host instanceof de.artifactsmp.ArtifactSMP smp) smp.altars().moveWithStructure(w, ox, oy, oz, nx, ny, nz, turns);
    }

    private boolean isQueued(String id) {
        if (current != null && current.def.id.equals(id)) return true;
        for (BuildJob j : queue) if (j.def.id.equals(id)) return true;
        return false;
    }

    private void tickBuilder() {
        if (current == null && (currentRestore != null || !restores.isEmpty())) {
            if (currentRestore == null) currentRestore = restores.poll();
            long budgetR = getConfig().getLong("generation.ms_per_tick", 25) * 1_000_000L;
            if (currentRestore.tick(System.nanoTime() + budgetR)) currentRestore = null;
            return;
        }
        if (current == null) {
            current = queue.poll();
            if (current == null) return;
            getLogger().info("Baue " + current.def.name + " bei " + current.site.x + ", " + current.site.z + " ...");
            current.start();
        }
        long budget = getConfig().getLong("generation.ms_per_tick", 25) * 1_000_000L;
        if (current.tick(System.nanoTime() + budget)) {
            BuildJob j = current;
            current = null;
            saveSites();
            if (j.phase == BuildJob.Phase.DONE) {
                String where = j.site.hasGold ? j.site.goldX + " " + j.site.goldY + " " + j.site.goldZ : "?";
                String text = j.def.name + " (" + j.def.weapon + ") fertig gebaut. Goldblock fuer den Altar: " + where;
                getLogger().info(text);
                if (getConfig().getBoolean("generation.announce_to_ops", true))
                    for (Player p : Bukkit.getOnlinePlayers()) if (p.hasPermission("artifactsmp.structures.admin")) p.sendMessage(ChatColor.GOLD + "[Strukturen] " + ChatColor.YELLOW + text);
                if (queue.isEmpty() && current == null) getLogger().info("Alle Strukturen fertig.");
            }
        }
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
                if (currentRestore != null || !restores.isEmpty()) sender.sendMessage(ChatColor.YELLOW + "Entfernen laeuft: " + (currentRestore == null ? "-" : currentRestore.def.name + " Chunk " + currentRestore.chunkIdx + "/" + currentRestore.chunks.size()));
                else if (current == null && queue.isEmpty()) sender.sendMessage(ChatColor.GREEN + "Nichts im Bau. Fertig: " + sites.values().stream().filter(s -> s.built).count() + "/" + defs.size());
                else sender.sendMessage(ChatColor.YELLOW + "Im Bau: " + (current == null ? "-" : current.def.name + " " + (current.phase == BuildJob.Phase.LOAD ? "(Chunks laden " + current.pending.get() + ")" : current.progressPercent() + "%"))
                        + ", wartend: " + queue.size());
            }
            case "plan" -> { if (w != null) planAll(w, sender); }
            case "build" -> {
                if (args.length > 1 && !args[1].equalsIgnoreCase("all")) {
                    Site s = sites.get(args[1]);
                    if (s == null) { sender.sendMessage(ChatColor.RED + "Nicht geplant. Erst /astructure plan oder place."); return true; }
                    if (s.built && !(args.length > 2 && args[2].equalsIgnoreCase("force"))) { sender.sendMessage(ChatColor.RED + "Schon gebaut. Mit 'force' nochmal bauen."); return true; }
                    s.built = false;
                }
                queueAll(sender);
            }
            case "place" -> {
                if (args.length >= 2 && args[1].equalsIgnoreCase("auto")) {
                    if (w == null) { sender.sendMessage(ChatColor.RED + "Welt nicht gefunden (world.name in structures/config.yml)."); return true; }
                    sender.sendMessage(ChatColor.YELLOW + "Alle noch nicht gebauten Strukturen bekommen einen Platz im passenden Biom und werden gebaut ...");
                    planAll(w, sender);
                    queueAll(sender);
                    return true;
                }
                if (args.length < 2 || !defs.containsKey(args[1])) { sender.sendMessage(ChatColor.RED + "/astructure place <id> [x z]  oder  /astructure place auto  (IDs: " + String.join(", ", defs.keySet()) + ")"); return true; }
                if (isQueued(args[1]) || isRestoring(args[1])) { sender.sendMessage(ChatColor.RED + defs.get(args[1]).name + " wird gerade gebaut, entfernt oder gedreht - bitte warten."); return true; }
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
                if (isQueued(args[1]) || isRestoring(args[1])) { sender.sendMessage(ChatColor.RED + "Die Struktur wird gerade gebaut, entfernt oder gedreht - bitte warten."); return true; }
                Site s = sites.get(args[1]);
                StructureDef d = def(s);
                World sw = Bukkit.getWorld(s.world);
                boolean move = sub.equals("relocate");
                Runnable after = () -> {
                    Site old = sites.remove(d.id);
                    saveSites();
                    msg(sender, ChatColor.GREEN + d.name + " entfernt, Gelaende ist wieder natuerlich.");
                    if (move && sw != null) {
                        Planner planner = new Planner(this);
                        planner.salt = System.nanoTime();
                        java.util.List<Site> others = new ArrayList<>(sites.values());
                        if (old != null) others.add(old);         // nicht wieder an dieselbe Stelle
                        Planner.Choice c = planner.choose(sw, d, others);
                        if (c == null) { msg(sender, ChatColor.RED + d.name + ": kein neuer Platz gefunden."); return; }
                        Site ns = new Site(d.id);
                        ns.world = sw.getName(); ns.x = c.x; ns.z = c.z; ns.score = c.score; ns.turns = s.turns;
                        sites.put(d.id, ns);
                        saveSites();
                        enqueue(d, ns, sw);
                        msg(sender, ChatColor.YELLOW + d.name + " wird neu gebaut bei " + c.x + ", " + c.z + ".");
                    }
                };
                if (!s.built || sw == null) { after.run(); return true; }
                restores.add(new RestoreJob(this, d, s, sw, after));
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
                    boolean inArea = new Planner(this).inArea(ox + e[0], oz + e[1], ox + e[2], oz + e[3]);
                    int lootOk = 0, opApples = 0, opChests = 0;
                    String firstLoot = "";
                    for (Object o : d.loot) {
                        if (!(o instanceof List<?> l) || l.size() < 4) continue;
                        int lx = ox + ((Number) l.get(0)).intValue(), ly = j0(s, d) + ((Number) l.get(1)).intValue(), lz = oz + ((Number) l.get(2)).intValue();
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
                sender.sendMessage("CHECK invalid_states=" + invalidStates + " protection_radius=" + getConfig().getInt("protection.radius", 7));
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
                sender.sendMessage(ChatColor.GREEN + "Config und Strukturen neu geladen.");
            }
            default -> sender.sendMessage(ChatColor.GRAY + "/astructure list | status | plan | build [id|all] [force] | place <id> [x z] | remove <id> | relocate <id> | rotate <id> <90|180|270|-90> | tp <id> | check [id] | reload | reroll <id> | loottest <pool> [anzahl]");
        }
        return true;
    }

    /** Welt-y der untersten Schicht des Hauptteils (nur fuer absolute Strukturen bekannt, sonst ueber den Goldblock). */
    private static int j0(Site s, StructureDef d) {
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
