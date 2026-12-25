package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Altaere: grosse Modelle (ItemDisplay) mit der schwebenden Waffe. Rechtsklick zieht die Zutaten aus dem Inventar
 * und gibt die Waffe, Schleichen + Rechtsklick zeigt nur das Rezept.
 * Rezepte: altars.yml, gesetzte Altaere + Zaehler: altars-data.yml (beides im Plugin-Ordner).
 */
public final class AltarManager implements Listener, CommandExecutor, TabCompleter {

    private static final MiniMessage MM = MiniMessage.miniMessage();

    /** Wie die Waffe auf dem Altar sitzt (zum Modell passend; Vorne = zum Spieler). */
    private record Style(double ox, double oy, double oz, float rx, float ry, float rz, float scale, double bob,
                         double labelY, Color color, String particle, float spin, double barrierY) {
    }

    private static final Map<WeaponType, Style> STYLES = new HashMap<>();

    static {
        STYLES.put(WeaponType.BLUTMOND_KATANA, new Style(0.054, 1.75, 0, 0f, 0f, -135f, 2.0f, 0.0, 3.35, Color.fromRGB(230, 25, 55), "DUST", 0f, 2.2));
        STYLES.put(WeaponType.DRAGONS_CROSSBOW, new Style(0, 1.35, -0.15, 0f, 0f, 45f, 1.6f, 0.06, 3.1, Color.fromRGB(255, 122, 26), "FLAME", 0f, 1.4));
        STYLES.put(WeaponType.DONNERHAMMER, new Style(0, 1.95, 0, 0f, 0f, 45f, 1.7f, 0.07, 3.35, Color.fromRGB(255, 213, 79), "ELECTRIC_SPARK", 1.5f, 1.95));
        STYLES.put(WeaponType.SHADOW_BLADE, new Style(0, 1.45, 0, 0f, 0f, -135f, 1.8f, 0.08, 3.15, Color.fromRGB(150, 60, 230), "PORTAL", 2f, 1.4));
        STYLES.put(WeaponType.POSEIDONS_TRIDENT, new Style(0, 1.72, 0, 0f, 0f, -135f, 2.3f, 0.0, 3.6, Color.fromRGB(63, 182, 232), "BUBBLE_POP", 0f, 1.95));
        STYLES.put(WeaponType.BERGSPALTER, new Style(0, 1.95, 0, 0f, 0f, -135f, 2.0f, 0.0, 3.3, Color.fromRGB(255, 140, 26), "LAVA", 0f, 2.4));
        STYLES.put(WeaponType.CHRONOS_ZEPTER, new Style(0, 1.6, 0, 0f, 0f, 45f, 2.0f, 0.07, 3.4, Color.fromRGB(255, 213, 79), "END_ROD", 0f, 1.75));
        STYLES.put(WeaponType.FROST_SCYTHE, new Style(0.4, 1.3, 0, 0f, 0f, 165f, 2.0f, 0.0, 3.35, Color.fromRGB(179, 229, 252), "SNOWFLAKE", 0f, 1.9));
    }

    /** Bewegliches Teil (eigenes Modell smp:altar_<waffe>_<part>), kreist/schwebt/dreht sich. Werte pro Tick (Grad). */
    private record Mover(String part, int count, float cx, float cz, float radius, float height, float heightStep,
                         float speed, float spin, float bob, float scale, float tilt, float rise, float range, float phase) {
        Mover(String part, int count, float cx, float cz, float radius, float height, float heightStep,
              float speed, float spin, float bob, float scale, float tilt, float rise, float range) {
            this(part, count, cx, cz, radius, height, heightStep, speed, spin, bob, scale, tilt, rise, range, 0f);
        }

        /** Feststehendes Teil am Kreis, zeigt mit +x nach aussen (z. B. Lichtbogen von der Spule zur Mitte). */
        static Mover fixed(String part, float radius, float height, float phase) {
            return new Mover(part, 1, 0f, 0f, radius, height, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, phase);
        }

        /** Uhrzeiger: springt alle so viele Ticks weiter (Sekundenzeiger jede Sekunde, der kurze alle 10 Sekunden). 0 = kein Uhrzeiger */
        int clock() {
            return part.equals("hand_s") ? 20 : part.startsWith("hand") ? 200 : 0;
        }

        /** Teile, die steigen oder fallen und dann von vorn anfangen: zurueckgelegter Weg in Durchgaengen (ganze Zahl = neuer Durchgang) */
        double laps(int i, int t) {
            return (double) t * rise / range + (double) i / count;
        }

        /**
         * Der Client bewegt ein Teil von selbst geradeaus zum naechsten Ziel. So viele Ticks darf das hoechstens dauern, damit es nie mehr
         * als 5 mm (ein Zwoelftel Pixel) neben der gedachten Bahn ist - je laenger, desto weniger Pakete.
         */
        int step() {
            int best = 2;
            for (int h = 3; h <= 40; h++) {
                double off = radius * (1 - Math.cos(Math.toRadians(speed) * h / 2)) + bob * (1 - Math.cos(0.05 * h));
                if (off > 0.005 || Math.abs(spin) * h > 90) break;
                best = h;
            }
            return best;
        }
    }

    /** Ein bewegliches Teil auf einem gesetzten Altar. */
    private static final class Part {
        final Mover mv;
        final int i, k, step;          // Nummer in seiner Gruppe, Nummer auf dem Altar, laengstes Stueck Weg
        final ItemDisplay d;
        int next;                      // in diesem Tick hat es sein Ziel erreicht

        Part(Mover mv, int i, int k, ItemDisplay d) {
            this.mv = mv;
            this.i = i;
            this.k = k;
            this.d = d;
            this.step = mv.step();
        }
    }

    private static final Map<WeaponType, List<Mover>> MOVERS = new HashMap<>();

