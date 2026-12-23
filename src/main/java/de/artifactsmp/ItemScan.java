package de.artifactsmp;

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Material;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Schnelle Blicke in Items. getItemMeta() und sogar hasItemMeta() kopieren jedes Mal alles, was im Item steckt (bei einer vollen
 * Shulkerkiste sehr viel) - hier wird zuerst die Item-Art geprueft und dann nur das gelesen, was gebraucht wird.
 */
final class ItemScan {
    private static final Set<Material> BUNDLES = EnumSet.noneOf(Material.class);

    static {
        for (Material m : Material.values()) if (!m.isLegacy() && m.name().endsWith("BUNDLE")) BUNDLES.add(m);
    }

    private ItemScan() {
    }

    static boolean bundle(ItemStack it) {
        return it != null && BUNDLES.contains(it.getType());
    }

    /** Inhalt eines Buendels, leer bei allen anderen Items */
    static List<ItemStack> inBundle(ItemStack it) {
        if (!bundle(it)) return List.of();
        var c = it.getData(DataComponentTypes.BUNDLE_CONTENTS);
        return c == null ? List.of() : c.contents();
    }

    /** Inhalt einer Shulkerkiste (oder anderer Behaelter mit gespeichertem Inhalt), leer bei allen anderen Items */
    static List<ItemStack> inContainer(ItemStack it) {
        if (it == null || !it.hasData(DataComponentTypes.CONTAINER)) return List.of();
        var c = it.getData(DataComponentTypes.CONTAINER);
        return c == null ? List.of() : c.contents();
    }

    /** So viele Items dieser Art stecken im Stapel selbst oder im Buendel */
    static int count(ItemStack it, Material m) {
        if (it == null) return 0;
        if (it.getType() == m) return it.getAmount();
        int n = 0;
        for (ItemStack in : inBundle(it)) if (in != null && in.getType() == m) n += in.getAmount();
        return n;
    }

    /** Verzauberung auf dem Item oder in einem Verzauberungsbuch gespeichert? */
    static boolean enchanted(ItemStack it, Enchantment e) {
        if (it == null) return false;
        return it.containsEnchantment(e)
                || it.getType() == Material.ENCHANTED_BOOK && it.getItemMeta() instanceof EnchantmentStorageMeta m && m.hasStoredEnchant(e);
    }
}
