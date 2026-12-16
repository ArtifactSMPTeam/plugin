package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** /rezepte (/recipes): Werkbank-Rezepte der Zwischen-Items und welche Waffen noch geschmiedet werden koennen. */
public final class RecipeMenu implements Listener, CommandExecutor, TabCompleter {

    /** Kennzeichnet unsere Inventare. */
    private static final class Holder implements InventoryHolder {
        final String recipe;        // null = Uebersicht
        Inventory inv;

        Holder(String recipe) {
            this.recipe = recipe;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final int[] GRID = {10, 11, 12, 19, 20, 21, 28, 29, 30};
    private final ArtifactSMP plugin;

    public RecipeMenu(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Only for players.");
            return true;
        }
        openOverview(p);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] args) {
        return List.of();
    }

    private static ItemStack pane() {
        return pane(Material.LIGHT_GRAY_STAINED_GLASS_PANE);
    }

    private static ItemStack pane(Material mat) {
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.itemName(Component.text(" "));
        m.setHideTooltip(true);
        it.setItemMeta(m);
        return it;
    }

    private static ItemStack named(Material mat, Component name) {
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.itemName(name);
        m.addItemFlags(ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        it.setItemMeta(m);
        return it;
    }

    public void openOverview(Player p) {
        Lang l = plugin.languages().of(p);
        Holder h = new Holder(null);
        Inventory inv = Bukkit.createInventory(h, 54, Component.text(Messages.t(l, "recipes_title")));
        h.inv = inv;
        for (int i = 0; i < 54; i++) {
            int r = i / 9, c = i % 9;
            boolean inner = r >= 1 && r <= 4 && c >= 1 && c <= 7;
            inv.setItem(i, inner ? null : pane());
        }
        int idx = 0;
        for (String id : IngredientItems.DEFS.keySet()) {
            int slot = 10 + (idx / 7) * 9 + (idx % 7);
            idx++;
            if (slot > 43) break;
            ItemStack it = plugin.ingredients().create(id, l);
            ItemMeta m = it.getItemMeta();
            List<Component> lore = m.lore() == null ? new ArrayList<>() : new ArrayList<>(m.lore());
            lore.add(Component.empty());
            lore.add(Component.text(Messages.t(l, "recipes_click"), NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
            m.lore(lore);
            it.setItemMeta(m);
            inv.setItem(slot, it);
        }
        // Waffen: welche koennen noch geschmiedet werden?
        int[] wslots = {36, 37, 38, 39, 41, 42, 43, 44};
        WeaponType[] all = WeaponType.values();
        for (int i = 0; i < all.length && i < wslots.length; i++) {
            WeaponType t = all[i];
            int done = plugin.altars().crafted(t), max = plugin.altars().maxCrafts(t);
            boolean free = plugin.altars().forgeable(t);
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text(free ? Messages.t(l, "recipes_weapon_free", done, max > 0 ? max : "∞") : Messages.t(l, "recipes_weapon_taken"),
                    free ? NamedTextColor.GREEN : NamedTextColor.RED).decoration(TextDecoration.ITALIC, false));
            if (free) lore.add(Component.text(Messages.t(l, "recipes_weapon_hint"), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
            inv.setItem(wslots[i], plugin.items().icon(t, l, lore));
        }
        ItemStack info = named(Material.NETHER_STAR, Component.text(Messages.t(l, "recipes_weapons"), NamedTextColor.GOLD)
                .decoration(TextDecoration.ITALIC, false));
        inv.setItem(40, info);
        p.openInventory(inv);
    }

    public void openRecipe(Player p, String id) {
        IngredientItems.Def d = IngredientItems.DEFS.get(id);
        if (d == null) return;
        Lang l = plugin.languages().of(p);
        Holder h = new Holder(id);
        Inventory inv = Bukkit.createInventory(h, 45, Component.text(Messages.t(l, "recipes_table") + " - " + (l == Lang.DE ? d.nameDe() : d.nameEn())));
        h.inv = inv;
        for (int i = 0; i < 45; i++) inv.setItem(i, pane());
        String[] shape = d.shape();
        int rowOffset = shape.length == 1 ? 1 : 0;           // einzeilige Rezepte in die Mitte
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                int slot = GRID[r * 3 + c];
                int sr = r - rowOffset;
                char ch = sr >= 0 && sr < shape.length && c < shape[sr].length() ? shape[sr].charAt(c) : ' ';
                Object spec = d.keys().get(ch);
                inv.setItem(slot, spec == null ? pane(Material.GRAY_STAINED_GLASS_PANE) : IngredientItems.displayOf((String) spec));
            }
        }
        inv.setItem(24, named(Material.SPECTRAL_ARROW, Component.text("→", NamedTextColor.WHITE)));
        inv.setItem(26, plugin.ingredients().create(id, l));
        inv.setItem(36, named(Material.ARROW, Component.text(Messages.t(l, "recipes_back"), NamedTextColor.YELLOW)
                .decoration(TextDecoration.ITALIC, false)));
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) return;
        if (h.recipe == null) {
            String id = IngredientItems.idOf(e.getCurrentItem());
            if (id != null) {
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
                openRecipe(p, id);
            }
        } else if (e.getSlot() == 36) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.0f);
            openOverview(p);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @SuppressWarnings("unused")
    private static Map<String, IngredientItems.Def> defs() {
        return IngredientItems.DEFS;
    }
}
