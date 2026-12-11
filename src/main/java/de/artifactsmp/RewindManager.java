package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Speichert regelmaessig die Haltbarkeit aller Items (fuer Rewind des Chronos-Zepters). */
public final class RewindManager {

    public record Result(int items, long minutes) {
    }

    private record Snapshot(long time, Map<String, Integer> damage) {
    }

    private final ArtifactSMP plugin;
    private final NamespacedKey uidKey;
    private final Map<UUID, ArrayDeque<Snapshot>> snaps = new HashMap<>();

    public RewindManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.uidKey = new NamespacedKey(plugin, "rewind_uid");
    }

    public void snapshotAll() {
        for (Player p : Bukkit.getOnlinePlayers()) snapshot(p);
    }

    private void snapshot(Player p) {
        Map<String, Integer> damage = new HashMap<>();
        PlayerInventory inv = p.getInventory();
        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType().isAir() || it.getType().getMaxDurability() <= 0) continue;
            ItemMeta meta = it.getItemMeta();
            if (!(meta instanceof Damageable dm)) continue;
            String uid = meta.getPersistentDataContainer().get(uidKey, PersistentDataType.STRING);
            if (uid == null) {
                uid = UUID.randomUUID().toString();
                meta.getPersistentDataContainer().set(uidKey, PersistentDataType.STRING, uid);
                it.setItemMeta(meta);
                inv.setItem(i, it);
            }
            damage.put(uid, dm.getDamage());
        }
        ArrayDeque<Snapshot> dq = snaps.computeIfAbsent(p.getUniqueId(), k -> new ArrayDeque<>());
        dq.addLast(new Snapshot(System.currentTimeMillis(), damage));
        long interval = Math.max(10L, plugin.getConfig().getLong("rewind.snapshot_interval_seconds", 60L));
        long max = plugin.getConfig().getLong("rewind.keep_minutes", 12L) * 60L / interval + 2;
        while (dq.size() > max) dq.pollFirst();
    }

    /** null = noch kein gespeicherter Stand. */
    public Result rewind(Player p, int minutes, boolean onlyRepair) {
        ArrayDeque<Snapshot> dq = snaps.get(p.getUniqueId());
        if (dq == null || dq.isEmpty()) return null;
        long goal = System.currentTimeMillis() - minutes * 60_000L;
        Snapshot pick = null;
        for (Snapshot s : dq) if (s.time() <= goal) pick = s;
        if (pick == null) pick = dq.peekFirst();
        PlayerInventory inv = p.getInventory();
        ItemStack[] contents = inv.getContents();
        int restored = 0;
        for (int i = 0; i < contents.length; i++) {
            ItemStack it = contents[i];
            if (it == null || it.getType().isAir()) continue;
            ItemMeta meta = it.getItemMeta();
            if (!(meta instanceof Damageable dm)) continue;
            String uid = meta.getPersistentDataContainer().get(uidKey, PersistentDataType.STRING);
            Integer old = uid == null ? null : pick.damage().get(uid);
            if (old == null || old == dm.getDamage() || (onlyRepair && old > dm.getDamage())) continue;
            dm.setDamage(old);
            it.setItemMeta(meta);
            inv.setItem(i, it);
            restored++;
        }
        return new Result(restored, Math.max(1, (System.currentTimeMillis() - pick.time()) / 60_000L));
    }
}
