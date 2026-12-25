package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;

import java.io.File;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Voruebergehende Bloecke (Krater des Meteors): merkt sich den Originalblock und setzt ihn nach Ablauf zurueck.
 * Die Bloecke lassen nichts fallen, Lava fliesst nicht, Feuer breitet sich nicht aus, nichts davon laesst sich
 * abbauen, sprengen, verschieben oder aufsammeln. Offene Krater ueberstehen einen Neustart (temp-blocks.yml).
 */
public final class TempBlocks implements Listener {

    private record Entry(String world, int x, int y, int z, String original, Material placed, long until) {
    }

    private final ArtifactSMP plugin;
    private record Pos(String world, int x, int y, int z) {
    }

    private final Map<Pos, Entry> pending = new LinkedHashMap<>();
    private final File file;
    private boolean dirty, listening;

    public TempBlocks(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "temp-blocks.yml");
    }

    /** Fliessendes Wasser, Feuer, Kolben ... melden sich staendig. Deshalb nur zuhoeren, solange es ueberhaupt einen Krater gibt. */
    private void listen() {
        if (listening == !pending.isEmpty()) return;
        listening = !listening;
        if (listening) Bukkit.getPluginManager().registerEvents(this, plugin);
        else HandlerList.unregisterAll(this);
    }

    private static Pos key(Block b) {
        return new Pos(b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
    }

    public boolean isTemp(Block b) {
        return !pending.isEmpty() && pending.containsKey(key(b));
    }

    public int size() {
        return pending.size();
    }

    /** Setzt den Block voruebergehend (ohne Physik). Liegt dort schon ein Krater-Block, bleibt das Original erhalten. */
    public void set(Block b, Material to, long millis) {
        Pos k = key(b);
        Entry old = pending.get(k);
        String original = old != null ? old.original() : b.getBlockData().getAsString();
        b.setType(to, false);
        pending.put(k, new Entry(b.getWorld().getName(), b.getX(), b.getY(), b.getZ(), original, to, System.currentTimeMillis() + millis));
        dirty = true;
        listen();
    }

    /** jede Sekunde: abgelaufene Bloecke zuruecksetzen, Liste fuer einen Neustart sichern */
    public void tick() {
        if (pending.isEmpty() && !dirty) return;
        long now = System.currentTimeMillis();
        for (Iterator<Entry> it = pending.values().iterator(); it.hasNext(); ) {
            Entry e = it.next();
            if (e.until() > now) continue;
            restore(e);
            it.remove();
            dirty = true;
        }
        if (dirty) save();
        listen();
    }

    private void restore(Entry e) {
        World w = Bukkit.getWorld(e.world());
        if (w == null) return;
        Block b = w.getBlockAt(e.x(), e.y(), e.z());
        Material now = b.getType();
        // nur zuruecksetzen, wenn dort noch der Krater-Block ist (oder er abgebaut/verbrannt wurde) - selbst gesetzte Bloecke bleiben
        if (now != e.placed() && !now.isAir() && now != Material.FIRE && now != Material.LAVA) return;
        try {
            BlockData data = Bukkit.createBlockData(e.original());
            b.setBlockData(data, false);
        } catch (IllegalArgumentException ex) {
            b.setType(Material.AIR, false);
        }
    }

    /** beim Abschalten alles sofort zuruecksetzen */
    public void restoreAll() {
        for (Entry e : pending.values()) restore(e);
        pending.clear();
        save();
        listen();
    }

    public void load() {
        // einmal an- und abmelden: Der Server legt dafuer Klassen an, das soll beim Start passieren und nicht beim ersten Meteor
        Bukkit.getPluginManager().registerEvents(this, plugin);
        HandlerList.unregisterAll(this);
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        List<Map<?, ?>> list = y.getMapList("blocks");
        for (Map<?, ?> m : list) {
            try {
                Entry e = new Entry(String.valueOf(m.get("world")), ((Number) m.get("x")).intValue(), ((Number) m.get("y")).intValue(),
                        ((Number) m.get("z")).intValue(), String.valueOf(m.get("original")), Material.valueOf(String.valueOf(m.get("placed"))), 0L);
                pending.put(new Pos(e.world(), e.x(), e.y(), e.z()), e);
            } catch (Exception ignored) {
            }
        }
        // Krater von vor dem Neustart: sofort zuruecksetzen
        if (!pending.isEmpty()) {
            plugin.getLogger().info(pending.size() + " Kraterbloecke von vor dem Neustart werden zurueckgesetzt.");
            listen();
            Bukkit.getScheduler().runTask(plugin, this::restoreAll);
        }
    }

    private void save() {
        dirty = false;
        List<Entry> all = List.copyOf(pending.values());
        plugin.files().save(file.toPath(), all.isEmpty() ? () -> null : () -> text(all));
    }

    private static String text(List<Entry> all) {
        YamlConfiguration y = new YamlConfiguration();
        List<Map<String, Object>> list = new ArrayList<>();
        for (Entry e : all) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("world", e.world()); m.put("x", e.x()); m.put("y", e.y()); m.put("z", e.z());
            m.put("original", e.original()); m.put("placed", e.placed().name());
            list.add(m);
        }
        y.set("blocks", list);
        return y.saveToString();
    }

    // ------------------------------------------------------------------ Schutz der Krater-Bloecke

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (isTemp(e.getBlock())) {          // abbauen geht, aber nichts faellt (keine Obsidian-Farm)
            e.setDropItems(false);
            e.setExpToDrop(0);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (isTemp(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent e) {
        if (e.getIgnitingBlock() != null && isTemp(e.getIgnitingBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (e.getIgnitingBlock() != null && isTemp(e.getIgnitingBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (isTemp(e.getSource())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onForm(BlockFormEvent e) {
        if (isTemp(e.getBlock())) e.setCancelled(true);       // Lava + Wasser -> kein Obsidian/Bruchstein
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketFillEvent e) {
        if (isTemp(e.getBlock()) || isTemp(e.getBlockClicked())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        if (!pending.isEmpty()) e.blockList().removeIf(this::isTemp);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        if (!pending.isEmpty()) e.blockList().removeIf(this::isTemp);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent e) {
        if (isTemp(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (pending.isEmpty()) return;
        for (Block b : e.getBlocks()) if (isTemp(b)) { e.setCancelled(true); return; }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (pending.isEmpty()) return;
        for (Block b : e.getBlocks()) if (isTemp(b)) { e.setCancelled(true); return; }
    }
}
