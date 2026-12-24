package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Vanilla-Streitkolben (Mace): Cooldown nach Smash-Treffern, serverweites Craft-Limit,
 * feste Verzauberungen je Nummer (mace.enchantments), Maces und alle ArtifactSMP-Waffen nicht verzauberbar.
 */
public final class MaceManager implements Listener {

    private static final String ENCHANTS = "mace.enchantments.mace_";

    private final ArtifactSMP plugin;
    private final NamespacedKey numberKey;
    private final NamespacedKey langKey;
    private final File dataFile;
    private final YamlConfiguration data;
    private final Map<UUID, Long> cooldownUntil = new HashMap<>();
    private final Map<Integer, Map<Enchantment, Integer>> wanted = new HashMap<>();
    private FileConfiguration wantedFrom;              // aus dieser Config stammt "wanted"

    public MaceManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.numberKey = new NamespacedKey(plugin, "mace_nr");
        this.langKey = new NamespacedKey(plugin, "lang");
        this.dataFile = new File(plugin.getDataFolder(), "data.yml");
        this.data = YamlConfiguration.loadConfiguration(dataFile);
        // Umstellung 2.0.25: Streitkolben 2/3 haben Bresche I statt II (nur einmal, eigene Aenderungen danach bleiben)
        if (!data.getBoolean("migrations.mace_breach_1", false)) {
            if (plugin.getConfig().getInt("mace.other_enchantments.breach", 1) == 2) {
                plugin.getConfig().set("mace.other_enchantments.breach", 1);
                plugin.saveConfig();
                plugin.getLogger().info("config.yml: mace.other_enchantments.breach 2 -> 1");
            }
            data.set("migrations.mace_breach_1", true);
        }
        // Umstellung 2.0.26: Streitkolben 1 hat Dichte V statt III
        if (!data.getBoolean("migrations.mace_density_5", false)) {
            if (plugin.getConfig().getInt("mace.first_enchantments.density", 5) == 3) {
                plugin.getConfig().set("mace.first_enchantments.density", 5);
                plugin.saveConfig();
                plugin.getLogger().info("config.yml: mace.first_enchantments.density 3 -> 5");
            }
            data.set("migrations.mace_density_5", true);
            try {
                data.save(dataFile);
            } catch (IOException ignored) {
            }
        }
        moveOldEnchants();
    }

    /** Umstellung 2.0.38: first_/other_enchantments -> eigene Liste je Streitkolben, eingestellte Werte bleiben. */
    void moveOldEnchants() {
        FileConfiguration c = plugin.getConfig();
        boolean moved = moveOldEnchants(c, "mace.first_enchantments", 1);
        moved |= moveOldEnchants(c, "mace.other_enchantments", 2, 3);
        if (!moved) return;
        plugin.saveConfig();
        wantedFrom = null;
        plugin.getLogger().info("config.yml: Verzauberungen der Streitkolben stehen jetzt einzeln unter mace.enchantments (Werte uebernommen)");
    }

    private static boolean moveOldEnchants(FileConfiguration c, String oldPath, int... numbers) {
        ConfigurationSection old = c.getConfigurationSection(oldPath);
        if (old == null) return false;
        Map<String, Integer> levels = new LinkedHashMap<>();
        for (String key : old.getKeys(false)) levels.put(key.toLowerCase(Locale.ROOT), old.getInt(key));
        for (int nr : numbers) {
            ConfigurationSection now = c.getConfigurationSection(ENCHANTS + nr);
            if (now != null) for (String key : now.getKeys(false)) c.set(ENCHANTS + nr + "." + key, 0);   // was frueher fehlte, war nicht drauf
            levels.forEach((key, lvl) -> c.set(ENCHANTS + nr + "." + key, lvl));
        }
        c.set(oldPath, null);
        return true;
    }

    private int crafted() {
        return data.getInt("maces_crafted", 0);
    }

    private int limit() {
        return plugin.getConfig().getInt("mace.craft_limit", 3);
    }

    private void setCrafted(int n) {
        data.set("maces_crafted", n);
        try {
            data.save(dataFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("data.yml konnte nicht gespeichert werden: " + ex.getMessage());
        }
    }

    /** Vanilla-Mace = Mace, der keine ArtifactSMP-Waffe ist (also nicht der Donnerhammer). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHitMonitor(EntityDamageByEntityEvent e) {
        if (!plugin.getConfig().getBoolean("debug.mace", true)) return;
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof Player v)) return;
        if (!vanillaMace(p.getInventory().getItemInMainHand())) return;
        StringBuilder sb = new StringBuilder();
        for (EntityDamageEvent.DamageModifier m : EntityDamageEvent.DamageModifier.values()) {
            if (e.isApplicable(m)) sb.append(m.name()).append('=').append(String.format(java.util.Locale.ROOT, "%.2f", e.getDamage(m))).append(' ');
        }
        plugin.getLogger().info(String.format(java.util.Locale.ROOT, "[Mace-Debug] Ende: %s -> %s: final %.2f | %s| Ruestung %.1f Haerte %.1f",
                p.getName(), v.getName(), e.getFinalDamage(), sb,
                v.getAttribute(org.bukkit.attribute.Attribute.ARMOR) == null ? 0 : v.getAttribute(org.bukkit.attribute.Attribute.ARMOR).getValue(),
                v.getAttribute(org.bukkit.attribute.Attribute.ARMOR_TOUGHNESS) == null ? 0 : v.getAttribute(org.bukkit.attribute.Attribute.ARMOR_TOUGHNESS).getValue()));
    }

    /** Vanilla-Form des Smash-Schadens (Grundschaden mit Krit + Fallbonus + Dichte), nur fuer das Verhaeltnis. */
    static double smashCurve(double fall, int density) {
        double bonus = fall <= 3 ? 4 * fall : fall <= 8 ? 12 + 2 * (fall - 3) : 22 + (fall - 8);
        return 9 + bonus + density * 0.5 * fall;
    }

    /** Welcher Rohschaden ergibt gegen volle Diamant-Ruestung (20 Ruestung, 8 Haerte) mit Schutz IV den Endschaden? */
    static double rawForFinal(double fin) {
        double lo = 0, hi = 2000;
        for (int i = 0; i < 80; i++) {
            double mid = (lo + hi) / 2;
            double armor = Math.min(20, Math.max(20 / 5.0, 20 - 4 * mid / (8 + 8)));
            double after = mid * (1 - armor / 25) * (1 - 0.64);   // Schutz IV x4 = 16 Punkte = 64 %
            if (after < fin) lo = mid; else hi = mid;
        }
        return (lo + hi) / 2;
    }

    private boolean vanillaMace(ItemStack it) {
        return it != null && it.getType() == Material.MACE && plugin.items().identify(it) == null;
    }

    private Integer maceNumber(ItemStack it) {
        if (it == null || it.getType() != Material.MACE) return null;
        return it.getPersistentDataContainer().get(numberKey, PersistentDataType.INTEGER);
    }

    /** Darf dieses Item verzaubert werden? */
    private boolean enchantBlocked(ItemStack it, org.bukkit.entity.Entity who) {
        if (it == null || it.getType().isAir()) return false;
        if (plugin.items().identify(it) != null) return !plugin.getConfig().getBoolean("custom_items_enchantable", false);
        return it.getType() == Material.MACE && plugin.rulesFor(who);           // Streitkolben nie verzaubern (die Nummerierten haben feste Verzauberungen)
    }

    // ------------------------------------------------------------------ Craften

    private List<Component> lore(int nr, Lang lang) {
        MiniMessage mm = MiniMessage.miniMessage();
        List<Component> lore = new ArrayList<>();
        lore.add(mm.deserialize("<!italic><gray>" + Messages.t(lang, "mace_number", "<white>" + nr + "</white>", limit())));
        if (nr == 1) lore.add(mm.deserialize("<!italic><gold>" + Messages.t(lang, "mace_first")));
        lore.add(mm.deserialize("<!italic><red>" + Messages.t(lang, "mace_no_enchant")));
        return lore;
    }

    /** Streitkolben-Texte an die Sprache des Spielers anpassen. */
    public void relocalize(Player p) {
        if (!plugin.rulesFor(p)) return;
        Lang lang = plugin.languages().of(p);
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType() != Material.MACE) continue;
            Integer nr = maceNumber(it);
            if (nr == null && vanillaMace(it) && clearUnnumbered()) {
                p.getInventory().setItem(i, null);
                logCleared(p.getName() + " (Inventar)");
                continue;
            }
            if (nr == null) continue;
            ItemMeta m = it.getItemMeta();
            boolean fixed = applyEnchants(m, nr);          // feste Verzauberungen erzwingen (nicht mehr, nicht weniger)
            if (!fixed && lang.code.equals(m.getPersistentDataContainer().get(langKey, PersistentDataType.STRING))) continue;
            m.lore(lore(nr, lang));
            m.getPersistentDataContainer().set(langKey, PersistentDataType.STRING, lang.code);
            it.setItemMeta(m);
            p.getInventory().setItem(i, it);
        }
    }

    // ------------------------------------------------------------------ Nur nummerierte Streitkolben (1..Limit) gibt es

    private boolean clearUnnumbered() {
        return plugin.getConfig().getBoolean("mace.clear_unnumbered", true);
    }

    private boolean illegal(ItemStack it) {
        return it != null && it.getType() == Material.MACE && clearUnnumbered() && vanillaMace(it) && maceNumber(it) == null;
    }

    private void logCleared(String where) {
        if (plugin.getConfig().getBoolean("debug.mace", true))
            plugin.getLogger().info("[Mace-Debug] Streitkolben ohne Nummer entfernt: " + where);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpenClear(org.bukkit.event.inventory.InventoryOpenEvent e) {
        if (!plugin.rulesFor(e.getPlayer())) return;
        org.bukkit.inventory.Inventory inv = e.getInventory();
        if (inv.getLocation() == null) return;         // Menue eines Plugins (z. B. Kit-Editor der Apostel), keine echte Kiste
        for (int i = 0; i < inv.getSize(); i++) {
            if (illegal(inv.getItem(i))) {
                inv.setItem(i, null);
                logCleared("Behaelter bei " + e.getPlayer().getName());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickupClear(org.bukkit.event.entity.EntityPickupItemEvent e) {
        if (!plugin.rulesFor(e.getEntity())) return;
        if (!illegal(e.getItem().getItemStack())) return;
        e.setCancelled(true);
        e.getItem().remove();
        logCleared("aufgehoben von " + e.getEntity().getName());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawnClear(org.bukkit.event.entity.ItemSpawnEvent e) {
        java.util.UUID thrower = e.getEntity().getThrower();
        if (!plugin.rulesFor(thrower == null ? null : Bukkit.getPlayer(thrower))) return;
        if (!illegal(e.getEntity().getItemStack())) return;
        e.setCancelled(true);
        logCleared("als Item bei " + e.getLocation().getBlockX() + " " + e.getLocation().getBlockY() + " " + e.getLocation().getBlockZ());
    }

    private ItemStack numbered(ItemStack base, int nr, Lang lang) {
        ItemStack it = base.clone();
        ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(numberKey, PersistentDataType.INTEGER, nr);
        m.getPersistentDataContainer().set(langKey, PersistentDataType.STRING, lang.code);
        applyEnchants(m, nr);
        m.lore(lore(nr, lang));
        it.setItemMeta(m);
        return it;
    }

    /** Soll-Verzauberungen aus mace.enchantments.mace_<nr>; ohne eigenen Abschnitt gilt der naechstkleinere. */
    private Map<Enchantment, Integer> wanted(int nr) {
        FileConfiguration c = plugin.getConfig();
        if (c != wantedFrom) {                                 // Config neu geladen
            wantedFrom = c;
            wanted.clear();
        }
        while (nr > 1 && !c.isConfigurationSection(ENCHANTS + nr)) nr--;
        return wanted.computeIfAbsent(nr, n -> readWanted(c, n));
    }

    private Map<Enchantment, Integer> readWanted(FileConfiguration c, int nr) {
        String path = ENCHANTS + nr;
        Map<Enchantment, Integer> out = new HashMap<>();
        ConfigurationSection ench = c.getConfigurationSection(path);
        if (ench != null) for (String key : ench.getKeys(false)) {
            NamespacedKey id = NamespacedKey.fromString(key.toLowerCase(Locale.ROOT));
            Enchantment e = id == null ? null : Registry.ENCHANTMENT.get(id);
            if (e == null) plugin.getLogger().warning("config.yml " + path + ": unbekannte Verzauberung '" + key + "'");
            else if (!(ench.get(key) instanceof Number lvl)) plugin.getLogger().warning("config.yml " + path + "." + key + ": '" + ench.get(key)
                    + "' ist keine Zahl (0 = nicht drauf, 1 = Level 1 ...)");
            else if (lvl.intValue() > 0) out.put(e, Math.min(255, lvl.intValue()));
        }
        return out;
    }

    /** Setzt genau die Soll-Verzauberungen. true = es wurde etwas geaendert. */
    private boolean applyEnchants(ItemMeta m, int nr) {
        Map<Enchantment, Integer> want = wanted(nr);
        if (m.getEnchants().equals(want)) return false;
        for (Enchantment e : java.util.List.copyOf(m.getEnchants().keySet())) m.removeEnchant(e);
        want.forEach((e, lvl) -> m.addEnchant(e, lvl, true));
        return true;
    }

    /** Ergebnis im Werkbank-Feld ausblenden, wenn das Limit erreicht ist. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareCraft(PrepareItemCraftEvent e) {
        if (!plugin.rulesFor(e.getView().getPlayer())) return;
        ItemStack res = e.getInventory().getResult();
        if (res != null && res.getType() == Material.MACE && crafted() >= limit()) e.getInventory().setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (!plugin.rulesFor(e.getWhoClicked())) return;
        ItemStack res = e.getRecipe().getResult();
        if (res.getType() != Material.MACE || !(e.getWhoClicked() instanceof Player p)) return;
        if (crafted() >= limit()) {
            e.setCancelled(true);
            p.sendMessage(Component.text(Messages.t(plugin.languages().of(p), "mace_limit", limit()), NamedTextColor.RED));
            return;
        }
        // Immer selbst craften, genau EINEN pro Klick: sonst macht Shift-Klick mit mehreren Kernen
        // gleich mehrere (unnummerierte) Streitkolben auf einmal
        e.setCancelled(true);
        if (e.getAction() == InventoryAction.NOTHING) return;
        ItemStack cursor = e.getView().getCursor();
        boolean toCursor = !e.isShiftClick() && (cursor == null || cursor.getType().isAir());
        if (!toCursor && p.getInventory().firstEmpty() == -1) return;
        org.bukkit.inventory.CraftingInventory ci = e.getInventory();
        ItemStack[] matrix = ci.getMatrix();
        for (int i = 0; i < matrix.length; i++) {
            if (matrix[i] == null || matrix[i].getType().isAir()) continue;
            int left = matrix[i].getAmount() - 1;
            if (left <= 0) matrix[i] = null;
            else matrix[i].setAmount(left);
        }
        ci.setMatrix(matrix);
        int nr = crafted() + 1;
        ItemStack out = numbered(new ItemStack(Material.MACE), nr, plugin.languages().of(p));
        setCrafted(nr);
        if (toCursor) e.getView().setCursor(out);
        else p.getInventory().addItem(out).values().forEach(rest -> p.getWorld().dropItem(p.getLocation(), rest));
        Bukkit.getScheduler().runTask(plugin, p::updateInventory);
        if (plugin.getConfig().getBoolean("debug.mace", true))
            plugin.getLogger().info("[Mace-Debug] " + p.getName() + " craftet Streitkolben Nr. " + nr + (e.isShiftClick() ? " (Shift-Klick)" : ""));
        p.sendMessage(Component.text(Messages.t(plugin.languages().of(p), nr == 1 && !wanted(1).isEmpty() ? "mace_crafted_first" : "mace_crafted", nr, limit()),
                NamedTextColor.GOLD));
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        if (e.getResult().getType() != Material.MACE) return;
        if (crafted() >= limit()) {
            e.setCancelled(true);
            return;
        }
        int nr = crafted() + 1;
        e.setResult(numbered(e.getResult(), nr, plugin.languages().def()));
        setCrafted(nr);
    }

    // ------------------------------------------------------------------ Verzaubern sperren

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareEnchant(PrepareItemEnchantEvent e) {
        if (enchantBlocked(e.getItem(), e.getEnchanter())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onEnchant(EnchantItemEvent e) {
        if (enchantBlocked(e.getItem(), e.getEnchanter())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent e) {
        ItemStack first = e.getInventory().getFirstItem();
        ItemStack second = e.getInventory().getSecondItem();
        org.bukkit.entity.HumanEntity who = e.getView().getPlayer();
        if (first != null && first.getType() == Material.MACE && plugin.items().identify(first) == null) {
            if (!plugin.rulesFor(who)) return;
            // Streitkolben: Reparieren/Umbenennen ja, aber keine Verzauberung dazu -> "Zu teuer!"
            ItemStack res = e.getResult();
            boolean book = second != null && (second.getType() == Material.ENCHANTED_BOOK || second.getType() == Material.MACE);
            if (book || (res != null && !res.getEnchantments().equals(first.getEnchantments()))) tooExpensive(e);
            return;
        }
        if (enchantBlocked(first, who) || (plugin.items().identify(second) != null && enchantBlocked(second, who))) tooExpensive(e);
    }

    /** Amboss zeigt "Zu teuer!" (Kosten 40) und gibt kein Ergebnis. */
    private void tooExpensive(PrepareAnvilEvent e) {
        e.setResult(null);
        try {
            e.getView().setRepairCost(40);
        } catch (Throwable ignored) {
        }
        org.bukkit.inventory.view.AnvilView view = e.getView();
        Bukkit.getScheduler().runTask(plugin, () -> {      // nach Vanilla-Neuberechnung nochmal setzen
            try {
                if (view.getTopInventory().getItem(2) == null || view.getTopInventory().getItem(2).getType().isAir()) view.setRepairCost(40);
            } catch (Throwable ignored) {
            }
        });
    }

    // ------------------------------------------------------------------ Cooldown nach Smash

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!plugin.rulesFor(e.getDamager())) return;
        if (!(e.getDamager() instanceof Player p) || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!vanillaMace(hand)) return;
        boolean vsPlayer = e.getEntity() instanceof Player;
        // Waehrend der Abklingzeit macht der Streitkolben gar nichts: kein Schaden, kein Windstoss, keine Effekte
        long nowMs = System.currentTimeMillis();
        Long cd = cooldownUntil.get(p.getUniqueId());
        if (cd != null && cd > nowMs) {
            e.setCancelled(true);
            p.sendActionBar(Component.text(Messages.t(plugin.languages().of(p), "mace_cooldown", (cd - nowMs + 999) / 1000), NamedTextColor.RED));
            if (plugin.getConfig().getBoolean("debug.mace", true))
                plugin.getLogger().info("[Mace-Debug] Abklingzeit: Treffer von " + p.getName() + " auf " + e.getEntity().getName() + " abgeblockt");
            return;
        }
        boolean smash = p.getFallDistance() > 1.5f;
        // Smash-Schaden gegen Spieler fest einstellen (gemessen an voller Diamant-Ruestung mit Schutz IV)
        Integer nr = maceNumber(hand);
        boolean enchanted = (nr != null && nr == 1) || hand.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.DENSITY) > 0;
        if (smash && vsPlayer && plugin.getConfig().getBoolean("mace.smash_tuning.enabled", true)) {
            double fall = p.getFallDistance();
            int density = hand.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.DENSITY);
            double hearts = plugin.getConfig().getDouble(enchanted ? "mace.smash_tuning.enchanted_hearts_at_8_blocks"
                    : "mace.smash_tuning.normal_hearts_at_8_blocks", enchanted ? 6.0 : 2.5);
            double raw8 = rawForFinal(hearts * 2);
            // Bezug: wer aus 8 Bloecken Hoehe auf den Gegner faellt, trifft nach ~6,6 Bloecken Fall (Gegner ist 1,8 hoch)
            double ref = plugin.getConfig().getDouble("mace.smash_tuning.reference_fall_distance", 6.6);
            double raw = raw8 * smashCurve(fall, density) / smashCurve(ref, density);
            e.setDamage(raw);
            if (plugin.getConfig().getBoolean("debug.mace", true)) {
                plugin.getLogger().info(String.format(java.util.Locale.ROOT, "[Mace-Debug] %s -> %s: Fall %.2f Bloecke, %s, Rohschaden %.2f, Endschaden %.2f (%.2f Herzen)",
                        p.getName(), e.getEntity().getName(), fall, enchanted ? "verzaubert" : "normal", raw, e.getFinalDamage(), e.getFinalDamage() / 2));
            }
        }
        int seconds = plugin.getConfig().getInt("mace.cooldown_seconds", 60);
        if (seconds <= 0) return;
        // Abklingzeit nur im Kampf gegen Spieler: Mob-Treffer starten sie nicht und werden auch nicht abgeschwaecht
        if (!vsPlayer && plugin.getConfig().getBoolean("mace.cooldown_players_only", true)) return;
        boolean counts = smash || "any".equalsIgnoreCase(plugin.getConfig().getString("mace.cooldown_on", "smash"));
        if (!counts) return;
        long now = System.currentTimeMillis();
        cooldownUntil.put(p.getUniqueId(), now + seconds * 1000L);
        p.setCooldown(hand, seconds * 20);
    }
}
