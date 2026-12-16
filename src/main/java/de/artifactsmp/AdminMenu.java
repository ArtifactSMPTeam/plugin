package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * /a menu: alle Waffen auf einen Blick - wie oft geschmiedet, wo die Waffe gerade ist, wo die Altaere stehen.
 * Linksklick: zur Waffe, Rechtsklick: zum Altar, Shift + Rechtsklick (2x): Schmiede-Zaehler zuruecksetzen.
 */
public final class AdminMenu implements Listener {

    private static final int[] SLOTS = {10, 12, 14, 16, 28, 30, 32, 34};

    private static final class Holder implements InventoryHolder {
        final Map<Integer, WeaponType> slots = new HashMap<>();
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final ArtifactSMP plugin;
    private final Map<UUID, Long> confirmReset = new HashMap<>();
    private final Map<UUID, WeaponType> confirmWhat = new HashMap<>();

    public AdminMenu(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    private static Component line(String s, NamedTextColor c) {
        return Component.text(s, c).decoration(TextDecoration.ITALIC, false);
    }

    private static ItemStack pane() {
        ItemStack it = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta m = it.getItemMeta();
        m.itemName(Component.text(" "));
        m.setHideTooltip(true);
        it.setItemMeta(m);
        return it;
    }

    public void open(Player p) {
        Lang l = plugin.languages().of(p);
        plugin.tracker().scanOnline();
        Map<WeaponType, List<Player>> live = plugin.tracker().liveHolders();
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 45, Component.text(Messages.t(l, "admin_title")));
        h.inv = inv;
        for (int i = 0; i < 45; i++) inv.setItem(i, pane());
        WeaponType[] all = WeaponType.values();
        for (int i = 0; i < all.length && i < SLOTS.length; i++) {
            WeaponType t = all[i];
            AltarManager am = plugin.altars();
            int done = am.crafted(t), max = am.maxCrafts(t);
            List<Component> lore = new ArrayList<>();
            lore.add(line(Messages.t(l, "admin_forged", done, max > 0 ? max : "∞"), am.forgeable(t) ? NamedTextColor.GREEN : NamedTextColor.RED));
            WeaponTracker.Status st = plugin.tracker().status(t, l, live);
            lore.add(line(Messages.t(l, "admin_where"), NamedTextColor.GRAY));
            for (String part : wrap(st.text(), 48)) lore.add(line("  " + part, st.color()));
            List<Location> altars = am.altarLocations(t);
            lore.add(line(Messages.t(l, "admin_altars", altars.size()), NamedTextColor.GRAY));
            for (Location a : altars) lore.add(line("  " + a.getWorld().getName() + " " + a.getBlockX() + " " + a.getBlockY() + " " + a.getBlockZ(), NamedTextColor.DARK_AQUA));
            lore.add(Component.empty());
            lore.add(line(Messages.t(l, "admin_left"), NamedTextColor.YELLOW));
            lore.add(line(Messages.t(l, "admin_right"), NamedTextColor.YELLOW));
            lore.add(line(Messages.t(l, "admin_shift_right"), NamedTextColor.RED));
            inv.setItem(SLOTS[i], plugin.items().icon(t, l, lore));
            h.slots.put(SLOTS[i], t);
        }
        p.openInventory(inv);
    }

    private static List<String> wrap(String s, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String word : s.split(" ")) {
            if (cur.length() + word.length() + 1 > w && cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(word);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) return;
        WeaponType t = h.slots.get(e.getSlot());
        if (t == null || !p.hasPermission("artifactsmp.admin")) return;
        Lang l = plugin.languages().of(p);
        ClickType c = e.getClick();
        if (c == ClickType.SHIFT_RIGHT) {
            long now = System.currentTimeMillis();
            Long first = confirmReset.get(p.getUniqueId());
            if (first != null && now - first < 5000 && confirmWhat.get(p.getUniqueId()) == t) {
                confirmReset.remove(p.getUniqueId());
                plugin.altars().resetCrafts(t);
                p.sendMessage(Component.text(Messages.t(l, "altar_reset"), NamedTextColor.GREEN).append(Component.text(" ")).append(plugin.items().displayName(t, l)));
                p.playSound(p.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 1.2f);
                open(p);
            } else {
                confirmReset.put(p.getUniqueId(), now);
                confirmWhat.put(p.getUniqueId(), t);
                p.sendMessage(Component.text(Messages.t(l, "admin_confirm_reset"), NamedTextColor.RED));
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.8f);
            }
            return;
        }
        Location target = null;
        if (c.isLeftClick()) {
            target = plugin.tracker().status(t, l, plugin.tracker().liveHolders()).target();
            if (target == null) p.sendMessage(Component.text(Messages.t(l, "admin_no_location"), NamedTextColor.RED));
        } else if (c.isRightClick()) {
            List<Location> a = plugin.altars().altarLocations(t);
            if (a.isEmpty()) p.sendMessage(Component.text(Messages.t(l, "admin_no_altar"), NamedTextColor.RED));
            else target = a.get(0).clone().add(0, 1, 2);
        }
        if (target != null) {
            p.closeInventory();
            Location to = target.clone();
            to.setY(target.getY() + 1);
            p.teleport(to);
            p.playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.2f);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
