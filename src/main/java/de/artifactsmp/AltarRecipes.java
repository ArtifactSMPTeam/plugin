package de.artifactsmp;

import org.bukkit.Material;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rezepte der Waffen am Altar, einstellbar in der config.yml unter weapon_recipes. Dort steht je Waffe eine Liste und kein Abschnitt,
 * denn in Abschnitte schreibt das Plugin fehlende Eintraege beim Laden wieder hinein - geloeschte Zutaten kaemen zurueck.
 */
final class AltarRecipes {
    static final String PATH = "weapon_recipes";
    private static final Pattern NAME_FIRST = Pattern.compile("(.+?)[\\s:]+x?(\\d+)"), AMOUNT_FIRST = Pattern.compile("(\\d+)\\s*x?\\s+(.+)");

    /** Eine Zutat: Vanilla-Material oder Zwischen-Item. */
    record Ingredient(Material material, String custom, int amount) {
    }

    private final ArtifactSMP plugin;
    private final Map<WeaponType, List<Ingredient>> recipes = new EnumMap<>(WeaponType.class);
    private final List<String> errors = new ArrayList<>();

    AltarRecipes(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    List<Ingredient> of(WeaponType t) {
        return recipes.getOrDefault(t, List.of());
    }

    /** Tippfehler aus dem letzten Laden, z. B. "shadow_blade: NETHERIT_INGOT" */
    List<String> errors() {
        return errors;
    }

    void load() {
        FileConfiguration c = plugin.getConfig();
        Configuration standard = c.getDefaults();
        errors.clear();
        for (WeaponType t : WeaponType.values()) {
            List<String> wrong = new ArrayList<>();
            List<Ingredient> list = parse(c.get(PATH + "." + t.id), wrong);
            if (!wrong.isEmpty()) {                                     // nicht einfach weglassen, sonst waere die Waffe billiger
                errors.add(t.id + ": " + String.join(", ", wrong));
                plugin.getLogger().warning("config.yml " + PATH + "." + t.id + ": " + String.join(", ", wrong)
                        + " gibt es nicht oder die Anzahl fehlt - bis das behoben ist, gilt das Standardrezept.");
                list = standard == null ? List.of() : parse(standard.get(PATH + "." + t.id), new ArrayList<>());
            }
            recipes.put(t, list);
        }
    }

    /** Liste mit "ITEM: Anzahl" je Zeile. Auch erlaubt: "ITEM 3", "3x ITEM", nur "ITEM" (= 1) und alles ohne Striche davor. */
    private static List<Ingredient> parse(Object value, List<String> wrong) {
        Map<String, Ingredient> found = new LinkedHashMap<>();
        if (value instanceof ConfigurationSection s) for (String key : s.getKeys(false)) add(found, key, s.get(key), wrong);
        else if (value instanceof List<?> lines) for (Object line : lines) {
            if (line instanceof Map<?, ?> m) m.forEach((key, amount) -> add(found, String.valueOf(key), amount, wrong));
            else if (line != null) add(found, String.valueOf(line), wrong);
        } else if (value != null) for (String line : String.valueOf(value).split(",")) add(found, line, wrong);
        List<Ingredient> list = new ArrayList<>(found.values());
        list.sort(Comparator.comparingInt(i -> i.custom() != null ? 0 : 1));   // Zwischen-Items immer oben
        return list;
    }

    private static void add(Map<String, Ingredient> found, String line, List<String> wrong) {
        Matcher m = AMOUNT_FIRST.matcher(line.trim());
        if (m.matches()) {
            add(found, m.group(2), m.group(1), wrong);
            return;
        }
        m = NAME_FIRST.matcher(line.trim());
        if (m.matches()) add(found, m.group(1), m.group(2), wrong);
        else add(found, line, 1, wrong);
    }

    private static void add(Map<String, Ingredient> found, String name, Object amount, List<String> wrong) {
        String id = name.trim().toLowerCase(Locale.ROOT);
        int n;
        try {
            n = amount == null ? 1 : Integer.parseInt(String.valueOf(amount).trim());
        } catch (NumberFormatException e) {
            n = -1;
        }
        String custom = id.startsWith("custom:") ? id.substring(7).trim() : id;
        Material m = id.startsWith("custom:") ? null : Material.matchMaterial(id);
        if (m == null ? !IngredientItems.DEFS.containsKey(custom) : m.isAir() || !m.isItem()) n = -1;
        if (n < 0) wrong.add(name.trim() + (amount == null ? "" : " (" + amount + ")"));
        if (n <= 0) return;                                             // 0 = Zutat wird nicht gebraucht
        found.merge(m == null ? "custom:" + custom : m.name(), new Ingredient(m, m == null ? custom : null, n),
                (a, b) -> new Ingredient(a.material(), a.custom(), a.amount() + b.amount()));
    }

    /**
     * Umstellung 2.0.46: Die Rezepte standen vorher in der altars.yml. Eigene Aenderungen dort ziehen mit in die config.yml um,
     * nur beim Blutmond-Katana werden aus dem Netheritschwert zwei verzauberte Goldaepfel.
     */
    static void moveOld(ArtifactSMP plugin) {
        File f = new File(plugin.getDataFolder(), "altars.yml");
        if (!f.isFile()) return;
        YamlConfiguration old = YamlConfiguration.loadConfiguration(f);
        int version = old.getInt("config_version", 0);
        if (old.getKeys(false).isEmpty()) return;                       // Tippfehler in der Datei: nicht anfassen
        try (Reader r = new InputStreamReader(plugin.getResource("altars.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration bundled = YamlConfiguration.loadConfiguration(r);
            int newest = bundled.getInt("config_version", 1);
            if (version >= newest) return;
            Files.copy(f.toPath(), new File(WeaponConfig.backupDir(plugin), "altars.yml." + System.currentTimeMillis() + ".bak").toPath());
            if (version < 3) plugin.saveResource("altars.yml", true);   // Rezepte aus der Anfangszeit gelten schon lange nicht mehr
            else {
                FileConfiguration c = plugin.getConfig();
                for (WeaponType t : WeaponType.values()) {
                    ConfigurationSection s = old.getConfigurationSection("weapons." + t.id + ".ingredients");
                    if (s == null) continue;
                    String path = PATH + "." + t.id;
                    if (!c.contains(path, true)) c.set(path, moved(t, s, version));
                    old.set("weapons." + t.id + ".ingredients", null);
                }
                if (c.getDefaults() != null) c.setComments(PATH, c.getDefaults().getComments(PATH));
                plugin.saveConfig();                                    // erst hier sichern, dann dort loeschen
                old.set("config_version", newest);
                old.setComments("config_version", bundled.getComments("config_version"));
                old.save(f);
            }
            plugin.getLogger().info("Die Rezepte der Waffen stehen jetzt in der config.yml unter " + PATH + " (alte altars.yml in backups/).");
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().warning("altars.yml-Update fehlgeschlagen: " + e);
        }
    }

    private static List<Map<String, Object>> moved(WeaponType t, ConfigurationSection old, int version) {
        Map<String, Integer> all = new LinkedHashMap<>();
        for (String key : old.getKeys(false)) {
            Material m = Material.matchMaterial(key);
            if (version == 3 && m == Material.NETHER_STAR && t != WeaponType.BLUTMOND_KATANA) continue;      // seit 2.0.45 nur noch beim Katana
            boolean sword = t == WeaponType.BLUTMOND_KATANA && m == Material.NETHERITE_SWORD;
            all.merge(sword ? Material.ENCHANTED_GOLDEN_APPLE.name() : key, sword ? 2 : Math.max(1, old.getInt(key, 1)), Math::max);
        }
        List<Map<String, Object>> list = new ArrayList<>();
        all.forEach((key, n) -> list.add(new LinkedHashMap<>(Map.of(key, n))));
        return list;
    }
}
