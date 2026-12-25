package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BundleMeta;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Hoechstzahl eines Items im Inventar (hoechstens 4 verzauberte Goldaepfel, hoechstens 8 Endkristalle).
 * Inventar, Zweithand, Maus-Cursor und Buendel zaehlen; Shulkerkisten und Endertruhe nicht.
 * Ueberzaehlige landen in der gerade geoeffneten Kiste oder fallen vor die Fuesse. Gilt nicht im Kreativ-/Zuschauermodus,
 * nicht fuer Apostel und nicht bei /a rules off.
 */
public final class ItemLimit implements Listener {

    private final ArtifactSMP plugin;
    private final Material mat;
    private final String path;
    private final int def;
    private final String msg;

    public ItemLimit(ArtifactSMP plugin, Material mat, String configPath, int def, String msgKey) {
        this.plugin = plugin;
        this.mat = mat;
        this.path = configPath;
        this.def = def;
        this.msg = msgKey;
    }

    private int max() {
        return plugin.getConfig().getInt(path, def);
    }

    private boolean exempt(Player p) {
        return p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || plugin.apostles().is(p);
    }

    private void tell(Player p, int max) {
        p.sendActionBar(Component.text(Messages.t(plugin.languages().of(p), msg, max), NamedTextColor.RED));
    }

    public int count(Player p) {
        PlayerInventory inv = p.getInventory();
        int n = 0;
        for (ItemStack it : inv.getStorageContents()) n += ItemScan.count(it, mat);
        n += ItemScan.count(inv.getItemInOffHand(), mat);
        n += ItemScan.count(p.getItemOnCursor(), mat);
        return n;
    }

    /** Ueberzaehlige abgeben: erst lose Stapel (Maus, Inventar vor Hotbar), dann Buendel. */
    public void enforce(Player p) {
        int max = max();
        if (max <= 0 || exempt(p) || !p.isOnline() || !plugin.rulesOn()) return;
        int excess = count(p) - max;
        if (excess <= 0) return;
        PlayerInventory inv = p.getInventory();
        int removed = 0;
        ItemStack cur = p.getItemOnCursor();
        if (cur.getType() == mat) {
            int take = Math.min(excess, cur.getAmount());
            cur.setAmount(cur.getAmount() - take);
            p.setItemOnCursor(cur.getAmount() <= 0 ? null : cur);
            removed += take;
        }
        List<Integer> order = new ArrayList<>();
        for (int i = 35; i >= 9; i--) order.add(i);
        order.add(40);
        for (int i = 8; i >= 0; i--) order.add(i);
        for (int slot : order) {
            if (removed >= excess) break;
            ItemStack it = inv.getItem(slot);
            if (it == null || it.getType() != mat) continue;
            int take = Math.min(excess - removed, it.getAmount());
            it.setAmount(it.getAmount() - take);
            inv.setItem(slot, it.getAmount() <= 0 ? null : it);
            removed += take;
        }
        for (int slot = 0; slot <= 40 && removed < excess; slot++) {
            ItemStack it = inv.getItem(slot);
            if (!ItemScan.bundle(it) || !(it.getItemMeta() instanceof BundleMeta bm)) continue;
            List<ItemStack> keep = new ArrayList<>();
            boolean changed = false;
            for (ItemStack in : bm.getItems()) {
                if (in != null && in.getType() == mat && removed < excess) {
                    int take = Math.min(excess - removed, in.getAmount());
                    removed += take;
                    changed = true;
                    if (in.getAmount() - take > 0) keep.add(in.asQuantity(in.getAmount() - take));
                } else if (in != null) keep.add(in);
            }
            if (changed) {
                bm.setItems(keep);
                it.setItemMeta(bm);
                inv.setItem(slot, it);
            }
        }
        if (removed <= 0) return;
        ItemStack back = new ItemStack(mat, removed);
        Inventory top = p.getOpenInventory().getTopInventory();
        InventoryType tt = top.getType();
        Map<Integer, ItemStack> rest = Map.of(0, back);
        if (tt != InventoryType.CRAFTING && tt != InventoryType.CREATIVE && tt != InventoryType.PLAYER && tt != InventoryType.WORKBENCH
                && top.getHolder() != null && !(top.getHolder() instanceof org.bukkit.entity.HumanEntity)) {
            rest = top.addItem(back);
        }
        for (ItemStack r : rest.values()) {
            Item drop = p.getWorld().dropItem(p.getLocation(), r);
            drop.setPickupDelay(60);
        }
        tell(p, max);
    }

    private final Set<Player> later = new LinkedHashSet<>();

    /** Nach einem Klick erst im naechsten Tick zaehlen, wenn das Item angekommen ist. */
    private void later(Player p) {
        if (later.isEmpty()) Bukkit.getScheduler().runTask(plugin, () -> {
            List<Player> all = List.copyOf(later);
            later.clear();
            all.forEach(this::enforce);
        });
        later.add(p);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        ItemStack it = e.getItem().getItemStack();
        int add = ItemScan.count(it, mat), max = max();
        if (add <= 0 || max <= 0 || !plugin.rulesOn() || exempt(p)) return;
        int room = max - count(p);
        if (room >= add) return;
        e.setCancelled(true);
        if (room <= 0 || it.getType() != mat) {
            tell(p, max);
            return;
        }
        Map<Integer, ItemStack> left = p.getInventory().addItem(it.asQuantity(room));
        int got = room - left.values().stream().mapToInt(ItemStack::getAmount).sum();
        if (got > 0) {
            it.setAmount(it.getAmount() - got);
            if (it.getAmount() <= 0) e.getItem().remove();
            else e.getItem().setItemStack(it);
            p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.2f, 1.6f);
        }
        tell(p, max);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (plugin.rulesOn() && e.getWhoClicked() instanceof Player p) later(p);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (plugin.rulesOn() && e.getWhoClicked() instanceof Player p) later(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (plugin.rulesOn()) later(e.getPlayer());
    }
}
