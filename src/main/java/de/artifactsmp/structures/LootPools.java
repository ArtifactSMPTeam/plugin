package de.artifactsmp.structures;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Eigene Beutepools aus der config.yml (loot_pools.<name>).
 * <pre>
 * rolls_min/rolls_max   Ziehungen aus entries
 * entries               { item, weight, min, max, potion, enchants: {sharpness: 1-3}, enchant_levels: 10-20 }
 * extras                { item, chance, ... }  unabhaengige Zusatz-Ziehung je Truhe
 * bonus                 { item, chance, factor } Chance je Truhe, sinkt nach jedem Treffer in derselben Struktur
 * caps                  { items: [..], per_chest: 2, per_structure: 8 }  harte Obergrenzen (Ueberschuss wird entfernt)
 * guaranteed            { item, chests: 4, amount: 2 }  genau so viele zufaellige Truhen der Struktur bekommen dieses Item
 *                       (z. B. 4 Truhen mit je 2 verzauberten Goldaepfeln); sonst taucht es dort nirgends auf
 * min_slots             so viele Plaetze werden mindestens belegt: Stapel werden wie in Vanilla aufgeteilt,
 *                       reicht das nicht, kommen Fuell-Items aus filler dazu (Gold-Nuggets, Barren ...)
 * </pre>
 * Verbotene Items (Ruestung, Enderperlen, Totems, Speere, Streitkolben ...) werden nie erzeugt, auch wenn sie in
 * einer eigenen Config stehen.
 */
final class LootPools {
    private final StructuresPlugin plugin;

    LootPools(StructuresPlugin plugin) {
        this.plugin = plugin;
    }

    /** Zustand ueber alle Truhen einer Struktur (Bonus-Chance, verbrauchte Obergrenzen). */
    static final class State {
        final Map<String, Double> bonusChance = new HashMap<>();
        final Map<String, Integer> capUsed = new HashMap<>();
        int bonusGiven;
    }

    /** Items, die nie in Beutetruhen landen (PvP-Server: keine Ruestung, keine Perlen, nichts Gebanntes). */
    static boolean forbidden(Material m) {
        String n = m.name();
        if (n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS")
                || n.endsWith("_HORSE_ARMOR") || n.endsWith("_SPEAR") || n.startsWith("NETHERITE_") || n.endsWith("SHULKER_BOX"))
            return true;
        return switch (n) {
            case "ENDER_PEARL", "ENDER_EYE", "TOTEM_OF_UNDYING", "MACE", "HEAVY_CORE", "END_CRYSTAL", "TNT_MINECART", "ELYTRA",
                 "WOLF_ARMOR", "SPAWNER", "TRIAL_KEY", "OMINOUS_TRIAL_KEY", "ANCIENT_DEBRIS" -> true;
            default -> false;
        };
    }

    void fill(Inventory inv, String pool, Random rnd) {
        fill(inv, pool, rnd, new State());
    }

    void fill(Inventory inv, String pool, Random rnd, State st) {
        fill(inv, pool, rnd, st, false);
    }

