package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Zwischen-Items fuer die Altar-Rezepte (Blood Infused Netherite, Shadow Essence, ...).
 * Basis ist jeweils ein Speer (die sind sonst gebannt, also hat niemand echte) - die hier gecrafteten
 * sind vom Bann ausgenommen, koennen aber nicht als Waffe benutzt werden.
 */
public final class IngredientItems implements Listener {

    /** Markiert Zwischen-Items (Wert = id). Fester Namespace, damit BanManager es ohne Plugin-Instanz pruefen kann. */
    public static final NamespacedKey KEY = new NamespacedKey("artifactsmp", "ingredient");
    private static final MiniMessage MM = MiniMessage.miniMessage();

    /** Ein Zwischen-Item. */
    public record Def(String id, String[] materials, String nameEn, String nameDe, String color, String loreEn, String loreDe,
                      String[] shape, Map<Character, Object> keys) {
    }

    public static final Map<String, Def> DEFS = new LinkedHashMap<>();

    private static void def(String id, String[] mats, String en, String de, String color, String loreEn, String loreDe,
                            String[] shape, Object... keys) {
        Map<Character, Object> k = new LinkedHashMap<>();
        for (int i = 0; i < keys.length; i += 2) k.put((Character) keys[i], keys[i + 1]);
        DEFS.put(id, new Def(id, mats, en, de, color, loreEn, loreDe, shape, k));
    }

    static {
        // Netherite in die Mitte, links und rechts ein Spielerkopf
        def("blood_infused_netherite", new String[]{"NETHERITE_SPEAR", "DIAMOND_SPEAR", "IRON_SPEAR"},
                "Blood Infused Netherite", "Blutgetränktes Netherit", "<gradient:#ff4d6d:#7a0618>",
                "Netherite soaked in the blood of fallen players.", "Netherit, getränkt im Blut gefallener Spieler.",
                new String[]{"HNH"}, 'H', "PLAYER_HEAD", 'N', "NETHERITE_INGOT");
        // Wasserflasche Mitte, Netherite-Schrott in den Ecken, Phantomhaut links/rechts, Bergungskompass oben/unten
        def("shadow_essence", new String[]{"IRON_SPEAR", "STONE_SPEAR", "WOODEN_SPEAR"},
                "Shadow Essence", "Schattenessenz", "<gradient:#b388ff:#311b92>",
                "Darkness, bottled.", "Dunkelheit in einer Flasche.",
                new String[]{"SCS", "GPG", "SCS"}, 'S', "NETHERITE_SCRAP", 'C', "RECOVERY_COMPASS", 'G', "ENCHANTED_GOLDEN_APPLE", 'P', "PHANTOM_MEMBRANE");
        // Heavy Core Mitte, Netherite-Schrott links/rechts, Lavaeimer oben/unten, Trial Keys in den Ecken
        def("molten_core", new String[]{"DIAMOND_SPEAR", "GOLDEN_SPEAR", "IRON_SPEAR"},
                "Molten Core", "Geschmolzener Kern", "<gradient:#ffb13b:#c41e3a>",
                "A heavy core, still glowing from the forge.", "Ein schwerer Kern, noch glühend aus der Schmiede.",
                new String[]{"KLK", "SHS", "KLK"}, 'K', "TRIAL_KEY", 'L', "LAVA_BUCKET", 'S', "NETHERITE_SCRAP", 'H', "HEAVY_CORE");
        // Netherite links/rechts, Lava in den Ecken, Rib-Trim oben/unten, Netherstern Mitte
        def("molten_netherite", new String[]{"GOLDEN_SPEAR", "COPPER_SPEAR", "IRON_SPEAR"},
                "Molten Netherite", "Geschmolzenes Netherit", "<gradient:#ff7a1a:#5a1a08>",
                "Netherite melted in the heart of a volcano.", "Netherit, geschmolzen im Herzen eines Vulkans.",
                new String[]{"LRL", "NXN", "LRL"}, 'L', "LAVA_BUCKET", 'R', "RIB_ARMOR_TRIM_SMITHING_TEMPLATE", 'N', "NETHERITE_INGOT", 'X', "NETHER_STAR");
        // Bergungskompass in den Ecken, Notch-Apfel oben/unten, Uhr Mitte, Netherite links/rechts
        def("essence_of_time", new String[]{"COPPER_SPEAR", "STONE_SPEAR", "WOODEN_SPEAR"},
                "Essence of Time", "Essenz der Zeit", "<gradient:#ffe08a:#7e57c2>",
                "Every second that was ever lost.", "Jede Sekunde, die je verloren ging.",
                new String[]{"CAC", "NKN", "CAC"}, 'C', "RECOVERY_COMPASS", 'A', "ENCHANTED_GOLDEN_APPLE", 'N', "NETHERITE_INGOT", 'K', "CLOCK");
        // Netherstern Mitte, Blaueis in den Ecken, Netherite oben/unten, Tide Armor Trim links und rechts
        def("northstar", new String[]{"STONE_SPEAR", "WOODEN_SPEAR", "COPPER_SPEAR"},
                "Northstar", "Nordstern", "<gradient:#e0f7ff:#4fc3f7>",
                "The coldest light in the sky.", "Das kälteste Licht am Himmel.",
                new String[]{"SNS", "TXT", "SNS"}, 'S', "BLUE_ICE", 'N', "NETHERITE_INGOT", 'T', "TIDE_ARMOR_TRIM_SMITHING_TEMPLATE",
                'X', "NETHER_STAR");
        // Heavy Core Mitte, Kupferbloecke in den Ecken, Ominous Trial Keys oben/unten, Netherite links/rechts
        def("storm_core", new String[]{"WOODEN_SPEAR", "COPPER_SPEAR", "IRON_SPEAR"},
                "Storm Core", "Sturmkern", "<gradient:#9fd9fb:#3a6fd1>",
                "A thunderstorm, caught in a heavy core.", "Ein Gewitter, gefangen in einem schweren Kern.",
                new String[]{"RKR", "NHN", "RKR"}, 'R', "COPPER_BLOCK", 'K', "OMINOUS_TRIAL_KEY", 'N', "NETHERITE_INGOT", 'H', "HEAVY_CORE");
        // Herz des Meeres Mitte, Nautilusschalen in den Ecken, Wassereimer oben/unten, Netherite links/rechts
        def("tidal_heart", new String[]{"WOODEN_SPEAR", "STONE_SPEAR", "COPPER_SPEAR"},
                "Tidal Heart", "Gezeitenherz", "<gradient:#b9fff3:#1e88e5>",
                "The heartbeat of the ocean.", "Der Herzschlag des Ozeans.",
                new String[]{"SWS", "NHN", "SWS"}, 'S', "NAUTILUS_SHELL", 'W', "WATER_BUCKET", 'N', "NETHERITE_INGOT", 'H', "HEART_OF_THE_SEA");
    }

