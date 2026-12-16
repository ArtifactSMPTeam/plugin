package de.artifactsmp.structures;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Eigene Beutepools aus der config.yml (loot_pools.<name>). Format je Eintrag:
 * { item: iron_ingot, min: 2, max: 8, weight: 20, enchant_levels: 0, treasure: false }
 */
final class LootPools {
    private final StructuresPlugin plugin;

    LootPools(StructuresPlugin plugin) {
        this.plugin = plugin;
    }

    void fill(Inventory inv, String pool, Random rnd) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("loot_pools." + pool);
        if (sec == null) {
            plugin.getLogger().warning("Beutepool '" + pool + "' fehlt in der config.yml");
            return;
        }
        int rolls = sec.getInt("rolls_min", 4) + rnd.nextInt(Math.max(1, sec.getInt("rolls_max", 8) - sec.getInt("rolls_min", 4) + 1));
        List<Map<?, ?>> entries = sec.getMapList("entries");
        double total = 0;
        List<double[]> weights = new ArrayList<>();
        for (Map<?, ?> e : entries) {
            double w = StructureDef.dnum(e.get("weight"), 1);
            total += w;
            weights.add(new double[]{w});
        }
        inv.clear();
        for (int r = 0; r < rolls && total > 0; r++) {
            double pick = rnd.nextDouble() * total;
            int i = 0;
            for (; i < entries.size() - 1; i++) {
                pick -= weights.get(i)[0];
                if (pick < 0) break;
            }
            ItemStack item = make(entries.get(i), rnd);
            if (item == null) continue;
            // zufaelliger freier Platz wie in Vanilla-Truhen
            for (int t = 0; t < 20; t++) {
                int slot = rnd.nextInt(inv.getSize());
                if (inv.getItem(slot) == null) { inv.setItem(slot, item); break; }
            }
        }
        // extras: unabhaengige Zusatz-Ziehungen je Truhe, z. B. Schmiedevorlagen wie im zweiten Vanilla-Pool
        for (Map<?, ?> e : sec.getMapList("extras")) {
            if (rnd.nextDouble() >= StructureDef.dnum(e.get("chance"), 0)) continue;
            ItemStack item = make(e, rnd);
            if (item != null) put(inv, item, rnd);
        }
    }

    /** Bonus-Item (z. B. verzauberter Goldapfel): Chance je Truhe, die nach jedem Treffer mit factor sinkt. state = Chance je Pool. */
    boolean bonus(Inventory inv, String pool, Random rnd, Map<String, Double> state) {
        ConfigurationSection b = plugin.getConfig().getConfigurationSection("loot_pools." + pool + ".bonus");
        if (b == null) return false;
        Material m = Material.matchMaterial(b.getString("item", "enchanted_golden_apple"));
        if (m == null) return false;
        double ch = state.computeIfAbsent(pool, k -> b.getDouble("chance", 0.16));
        if (rnd.nextDouble() >= ch) return false;
        state.put(pool, ch * b.getDouble("factor", 0.5));
        put(inv, new ItemStack(m), rnd);
        return true;
    }

    private static void put(Inventory inv, ItemStack item, Random rnd) {
        for (int t = 0; t < 30; t++) {
            int slot = rnd.nextInt(inv.getSize());
            if (inv.getItem(slot) == null) { inv.setItem(slot, item); return; }
        }
        inv.addItem(item);
    }

    /** Zahl oder Bereich "a-b" (zufaellig dazwischen). */
    static int range(Object o, Random rnd, int def) {
        if (o == null) return def;
        String t = String.valueOf(o).trim();
        int d = t.indexOf('-', 1);
        if (d > 0) {
            try {
                int a = Integer.parseInt(t.substring(0, d).trim()), b = Integer.parseInt(t.substring(d + 1).trim());
                return Math.min(a, b) + rnd.nextInt(Math.abs(b - a) + 1);
            } catch (NumberFormatException ignored) { return def; }
        }
        return StructureDef.num(o, def);
    }

    private ItemStack make(Map<?, ?> e, Random rnd) {
        Material m = Material.matchMaterial(String.valueOf(e.get("item")).toLowerCase(Locale.ROOT));
        if (m == null || !m.isItem()) {
            plugin.getLogger().warning("Unbekanntes Item im Beutepool: " + e.get("item"));
            return null;
        }
        int min = StructureDef.num(e.get("min"), 1), max = StructureDef.num(e.get("max"), min);
        int count = min + rnd.nextInt(Math.max(1, max - min + 1));
        ItemStack it = new ItemStack(m, Math.min(count, m.getMaxStackSize()));
        // Traenke / Pfeile mit Effekt: potion: strong_healing, swiftness, ...
        if (e.get("potion") != null && it.getItemMeta() instanceof org.bukkit.inventory.meta.PotionMeta pm) {
            try {
                pm.setBasePotionType(org.bukkit.potion.PotionType.valueOf(String.valueOf(e.get("potion")).toUpperCase(Locale.ROOT)));
                it.setItemMeta(pm);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Unbekannter Trank im Beutepool: " + e.get("potion"));
            }
        }
        // feste Verzauberungen: enchants: {sharpness: 3, unbreaking: 2} (bei Buechern als gespeicherte Verzauberung)
        if (e.get("enchants") instanceof Map<?, ?> en) {
            if (m == Material.BOOK) it = new ItemStack(Material.ENCHANTED_BOOK, 1);
            org.bukkit.inventory.meta.ItemMeta im = it.getItemMeta();
            for (Map.Entry<?, ?> x : en.entrySet()) {
                org.bukkit.enchantments.Enchantment ench = org.bukkit.Registry.ENCHANTMENT.get(org.bukkit.NamespacedKey.minecraft(String.valueOf(x.getKey()).toLowerCase(Locale.ROOT)));
                if (ench == null) { plugin.getLogger().warning("Unbekannte Verzauberung im Beutepool: " + x.getKey()); continue; }
                int level = range(x.getValue(), rnd, 1);
                if (im instanceof org.bukkit.inventory.meta.EnchantmentStorageMeta esm) esm.addStoredEnchant(ench, level, true);
                else im.addEnchant(ench, level, true);
            }
            it.setItemMeta(im);
            return it;
        }
        int lv = range(e.get("enchant_levels"), rnd, 0);
        if (lv > 0) {
            boolean treasure = Boolean.TRUE.equals(e.get("treasure"));
            try {
                it = Bukkit.getItemFactory().enchantWithLevels(it, lv, treasure, rnd);
            } catch (Throwable t) {
                plugin.getLogger().warning("Verzaubern fehlgeschlagen fuer " + m + ": " + t);
            }
        }
        return it;
    }
}