    static {
        MOVERS.put(WeaponType.BLUTMOND_KATANA, List.of(new Mover("moon", 1, 0f, -1.3f, 0f, 2.3f, 0f, 0f, 0f, 0.12f, 1f, 0f, 0f, 1f), new Mover("crystal", 3, 0f, 0f, 1.15f, 1.55f, 0.12f, 1.5f, 4f, 0.1f, 1f, 0f, 0f, 1f)));
        MOVERS.put(WeaponType.DRAGONS_CROSSBOW, List.of(new Mover("rock", 3, 0f, 0.2f, 1.45f, 1.0f, 0.35f, 1.2f, 3f, 0.1f, 1f, 20f, 0f, 1f), new Mover("ember", 4, 0f, 0f, 0.6f, 0.45f, 0.15f, -3f, 8f, 0.15f, 1f, 0f, 0f, 1f)));
        MOVERS.put(WeaponType.DONNERHAMMER, List.of(
                new Mover("orb", 4, 0f, 0f, 0.5f, 0.95f, 0f, -4f, 6f, 0.05f, 0.8f, 0f, 0f, 1f),
                new Mover("ring", 1, 0f, 0f, 0f, 1.95f, 0f, 0f, 3f, 0.06f, 1f, 20f, 0f, 1f),
                new Mover("ring", 1, 0f, 0f, 0f, 1.45f, 0f, 0f, -4f, 0.06f, 0.8f, -15f, 0f, 1f),
                new Mover("arc", 4, 0f, 0f, 0.75f, 1.83f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 90f)));
        MOVERS.put(WeaponType.SHADOW_BLADE, List.of(new Mover("shard", 5, 0f, 0f, 1.25f, 1.45f, 0.22f, 1.0f, 2f, 0.12f, 1f, 15f, 0f, 1f),
                new Mover("ring", 1, 0f, 0f, 0f, 0.45f, 0f, 0f, 3f, 0.04f, 1f, 0f, 0f, 1f),
                new Mover("ring", 1, 0f, 0f, 0f, 1.45f, 0f, 0f, -4f, 0.08f, 0.55f, 25f, 0f, 1f),
                new Mover("wisp", 8, 0f, 0f, 0.32f, 0.3f, 0f, 6f, 10f, 0f, 0.6f, 0f, 0.03f, 2.4f),
                new Mover("orb", 1, -0.79f, -0.125f, 0.28f, 2.75f, 0f, 5f, 6f, 0.06f, 0.8f, 0f, 0f, 1f),
                new Mover("orb", 1, 0.79f, -0.125f, 0.28f, 2.75f, 0f, -5f, -6f, 0.06f, 0.8f, 0f, 0f, 1f),
                new Mover("eye", 1, 0f, 0f, 0f, 2.85f, 0f, 0f, 0f, 0.08f, 1f, 90f, 0f, 1f)));
        MOVERS.put(WeaponType.POSEIDONS_TRIDENT, List.of(new Mover("ring", 1, 0f, 0f, 0f, 1.2f, 0f, 0f, 2f, 0.35f, 1f, 0f, 0f, 1f), new Mover("ring", 1, 0f, 0f, 0f, 2.3f, 0f, 0f, -3f, 0.25f, 0.7f, 10f, 0f, 1f), new Mover("bubble", 8, 0f, 0f, 0.5f, 0.5f, 0f, 5f, 5f, 0f, 0.8f, 0f, 0.025f, 2.4f)));
        MOVERS.put(WeaponType.BERGSPALTER, List.of(new Mover("rock", 4, 0f, 0f, 1.5f, 1.85f, 0.2f, 0.8f, 2f, 0.1f, 1f, 15f, 0f, 1f),
                new Mover("drip", 2, 0f, 0.6094f, 0f, 0.1875f, 0f, 0f, 0f, 0f, 1f, 0f, -0.012f, 0.375f),
                new Mover("drip", 2, 0f, 0.4844f, 0f, 0.5625f, 0f, 0f, 0f, 0f, 1f, 0f, -0.012f, 0.375f),
                new Mover("drip", 2, 0f, 0.4219f, 0f, 0.9375f, 0f, 0f, 0f, 0f, 1f, 0f, -0.012f, 0.375f),
                new Mover("drip", 2, 0f, 0.2969f, 0f, 1.3125f, 0f, 0f, 0f, 0f, 1f, 0f, -0.012f, 0.1875f)));
        MOVERS.put(WeaponType.CHRONOS_ZEPTER, List.of(new Mover("gear", 3, 0f, 0f, 1.2f, 1.85f, 0.4f, 1.2f, 5f, 0.08f, 1f, 0f, 0f, 1f),
                // Uhrzeiger auf dem Zifferblatt: ticken in Schritten (phase = Startstellung in Grad im Uhrzeigersinn)
                new Mover("hand_s", 1, 0f, 0f, 0f, 0.3f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 0f),
                new Mover("hand_m", 1, 0f, 0f, 0f, 0.32f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 1f, 240f)));
        MOVERS.put(WeaponType.FROST_SCYTHE, List.of(new Mover("shard", 4, 0f, 0f, 1.35f, 1.75f, 0.2f, 1.0f, 3f, 0.12f, 1f, 10f, 0f, 1f)));
    }

    /** Eine Zutat: Vanilla-Material oder Zwischen-Item. */
    private record Ingredient(Material material, String custom, int amount) {
    }

    /** Ein gesetzter Altar und seine Entities (solange der Chunk geladen ist). */
    private static final class Altar {
        String id;
        WeaponType weapon;
        String world;
        int x, y, z;
        float angle;           // Drehung in Grad (Vorderseite zum Spieler)
        ItemDisplay base, item;
        final List<Part> parts = new ArrayList<>();
        final Map<Lang, TextDisplay> labels = new java.util.EnumMap<>(Lang.class);
        Interaction hitbox;
        org.bukkit.entity.Shulker solid;   // unsichtbarer, fester Block: man kann nicht durch den Altar laufen
        ItemDisplay beam;                  // Leuchtstrahl in den Himmel (in der Naehe ausgeblendet)
        boolean busy;
        boolean near;                      // Spieler in der Naehe (alle 10 Ticks geprueft)
        int itemNext;                      // in diesem Tick braucht die schwebende Waffe ein neues Ziel
        Part flash;                        // Donnerhammer: gerade sichtbarer Blitz zwischen zwei Spulen ...
        int flashLeft;                     // ... und wie lange noch (mal 2 Ticks)

        Location ground(World w) {
            return new Location(w, x + 0.5, y, z + 0.5);
        }

        boolean spawned() {
            return hitbox != null && hitbox.isValid();
        }
    }

    private final ArtifactSMP plugin;
    private final NamespacedKey tag;
    private final Map<String, Altar> altars = new LinkedHashMap<>();
    private final Map<WeaponType, List<Ingredient>> recipes = new HashMap<>();
    private final Map<WeaponType, Integer> maxCrafts = new HashMap<>();
    private final Map<WeaponType, Integer> crafts = new HashMap<>();
    private final Map<UUID, Long> lastClick = new HashMap<>();
    private YamlConfiguration cfg;
    private double beamHide;                                            // naeher als so viele Bloecke: Leuchtstrahl ausgeblendet
    private int now;

