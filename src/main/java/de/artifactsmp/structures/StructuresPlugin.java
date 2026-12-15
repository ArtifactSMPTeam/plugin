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
            if (in != null) config.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
        } catch (java.io.IOException ignored) {
        }
    }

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
        }, 100L);
    }

    /** Strukturen, deren Bau beim letzten Stopp unterbrochen wurde (geplant per Befehl, aber nicht fertig), weiterbauen. */
    private void queueUnfinished() {
        for (Site s : sites.values()) {
            if (s.built || !s.started || !defs.containsKey(s.id) || !enabled(s.id) || isQueued(s.id)) continue;
            World w = Bukkit.getWorld(s.world);
            if (w == null) continue;
            enqueue(defs.get(s.id), s, w);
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
            enqueue(defs.get(s.id), s, w);
            msg(who, ChatColor.GRAY + defs.get(s.id).name + " wird gebaut ...");
        }
    }

    private void enqueue(StructureDef d, Site s, World w) {
        s.started = true;
        saveSites();
        queue.add(new BuildJob(this, d, s, w));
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
                    String pos = s == null ? "" : ChatColor.WHITE + " Mitte " + s.x + " " + s.z + (s.hasGold ? ChatColor.GOLD + " Gold " + s.goldX + " " + s.goldY + " " + s.goldZ : "");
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
                int x, z; World pw = w;
                if (args.length >= 4) { x = Integer.parseInt(args[2]); z = Integer.parseInt(args[3]); }
                else if (sender instanceof Player p) { x = p.getLocation().getBlockX(); z = p.getLocation().getBlockZ(); pw = p.getWorld(); }
                else { sender.sendMessage(ChatColor.RED + "Koordinaten angeben."); return true; }
                Site s = new Site(args[1]);
                s.world = pw.getName(); s.x = x; s.z = z; s.score = -1;
                sites.put(args[1], s);
                saveSites();
                enqueue(defs.get(args[1]), s, pw);
                sender.sendMessage(ChatColor.YELLOW + defs.get(args[1]).name + " wird bei " + x + ", " + z + " gebaut.");
            }
            case "remove", "relocate" -> {
                if (args.length < 2 || !sites.containsKey(args[1])) { sender.sendMessage(ChatColor.RED + "/astructure " + sub + " <id>  (nur geplante/gebaute Strukturen)"); return true; }
                if (isQueued(args[1])) { sender.sendMessage(ChatColor.RED + "Die Struktur wird gerade gebaut - bitte warten."); return true; }
                Site s = sites.get(args[1]);
                StructureDef d = defs.get(args[1]);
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
                        ns.world = sw.getName(); ns.x = c.x; ns.z = c.z; ns.score = c.score;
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
            case "tp" -> {
                if (!(sender instanceof Player p) || args.length < 2) { sender.sendMessage(ChatColor.RED + "/astructure tp <id>  (IDs: " + String.join(", ", defs.keySet()) + ")"); return true; }
                if (!defs.containsKey(args[1])) { sender.sendMessage(ChatColor.RED + "Unbekannte ID '" + args[1] + "'. IDs: " + String.join(", ", defs.keySet())); return true; }
                if (!sites.containsKey(args[1])) { sender.sendMessage(ChatColor.RED + defs.get(args[1]).name + " ist (noch) nicht geplant - siehe /astructure plan (Konsole sagt, welches Biom fehlt)."); return true; }
                Site s = sites.get(args[1]);
                World sw = Bukkit.getWorld(s.world);
                if (s.hasGold) p.teleport(new Location(sw, s.goldX + 0.5, s.goldY + 1, s.goldZ + 2.5));
                else p.teleport(new Location(sw, s.x + 0.5, sw.getHighestBlockYAt(s.x, s.z) + 1, s.z + 0.5));
            }
            case "scan" -> {
                // Werkzeug fuer den Rundflug: Bereich der echten Welt als Feststoff-Karte speichern (0 Luft/passierbar, 1 fest, 2 Wasser, 3 Lava)
                if (args.length < 7 || w == null) { sender.sendMessage(ChatColor.RED + "/astructure scan <x1> <y1> <z1> <x2> <y2> <z2>"); return true; }
                int x1, y1, z1, x2, y2, z2;
                try {
                    x1 = Integer.parseInt(args[1]); y1 = Integer.parseInt(args[2]); z1 = Integer.parseInt(args[3]);
                    x2 = Integer.parseInt(args[4]); y2 = Integer.parseInt(args[5]); z2 = Integer.parseInt(args[6]);
                } catch (NumberFormatException e) { sender.sendMessage(ChatColor.RED + "Zahlen erwartet."); return true; }
                int ax = Math.min(x1, x2), bx = Math.max(x1, x2), az = Math.min(z1, z2), bz = Math.max(z1, z2);
                int ay = Math.max(w.getMinHeight(), Math.min(y1, y2)), by = Math.min(w.getMaxHeight() - 1, Math.max(y1, y2));
                int nx = bx - ax + 1, ny = by - ay + 1, nz = bz - az + 1;
                if ((long) nx * ny * nz > 40_000_000L) { sender.sendMessage(ChatColor.RED + "Bereich zu gross."); return true; }
                byte[] out = new byte[nx * ny * nz];
                java.util.Map<Long, org.bukkit.ChunkSnapshot> snaps = new java.util.HashMap<>();
                for (int x = ax; x <= bx; x++) for (int z = az; z <= bz; z++) {
                    long key = (((long) (x >> 4)) << 32) ^ ((z >> 4) & 0xffffffffL);
                    final int fx = x, fz = z;
                    org.bukkit.ChunkSnapshot cs = snaps.computeIfAbsent(key, k -> w.getChunkAt(fx >> 4, fz >> 4).getChunkSnapshot(false, false, false));
                    for (int y = ay; y <= by; y++) {
                        Material m = cs.getBlockType(x & 15, y, z & 15);
                        byte v = m.isAir() ? 0 : m == Material.LAVA ? (byte) 3 : (m == Material.WATER || m == Material.BUBBLE_COLUMN) ? (byte) 2 : m.isSolid() ? (byte) 1 : 0;
                        out[((x - ax) * ny + (y - ay)) * nz + (z - az)] = v;
                    }
                }
                File f = new File(getDataFolder(), "scan.bin.gz");
                try (java.io.DataOutputStream o = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(new java.io.FileOutputStream(f)))) {
                    o.writeInt(ax); o.writeInt(ay); o.writeInt(az); o.writeInt(nx); o.writeInt(ny); o.writeInt(nz);
                    o.write(out);
                } catch (java.io.IOException e) { sender.sendMessage(ChatColor.RED + "Fehler: " + e.getMessage()); return true; }
                getLogger().info("Scan fertig: " + f.getPath() + " (" + nx + "x" + ny + "x" + nz + ")");
                sender.sendMessage(ChatColor.GREEN + "Scan gespeichert: " + f.getName());
            }
            case "check" -> {
                // fuer Tests und Admins: liegt der Goldblock da, ist der Himmel frei, liegt die Struktur im Bereich?
                for (StructureDef d : defs.values()) {
                    if (args.length > 1 && !args[1].equals(d.id)) continue;
                    Site s = sites.get(d.id);
                    if (s == null || !s.built || !s.hasGold) { sender.sendMessage("CHECK " + d.id + " nicht gebaut"); continue; }
                    World sw = Bukkit.getWorld(s.world);
                    boolean gold = sw.getBlockAt(s.goldX, s.goldY, s.goldZ).getType() == Material.GOLD_BLOCK;
                    boolean sky = true;
                    for (int y = s.goldY + 1; y < sw.getMaxHeight(); y++) if (!sw.getBlockAt(s.goldX, y, s.goldZ).isEmpty()) { sky = false; break; }
                    int[] e = d.extent();
                    int ox = s.x - d.sizeX / 2, oz = s.z - d.sizeZ / 2;
                    boolean inArea = new Planner(this).inArea(ox + e[0], oz + e[1], ox + e[2], oz + e[3]);
                    int lootOk = 0;
                    String firstLoot = "";
                    for (Object o : d.loot) {
                        if (!(o instanceof List<?> l) || l.size() < 4) continue;
                        int lx = ox + ((Number) l.get(0)).intValue(), ly = j0(s, d) + ((Number) l.get(1)).intValue(), lz = oz + ((Number) l.get(2)).intValue();
                        org.bukkit.block.BlockState st = sw.getBlockAt(lx, ly, lz).getState();
                        boolean filled = st instanceof org.bukkit.loot.Lootable lt && lt.getLootTable() != null;
                        if (!filled && st instanceof org.bukkit.block.Container cont) filled = !cont.getInventory().isEmpty();
                        if (filled) {
                            lootOk++;
                            if (firstLoot.isEmpty()) firstLoot = " chest " + lx + " " + ly + " " + lz;
                        }
                    }
                    sender.sendMessage("CHECK " + d.id + " gold=" + gold + " sky=" + sky + " area=" + (s.score < 0 ? "manual" : inArea)
                            + " loot=" + lootOk + "/" + d.loot.size() + firstLoot + " at " + s.goldX + " " + s.goldY + " " + s.goldZ);
                }
                sender.sendMessage("CHECK invalid_states=" + invalidStates + " protection_radius=" + getConfig().getInt("protection.radius", 5));
            }
            case "reload" -> {
                reloadConfig();
                loadDefinitions();
                sender.sendMessage(ChatColor.GREEN + "Config und Strukturen neu geladen.");
            }
            default -> sender.sendMessage(ChatColor.GRAY + "/astructure list | status | plan | build [id|all] [force] | place <id> [x z] | remove <id> | relocate <id> | tp <id> | check [id] | reload");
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
            for (String s : List.of("list", "status", "plan", "build", "place", "remove", "relocate", "tp", "check", "reload"))
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
        } else if (args.length == 2 && !args[0].equalsIgnoreCase("list")) {
            for (String id : defs.keySet()) if (id.startsWith(args[1])) out.add(id);
            if (args[0].equalsIgnoreCase("build")) out.add("all");
            if (args[0].equalsIgnoreCase("place") && "auto".startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(0, "auto");
        }
        return out;
    }
}
