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
        int lv = StructureDef.num(e.get("enchant_levels"), 0);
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
