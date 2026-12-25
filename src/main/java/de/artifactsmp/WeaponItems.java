package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Baut die Waffen-Items (Name, Modell, Werte, Verzauberungen, Tooltip) und erkennt sie wieder. */
public final class WeaponItems {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    // Farben wie im Tooltip-Vorbild
    private static final String HEAD = "#ff4fd8";   // Name der Faehigkeit
    private static final String META = "#8c6f8c";   // Uhr + Abklingzeit
    private static final String TRIG = "#c04fbf";   // Taste
    private static final String TEXT = "#d6cfd6";   // Beschreibung
    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("sharpness", "Schärfe"), Map.entry("smite", "Bann"),
            Map.entry("bane_of_arthropods", "Nemesis der Gliederfüßer"), Map.entry("fire_aspect", "Verbrennung"),
            Map.entry("knockback", "Rückstoß"), Map.entry("looting", "Plünderung"),
            Map.entry("sweeping_edge", "Schwungkraft"), Map.entry("density", "Dichte"),
            Map.entry("breach", "Bresche"), Map.entry("wind_burst", "Windstoß"),
            Map.entry("quick_charge", "Schnellladen"), Map.entry("multishot", "Mehrfachschuss"),
            Map.entry("piercing", "Durchschuss"), Map.entry("loyalty", "Treue"), Map.entry("impaling", "Harpune"),
            Map.entry("riptide", "Sog"), Map.entry("channeling", "Entladung"), Map.entry("unbreaking", "Haltbarkeit"), Map.entry("mending", "Reparatur"));
    private static final Map<String, String> NAMES_EN = Map.ofEntries(
            Map.entry("sharpness", "Sharpness"), Map.entry("smite", "Smite"),
            Map.entry("bane_of_arthropods", "Bane of Arthropods"), Map.entry("fire_aspect", "Fire Aspect"),
            Map.entry("knockback", "Knockback"), Map.entry("looting", "Looting"),
            Map.entry("sweeping_edge", "Sweeping Edge"), Map.entry("density", "Density"),
            Map.entry("breach", "Breach"), Map.entry("wind_burst", "Wind Burst"),
            Map.entry("quick_charge", "Quick Charge"), Map.entry("multishot", "Multishot"),
            Map.entry("piercing", "Piercing"), Map.entry("loyalty", "Loyalty"), Map.entry("impaling", "Impaling"),
            Map.entry("riptide", "Riptide"), Map.entry("channeling", "Channeling"), Map.entry("unbreaking", "Unbreaking"), Map.entry("mending", "Mending"));

    private final ArtifactSMP plugin;
    private final NamespacedKey idKey;
    private final NamespacedKey langKey;
    private final NamespacedKey worthyKey;
    private Set<Material> materials;          // Item-Arten, aus denen Waffen gebaut sind
    private List<String> worthyPlayers;

    public WeaponItems(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.idKey = new NamespacedKey(plugin, "waffe");
        this.langKey = new NamespacedKey(plugin, "lang");
        this.worthyKey = new NamespacedKey(plugin, "worthy");
    }

    public ItemStack create(WeaponType t) {
        return create(t, plugin.languages().def());
    }

    public ItemStack create(WeaponType t, Lang lang) {
        return create(t, lang, null);
    }

    /** Gespeicherte Werte (Dreizack-Modus, Blutungs-Stufe ...), die beim Neuaufbau eines Items erhalten bleiben. */
    private static final String[] KEEP_STRING = {"rewind_uid", "trident_mode"};
    private static final String[] KEEP_INT = {"blood_level", "worthy"};

    /** Item neu bauen (neue Texte/Werte), gespeicherte Werte vom alten Item uebernehmen. */
    public ItemStack rebuild(ItemStack old, Lang lang) {
        WeaponType t = identify(old);
        if (t == null) return old;
        ItemStack fresh = create(t, lang, old);
        fresh.setAmount(old.getAmount());
        return fresh;
    }

    public Lang langOf(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return plugin.languages().def();
        return Lang.parse(it.getPersistentDataContainer().get(langKey, PersistentDataType.STRING), plugin.languages().def());
    }

    public ItemStack create(WeaponType t, Lang lang, ItemStack source) {
        WeaponConfig c = plugin.config(t);
        YamlConfiguration y = c.yaml();
        Material mat = Material.matchMaterial(y.getString("item.material", "NETHERITE_SWORD"));
        if (mat == null) mat = Material.NETHERITE_SWORD;
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();

        m.displayName(MM.deserialize(c.loc("item.name", lang, t.id)));
        NamespacedKey model = NamespacedKey.fromString(c.model());
        if (model != null) m.setItemModel(model);
        m.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, t.id);
        m.getPersistentDataContainer().set(langKey, PersistentDataType.STRING, lang.code);
        if (source != null && source.hasItemMeta()) {
            org.bukkit.persistence.PersistentDataContainer from = source.getItemMeta().getPersistentDataContainer();
            for (String k : KEEP_STRING) {
                String v = from.get(new NamespacedKey(plugin, k), PersistentDataType.STRING);
                if (v != null) m.getPersistentDataContainer().set(new NamespacedKey(plugin, k), PersistentDataType.STRING, v);
            }
            for (String k : KEEP_INT) {
                Integer v = from.get(new NamespacedKey(plugin, k), PersistentDataType.INTEGER);
                if (v != null) m.getPersistentDataContainer().set(new NamespacedKey(plugin, k), PersistentDataType.INTEGER, v);
            }
        }
        m.setUnbreakable(y.getBoolean("item.unbreakable", true));
        org.bukkit.inventory.meta.components.UseCooldownComponent group = m.getUseCooldown();
        group.setCooldownSeconds(0.05f);
        group.setCooldownGroup(new NamespacedKey(plugin, t.id));
        m.setUseCooldown(group);

        // Angriffswerte als Gesamtwerte (Spieler-Grundwerte: 1 Schaden, 4 Angriffe/s)
        WeaponHandler wh = plugin.handler(t);
        double extraDmg = wh == null ? 0.0 : wh.extraAttackDamage(m.getPersistentDataContainer());
        m.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(new NamespacedKey(plugin, t.id + "_damage"),
                y.getDouble("item.attack_damage", 8.0) - 1.0 + extraDmg, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        m.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(new NamespacedKey(plugin, t.id + "_speed"),
                y.getDouble("item.attack_speed", 1.6) - 4.0, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));

        List<Component> lore = new ArrayList<>();
        for (String line : c.locList("item.description", lang)) {
            for (String l : wrap(MM.escapeTags(line), wrapWidth())) lore.add(MM.deserialize("<!italic><gray>" + l));
        }
        // Versteckte Zeilen: nur auf Items von "worthy_players" (sonst gaebe es leere Zeilen) und nur
        // sichtbar mit einem Resourcepack, das diese Uebersetzungs-Schluessel kennt
        boolean worthy = Integer.valueOf(1).equals(m.getPersistentDataContainer().get(worthyKey, PersistentDataType.INTEGER));
        for (String key : worthy ? y.getStringList("item.hidden_lore") : List.<String>of()) {
            lore.add(Component.translatable(key, "").decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, true)
                    .color(net.kyori.adventure.text.format.NamedTextColor.WHITE));
        }

        ConfigurationSection ench = y.getConfigurationSection("item.enchantments");
        java.util.Map<String, Integer> enchMap = new java.util.LinkedHashMap<>();
        if (ench != null) for (String key : ench.getKeys(false)) enchMap.put(key.toLowerCase(Locale.ROOT), ench.getInt(key));
        WeaponHandler eh = plugin.handler(t);
        if (eh != null) enchMap = eh.enchantments(m.getPersistentDataContainer(), enchMap);
        if (!enchMap.isEmpty()) {
            List<String[]> encParts = new ArrayList<>();
            for (java.util.Map.Entry<String, Integer> entry : enchMap.entrySet()) {
                String key = entry.getKey();
                String k = key;
                Enchantment e = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(k));
                int lvl = entry.getValue();
                if (e == null || lvl <= 0) {
                    plugin.getLogger().warning(t.fileName() + ": unbekannte Verzauberung '" + key + "'");
                    continue;
                }
                m.addEnchant(e, lvl, true);
                String color = lvl > e.getMaxLevel() ? "<gold>" : "<gray>";
                String en = (lang == Lang.DE ? NAMES : NAMES_EN).getOrDefault(k, key);
                encParts.add(new String[]{color, en + " " + roman(lvl)});
            }
            for (String[] part : encParts) lore.add(MM.deserialize("<!italic>" + part[0] + MM.escapeTags(part[1])));
        }

        WeaponHandler h = plugin.handler(t);
        if (h != null) for (String line : h.extraEnchantLines(m.getPersistentDataContainer(), lang)) lore.add(MM.deserialize("<!italic>" + line));

        if (plugin.getConfig().getBoolean("ability_damage_pierces_armor", true)) {
            lore.add(MM.deserialize("<!italic><dark_gray>" + Messages.t(lang, "pierce_note")));
        }

        ConfigurationSection abil = c.abilities();
        if (abil != null) {
            for (String key : abil.getKeys(false)) {
                ConfigurationSection a = abil.getConfigurationSection(key);
                if (a == null || !a.getBoolean("enabled", true)) continue;
                lore.add(Component.empty());
                lore.add(MM.deserialize("<!italic><" + HEAD + "><bold>" + MM.escapeTags(c.abilityName(key, lang, key).toUpperCase(lang.locale()))));
                int cd = a.getInt("cooldown", 0);
                Trigger tr = Trigger.parse(a.getString("trigger"), null);
                String meta = (cd > 0 ? "<" + META + ">⏲ " + cd + "s " : "") + "<" + TRIG + ">▸ "
                        + (tr == null ? Messages.t(lang, "passive") : tr.label(lang));
                lore.add(MM.deserialize("<!italic>" + meta));
                String desc = c.loc("faehigkeiten." + key + ".description", lang, "");
                for (String l : wrap(desc, wrapWidth())) {
                    lore.add(MM.deserialize("<!italic><" + TEXT + ">" + l));
                }
            }
        }
        m.lore(lore);
        m.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE);
        it.setItemMeta(m);
        return it;
    }

    /** Zeichen pro Tooltip-Zeile (breit, wie die Waffen-Tooltips anderer SMPs). Alte Standards (46, 36, 32) -> 58. */
    private int wrapWidth() {
        int w = plugin.getConfig().getInt("lore.wrap_width", 58);
        return (w == 46 || w == 36 || w == 32) ? 58 : Math.max(16, w);
    }

    /** Ersetzt alle Plugin-Waffen im Inventar durch neu gebaute (neue Config-Werte). Gibt die Anzahl zurueck. */
    public int refresh(org.bukkit.entity.Player p) {
        return rebuild(p, p.getInventory().getContents(), false);
    }

    /** Nur Waffen neu bauen, deren Texte nicht in der Sprache des Spielers sind. */
    public int relocalize(org.bukkit.entity.Player p) {
        return relocalize(p, p.getInventory().getContents());
    }

    int relocalize(org.bukkit.entity.Player p, ItemStack[] contents) {
        return rebuild(p, contents, true);
    }

    /** Steht der Spieler unter worthy_players (blutmond_katana.yml)? */
    public boolean worthy(org.bukkit.entity.Player p) {
        if (worthyPlayers == null) worthyPlayers = plugin.config(WeaponType.BLUTMOND_KATANA).yaml().getStringList("worthy_players");
        for (String n : worthyPlayers) if (n.equalsIgnoreCase(p.getName())) return true;
        return false;
    }

    private int rebuild(org.bukkit.entity.Player p, ItemStack[] contents, boolean onlyWrongLanguage) {
        Lang lang = plugin.languages().of(p);
        int want = worthy(p) ? 1 : 0;
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        int n = 0;
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it == null || onlyWrongLanguage && !materials().contains(it.getType())) continue;
            var pdc = it.getPersistentDataContainer();
            if (WeaponType.byId(pdc.get(idKey, PersistentDataType.STRING)) == null) continue;
            int has = pdc.getOrDefault(worthyKey, PersistentDataType.INTEGER, -1);   // -1 = altes Item, einmal neu bauen
            if (onlyWrongLanguage && has == want && lang.code.equals(pdc.get(langKey, PersistentDataType.STRING))) continue;
            if (has != want) {
                it = it.clone();
                ItemMeta im = it.getItemMeta();
                im.getPersistentDataContainer().set(worthyKey, PersistentDataType.INTEGER, want);
                it.setItemMeta(im);
            }
            inv.setItem(i, rebuild(it, lang));
            n++;
        }
        return n;
    }

    /** Waffenname (MiniMessage aus der Waffen-Config) als Text */
    public net.kyori.adventure.text.Component displayName(WeaponType t, Lang lang) {
        return MM.deserialize("<!italic>" + plugin.config(t).loc("item.name", lang, t.id));
    }

    /**
     * Anzeige-Symbol fuer Menues: sieht aus wie die Waffe (gleiches Modell), ist aber Papier und damit keine
     * benutzbare Waffe (auch nicht per Kreativ-Mittelklick kopierbar).
     */
    public ItemStack icon(WeaponType t, Lang lang, List<net.kyori.adventure.text.Component> lore) {
        ItemStack it = new ItemStack(org.bukkit.Material.PAPER);
        ItemMeta m = it.getItemMeta();
        m.itemName(displayName(t, lang));
        NamespacedKey model = NamespacedKey.fromString(plugin.config(t).model());
        if (model != null) m.setItemModel(model);
        if (lore != null) m.lore(lore);
        m.setMaxStackSize(1);
        it.setItemMeta(m);
        return it;
    }

    /** Erkennt eine Waffe am Plugin-Tag oder - fuer /give-Items - am item_model. Wird sehr oft aufgerufen, deshalb ohne getItemMeta() und hasItemMeta(). */
    public WeaponType identify(ItemStack it) {
        if (it == null || !materials().contains(it.getType())) return null;
        String id = it.getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
        if (id != null) return WeaponType.byId(id);
        if (!it.isDataOverridden(io.papermc.paper.datacomponent.DataComponentTypes.ITEM_MODEL)) return null;
        net.kyori.adventure.key.Key k = it.getData(io.papermc.paper.datacomponent.DataComponentTypes.ITEM_MODEL);
        if (k == null) return null;
        for (WeaponType t : WeaponType.values()) if (k.asString().equalsIgnoreCase(plugin.config(t).model())) return t;
        return null;
    }

    Set<Material> materials() {
        if (materials != null) return materials;
        Set<Material> set = EnumSet.noneOf(Material.class);
        for (WeaponType t : WeaponType.values()) {
            Material mat = Material.matchMaterial(plugin.config(t).yaml().getString("item.material", "NETHERITE_SWORD"));
            if (mat != null) set.add(mat);
        }
        return materials = set;
    }

    /** nach dem Neuladen der Waffen-Configs */
    void configChanged() {
        materials = null;
        worthyPlayers = null;
    }

    static String roman(int n) {
        String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
    }

    /** Zeilenumbruch; **Text** wird weiss hervorgehoben. */
    static List<String> wrap(String text, int width) {
        record Tok(String s, boolean hl, boolean space) {
        }
        List<Tok> toks = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean hl = false;
        boolean curHl = false;
        boolean curSpace = false;
        boolean pending = false;
        for (int i = 0; i < text.length(); i++) {
            if (text.startsWith("**", i)) {
                if (cur.length() > 0) {
                    toks.add(new Tok(cur.toString(), curHl, curSpace));
                    cur.setLength(0);
                }
                hl = !hl;
                i++;
                continue;
            }
            char ch = text.charAt(i);
            if (ch == ' ') {
                if (cur.length() > 0) {
                    toks.add(new Tok(cur.toString(), curHl, curSpace));
                    cur.setLength(0);
                }
                pending = true;
                continue;
            }
            if (cur.length() == 0) {
                curHl = hl;
                curSpace = pending && !toks.isEmpty();
                pending = false;
            }
            cur.append(ch);
        }
        if (cur.length() > 0) toks.add(new Tok(cur.toString(), curHl, curSpace));

        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        int len = 0;
        for (Tok t : toks) {
            int add = (t.space() && len > 0 ? 1 : 0) + t.s().length();
            if (len > 0 && t.space() && len + add > width) {
                lines.add(line.toString());
                line.setLength(0);
                len = 0;
                add = t.s().length();
            }
            if (t.space() && len > 0) line.append(' ');
            String esc = MM.escapeTags(t.s());
            line.append(t.hl() ? "<white>" + esc + "</white>" : esc);
            len += add;
        }
        if (len > 0) lines.add(line.toString());
        return lines;
    }
}