    /** Fuer Tests (/astructure loottest): welche der per Truhen einer Struktur die garantierten Items bekommen. */
    java.util.Set<Integer> pickGuaranteed(String pool, int per, Random rnd) {
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < per; i++) idx.add(i);
        java.util.Collections.shuffle(idx, rnd);
        int n = plugin.getConfig().getInt("loot_pools." + pool + ".guaranteed.chests", 0);
        return new java.util.HashSet<>(idx.subList(0, Math.min(n, per)));
    }

    private static Inventory chestInventory(org.bukkit.block.Container c) {
        return c instanceof org.bukkit.block.Chest ch ? ch.getBlockInventory() : c.getInventory();
    }

    private static org.bukkit.block.Container chestAt(org.bukkit.World world, Object entry, int px, int y0, int pz) {
        if (!(entry instanceof List<?> l) || l.size() < 4) return null;
        return world.getBlockAt(px + ((Number) l.get(0)).intValue(), y0 + ((Number) l.get(1)).intValue(), pz + ((Number) l.get(2)).intValue())
                .getState() instanceof org.bukkit.block.Container c ? c : null;
    }

    /** Inhalt aller Beutetruhen herausnehmen (Truhen sind danach leer). null = keine Truhe da oder noch nie geoeffnete Vanilla-Beute. */
    List<ItemStack[]> takeOut(org.bukkit.World world, StructureDef def, int px, int y0, int pz) {
        List<ItemStack[]> out = new ArrayList<>();
        for (Object o : def.loot) {
            org.bukkit.block.Container c = chestAt(world, o, px, y0, pz);
            if (c == null || c instanceof org.bukkit.loot.Lootable lt && lt.getLootTable() != null) { out.add(null); continue; }
            Inventory inv = chestInventory(c);
            ItemStack[] items = inv.getContents();
            for (int i = 0; i < items.length; i++) if (items[i] != null) items[i] = items[i].clone();
            out.add(items);
            inv.clear();
        }
        return out;
    }

    /** Mit takeOut gemerkte Inhalte in die (gedrehten) Beutetruhen zuruecklegen. */
    void putBack(org.bukkit.World world, StructureDef def, int px, int y0, int pz, List<ItemStack[]> items) {
        for (int i = 0; i < def.loot.size() && i < items.size(); i++) {
            if (items.get(i) == null) continue;
            org.bukkit.block.Container c = chestAt(world, def.loot.get(i), px, y0, pz);
            if (c != null) chestInventory(c).setContents(items.get(i));
        }
    }

    /** Alle Beutetruhen einer gebauten Struktur (neu) fuellen. px/y0/pz = Ursprung des ersten Bauteils. */
    int fillStructure(org.bukkit.World world, StructureDef def, int px, int y0, int pz, Random rnd, State st) {
        // welche Truhen bekommen die garantierten Items? (je Pool zufaellig ausgewaehlt)
        Map<String, List<Integer>> byPool = new HashMap<>();
        for (int i = 0; i < def.loot.size(); i++)
            if (def.loot.get(i) instanceof List<?> l && l.size() >= 4 && String.valueOf(l.get(3)).startsWith("artifactsmp:"))
                byPool.computeIfAbsent(String.valueOf(l.get(3)).substring("artifactsmp:".length()), k -> new ArrayList<>()).add(i);
        java.util.Set<Integer> special = new java.util.HashSet<>();
        for (Map.Entry<String, List<Integer>> e : byPool.entrySet()) {
            int n = plugin.getConfig().getInt("loot_pools." + e.getKey() + ".guaranteed.chests", 0);
            List<Integer> idx = new ArrayList<>(e.getValue());
            java.util.Collections.shuffle(idx, rnd);
            special.addAll(idx.subList(0, Math.min(n, idx.size())));
        }
        int ok = 0;
        for (int i = 0; i < def.loot.size(); i++) {
            if (!(def.loot.get(i) instanceof List<?> l) || l.size() < 4) continue;
            int x = px + ((Number) l.get(0)).intValue(), y = y0 + ((Number) l.get(1)).intValue(), z = pz + ((Number) l.get(2)).intValue();
            String key = String.valueOf(l.get(3));
            org.bukkit.block.BlockState bs = world.getBlockAt(x, y, z).getState();
            if (key.startsWith("artifactsmp:") && bs instanceof org.bukkit.block.Container cont) {
                fill(cont.getInventory(), key.substring("artifactsmp:".length()), rnd, st, special.contains(i));
                ok++;
                continue;
            }
            org.bukkit.loot.LootTable table = Bukkit.getLootTable(org.bukkit.NamespacedKey.fromString(key));
            if (table != null && bs instanceof org.bukkit.loot.Lootable lt) {
                if (bs instanceof org.bukkit.block.Container cont) cont.getInventory().clear();
                lt.setLootTable(table, rnd.nextLong());
                bs.update(true, false);
                ok++;
            } else {
                plugin.getLogger().warning(def.name + ": Beutetruhe bei " + x + " " + y + " " + z + " nicht gesetzt (" + key + ")");
            }
        }
        return ok;
    }

    void fill(Inventory inv, String pool, Random rnd, State st, boolean special) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("loot_pools." + pool);
        if (sec == null) {
            plugin.getLogger().warning("Beutepool '" + pool + "' fehlt in der config.yml");
            return;
        }
        inv.clear();
        int rmin = sec.getInt("rolls_min", 5), rmax = Math.max(rmin, sec.getInt("rolls_max", 9));
        int rolls = rmin + rnd.nextInt(rmax - rmin + 1);
        List<Map<?, ?>> entries = sec.getMapList("entries");
        for (int r = 0; r < rolls; r++) {
            ItemStack item = pick(entries, rnd);
            if (item != null) put(inv, item, rnd);
        }
        // extras: unabhaengige Zusatz-Ziehungen je Truhe, z. B. Schmiedevorlagen wie im zweiten Vanilla-Pool
        for (Map<?, ?> e : sec.getMapList("extras")) {
            if (rnd.nextDouble() >= StructureDef.dnum(e.get("chance"), 0)) continue;
            ItemStack item = make(e, rnd);
            if (item != null) put(inv, item, rnd);
        }
        bonus(inv, pool, sec, rnd, st);
        applyCaps(inv, pool, sec, st);
        guaranteed(inv, sec, rnd, special);
        spread(inv, sec, rnd);
    }

    private ItemStack pick(List<Map<?, ?>> entries, Random rnd) {
        double total = 0;
        for (Map<?, ?> e : entries) total += StructureDef.dnum(e.get("weight"), 1);
        if (total <= 0) return null;
        double p = rnd.nextDouble() * total;
        for (Map<?, ?> e : entries) {
            p -= StructureDef.dnum(e.get("weight"), 1);
            if (p < 0) return make(e, rnd);
        }
        return make(entries.get(entries.size() - 1), rnd);
    }

    /** Bonus-Item (z. B. verzauberter Goldapfel): Chance je Truhe, die nach jedem Treffer mit factor sinkt. */
    private void bonus(Inventory inv, String pool, ConfigurationSection sec, Random rnd, State st) {
        ConfigurationSection b = sec.getConfigurationSection("bonus");
        if (b == null) return;
        Material m = Material.matchMaterial(b.getString("item", "enchanted_golden_apple"));
        if (m == null || forbidden(m)) return;
        double ch = st.bonusChance.computeIfAbsent(pool, k -> b.getDouble("chance", 0.16));
        if (rnd.nextDouble() >= ch) return;
        st.bonusChance.put(pool, ch * b.getDouble("factor", 0.5));
        put(inv, new ItemStack(m), rnd);
        st.bonusGiven++;
    }

    /** Garantiertes Item: in ausgewaehlten Truhen genau amount Stueck, in allen anderen gar nicht. */
    private void guaranteed(Inventory inv, ConfigurationSection sec, Random rnd, boolean special) {
        ConfigurationSection g = sec.getConfigurationSection("guaranteed");
        if (g == null) return;
        Material m = Material.matchMaterial(g.getString("item", "enchanted_golden_apple"));
        if (m == null || forbidden(m)) return;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && it.getType() == m) inv.setItem(i, null);
        }
        if (!special) return;
        // Platz fuer die garantierten Items: Goldaepfel derselben Obergrenze weichen (max. 2 Aepfel je Truhe bleibt)
        int amount = Math.max(1, g.getInt("amount", 2));
        if (m == Material.ENCHANTED_GOLDEN_APPLE)
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                if (it != null && it.getType() == Material.GOLDEN_APPLE) inv.setItem(i, null);
            }
        put(inv, new ItemStack(m, Math.min(amount, m.getMaxStackSize())), rnd);
    }

    /** Obergrenzen je Truhe und je Struktur, z. B. hoechstens 2 Goldaepfel pro Truhe und 8 pro Struktur. */
    private void applyCaps(Inventory inv, String pool, ConfigurationSection sec, State st) {
        List<Map<?, ?>> caps = sec.getMapList("caps");
        for (int c = 0; c < caps.size(); c++) {
            Map<?, ?> cap = caps.get(c);
            List<Material> mats = new ArrayList<>();
            if (cap.get("items") instanceof List<?> l)
                for (Object o : l) { Material m = Material.matchMaterial(String.valueOf(o)); if (m != null) mats.add(m); }
            if (mats.isEmpty()) continue;
            int perChest = StructureDef.num(cap.get("per_chest"), Integer.MAX_VALUE);
            int perStruct = StructureDef.num(cap.get("per_structure"), Integer.MAX_VALUE);
            String key = pool + "#" + c;
            int used = st.capUsed.getOrDefault(key, 0);
            int allowed = Math.min(perChest, Math.max(0, perStruct - used));
            int inChest = 0;
            // seltenere Items zuerst behalten (Reihenfolge in items = Prioritaet)
            for (Material m : mats) {
                for (int i = 0; i < inv.getSize(); i++) {
                    ItemStack it = inv.getItem(i);
                    if (it == null || it.getType() != m) continue;
                    int keep = Math.max(0, Math.min(it.getAmount(), allowed - inChest));
                    inChest += keep;
                    if (keep == 0) inv.setItem(i, null);
                    else it.setAmount(keep);
                }
            }
            st.capUsed.put(key, used + inChest);
        }
    }

    /** Stapel auf freie Plaetze aufteilen (wie Vanilla), bis min_slots belegt sind; sonst mit filler auffuellen. */
    private void spread(Inventory inv, ConfigurationSection sec, Random rnd) {
        int want = Math.min(inv.getSize(), sec.getInt("min_slots", 0));
        if (want <= 0) return;
        List<Map<?, ?>> filler = sec.getMapList("filler");
        for (int guard = 0; guard < 200 && used(inv) < want; guard++) {
            List<Integer> big = new ArrayList<>();
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack it = inv.getItem(i);
                if (it != null && it.getAmount() >= 4) big.add(i);      // kleine Stapel (z. B. 2 Goldaepfel) bleiben zusammen
            }
            if (!big.isEmpty() && (filler.isEmpty() || rnd.nextDouble() < 0.7)) {
                ItemStack it = inv.getItem(big.get(rnd.nextInt(big.size())));
                int part = 1 + rnd.nextInt(it.getAmount() / 2);
                ItemStack sp = it.clone();
                sp.setAmount(part);
                it.setAmount(it.getAmount() - part);
                putEmpty(inv, sp, rnd);
            } else if (!filler.isEmpty()) {
                ItemStack f = pick(filler, rnd);
                if (f != null) putEmpty(inv, f, rnd);
            } else break;
        }
    }

    private static int used(Inventory inv) {
        int n = 0;
        for (ItemStack it : inv.getContents()) if (it != null && !it.getType().isAir()) n++;
        return n;
    }

    /** zufaelliger freier Platz wie in Vanilla-Truhen */
    private static void put(Inventory inv, ItemStack item, Random rnd) {
        for (int t = 0; t < 40; t++) {
            int slot = rnd.nextInt(inv.getSize());
            if (inv.getItem(slot) == null) { inv.setItem(slot, item); return; }
        }
        int f = inv.firstEmpty();
        if (f >= 0) inv.setItem(f, item);
    }

    private static void putEmpty(Inventory inv, ItemStack item, Random rnd) {
        put(inv, item, rnd);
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
        if (forbidden(m)) return null;
        int min = StructureDef.num(e.get("min"), 1), max = StructureDef.num(e.get("max"), min);
        int count = min + rnd.nextInt(Math.max(1, max - min + 1));
        ItemStack it = new ItemStack(m, Math.min(count, m.getMaxStackSize()));
        // Traenke / Pfeile mit Effekt: potion: swiftness, fire_resistance, ...
        if (e.get("potion") != null && it.getItemMeta() instanceof org.bukkit.inventory.meta.PotionMeta pm) {
            try {
                pm.setBasePotionType(org.bukkit.potion.PotionType.valueOf(String.valueOf(e.get("potion")).toUpperCase(Locale.ROOT)));
                it.setItemMeta(pm);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Unbekannter Trank im Beutepool: " + e.get("potion"));
            }
        }
        // feste Verzauberungen: enchants: {sharpness: 1-3, unbreaking: 2} (bei Buechern als gespeicherte Verzauberung)
        if (e.get("enchants") instanceof Map<?, ?> en) {
            if (m == Material.BOOK) it = new ItemStack(Material.ENCHANTED_BOOK, 1);
            org.bukkit.inventory.meta.ItemMeta im = it.getItemMeta();
            for (Map.Entry<?, ?> x : en.entrySet()) {
                String name = String.valueOf(x.getKey()).toLowerCase(Locale.ROOT);
                if (name.equals("lunge")) continue;     // gebannt
                org.bukkit.enchantments.Enchantment ench = org.bukkit.Registry.ENCHANTMENT.get(org.bukkit.NamespacedKey.minecraft(name));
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
