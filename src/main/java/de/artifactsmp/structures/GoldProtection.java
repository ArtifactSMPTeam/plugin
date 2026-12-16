package de.artifactsmp.structures;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;

import java.util.List;

/** Schutz um den Goldblock (Altarplatz): im Radius nichts abbauen, setzen, sprengen, fluten. */
final class GoldProtection implements Listener {
    private final StructuresPlugin plugin;

    GoldProtection(StructuresPlugin plugin) {
        this.plugin = plugin;
    }

    boolean protectedBlock(Block b) {
        int r = plugin.getConfig().getInt("protection.radius", 5);
        if (r <= 0) return false;
        for (Site s : plugin.sites()) {
            if (!s.built || !s.hasGold || !b.getWorld().getName().equals(s.world)) continue;
            if (Math.abs(b.getX() - s.goldX) <= r && Math.abs(b.getY() - s.goldY) <= r && Math.abs(b.getZ() - s.goldZ) <= r) return true;
        }
        return false;
    }

    private boolean deny(org.bukkit.entity.Player p, Block b) {
        if (p != null && p.hasPermission("artifactsmp.structures.bypass")) return false;
        if (!protectedBlock(b)) return false;
        if (p != null) p.sendActionBar(ChatColor.RED + "Der Altarplatz ist geschuetzt.");
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (deny(e.getPlayer(), e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (deny(e.getPlayer(), e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (deny(e.getPlayer(), e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBucketFill(PlayerBucketFillEvent e) {
        if (deny(e.getPlayer(), e.getBlock())) e.setCancelled(true);
    }

    // Strukturen lassen sich nicht sprengen: TNT, Creeper, Endkristalle, Betten, Seelenanker, Feuerbaelle, Wither ...
    // (Spieler, Mobs und Gelaende ausserhalb nehmen normal Schaden)
    private boolean blastProof(Block b) {
        return protectedBlock(b) || plugin.inStructure(b);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::blastProof);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::blastProof);
    }

    /** Brand durch Explosionen (Feuerball, Endkristall, Bett, Anker) in Strukturen verhindern */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onIgnite(org.bukkit.event.block.BlockIgniteEvent e) {
        var c = e.getCause();
        if ((c == org.bukkit.event.block.BlockIgniteEvent.IgniteCause.EXPLOSION || c == org.bukkit.event.block.BlockIgniteEvent.IgniteCause.FIREBALL
                || c == org.bukkit.event.block.BlockIgniteEvent.IgniteCause.ENDER_CRYSTAL) && plugin.inStructure(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (protectedBlock(e.getToBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (protectedBlock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent e) {
        if (protectedBlock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent e) {
        if (protectedBlock(e.getBlock())) e.setCancelled(true);
        // der Wither zerlegt beim Fliegen Bloecke - in Strukturen nicht
        else if ((e.getEntity() instanceof org.bukkit.entity.Wither || e.getEntity() instanceof org.bukkit.entity.WitherSkull)
                && e.getTo().isAir() && plugin.inStructure(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        if (anyProtected(e.getBlocks()) || protectedBlock(e.getBlock().getRelative(e.getDirection()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        if (anyProtected(e.getBlocks())) e.setCancelled(true);
    }

    private boolean anyProtected(List<Block> blocks) {
        for (Block b : blocks) if (protectedBlock(b)) return true;
        return false;
    }

    @SuppressWarnings("unused")
    private static String fmt(Location l) {
        return l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ();
    }
}
