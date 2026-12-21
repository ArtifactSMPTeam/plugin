package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BundleMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Endkristalle: nur auf Grundgestein, nach dem Setzen kurze Abklingzeit (Standard 5 s) und hoechstens 8 Stueck im Inventar
 * (Inventar, Zweithand, Maus-Cursor und Buendel zaehlen; Shulkerkisten nicht - die muss man erst aufstellen).
 * Ueberzaehlige landen in der gerade geoeffneten Kiste oder fallen vor die Fuesse.
 */
public final class CrystalLimit implements Listener {

    private final ArtifactSMP plugin;
    private final Map<UUID, Long> lastPlace = new HashMap<>();

    public CrystalLimit(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    private int max() {
        return plugin.getConfig().getInt("end_crystals.max_in_inventory", 8);
    }

    private long cooldownMs() {
        return (long) (plugin.getConfig().getDouble("end_crystals.place_cooldown_seconds", 5) * 1000);
    }

    private static boolean exempt(Player p) {
        return p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR;
    }

    private Lang lang(Player p) {
        return plugin.languages().of(p);
    }

    // ------------------------------------------------------------------ Abklingzeit nach dem Setzen

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(EntityPlaceEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        if (!(e.getEntity() instanceof EnderCrystal) || e.getPlayer() == null) return;
        Player p = e.getPlayer();
        // nur auf Grundgestein (nicht auf Obsidian)
        if (plugin.getConfig().getBoolean("end_crystals.bedrock_only", true) && !exempt(p) && e.getBlock().getType() != Material.BEDROCK) {
            e.setCancelled(true);
            p.sendActionBar(Component.text(Messages.t(lang(p), "crystal_bedrock"), NamedTextColor.RED));
            return;
        }
        long cd = cooldownMs();
        if (cd <= 0 || exempt(p)) return;
        long now = System.currentTimeMillis();
        Long last = lastPlace.get(p.getUniqueId());
        if (last != null && now - last < cd) {
            e.setCancelled(true);
            double left = Math.ceil((cd - (now - last)) / 100.0) / 10.0;
            p.sendActionBar(Component.text(Messages.t(lang(p), "crystal_cooldown", left), NamedTextColor.RED));
            return;
        }
        lastPlace.put(p.getUniqueId(), now);
        p.setCooldown(Material.END_CRYSTAL, (int) (cd / 50));      // Anzeige im Hotbar-Slot wie bei Enderperlen
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        lastPlace.remove(e.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ Hoechstzahl im Inventar

    private static int inBundle(ItemStack it) {
        if (it == null || !(it.getItemMeta() instanceof BundleMeta bm)) return 0;
        int n = 0;
        for (ItemStack in : bm.getItems()) if (in != null && in.getType() == Material.END_CRYSTAL) n += in.getAmount();
        return n;
    }

    private static int countStack(ItemStack it) {
        if (it == null) return 0;
        if (it.getType() == Material.END_CRYSTAL) return it.getAmount();
        return inBundle(it);
    }

    public int count(Player p) {
        PlayerInventory inv = p.getInventory();
        int n = 0;
        for (ItemStack it : inv.getStorageContents()) n += countStack(it);
        n += countStack(inv.getItemInOffHand());
        n += countStack(p.getItemOnCursor());
        return n;
    }

    /** Ueberzaehlige Kristalle abgeben: erst lose Stapel (Inventar vor Hotbar), dann Buendel. */
    public void enforce(Player p) {
        int max = max();
        if (max <= 0 || exempt(p) || !p.isOnline()) return;
        int excess = count(p) - max;
        if (excess <= 0) return;
        PlayerInventory inv = p.getInventory();
        int removed = 0;
        // 1) lose Stapel: Maus, Inventar (Slots 35..9), Zweithand, Hotbar (8..0)
        ItemStack cur = p.getItemOnCursor();
        if (cur.getType() == Material.END_CRYSTAL) {
            int take = Math.min(excess - removed, cur.getAmount());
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
            if (it == null || it.getType() != Material.END_CRYSTAL) continue;
            int take = Math.min(excess - removed, it.getAmount());
            it.setAmount(it.getAmount() - take);
            inv.setItem(slot, it.getAmount() <= 0 ? null : it);
            removed += take;
        }
        // 2) Buendel
        for (int slot = 0; slot <= 40 && removed < excess; slot++) {
            ItemStack it = inv.getItem(slot);
            if (it == null || !(it.getItemMeta() instanceof BundleMeta bm)) continue;
            List<ItemStack> keep = new ArrayList<>();
            boolean changed = false;
            for (ItemStack in : bm.getItems()) {
                if (in != null && in.getType() == Material.END_CRYSTAL && removed < excess) {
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
        // zurueck in die offene Kiste, sonst vor die Fuesse
        ItemStack back = new ItemStack(Material.END_CRYSTAL, removed);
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
        p.sendActionBar(Component.text(Messages.t(lang(p), "crystal_limit", max), NamedTextColor.RED));
    }

    public void sweep() {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        if (max() <= 0) return;
        for (Player p : Bukkit.getOnlinePlayers()) enforce(p);
    }

    private void later(Player p) {
        Bukkit.getScheduler().runTask(plugin, () -> enforce(p));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        if (!(e.getEntity() instanceof Player p) || exempt(p)) return;
        int max = max();
        if (max <= 0) return;
        ItemStack it = e.getItem().getItemStack();
        int add = countStack(it);
        if (add <= 0) return;
        int room = max - count(p);
        if (room >= add) return;
        e.setCancelled(true);
        if (room <= 0 || it.getType() != Material.END_CRYSTAL) {
            p.sendActionBar(Component.text(Messages.t(lang(p), "crystal_limit", max), NamedTextColor.RED));
            return;
        }
        // nur so viele aufheben, wie noch Platz ist
        Map<Integer, ItemStack> left = p.getInventory().addItem(it.asQuantity(room));
        int got = room - left.values().stream().mapToInt(ItemStack::getAmount).sum();
        if (got > 0) {
            it.setAmount(it.getAmount() - got);
            if (it.getAmount() <= 0) e.getItem().remove();
            else e.getItem().setItemStack(it);
            p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.2f, 1.6f);
        }
        p.sendActionBar(Component.text(Messages.t(lang(p), "crystal_limit", max), NamedTextColor.RED));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        if (e.getWhoClicked() instanceof Player p) later(p);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        if (e.getWhoClicked() instanceof Player p) later(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        later(e.getPlayer());
    }
}