    private final ArtifactSMP plugin;
    private final List<NamespacedKey> recipeKeys = new ArrayList<>();
    private int recipeStack;           // Stapelgroesse, mit der die Rezepte angemeldet sind

    public IngredientItems(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    public static String idOf(ItemStack it) {
        if (it == null || it.getType().isAir()) return null;
        return it.getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
    }

    public static boolean isIngredient(ItemStack it) {
        return idOf(it) != null;
    }

    private static Material material(Def d) {
        for (String m : d.materials()) {
            Material mat = Material.matchMaterial(m);
            if (mat != null) return mat;
        }
        return Material.PAPER;   // Server ohne Speere
    }

    public ItemStack create(String id, Lang lang) {
        Def d = DEFS.get(id);
        if (d == null) return null;
        ItemStack it = new ItemStack(material(d));
        ItemMeta m = it.getItemMeta();
        m.setItemModel(NamespacedKey.fromString("smp:" + id));
        String name = lang == Lang.DE ? d.nameDe() : d.nameEn();
        m.itemName(MM.deserialize(d.color() + MM.escapeTags(name)));
        m.customName(MM.deserialize("<!italic>" + d.color() + MM.escapeTags(name)));
        List<Component> lore = new ArrayList<>();
        lore.add(MM.deserialize("<!italic><gray>" + MM.escapeTags(lang == Lang.DE ? d.loreDe() : d.loreEn())));
        lore.add(MM.deserialize("<!italic><dark_gray>" + MM.escapeTags(lang == Lang.DE ? "Zutat für einen Altar" : "Altar ingredient")));
        m.lore(lore);
        m.setEnchantmentGlintOverride(true);
        m.setAttributeModifiers(com.google.common.collect.ArrayListMultimap.create());   // keine Waffenwerte des Speers
        m.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ENCHANTS);
        m.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, id);
        it.setItemMeta(m);
        return stackable(it);
    }

    /** So viele Zwischen-Items passen auf einen Stapel (config: ingredient_max_stack, 1..99). */
    private int maxStack() {
        return Math.max(1, Math.min(99, plugin.getConfig().getInt("ingredient_max_stack", 16)));
    }

    private boolean warned;

    /**
     * Zwischen-Items stapelbar machen. Sie sind Speere, und Minecraft verbietet Stapel bei Items mit Haltbarkeit:
     * deshalb Haltbarkeit entfernen und dann die Stapelgroesse setzen. Muss NACH setItemMeta
     * passieren, weil setItemMeta die Bauteile neu aufbaut.
     */
    @SuppressWarnings("UnstableApiUsage")
    public ItemStack stackable(ItemStack it) {
        if (it == null) return null;
        int max = maxStack();
        if (it.getMaxStackSize() == max) return it;
        try {
            it.unsetData(io.papermc.paper.datacomponent.DataComponentTypes.DAMAGE);
            it.unsetData(io.papermc.paper.datacomponent.DataComponentTypes.MAX_DAMAGE);
            it.setData(io.papermc.paper.datacomponent.DataComponentTypes.MAX_STACK_SIZE, max);
        } catch (Throwable t) {
            if (!warned) plugin.getLogger().warning("Zwischen-Items konnten nicht stapelbar gemacht werden: " + t);
            warned = true;
        }
        if (!warned && it.getMaxStackSize() != max) {
            plugin.getLogger().warning("Zwischen-Items: Stapelgroesse ist " + it.getMaxStackSize() + " statt " + max + " (" + it.getClass().getSimpleName() + ")");
            warned = true;
        }
        return it;
    }

    /** Alte (nicht stapelbare) Zwischen-Items in einem Inventar umbauen. Gibt die Anzahl umgebauter Plaetze zurueck. */
    public int upgrade(org.bukkit.inventory.Inventory inv) {
        int n = 0;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (!isIngredient(it) || it.getMaxStackSize() == maxStack()) continue;
            inv.setItem(i, stackable(it.clone()));
            n++;
        }
        return n;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoinUpgrade(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        int n = upgrade(p.getInventory()) + upgrade(p.getEnderChest());
        if (n > 0) plugin.getLogger().info("[Zutaten] " + p.getName() + ": " + n + " Zwischen-Item-Stapel auf " + maxStack() + " stapelbar umgebaut");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpenUpgrade(org.bukkit.event.inventory.InventoryOpenEvent e) {
        upgrade(e.getInventory());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickupUpgrade(org.bukkit.event.entity.EntityPickupItemEvent e) {
        ItemStack it = e.getItem().getItemStack();
        if (isIngredient(it) && it.getMaxStackSize() != maxStack()) e.getItem().setItemStack(stackable(it.clone()));
    }

    /** Anzeige-Item fuer eine Rezept-Zutat (fuer das Rezept-Menue). */
    public static ItemStack displayOf(String spec) {
        if (spec.equals("WATER_BOTTLE")) {
            ItemStack water = new ItemStack(Material.POTION);
            PotionMeta pm = (PotionMeta) water.getItemMeta();
            pm.setBasePotionType(PotionType.WATER);
            water.setItemMeta(pm);
            return water;
        }
        Material m = Material.matchMaterial(spec);
        return m == null ? new ItemStack(Material.BARRIER) : new ItemStack(m);
    }

    private static RecipeChoice choice(String spec) {
        if (spec.equals("WATER_BOTTLE")) {
            ItemStack water = new ItemStack(Material.POTION);
            PotionMeta pm = (PotionMeta) water.getItemMeta();
            pm.setBasePotionType(PotionType.WATER);
            water.setItemMeta(pm);
            return new RecipeChoice.ExactChoice(water);
        }
        Material m = Material.matchMaterial(spec);
        return m == null ? null : new RecipeChoice.MaterialChoice(m);
    }

    /** Rezepte fuer die Werkbank registrieren (beim Start / nach /load). */
    public void registerRecipes() {
        if (recipeKeys.isEmpty()) keepProgress();
        else unregisterRecipes();
        recipeStack = maxStack();
        for (Def d : DEFS.values()) {
            NamespacedKey key = new NamespacedKey(plugin, d.id());
            ShapedRecipe r = new ShapedRecipe(key, create(d.id(), Lang.EN));
            r.shape(d.shape());
            boolean ok = true;
            for (Map.Entry<Character, Object> en : d.keys().entrySet()) {
                RecipeChoice c = choice((String) en.getValue());
                if (c == null) {
                    plugin.getLogger().warning("Rezept " + d.id() + ": " + en.getValue() + " gibt es auf diesem Server nicht - Rezept fehlt.");
                    ok = false;
                    break;
                }
                r.setIngredient(en.getKey(), c);
            }
            if (!ok) continue;
            if (Bukkit.addRecipe(r)) recipeKeys.add(key);
        }
        for (Player p : Bukkit.getOnlinePlayers()) p.discoverRecipes(recipeKeys);
    }

    /** Andere Plugins/Datapacks koennen die Rezepte neu laden lassen (z. B. beim Start) - dann sind unsere weg. */
    @EventHandler
    public void onServerLoad(org.bukkit.event.server.ServerLoadEvent e) {
        Bukkit.getScheduler().runTask(plugin, this::ensureRecipes);
    }

    @EventHandler
    public void onResourcesReloaded(io.papermc.paper.event.server.ServerResourcesReloadedEvent e) {
        Bukkit.getScheduler().runTask(plugin, this::ensureRecipes);
    }

    /**
     * Bei jedem Rezept, das dazukommt oder wegfaellt, liest der Server die Achievements aller Spieler neu von der Festplatte.
     * Ohne vorheriges Speichern waere ihr Fortschritt seit der letzten automatischen Speicherung weg.
     */
    private static void keepProgress() {
        if (!Bukkit.getOnlinePlayers().isEmpty()) Bukkit.savePlayers();
    }

    private int next;

    /** Alle 10 Sekunden reihum ein Rezept pruefen: Laedt etwas die Rezepte neu, sind immer alle weg. */
    void tick() {
        if (recipeKeys.isEmpty() || Bukkit.getRecipe(recipeKeys.get(next++ % recipeKeys.size())) == null) ensureRecipes();
    }

    /** Fehlt eines unserer Rezepte auf dem Server oder wurde die Stapelgroesse geaendert? Dann alle neu registrieren. */
    public void ensureRecipes() {
        boolean missing = recipeKeys.isEmpty() || recipeStack != maxStack();
        for (NamespacedKey k : recipeKeys) {
            if (Bukkit.getRecipe(k) == null) {
                missing = true;
                break;
            }
        }
        if (missing) {
            registerRecipes();
            plugin.getLogger().info("Werkbank-Rezepte der Zwischen-Items neu registriert (" + recipeKeys.size() + ").");
        }
    }

    public void unregisterRecipes() {
        if (recipeKeys.isEmpty()) return;
        keepProgress();
        for (NamespacedKey k : recipeKeys) Bukkit.removeRecipe(k);
        recipeKeys.clear();
    }

    public List<NamespacedKey> recipeKeys() {
        return recipeKeys;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        e.getPlayer().discoverRecipes(recipeKeys);
    }

    /** Ergebnis in der Sprache des Spielers anzeigen. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepare(PrepareItemCraftEvent e) {
        Recipe r = e.getRecipe();
        if (!(r instanceof ShapedRecipe sr) || !recipeKeys.contains(sr.getKey())) return;
        List<HumanEntity> viewers = e.getViewers();
        Lang lang = viewers.isEmpty() ? Lang.EN : plugin.languages().of(viewers.get(0));
        e.getInventory().setResult(create(sr.getKey().getKey(), lang));
    }

    /** Zwischen-Items sind keine Waffen: kein Speer-Angriff, kein Aufladen. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p && isIngredient(p.getInventory().getItemInMainHand())) e.setDamage(1.0);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        if ((e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK) && isIngredient(e.getItem())) {
            e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        }
    }
}
