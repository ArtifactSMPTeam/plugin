package de.artifactsmp;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerKickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * "Im Kampf": Wer einen Spieler trifft oder von einem Spieler getroffen wird, ist fuer einige Sekunden im Kampf.
 * Im Kampf: keine Enderperlen, keine Elytra. Ausloggen im Kampf: alle Items fallen, beim naechsten
 * Beitritt wird das Inventar geleert und der Spieler an seinen Spawn gebracht.
 */
public final class CombatManager implements Listener {

    private final ArtifactSMP plugin;
    private final Map<UUID, Long> until = new HashMap<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();        // genau eine Bossbar pro Spieler, wird wiederverwendet
    private final Set<UUID> barShown = new HashSet<>();
    private final Map<UUID, Integer> barText = new HashMap<>();     // Sekunden und Gegner, die gerade auf der Leiste stehen
    private final Map<UUID, Set<UUID>> opponents = new HashMap<>();  // gegen wen kaempft der Spieler gerade
    private final Set<UUID> kicked = new HashSet<>();
    private final Map<UUID, UUID> lastAttacker = new HashMap<>();   // wer hat den Spieler zuletzt getroffen
    private final File file;
    private final YamlConfiguration loggers;

    public CombatManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "combatlog.yml");
        this.loggers = YamlConfiguration.loadConfiguration(file);
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    private boolean enabled() {
        return cfg().getBoolean("combat.enabled", true);
    }

    public boolean inCombat(Player p) {
        Long u = until.get(p.getUniqueId());
        return u != null && u > System.currentTimeMillis() && !plugin.apostles().is(p);
    }

    private String t(Player p, String key, Object... args) {
        return Messages.t(plugin.languages().of(p), key, args);
    }

    private void tag(Player p) {
        if (!plugin.rulesFor(p)) return;               // /a rules off und Apostel: kein Kampfmodus
        if (p.getGameMode() == org.bukkit.GameMode.CREATIVE || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) return;
        boolean was = inCombat(p);
        until.put(p.getUniqueId(), System.currentTimeMillis() + cfg().getInt("combat.duration_seconds", 20) * 1000L);
        if (!was) p.sendMessage(Component.text(t(p, "combat_tagged"), NamedTextColor.RED));
        dropHotbarTnt(p);
        if (cfg().getBoolean("combat.block_elytra", true) && p.isGliding()) p.setGliding(false);
    }

    /** Alle aus dem Kampf nehmen (z. B. /a rules off). */
    public void untagAll() {
        for (Player p : Bukkit.getOnlinePlayers()) untag(p, true);
        until.clear();
        opponents.clear();
        lastAttacker.clear();
    }

    private void untag(Player p, boolean message) {
        boolean was = until.remove(p.getUniqueId()) != null;
        opponents.remove(p.getUniqueId());
        hideBar(p);
        if (message && was) p.sendMessage(Component.text(t(p, "combat_end"), NamedTextColor.GREEN));
    }

    private void hideBar(Player p) {
        BossBar bar = bars.get(p.getUniqueId());
        if (bar != null && barShown.remove(p.getUniqueId())) p.hideBossBar(bar);
    }

    /** Gegner ist tot oder weg: bei allen, die gegen ihn gekaempft haben, austragen - ohne weitere Gegner sofort aus dem Kampf. */
    private void opponentGone(UUID gone) {
        for (UUID id : Set.copyOf(opponents.keySet())) {
            Set<UUID> set = opponents.get(id);
            if (set == null || !set.remove(gone) || !set.isEmpty()) continue;
            Player p = Bukkit.getPlayer(id);
            if (p != null) untag(p, true);
        }
    }

    // ------------------------------------------------------------------ TNT-Loren im Kampf nicht in der Hotbar

    private boolean tntRule() {
        return enabled() && cfg().getBoolean("combat.block_tnt_minecart_hotbar", true);
    }

    private static boolean tnt(ItemStack it) {
        return it != null && it.getType() == Material.TNT_MINECART;
    }

    /** TNT-Loren aus Hotbar und Zweithand fallen lassen. */
    private void dropHotbarTnt(Player p) {
        if (!tntRule()) return;
        PlayerInventory inv = p.getInventory();
        boolean dropped = false;
        for (int slot = 0; slot <= 8; slot++) {
            ItemStack it = inv.getItem(slot);
            if (!tnt(it)) continue;
            p.getWorld().dropItemNaturally(p.getLocation(), it);
            inv.setItem(slot, null);
            dropped = true;
        }
        if (tnt(inv.getItemInOffHand())) {
            p.getWorld().dropItemNaturally(p.getLocation(), inv.getItemInOffHand());
            inv.setItemInOffHand(null);
            dropped = true;
        }
        if (dropped) p.sendMessage(Component.text(t(p, "combat_tnt_dropped"), NamedTextColor.RED));
    }

    private void tntBlocked(Player p) {
        p.sendActionBar(Component.text(t(p, "combat_tnt_blocked"), NamedTextColor.RED));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryClick(org.bukkit.event.inventory.InventoryClickEvent e) {
        if (!tntRule() || !(e.getWhoClicked() instanceof Player p) || !inCombat(p)) return;
        ItemStack current = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        org.bukkit.event.inventory.ClickType click = e.getClick();
        boolean intoHotbar =
                (e.getSlotType() == org.bukkit.event.inventory.InventoryType.SlotType.QUICKBAR && tnt(cursor))   // ablegen in die Hotbar
                || (click == org.bukkit.event.inventory.ClickType.NUMBER_KEY && tnt(current))                     // Zifferntaste
                || (click == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND && tnt(current))                   // F im Inventar
                || (e.isShiftClick() && tnt(current))                                                             // Shift-Klick kann in die Hotbar
                || (e.getSlot() == 40 && e.getClickedInventory() instanceof PlayerInventory && tnt(cursor));      // Zweithand-Slot
        if (intoHotbar) {
            e.setCancelled(true);
            tntBlocked(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInventoryDrag(org.bukkit.event.inventory.InventoryDragEvent e) {
        if (!tntRule() || !(e.getWhoClicked() instanceof Player p) || !inCombat(p) || !tnt(e.getOldCursor())) return;
        for (int raw : e.getRawSlots()) {
            if (e.getView().getInventory(raw) instanceof PlayerInventory) {
                int slot = e.getView().convertSlot(raw);
                if (slot <= 8 || slot == 40) {
                    e.setCancelled(true);
                    tntBlocked(p);
                    return;
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwapHands(org.bukkit.event.player.PlayerSwapHandItemsEvent e) {
        if (tntRule() && inCombat(e.getPlayer()) && (tnt(e.getMainHandItem()) || tnt(e.getOffHandItem()))) {
            e.setCancelled(true);
            tntBlocked(e.getPlayer());
        }
    }

    /** Aufheben im Kampf wuerde TNT-Loren evtl. in die Hotbar legen. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPickupTnt(org.bukkit.event.entity.EntityPickupItemEvent e) {
        if (tntRule() && e.getEntity() instanceof Player p && inCombat(p) && tnt(e.getItem().getItemStack())) e.setCancelled(true);
    }

    /** Alle 10 Ticks: Bossbar mit Restzeit; abgelaufene Kaempfe beenden. */
    void tick() {
        if (until.isEmpty()) return;
        long now = System.currentTimeMillis();
        int total = Math.max(1, cfg().getInt("combat.duration_seconds", 20));
        for (UUID id : Set.copyOf(until.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) {
                until.remove(id);
                bars.remove(id);
                barShown.remove(id);
                barText.remove(id);
                continue;
            }
            long left = until.get(id) - now;
            if (left <= 0 || plugin.apostles().is(p)) {
                untag(p, true);
                continue;
            }
            dropHotbarTnt(p);                       // Sicherheitsnetz, falls doch eine in die Hotbar kam
            int sec = (int) ((left + 999) / 1000);
            int foes = opponents.getOrDefault(id, Set.of()).size();
            float progress = Math.max(0f, Math.min(1f, left / (total * 1000f)));
            BossBar bar = bars.computeIfAbsent(id, k -> BossBar.bossBar(Component.empty(), progress, BossBar.Color.RED, BossBar.Overlay.PROGRESS));
            int text = sec * 1000 + foes;
            if (!Integer.valueOf(text).equals(barText.put(id, text)))
                bar.name(Component.text(foes > 1 ? t(p, "combat_bar_multi", sec, foes) : t(p, "combat_bar", sec), NamedTextColor.RED));
            bar.progress(progress);
            if (barShown.add(id)) p.showBossBar(bar);
        }
    }

    // ------------------------------------------------------------------ in den Kampf kommen

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!enabled() || !(e.getEntity() instanceof Player victim)) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) d = shooter;
        if (d instanceof Player attacker) {
            if (attacker.equals(victim)) return;
            tag(victim);
            tag(attacker);
            lastAttacker.put(victim.getUniqueId(), attacker.getUniqueId());
            foe(victim, attacker);
            foe(attacker, victim);
        } else if (cfg().getBoolean("combat.tag_on_mob_damage", false) && d instanceof org.bukkit.entity.Monster) {
            tag(victim);
        }
    }

    /** Gegner merken. Apostel sind selbst nie im Kampf, aber ihr Gegner ist frei, sobald sie tot oder weg sind. */
    private void foe(Player p, Player other) {
        if (inCombat(p) && (inCombat(other) || plugin.apostles().is(other))) opponents.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>()).add(other.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        if (cfg().getBoolean("debug.kampf", true))
            plugin.getLogger().info("[Kampf-Debug] Tod: " + e.getEntity().getName() + ", Killer: " + (e.getEntity().getKiller() == null ? "-" : e.getEntity().getKiller().getName()));
        lastAttacker.remove(e.getEntity().getUniqueId());
        untag(e.getEntity(), false);
        if (cfg().getBoolean("combat.end_on_opponent_death", true)) opponentGone(e.getEntity().getUniqueId());
    }

    // ------------------------------------------------------------------ Sperren im Kampf

    @EventHandler(priority = EventPriority.HIGH)
    public void onPearlUse(PlayerInteractEvent e) {
        if (!enabled() || !cfg().getBoolean("combat.block_ender_pearls", true)) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        if (it == null || it.getType() != Material.ENDER_PEARL || !inCombat(e.getPlayer())) return;
        e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
        e.getPlayer().sendActionBar(Component.text(t(e.getPlayer(), "combat_no_pearl"), NamedTextColor.RED));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearlLaunch(ProjectileLaunchEvent e) {
        if (!enabled() || !cfg().getBoolean("combat.block_ender_pearls", true)) return;
        if (e.getEntity() instanceof EnderPearl && e.getEntity().getShooter() instanceof Player p && inCombat(p)) {
            e.setCancelled(true);
            p.sendActionBar(Component.text(t(p, "combat_no_pearl"), NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent e) {
        if (!enabled() || !cfg().getBoolean("combat.block_elytra", true)) return;
        if (e.isGliding() && e.getEntity() instanceof Player p && inCombat(p)) {
            e.setCancelled(true);
            p.sendActionBar(Component.text(t(p, "combat_no_elytra"), NamedTextColor.RED));
        }
    }

    // ------------------------------------------------------------------ Ausloggen im Kampf

    @EventHandler
    public void onKick(PlayerKickEvent e) {
        if (!cfg().getBoolean("combat.punish_on_kick", false)) kicked.add(e.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        boolean wasKicked = kicked.remove(p.getUniqueId());
        boolean fight = inCombat(p);
        UUID lastHit = lastAttacker.remove(p.getUniqueId());
        untag(p, false);
        bars.remove(p.getUniqueId());
        barText.remove(p.getUniqueId());
        opponentGone(p.getUniqueId());
        if (!enabled() || !fight || wasKicked || Bukkit.isStopping()) return;
        if (!cfg().getBoolean("combat.punish_combat_log", true)) return;

        // Ausloggen zaehlt als Tod durch den letzten Gegner: normale Todesdrops, Todesnachricht, und Plugins wie
        // Artifact-PlayerHeads sehen einen PvP-Tod mit Killer (Kopf droppt)
        Location loc = p.getLocation();
        if (cfg().getBoolean("combat.combat_log_kill", true) && !p.isDead()) {
            Player killer = lastHit == null ? null : Bukkit.getPlayer(lastHit);
            try {
                if (killer != null && !killer.equals(p)) p.setKiller(killer);
                p.setHealth(0.0);
            } catch (Throwable ex) {
                plugin.getLogger().warning("Kampf-Log: Spieler konnte nicht getoetet werden: " + ex);
            }
            plugin.getLogger().info("[Kampf-Debug] " + p.getName() + " im Kampf ausgeloggt -> Tod durch " + (killer == null ? "-" : killer.getName()));
        }
        // was noch da ist (z. B. bei keepInventory) fallen lassen
        PlayerInventory inv = p.getInventory();
        for (ItemStack it : inv.getContents()) {
            if (it != null && !it.getType().isAir()) loc.getWorld().dropItemNaturally(loc, it);
        }
        ItemStack cursor = p.getItemOnCursor();
        if (!cursor.getType().isAir()) loc.getWorld().dropItemNaturally(loc, cursor);
        inv.clear();
        p.setItemOnCursor(null);

        List<String> list = loggers.getStringList("combat_loggers");
        if (!list.contains(p.getUniqueId().toString())) list.add(p.getUniqueId().toString());
        loggers.set("combat_loggers", list);
        save();
        for (Player o : Bukkit.getOnlinePlayers()) {
            if (!o.equals(p)) o.sendMessage(Component.text(Messages.t(plugin.languages().of(o), "combat_logged_broadcast", p.getName()), NamedTextColor.RED));
        }
        plugin.getLogger().info(p.getName() + " hat sich im Kampf ausgeloggt - Items gedroppt");
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        List<String> list = loggers.getStringList("combat_loggers");
        if (!list.remove(p.getUniqueId().toString())) return;
        loggers.set("combat_loggers", list);
        save();
        p.getInventory().clear();
        p.setItemOnCursor(null);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            Location spawn = p.getRespawnLocation();
            if (spawn == null) spawn = Bukkit.getWorlds().get(0).getSpawnLocation();
            p.setFallDistance(0f);
            p.teleport(spawn);
            p.sendMessage(Component.text(t(p, "combat_logged_join"), NamedTextColor.RED));
        }, 2L);
    }

    private void save() {
        try {
            loggers.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("combatlog.yml konnte nicht gespeichert werden: " + ex.getMessage());
        }
    }

    public void shutdown() {
        for (Map.Entry<UUID, BossBar> en : bars.entrySet()) {
            Player p = Bukkit.getPlayer(en.getKey());
            if (p != null) p.hideBossBar(en.getValue());
        }
        bars.clear();
        barShown.clear();
        until.clear();
        opponents.clear();
    }
}