    public AltarManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.tag = new NamespacedKey(plugin, "altar");
    }

    // ------------------------------------------------------------------ Laden / Speichern

    private File dataFile() {
        return new File(plugin.getDataFolder(), "altars-data.yml");
    }

    /** Umstellung 2.0.45: nur noch das Blutmond-Katana braucht einen Netherstern. */
    private void dropNetherStars() {
        for (WeaponType t : WeaponType.values()) {
            ConfigurationSection ing = t == WeaponType.BLUTMOND_KATANA ? null : cfg.getConfigurationSection("weapons." + t.id + ".ingredients");
            if (ing == null) continue;
            for (String key : ing.getKeys(false)) if (Material.matchMaterial(key) == Material.NETHER_STAR) ing.set(key, null);
        }
    }

    public void load() {
        File f = new File(plugin.getDataFolder(), "altars.yml");
        if (!f.isFile()) plugin.saveResource("altars.yml", false);
        cfg = YamlConfiguration.loadConfiguration(f);
        // neue Rezepte aus Plugin-Updates: alte Datei sichern und ersetzen
        try (java.io.Reader r = new java.io.InputStreamReader(plugin.getResource("altars.yml"), java.nio.charset.StandardCharsets.UTF_8)) {
            int newest = YamlConfiguration.loadConfiguration(r).getInt("config_version", 1);
            int version = cfg.getInt("config_version", 0);
            if (version < newest) {
                File dir = WeaponConfig.backupDir(plugin);
                dir.mkdirs();
                java.nio.file.Files.copy(f.toPath(), new File(dir, "altars.yml." + System.currentTimeMillis() + ".bak").toPath());
                if (version == 3) {
                    dropNetherStars();                                  // nur diese Zutat, eigene Aenderungen in der Datei bleiben
                    cfg.set("config_version", newest);
                    cfg.save(f);
                } else {
                    plugin.saveResource("altars.yml", true);
                    cfg = YamlConfiguration.loadConfiguration(f);
                }
                plugin.getLogger().info("altars.yml auf Version " + newest + " aktualisiert (alte Datei in backups/).");
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("altars.yml-Update fehlgeschlagen: " + ex.getMessage());
        }
        beamHide = cfg.getDouble("beam.hide_radius", 24.0);
        recipes.clear();
        maxCrafts.clear();
        ConfigurationSection ws = cfg.getConfigurationSection("weapons");
        for (WeaponType t : WeaponType.values()) {
            ConfigurationSection s = ws == null ? null : ws.getConfigurationSection(t.id);
            List<Ingredient> list = new ArrayList<>();
            if (s != null) {
                maxCrafts.put(t, s.getInt("max_crafts", 1));
                ConfigurationSection ing = s.getConfigurationSection("ingredients");
                if (ing != null) {
                    for (String key : ing.getKeys(false)) {
                        int n = Math.max(1, ing.getInt(key, 1));
                        if (key.toLowerCase(Locale.ROOT).startsWith("custom:")) {
                            String id = key.substring(7).toLowerCase(Locale.ROOT);
                            if (!IngredientItems.DEFS.containsKey(id)) {
                                plugin.getLogger().warning("altars.yml " + t.id + ": unbekanntes Zwischen-Item " + key);
                                continue;
                            }
                            list.add(new Ingredient(null, id, n));
                        } else {
                            Material m = Material.matchMaterial(key);
                            if (m == null) {
                                plugin.getLogger().warning("altars.yml " + t.id + ": " + key + " gibt es auf diesem Server nicht - Zutat ignoriert.");
                                continue;
                            }
                            list.add(new Ingredient(m, null, n));
                        }
                    }
                }
            }
            list.sort(java.util.Comparator.comparingInt(i -> i.custom() != null ? 0 : 1));   // Zwischen-Items immer oben
            recipes.put(t, list);
        }
        YamlConfiguration d = YamlConfiguration.loadConfiguration(dataFile());
        crafts.clear();
        ConfigurationSection c = d.getConfigurationSection("crafts");
        if (c != null) for (String k : c.getKeys(false)) {
            WeaponType t = WeaponType.byId(k);
            if (t != null) crafts.put(t, c.getInt(k));
        }
        despawnAll();
        altars.clear();
        ConfigurationSection as = d.getConfigurationSection("altars");
        if (as != null) {
            for (String id : as.getKeys(false)) {
                ConfigurationSection s = as.getConfigurationSection(id);
                WeaponType t = s == null ? null : WeaponType.byId(s.getString("weapon"));
                if (t == null) continue;
                Altar a = new Altar();
                a.id = id;
                a.weapon = t;
                a.world = s.getString("world");
                a.x = s.getInt("x");
                a.y = s.getInt("y");
                a.z = s.getInt("z");
                a.angle = (float) s.getDouble("angle");
                altars.put(id, a);
            }
        }
        // alte, liegengebliebene Altar-Entities entfernen und neu aufbauen
        for (World w : Bukkit.getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (e.getPersistentDataContainer().has(tag, PersistentDataType.STRING)) e.remove();
            }
        }
        for (Altar a : altars.values()) {
            World w = Bukkit.getWorld(a.world);
            if (w != null && w.isChunkLoaded(a.x >> 4, a.z >> 4)) spawn(a);
        }
    }

    private void save() {
        YamlConfiguration d = new YamlConfiguration();
        for (Map.Entry<WeaponType, Integer> en : crafts.entrySet()) d.set("crafts." + en.getKey().id, en.getValue());
        for (Altar a : altars.values()) {
            String p = "altars." + a.id + ".";
            d.set(p + "weapon", a.weapon.id);
            d.set(p + "world", a.world);
            d.set(p + "x", a.x);
            d.set(p + "y", a.y);
            d.set(p + "z", a.z);
            d.set(p + "angle", a.angle);
        }
        try {
            d.save(dataFile());
        } catch (Exception ex) {
            plugin.getLogger().warning("altars-data.yml konnte nicht gespeichert werden: " + ex.getMessage());
        }
    }

    public void shutdown() {
        despawnAll();
    }

    // ------------------------------------------------------------------ Entities

    private void mark(Entity e, Altar a) {
        e.setPersistent(false);
        e.getPersistentDataContainer().set(tag, PersistentDataType.STRING, a.id);
    }

    private static Quaternionf yaw(float deg) {
        return new Quaternionf().rotateY((float) Math.toRadians(deg));
    }

    private Lang labelLang() {
        return plugin.languages().def();
    }

    private Component weaponName(WeaponType t, Lang lang) {
        String n = plugin.config(t).loc("item.name", lang, t.id);
        return MM.deserialize("<!italic>" + n);
    }

    private Component labelText(Altar a, Lang l) {
        int max = maxCrafts.getOrDefault(a.weapon, 1);
        int done = crafts.getOrDefault(a.weapon, 0);
        Component c = weaponName(a.weapon, l).decoration(TextDecoration.BOLD, true);
        if (max > 0 && done >= max) {
            c = c.append(Component.newline()).append(Component.text(Messages.t(l, "altar_label_claimed"), NamedTextColor.GRAY));
        } else {
            if (max > 0) c = c.append(Component.newline()).append(Component.text(Messages.t(l, "altar_label_count", done, max), NamedTextColor.GRAY));
            // Rezept: Namen kommen als Uebersetzung vom Client (jeder sieht sie in seiner Sprache)
            c = c.append(Component.newline()).append(Component.text("─── " + Messages.t(l, "altar_recipe") + " ───", NamedTextColor.DARK_GRAY));
            for (Ingredient ing : recipes.getOrDefault(a.weapon, List.of())) {
                c = c.append(Component.newline()).append(Component.text(ing.amount() + "× ", NamedTextColor.GOLD))
                        .append(ingredientName(ing, l));
            }
        }
        return c;
    }

    private Transformation itemTransform(Altar a, Style s, double lift, float spin) {
        Quaternionf front = yaw(a.angle + 180f);
        Vector3f off = new Vector3f((float) s.ox(), (float) (s.oy() + lift), (float) s.oz());
        front.transform(off);
        Quaternionf rot = new Quaternionf(front).rotateY((float) Math.toRadians(spin))
                .rotateXYZ((float) Math.toRadians(s.rx()), (float) Math.toRadians(s.ry()), (float) Math.toRadians(s.rz()));
        return new Transformation(off, rot, new Vector3f(s.scale(), s.scale(), s.scale()), new Quaternionf());
    }

    private void spawn(Altar a) {
        despawn(a);
        World w = Bukkit.getWorld(a.world);
        if (w == null) return;
        Location g = a.ground(w);
        Style s = STYLES.get(a.weapon);
        ItemStack model = new ItemStack(Material.PAPER);
        ItemMeta mm = model.getItemMeta();
        mm.setItemModel(NamespacedKey.fromString("smp:altar_" + a.weapon.id));
        model.setItemMeta(mm);
        a.base = w.spawn(g.clone().add(0, 1.5, 0), ItemDisplay.class, d -> {
            mark(d, a);
            d.setItemStack(model);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(new Transformation(new Vector3f(), yaw(a.angle), new Vector3f(1, 1, 1), new Quaternionf()));
            d.setViewRange(2.5f);
            d.setDisplayWidth(3.2f);
            d.setDisplayHeight(3.2f);
        });
        boolean done = claimed(a.weapon);
        if (!done) a.item = w.spawn(g.clone(), ItemDisplay.class, d -> {
            mark(d, a);
            d.setItemStack(plugin.items().create(a.weapon, labelLang()));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            d.setTransformation(itemTransform(a, s, 0, 0));
            d.setViewRange(2.0f);
            d.setDisplayWidth(3f);
            d.setDisplayHeight(4f);
            d.setInterpolationDuration(4);
        });
        for (Mover mv : MOVERS.getOrDefault(a.weapon, List.of())) {
            ItemStack part = new ItemStack(Material.PAPER);
            ItemMeta pm = part.getItemMeta();
            pm.setItemModel(NamespacedKey.fromString("smp:altar_" + a.weapon.id + "_" + mv.part()));
            part.setItemMeta(pm);
            for (int i = 0; i < mv.count(); i++) {
                final int idx = i;
                final int k = a.parts.size();
                a.parts.add(new Part(mv, i, k, w.spawn(g.clone(), ItemDisplay.class, d -> {
                    mark(d, a);
                    d.setItemStack(part);
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.setTransformation(done ? restTransform(a, mv, k) : isFlash(mv) ? hidden(a, mv, idx) : moverTransform(a, mv, idx, now));
                    d.setViewRange(1.5f);
                    d.setInterpolationDuration(2);
                })));
            }
        }
        // ein Schild pro Sprache, jeder Spieler sieht nur das in seiner Sprache (/language)
        for (Lang lang : Lang.values()) {
            TextDisplay td = w.spawn(g.clone().add(0, s.labelY(), 0), TextDisplay.class, d -> {
                mark(d, a);
                d.setVisibleByDefault(false);
                d.text(labelText(a, lang));
                d.setBillboard(Display.Billboard.CENTER);
                d.setAlignment(TextDisplay.TextAlignment.CENTER);
                d.setShadowed(true);
                d.setLineWidth(320);
                d.setDefaultBackground(false);
                d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));   // kein Kasten, nur schwebender Text
                d.setViewRange(0.6f);
            });
            a.labels.put(lang, td);
            for (Player pl : Bukkit.getOnlinePlayers()) if (plugin.languages().of(pl) == lang) pl.showEntity(plugin, td);
        }
        a.hitbox = w.spawn(g.clone(), Interaction.class, d -> {
            mark(d, a);
            d.setInteractionWidth(3.0f);
            d.setInteractionHeight(3.0f);
            d.setResponsive(true);
        });
        if (cfg.getBoolean("solid", true)) a.solid = spawnSolid(a, w, g);
        if (cfg.getBoolean("beam.enabled", true)) a.beam = spawnBeam(a, w, g);
        sweep(a);
    }

    /** Leuchtstrahl wie beim Leuchtfeuer: 1-Block-Modell, sehr hoch gestreckt, immer voll hell. */
    private ItemDisplay spawnBeam(Altar a, World w, Location g) {
        double base = cfg.getDouble("beam.start_height", 3.2);
        float height = (float) Math.max(16, Math.min(512, w.getMaxHeight() + 64 - (g.getY() + base)));
        ItemStack model = new ItemStack(Material.PAPER);
        ItemMeta m = model.getItemMeta();
        m.setItemModel(NamespacedKey.fromString("smp:altar_" + a.weapon.id + "_beam"));
        model.setItemMeta(m);
        return w.spawn(g.clone().add(0, base, 0), ItemDisplay.class, d -> {
            mark(d, a);
            d.setItemStack(model);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(new Transformation(new Vector3f(0, height / 2f, 0), yaw(a.angle), new Vector3f(1f, height, 1f), new Quaternionf()));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange((float) cfg.getDouble("beam.view_range", 8.0));
            d.setDisplayWidth(2f);
            d.setDisplayHeight(height + 2f);
        });
    }

    /**
     * Ist jemand nah genug, dass sich die Animation lohnt? Und: Strahl fuer Spieler in der Naehe (beam.hide_radius, Standard 24 Bloecke)
     * ausblenden, fuer alle anderen zeigen.
     */
    private void look(Altar a, boolean beam) {
        double x = a.hitbox.getX(), y = a.hitbox.getY(), z = a.hitbox.getZ();
        beam &= a.beam != null && a.beam.isValid();
        a.near = false;
        for (Player p : a.hitbox.getWorld().getPlayers()) {
            double dx = p.getX() - x, dy = p.getY() - y, dz = p.getZ() - z, d = dx * dx + dy * dy + dz * dz;
            if (d < 48 * 48) a.near = true;
            else if (!beam) continue;
            boolean close = d < beamHide * beamHide;
            if (!beam || close != p.canSee(a.beam)) continue;
            if (close) p.hideEntity(plugin, a.beam);
            else p.showEntity(plugin, a.beam);
        }
    }

    /** Unsichtbarer Shulker (vergroessert) als feste Kollision: SOLID_SIZE breit, oben auf SOLID_TOP Bloecken Hoehe. */
    private static final double SOLID_SIZE = 2.7, SOLID_TOP = 1.5;

    private org.bukkit.entity.Shulker spawnSolid(Altar a, World w, Location g) {
        try {
            return w.spawn(g.clone().add(0, SOLID_TOP - SOLID_SIZE, 0), org.bukkit.entity.Shulker.class, sh -> {
                mark(sh, a);
                sh.setAI(false);
                sh.setGravity(false);
                sh.setSilent(true);
                sh.setInvisible(true);
                sh.setInvulnerable(true);      // steckt zur Haelfte im Boden: sonst meldet der Server ununterbrochen Erstickungsschaden
                sh.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.INVISIBILITY,
                        org.bukkit.potion.PotionEffect.INFINITE_DURATION, 0, false, false, false));
                sh.setRemoveWhenFarAway(false);
                sh.setCanPickupItems(false);
                sh.setCollidable(true);
                sh.setPeek(0f);
                var attr = sh.getAttribute(org.bukkit.attribute.Attribute.SCALE);
                if (attr != null) attr.setBaseValue(SOLID_SIZE);
            });
        } catch (Throwable t) {
            plugin.getLogger().warning("Altar-Kollision konnte nicht gesetzt werden: " + t.getMessage());
            return null;
        }
    }

    private boolean claimed(WeaponType t) {
        int max = maxCrafts.getOrDefault(t, 1);
        return max > 0 && crafts.getOrDefault(t, 0) >= max;
    }


    /** Position/Drehung eines beweglichen Teils zum Zeitpunkt t (Spiel-Ticks). */
    private Transformation moverTransform(Altar a, Mover mv, int i, int t) {
        double deg = i * 360.0 / mv.count() + (double) mv.speed() * t + mv.phase(), laps = mv.laps(i, t);
        double th = Math.toRadians(deg);
        Vector3f pos = new Vector3f((float) (mv.cx() + mv.radius() * Math.cos(th)),
                (float) (mv.height() + i * mv.heightStep() + mv.bob() * Math.sin(t * 0.1 + i)
                        + (mv.rise() != 0 ? (laps - Math.floor(laps)) * mv.range() : 0)),
                (float) (mv.cz() + mv.radius() * Math.sin(th)));
        yaw(a.angle + 180f).transform(pos);
        boolean radial = mv.speed() == 0 && mv.spin() == 0 && mv.radius() > 0;
        double yawDeg = radial ? -deg : (double) mv.spin() * t % 360 + i * 37;
        if (mv.part().equals("drip")) yawDeg = 0;          // Lavatropfen bleiben flach vor der Lava
        if (mv.clock() > 0) yawDeg = -(Math.floorDiv(t, mv.clock()) * 6 + mv.phase());       // springt jeweils 6 Grad im Uhrzeigersinn (= negativ)
        Quaternionf rot = yaw(a.angle).rotateY((float) Math.toRadians(yawDeg))
                .rotateX((float) Math.toRadians(mv.tilt()));
        return new Transformation(pos, rot, new Vector3f(mv.scale(), mv.scale(), mv.scale()), new Quaternionf());
    }

    /** Blitz-Teile (Lichtboegen) sind meist unsichtbar und blitzen zufaellig kurz auf. */
    private static boolean isFlash(Mover mv) {
        return mv.part().startsWith("arc");
    }

    private Transformation hidden(Altar a, Mover mv, int i) {
        Transformation t = moverTransform(a, mv, i, 0);
        return new Transformation(t.getTranslation(), t.getLeftRotation(), new Vector3f(), new Quaternionf());
    }

    private static final java.util.Set<String> LONG_PARTS = java.util.Set.of("shard", "crystal", "wisp", "moon", "bubble", "rock", "ember");

    /** Nach dem Schmieden: Teil liegt neben dem Altar auf dem Boden. k = laufende Nummer aller Teile. */
    private Transformation restTransform(Altar a, Mover mv, int k) {
        if (mv.clock() > 0) return moverTransform(a, mv, 0, 0);   // Uhrzeiger bleiben auf dem Zifferblatt
        int total = 0;
        for (Mover m : MOVERS.getOrDefault(a.weapon, List.of())) total += m.count();
        double th = Math.toRadians(k * 360.0 / Math.max(1, total) + 23);
        double r = 1.62 + (k % 3) * 0.12;
        Vector3f pos = new Vector3f((float) (r * Math.cos(th)), 0.06f, (float) (r * Math.sin(th)));
        yaw(a.angle + 180f).transform(pos);
        Quaternionf rot = yaw(a.angle).rotateY((float) Math.toRadians(k * 71 + 15));
        if (LONG_PARTS.contains(mv.part())) rot.rotateX((float) Math.toRadians(90));
        float sc = isFlash(mv) ? 0f : mv.scale();
        return new Transformation(pos, rot, new Vector3f(sc, sc, sc), new Quaternionf());
    }

    /** Nach dem Schmieden: Waffe verschwindet, schwebende Teile fallen auf den Boden. */
    private void collapse(Altar a) {
        if (a.item != null && a.item.isValid()) a.item.remove();
        a.item = null;
        if (!a.spawned()) return;
        World w = a.hitbox.getWorld();
        Location g = a.hitbox.getLocation();
        for (Part p : a.parts) if (p.d.isValid()) moveTo(p.d, restTransform(a, p.mv, p.k), 10 + (p.k % 4) * 3);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            w.playSound(g, Sound.BLOCK_STONE_FALL, 1.2f, 0.7f);
            w.playSound(g, Sound.BLOCK_ANVIL_LAND, 0.4f, 0.6f);
            Fx.particle("CLOUD", g.clone().add(0, 0.2, 0), 30, 1.4, 0.1, 1.4, 0.02);
        }, 14L);
    }

    /** Gehoert dieses Entity zum aktuell gespawnten Satz des Altars? */
    private static boolean owned(Altar a, Entity e) {
        if (e.equals(a.base) || e.equals(a.item) || e.equals(a.hitbox) || e.equals(a.solid) || e.equals(a.beam)) return true;
        for (Part p : a.parts) if (e.equals(p.d)) return true;
        return a.labels.containsValue(e);
    }

    /** Entfernt liegengebliebene Altar-Entities (z. B. von einem frueheren Laden), die nicht mehr animiert werden. */
    private int sweep(Altar a) {
        World w = Bukkit.getWorld(a.world);
        if (w == null || !w.isChunkLoaded(a.x >> 4, a.z >> 4)) return 0;
        int n = 0;
        for (Entity e : w.getNearbyEntities(a.ground(w).add(0, 2, 0), 4, 5, 4)) {
            String id = e.getPersistentDataContainer().get(tag, PersistentDataType.STRING);
            if (id == null) continue;
            if (id.equals(a.id) ? !owned(a, e) : !altars.containsKey(id)) {
                e.remove();
                n++;
            }
        }
        if (n > 0) plugin.getLogger().info("Altar " + a.id + ": " + n + " verwaiste Entities entfernt.");
        return n;
    }

    private void despawn(Altar a) {
        for (Part p : a.parts) if (p.d.isValid()) p.d.remove();
        a.parts.clear();
        a.flash = null;
        a.flashLeft = 0;
        for (TextDisplay td : a.labels.values()) if (td != null && td.isValid()) td.remove();
        a.labels.clear();
        for (Entity e : new Entity[]{a.base, a.item, a.hitbox, a.solid, a.beam}) if (e != null && e.isValid()) e.remove();
        a.solid = null;
        a.beam = null;
        a.base = null;
        a.item = null;
        a.hitbox = null;
    }

    private void despawnAll() {
        for (Altar a : altars.values()) despawn(a);
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent e) {
        Chunk c = e.getChunk();
        for (Altar a : altars.values()) {
            if ((a.x >> 4) == c.getX() && (a.z >> 4) == c.getZ() && a.world.equals(c.getWorld().getName())) {
                Bukkit.getScheduler().runTask(plugin, () -> spawn(a));
            }
        }
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent e) {
        Chunk c = e.getChunk();
        for (Altar a : altars.values()) {
            if ((a.x >> 4) == c.getX() && (a.z >> 4) == c.getZ() && a.world.equals(c.getWorld().getName())) despawn(a);
        }
    }

    /** Jeden Tick: Teile und Waffe bewegen, Partikel. Nur Altaere mit jemandem in der Naehe. */
    public void tick() {
        now++;
        int turn = 0;
        for (Altar a : altars.values()) {
            int t = now + 7 * turn++;                       // nicht alle Altaere im selben Tick pruefen
            if (!a.spawned()) continue;
            if (t % 100 == 0) sweep(a);                     // alle 5 Sekunden aufraeumen
            if (t % 10 == 0) look(a, t % 20 == 0);
            if (!a.near) continue;
            Style s = STYLES.get(a.weapon);
            if (!a.busy && now >= a.itemNext && (s.bob() > 0 || s.spin() != 0) && a.item != null && a.item.isValid()) {
                int from = now - 4, to = from + (now > a.itemNext ? 4 : 10);
                moveTo(a.item, itemTransform(a, s, s.bob() * Math.sin(to * 0.04), (float) ((double) s.spin() * to % 360)), to - from);
                a.itemNext = now + to - from;
            }
            if (!claimed(a.weapon)) {
                boolean arcs = false;
                for (Part p : a.parts) {
                    if (isFlash(p.mv)) arcs = true;
                    else if (now >= p.next && p.d.isValid()) advance(a, p);
                }
                if (arcs && t % 2 == 0) flash(a);
            }
            if (t % 10 == 5) ambient(a, s);
        }
    }

    /** Der Client gleitet in so vielen Ticks geradeaus dorthin. 0 = sofort dort */
    private static void moveTo(ItemDisplay d, Transformation t, int ticks) {
        d.setInterpolationDelay(0);
        d.setInterpolationDuration(ticks);
        d.setTransformation(t);
    }

    /** Naechstes Stueck Weg. Zu sehen ist immer der Stand von vor 2 Ticks. */
    private void advance(Altar a, Part p) {
        Mover mv = p.mv;
        if (mv.clock() > 0) {                               // Uhrzeiger: nur, wenn er weiterspringt
            p.next = (now / mv.clock() + 1) * mv.clock();
            moveTo(p.d, moverTransform(a, mv, p.i, now), 2);
            return;
        }
        int from = now - 2, to = from + (now > p.next ? 2 + p.k % p.step : p.step);      // nach einer Pause schnell aufholen, dabei gleich versetzt
        boolean jump = false;
        if (mv.rise() != 0) {                               // oben bzw. unten angekommen: von vorn
            int last = from;
            while (last < to && Math.floor(mv.laps(p.i, last + 1)) == Math.floor(mv.laps(p.i, from))) last++;
            if (last == from) {
                to = from + 2;
                jump = mv.rise() < 0;                       // faellt ein Teil und springt nach oben: ohne Uebergang (sonst sieht man es hochfliegen)
            } else to = last;
        }
        moveTo(p.d, moverTransform(a, mv, p.i, to), jump ? 0 : to - from);
        p.next = now + to - from;
    }

    /** Lichtboegen am Donnerhammer: zufaellig blitzt kurz einer auf. */
    private void flash(Altar a) {
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        if (a.flashLeft > 0 && --a.flashLeft == 0) {
            if (a.flash.d.isValid()) a.flash.d.setTransformation(hidden(a, a.flash.mv, a.flash.i));
            a.flash = null;
        }
        if (a.flash != null || a.busy) return;
        for (Part p : a.parts) {
            if (!isFlash(p.mv) || rnd.nextDouble() >= 0.1 / p.mv.count() || !p.d.isValid()) continue;
            a.flash = p;
            a.flashLeft = 1 + rnd.nextInt(2);
            Transformation t = moverTransform(a, p.mv, p.i, 0);
            Quaternionf r = new Quaternionf(t.getLeftRotation());
            if (rnd.nextBoolean()) r.rotateX((float) Math.PI);
            p.d.setInterpolationDuration(0);
            p.d.setTransformation(new Transformation(t.getTranslation(), r, t.getScale(), new Quaternionf()));
            Location mid = a.hitbox.getLocation().add(t.getTranslation().x, t.getTranslation().y, t.getTranslation().z);
            Fx.particle("ELECTRIC_SPARK", mid, 14, 0.4, 0.15, 0.4, 0.05);
            if (rnd.nextInt(3) == 0) Fx.sound(mid, Sound.BLOCK_COPPER_BULB_TURN_ON, 0.6f, 1.6f);
            return;
        }
    }

    private void ambient(Altar a, Style s) {
        double x = a.hitbox.getX(), y = a.hitbox.getY() + s.oy() + 0.2, z = a.hitbox.getZ();
        if ("DUST".equals(s.particle())) Particles.add(a.hitbox.getWorld(), Particles.dust(s.color().asRGB(), 1.2f), x, y, z, 4, 0.5, 0.6, 0.5, 0);
        else Particles.add(a.hitbox.getWorld(), Particles.named(s.particle()), x, y, z, 3, 0.6, 0.6, 0.6, 0.01);
    }

    // ------------------------------------------------------------------ Klicks

    /** Wurde gerade ein Altar angeklickt? (Damit Waffen-Faehigkeiten nicht mit ausloesen.) */
    public boolean recentlyClicked(Player p) {
        Long t = lastClick.get(p.getUniqueId());
        return t != null && System.currentTimeMillis() - t < 300;
    }

    private Altar altarOf(Entity e) {
        // Altaere bestehen nur aus diesen Entities; so kostet die Abfrage bei Mobs und Spielern nichts
        if (!(e instanceof Interaction || e instanceof org.bukkit.entity.Shulker || e instanceof Display)) return null;
        String id = e.getPersistentDataContainer().get(tag, PersistentDataType.STRING);
        return id == null ? null : altars.get(id);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEntityEvent e) {
        Altar a = altarOf(e.getRightClicked());
        if (a == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        lastClick.put(p.getUniqueId(), System.currentTimeMillis());
        if (e.getHand() != EquipmentSlot.HAND) return;
        use(p, a, p.isSneaking());
    }

    /** Der unsichtbare Kollisions-Shulker nimmt nie Schaden (Feuer, Ersticken, Explosionen ...). */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onAltarDamage(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!(e instanceof EntityDamageByEntityEvent) && altarOf(e.getEntity()) != null) e.setCancelled(true);
    }

    /** Mobs/Effekte sollen den Kollisions-Shulker nicht anvisieren oder Traenke darauf wirken. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onAltarTarget(org.bukkit.event.entity.EntityTargetEvent e) {
        if (e.getTarget() != null && altarOf(e.getTarget()) != null) e.setCancelled(true);
    }

    /** Linksklick auf den Altar: nur Rezept zeigen, kein Schaden. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onHitAltar(EntityDamageByEntityEvent e) {
        Altar a = altarOf(e.getEntity());
        if (a == null) return;
        e.setCancelled(true);
        if (e.getDamager() instanceof Player p) {
            lastClick.put(p.getUniqueId(), System.currentTimeMillis());
            use(p, a, true);
        }
    }

    // ------------------------------------------------------------------ Rezept pruefen / schmieden

    private boolean matches(ItemStack it, Ingredient ing) {
        if (it == null || it.getType().isAir()) return false;
        String custom = IngredientItems.idOf(it);
        if (ing.custom() != null) return ing.custom().equals(custom);
        if (it.getType() != ing.material() || custom != null) return false;
        return plugin.items().identify(it) == null;           // Artefakte zaehlen nie als normale Zutat
    }

    /** Inventar-Plaetze, die als Zutat zaehlen: Hauptinventar + Zweithand (keine Ruestung). */
    private static List<Integer> slots(PlayerInventory inv) {
        List<Integer> s = new ArrayList<>();
        for (int i = 0; i < 36; i++) s.add(i);
        s.add(40);
        return s;
    }

    private int count(PlayerInventory inv, Ingredient ing) {
        int n = 0;
        for (int i : slots(inv)) {
            ItemStack it = inv.getItem(i);
            if (matches(it, ing)) n += it.getAmount();
        }
        return n;
    }

    private void take(PlayerInventory inv, Ingredient ing) {
        int left = ing.amount();
        for (int i : slots(inv)) {
            if (left <= 0) break;
            ItemStack it = inv.getItem(i);
            if (!matches(it, ing)) continue;
            int t = Math.min(left, it.getAmount());
            left -= t;
            if (t >= it.getAmount()) inv.setItem(i, null);
            else {
                it.setAmount(it.getAmount() - t);
                inv.setItem(i, it);
            }
        }
    }

    private Component ingredientName(Ingredient ing, Lang lang) {
        if (ing.custom() != null) {
            IngredientItems.Def d = IngredientItems.DEFS.get(ing.custom());
            return MM.deserialize("<!italic>" + d.color() + MM.escapeTags(lang == Lang.DE ? d.nameDe() : d.nameEn()));
        }
        return Component.translatable(ing.material().translationKey(), NamedTextColor.WHITE);
    }

    private void use(Player p, Altar a, boolean onlyShow) {
        Lang l = plugin.languages().of(p);
        int max = maxCrafts.getOrDefault(a.weapon, 1);
        int done = crafts.getOrDefault(a.weapon, 0);
        if (max > 0 && done >= max) {
            p.sendMessage(Component.text(Messages.t(l, "altar_claimed_prefix"), NamedTextColor.RED)
                    .append(weaponName(a.weapon, l))
                    .append(Component.text(Messages.t(l, "altar_claimed_suffix", done, max), NamedTextColor.RED)));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
            return;
        }
        if (a.busy) {
            p.sendMessage(Component.text(Messages.t(l, "altar_busy"), NamedTextColor.GRAY));
            return;
        }
        List<Ingredient> rec = recipes.getOrDefault(a.weapon, List.of());
        PlayerInventory inv = p.getInventory();
        boolean complete = !rec.isEmpty();
        List<Component> lines = new ArrayList<>();
        for (Ingredient ing : rec) {
            int have = count(inv, ing);
            boolean ok = have >= ing.amount();
            complete &= ok;
            lines.add(Component.text(ok ? " ✔ " : " ✘ ", ok ? NamedTextColor.GREEN : NamedTextColor.RED)
                    .append(Component.text(ing.amount() + "x ", NamedTextColor.GRAY))
                    .append(ingredientName(ing, l))
                    .append(Component.text("  (" + Math.min(have, ing.amount()) + "/" + ing.amount() + ")", ok ? NamedTextColor.DARK_GREEN : NamedTextColor.DARK_GRAY)));
        }
        if (onlyShow || !complete) {
            p.sendMessage(Component.empty());
            p.sendMessage(weaponName(a.weapon, l).decoration(TextDecoration.BOLD, true)
                    .append(Component.text(" - " + Messages.t(l, "altar_recipe"), NamedTextColor.GRAY)));
            lines.forEach(p::sendMessage);
            if (!onlyShow) {
                p.sendMessage(Component.text(Messages.t(l, "altar_missing"), NamedTextColor.RED));
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.6f);
            } else {
                p.sendMessage(Component.text(Messages.t(l, complete ? "altar_ready" : "altar_hint"), complete ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            }
            return;
        }
        // alles da: Zutaten nehmen (leere Eimer zurueck) und Ritual starten
        int buckets = 0;
        for (Ingredient ing : rec) {
            take(inv, ing);
            if (ing.material() == Material.WATER_BUCKET || ing.material() == Material.LAVA_BUCKET) buckets += ing.amount();
        }
        if (buckets > 0) give(p, new ItemStack(Material.BUCKET, buckets));
        ritual(p, a);
    }

    private void give(Player p, ItemStack it) {
        for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItemNaturally(p.getLocation(), rest);
    }

    private void ritual(Player p, Altar a) {
        a.busy = true;
        Style s = STYLES.get(a.weapon);
        World w = a.hitbox.getWorld();
        Location g = a.hitbox.getLocation();
        w.playSound(g, Sound.BLOCK_BEACON_POWER_SELECT, 1.5f, 0.6f);
        w.playSound(g, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1.5f, 0.8f);
        new org.bukkit.scheduler.BukkitRunnable() {
            int k = 0;

            @Override
            public void run() {
                k++;
                if (!a.spawned()) {
                    cancel();
                    a.busy = false;
                    finish(p, a);
                    return;
                }
                double lift = Math.min(1.0, k / 40.0) * 0.8;
                if (a.item != null && a.item.isValid()) {
                    a.item.setInterpolationDelay(0);
                    a.item.setInterpolationDuration(2);
                    a.item.setTransformation(itemTransform(a, s, lift, k * k * 0.25f));
                }
                Location c = g.clone().add(0, s.oy() + lift, 0);
                for (int i = 0; i < 3; i++) {
                    double ang = k * 0.35 + i * 2.094;
                    double r = 2.2 - Math.min(2.0, k / 30.0);
                    Particles.add(w, Particles.dust(s.color().asRGB(), 1.5f), c.getX() + Math.cos(ang) * r, c.getY() - 0.6 + (k % 20) / 20.0, c.getZ() + Math.sin(ang) * r,
                            2, 0.05, 0.05, 0.05, 0);
                }
                Fx.particle("ENCHANT", c, 10, 1.2, 1.0, 1.2, 0.5);
                if (k % 10 == 0) w.playSound(g, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.2f, 0.6f + k / 60f);
                if (k >= 60) {
                    cancel();
                    w.strikeLightningEffect(c);
                    Fx.particle("EXPLOSION_EMITTER", c, 1, 0, 0, 0, 1);
                    Fx.particle("TOTEM_OF_UNDYING", c, 80, 0.6, 0.8, 0.6, 0.5);
                    w.playSound(g, Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.2f, 1f);
                    a.busy = false;
                    finish(p, a);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }


    private void finish(Player p, Altar a) {
        crafts.merge(a.weapon, 1, Integer::sum);
        save();
        if (p.isOnline()) {
            Lang l = plugin.languages().of(p);
            give(p, plugin.items().create(a.weapon, l));
            p.sendMessage(Component.text(Messages.t(l, "altar_forged"), NamedTextColor.GREEN).append(weaponName(a.weapon, l)));
        } else {
            World w = Bukkit.getWorld(a.world);
            if (w != null) w.dropItemNaturally(a.ground(w).add(0, 1, 0), plugin.items().create(a.weapon, labelLang()));
        }
        if (cfg.getBoolean("broadcast", true)) {
            for (Player o : Bukkit.getOnlinePlayers()) {
                Lang l = plugin.languages().of(o);
                o.sendMessage(Component.text(p.getName(), NamedTextColor.GOLD)
                        .append(Component.text(Messages.t(l, "altar_broadcast"), NamedTextColor.YELLOW))
                        .append(weaponName(a.weapon, l)));
            }
        }
        refreshLabels();
        if (claimed(a.weapon)) collapse(a);
        if (a.item != null && a.item.isValid()) a.item.setTransformation(itemTransform(a, STYLES.get(a.weapon), 0, 0));      // noch eine zu haben: zurueck an ihren Platz
    }

    private void refreshLabels() {
        for (Altar a : altars.values()) {
            for (Map.Entry<Lang, TextDisplay> en : a.labels.entrySet()) {
                if (en.getValue() != null && en.getValue().isValid()) en.getValue().text(labelText(a, en.getKey()));
            }
        }
    }

    /** Schilder in der Sprache des Spielers zeigen (beim Beitritt und nach /language). */
    public void updateVisibility(Player p) {
        Lang l = plugin.languages().of(p);
        for (Altar a : altars.values()) {
            for (Map.Entry<Lang, TextDisplay> en : a.labels.entrySet()) {
                TextDisplay td = en.getValue();
                if (td == null || !td.isValid()) continue;
                if (en.getKey() == l) p.showEntity(plugin, td);
                else p.hideEntity(plugin, td);
            }
        }
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) updateVisibility(p);
        }, 5L);
    }

    /** /load: Waffen-Items auf den Altaeren und Texte neu aufbauen. */
    public void reload() {
        load();
    }

    // ------------------------------------------------------------------ /altar

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        Lang l = plugin.languages().of(s);
        if (!s.hasPermission("artifactsmp.admin")) {
            s.sendMessage(Component.text(Messages.t(l, "no_permission"), NamedTextColor.RED));
            return true;
        }
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "place" -> {
                // /a altar place <waffe>                       -> an der eigenen Position
                // /a altar place <waffe> <x> <y> <z> [welt] [blickrichtung] -> an Koordinaten (auch aus der Konsole)
                boolean coords = args.length >= 5;
                if (args.length < 2 || (!coords && !(s instanceof Player))) {
                    s.sendMessage(Component.text("/a altar place <" + String.join("|", ids()) + "> [x y z [welt] [yaw]]", NamedTextColor.GRAY));
                    return true;
                }
                WeaponType t = WeaponType.byId(args[1].toLowerCase(Locale.ROOT));
                if (t == null) {
                    s.sendMessage(Component.text(Messages.t(l, "altar_unknown", args[1]), NamedTextColor.RED));
                    return true;
                }
                if (coords) {
                    org.bukkit.World cw = args.length >= 6 ? Bukkit.getWorld(args[5])
                            : (s instanceof Player pp ? pp.getWorld() : Bukkit.getWorlds().get(0));
                    if (cw == null) { s.sendMessage(Component.text("Welt nicht gefunden: " + args[5], NamedTextColor.RED)); return true; }
                    try {
                        Altar a = new Altar();
                        a.id = t.id + "-" + Long.toString(System.currentTimeMillis(), 36);
                        a.weapon = t;
                        a.world = cw.getName();
                        a.x = (int) Math.floor(Double.parseDouble(args[2]));
                        a.y = (int) Math.floor(Double.parseDouble(args[3]));
                        a.z = (int) Math.floor(Double.parseDouble(args[4]));
                        float yaw = args.length >= 7 ? Float.parseFloat(args[6]) : 0f;
                        a.angle = -Math.round(yaw / 90f) * 90f;
                        altars.put(a.id, a);
                        save();
                        spawn(a);
                        s.sendMessage(Component.text(Messages.t(l, "altar_placed"), NamedTextColor.GREEN).append(weaponName(t, l))
                                .append(Component.text(" @ " + a.x + " " + a.y + " " + a.z, NamedTextColor.GRAY)));
                    } catch (NumberFormatException e) {
                        s.sendMessage(Component.text("Koordinaten muessen Zahlen sein.", NamedTextColor.RED));
                    }
                    return true;
                }
                Player p = (Player) s;
                Location loc = p.getLocation();
                Altar a = new Altar();
                a.id = t.id + "-" + Long.toString(System.currentTimeMillis(), 36);
                a.weapon = t;
                a.world = loc.getWorld().getName();
                a.x = loc.getBlockX();
                a.y = loc.getBlockY();
                a.z = loc.getBlockZ();
                a.angle = -Math.round(loc.getYaw() / 90f) * 90f;      // Vorderseite zum Spieler
                altars.put(a.id, a);
                save();
                spawn(a);
                p.teleport(loc.clone().add(loc.getDirection().setY(0).normalize().multiply(-2.5)));
                s.sendMessage(Component.text(Messages.t(l, "altar_placed"), NamedTextColor.GREEN).append(weaponName(t, l)));
            }
            case "remove" -> {
                // /altar remove            -> naechster Altar (6 Bloecke)
                // /altar remove <waffe>    -> alle Altaere dieser Waffe
                // /altar remove all        -> alle Altaere
                List<Altar> targets = new ArrayList<>();
                if (args.length >= 2) {
                    String what = args[1].toLowerCase(Locale.ROOT);
                    WeaponType t = WeaponType.byId(what);
                    if (!what.equals("all") && t == null) {
                        s.sendMessage(Component.text(Messages.t(l, "altar_unknown", args[1]), NamedTextColor.RED));
                        return true;
                    }
                    for (Altar a : altars.values()) if (what.equals("all") || a.weapon == t) targets.add(a);
                } else if (s instanceof Player p) {
                    Altar best = null;
                    double bd = 6 * 6;
                    for (Altar a : altars.values()) {
                        World w = Bukkit.getWorld(a.world);
                        if (w == null || !w.equals(p.getWorld())) continue;
                        double d = a.ground(w).distanceSquared(p.getLocation());
                        if (d < bd) {
                            bd = d;
                            best = a;
                        }
                    }
                    if (best != null) targets.add(best);
                } else {
                    s.sendMessage(Component.text("/a altar remove <" + String.join("|", ids()) + "|all>", NamedTextColor.GRAY));
                    return true;
                }
                if (targets.isEmpty()) {
                    s.sendMessage(Component.text(Messages.t(l, "altar_none_near"), NamedTextColor.RED));
                    return true;
                }
                for (Altar a : targets) {
                    despawn(a);
                    altars.remove(a.id);
                    s.sendMessage(Component.text(Messages.t(l, "altar_removed"), NamedTextColor.GREEN).append(weaponName(a.weapon, l))
                            .append(Component.text("  " + a.world + " " + a.x + " " + a.y + " " + a.z, NamedTextColor.GRAY)));
                }
                save();
            }
            case "reset" -> {
                WeaponType t = args.length < 2 ? null : WeaponType.byId(args[1].toLowerCase(Locale.ROOT));
                if (args.length >= 2 && args[1].equalsIgnoreCase("all")) crafts.clear();
                else if (t != null) crafts.remove(t);
                else {
                    s.sendMessage(Component.text("/a altar reset <" + String.join("|", ids()) + "|all>", NamedTextColor.GRAY));
                    return true;
                }
                save();
                for (Altar a : altars.values()) if (a.spawned()) spawn(a);   // Rezept wieder anzeigen
                s.sendMessage(Component.text(Messages.t(l, "altar_reset"), NamedTextColor.GREEN));
            }
            default -> {
                s.sendMessage(Component.text(Messages.t(l, "altar_list", altars.size()), NamedTextColor.GOLD));
                for (Altar a : altars.values()) {
                    int max = maxCrafts.getOrDefault(a.weapon, 1);
                    s.sendMessage(Component.text(" - ", NamedTextColor.GRAY).append(weaponName(a.weapon, l))
                            .append(Component.text("  " + a.world + " " + a.x + " " + a.y + " " + a.z + "  ("
                                    + crafts.getOrDefault(a.weapon, 0) + "/" + (max > 0 ? max : "∞") + ")", NamedTextColor.GRAY)));
                }
                s.sendMessage(Component.text("/a altar place <waffe> | remove [waffe|all] | reset <waffe|all> | list", NamedTextColor.DARK_GRAY));
            }
        }
        return true;
    }

    private static List<String> ids() {
        List<String> l = new ArrayList<>();
        for (WeaponType t : WeaponType.values()) if (STYLES.containsKey(t)) l.add(t.id);
        return l;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String o : List.of("place", "remove", "reset", "list")) if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(o);
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("place") || args[0].equalsIgnoreCase("reset") || args[0].equalsIgnoreCase("remove"))) {
            List<String> ids = ids();
            if (!args[0].equalsIgnoreCase("place")) ids.add("all");
            for (String o : ids) if (o.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(o);
        }
        return out;
    }

    /** wie oft die Waffe schon geschmiedet wurde */
    public int crafted(WeaponType t) {
        return crafts.getOrDefault(t, 0);
    }

    /** Hoechstzahl (0 = unbegrenzt) */
    public int maxCrafts(WeaponType t) {
        return maxCrafts.getOrDefault(t, 1);
    }

    /** kann die Waffe noch geschmiedet werden? */
    public boolean forgeable(WeaponType t) {
        return !claimed(t);
    }

    /** Orte der Altaere dieser Waffe */
    public List<org.bukkit.Location> altarLocations(WeaponType t) {
        List<org.bukkit.Location> out = new ArrayList<>();
        for (Altar a : altars.values()) {
            if (a.weapon != t) continue;
            org.bukkit.World w = Bukkit.getWorld(a.world);
            if (w != null) out.add(new org.bukkit.Location(w, a.x + 0.5, a.y, a.z + 0.5));
        }
        return out;
    }

    /** Struktur wurde gedreht: Altaere am alten Goldblock (3 Bloecke Umkreis) an den neuen setzen und mitdrehen. */
    public void moveWithStructure(World w, int ox, int oy, int oz, int nx, int ny, int nz, int turns) {
        boolean moved = false;
        for (Altar a : altars.values()) {
            int dx = a.x - ox, dz = a.z - oz;
            if (!w.getName().equals(a.world) || Math.abs(dx) > 3 || Math.abs(dz) > 3 || Math.abs(a.y - oy) > 3) continue;
            despawn(a);
            for (int i = 0; i < (turns & 3); i++) { int t = dx; dx = -dz; dz = t; }      // 90 Grad im Uhrzeigersinn
            a.x = nx + dx;
            a.y += ny - oy;
            a.z = nz + dz;
            a.angle = (a.angle - 90f * (turns & 3)) % 360f;
            moved = true;
            if (w.isChunkLoaded(a.x >> 4, a.z >> 4)) spawn(a);
            plugin.getLogger().info("Altar " + a.id + " mit der Struktur gedreht: jetzt bei " + a.x + " " + a.y + " " + a.z);
        }
        if (moved) save();
    }

    /** Schmiede-Zaehler einer Waffe zuruecksetzen (wie /a altar reset) */
    public void resetCrafts(WeaponType t) {
        crafts.remove(t);
        save();
        for (Altar a : altars.values()) if (a.spawned()) spawn(a);
    }

    /** Fuer Tests: Anzahl gesetzter Altaere. */
    public int size() {
        return altars.size();
    }
}
