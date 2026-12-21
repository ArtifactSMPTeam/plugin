package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Leitet Tasten, Treffer und Schaden an die passende Waffe weiter. */
public final class AbilityListener implements Listener {

    private final ArtifactSMP plugin;

    public AbilityListener(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    private final java.util.Map<java.util.UUID, Long> lastFire = new java.util.HashMap<>();

    /** Loest eine Taste aus - hoechstens einmal pro Tick (Rechtsklick auf Spieler schickt zwei Pakete). */
    private void fire(Player p, Trigger t, ItemStack item, WeaponType type) {
        if (plugin.altars() != null && plugin.altars().recentlyClicked(p)) return;   // Klick galt einem Altar
        long now = System.currentTimeMillis();
        Long last = lastFire.get(p.getUniqueId());
        if (last != null && now - last < 120) return;
        lastFire.put(p.getUniqueId(), now);
        plugin.handler(type).onTrigger(p, t, item);
    }

    private boolean canUse(Player p) {
        return p.hasPermission("artifactsmp.use") && p.getGameMode() != GameMode.SPECTATOR && !plugin.stun().isStunned(p);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        // Bergspalter im Inventar: Schild kann nicht benutzt werden
        if (e.getItem() != null && e.getItem().getType() == Material.SHIELD
                && plugin.handler(WeaponType.BERGSPALTER) instanceof BergspalterHandler b && b.blocksShield(p)) {
            e.setUseItemInHand(Event.Result.DENY);
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = p.getInventory().getItemInMainHand();
        WeaponType t = plugin.items().identify(item);
        if (t == null) return;
        // Truhen, Tueren usw. normal oeffnen lassen
        if (a == Action.RIGHT_CLICK_BLOCK && !p.isSneaking() && e.getClickedBlock() != null
                && e.getClickedBlock().getType().isInteractable()) return;
        if (!canUse(p)) return;
        Trigger trig = p.isSneaking() ? Trigger.SNEAK_RIGHT_CLICK : Trigger.RIGHT_CLICK;
        WeaponHandler h = plugin.handler(t);
        if (h != null && h.blocksVanillaUse(p, trig, item)) e.setUseItemInHand(Event.Result.DENY);
        fire(p, trig, item, t);
    }

    /** Rechtsklick direkt auf ein Lebewesen (z. B. Gegner in Nahkampfreichweite). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (e.isCancelled() || e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack item = p.getInventory().getItemInMainHand();
        WeaponType t = plugin.items().identify(item);
        if (t == null || !canUse(p)) return;
        fire(p, p.isSneaking() ? Trigger.SNEAK_RIGHT_CLICK : Trigger.RIGHT_CLICK, item, t);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        ItemStack held = e.getOffHandItem(); // war vorher in der Haupthand
        WeaponType t = plugin.items().identify(held);
        if (t == null) return;
        if (plugin.getConfig().getBoolean("cancel_swap_hands", true)) e.setCancelled(true);
        if (!canUse(p)) return;
        fire(p, p.isSneaking() ? Trigger.SNEAK_SWAP_HANDS : Trigger.SWAP_HANDS, held, t);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && plugin.fallGuard().active(p.getUniqueId())) {
            e.setCancelled(true);
            return;
        }
        for (WeaponHandler h : plugin.handlers()) {
            if (h.absorbs(p, e)) {
                e.setCancelled(true);
                return;
            }
        }
        WeaponType t = plugin.items().identify(p.getInventory().getItemInMainHand());
        if (t != null) plugin.handler(t).onDamaged(p, e);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeathStopBurn(org.bukkit.event.entity.EntityDeathEvent e) {
        if (plugin.handler(WeaponType.DRAGONS_CROSSBOW) instanceof CrossbowHandler ch) ch.stopBurn(e.getEntity());
        else e.getEntity().setVisualFire(false);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawnStopBurn(org.bukkit.event.player.PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        for (long d : new long[]{1L, 10L}) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!p.isOnline()) return;
                if (plugin.getConfig().getBoolean("debug.hoellenfeuer", true) && (p.isVisualFire() || p.getFireTicks() > 0))
                    plugin.getLogger().info("[Hoellenfeuer-Debug] " + p.getName() + " nach Respawn noch brennend (sichtbar " + p.isVisualFire() + ", Ticks " + p.getFireTicks() + ") - geloescht");
                p.setVisualFire(false);
                p.setFireTicks(0);
            }, d);
        }
    }

    /** Faehigkeiten-Schaden durchdringt Ruestung, Schutz-Verzauberungen und den Resistenz-Effekt (Absorption zaehlt weiter). */
    @SuppressWarnings({"deprecation", "removal"})
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAbilityDamage(EntityDamageEvent e) {
        if (!Dmg.active() || !plugin.getConfig().getBoolean("ability_damage_pierces_armor", true)) return;
        for (EntityDamageEvent.DamageModifier m : new EntityDamageEvent.DamageModifier[]{
                EntityDamageEvent.DamageModifier.ARMOR, EntityDamageEvent.DamageModifier.MAGIC, EntityDamageEvent.DamageModifier.RESISTANCE}) {
            // Ausnahme: echte Unverwundbarkeit (Resistenz V+, z. B. Bergspalter-Schadensimmunitaet) bleibt bestehen
            if (m == EntityDamageEvent.DamageModifier.RESISTANCE && e.getEntity() instanceof LivingEntity le) {
                org.bukkit.potion.PotionEffect r = le.getPotionEffect(org.bukkit.potion.PotionEffectType.RESISTANCE);
                if (r != null && r.getAmplifier() >= 4) continue;
            }
            if (e.isApplicable(m)) e.setDamage(m, 0);
        }
        // Absorption neu berechnen: Bukkit hat sie fuer den (durch Ruestung) verringerten Schaden ausgerechnet.
        // Ohne das wuerde fast alles an den Absorptionsherzen vorbei direkt aufs Leben gehen.
        if (e.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION) && e.getEntity() instanceof LivingEntity le) {
            double before = 0;
            for (EntityDamageEvent.DamageModifier m : EntityDamageEvent.DamageModifier.values()) {
                if (m != EntityDamageEvent.DamageModifier.ABSORPTION && e.isApplicable(m)) before += e.getDamage(m);
            }
            e.setDamage(EntityDamageEvent.DamageModifier.ABSORPTION, -Math.min(le.getAbsorptionAmount(), Math.max(0, before)));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        // Waehrend der Katana-Parade kann man nicht angreifen (auch nicht mit Pfeilen)
        Entity src = e.getDamager() instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Player sh ? sh : e.getDamager();
        if (src instanceof Player pp && !Dmg.active() && plugin.handler(WeaponType.BLUTMOND_KATANA) instanceof KatanaHandler kh && kh.parrying(pp)) {
            e.setCancelled(true);
            return;
        }
        if (!(e.getDamager() instanceof Player p)) return;
        if (plugin.stun().isStunned(p)) {
            e.setCancelled(true);
            return;
        }
        if (Dmg.active() || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!(e.getEntity() instanceof LivingEntity victim)) return;
        if (TrustManager.trusted(p, victim)) return;
        WeaponType t = plugin.items().identify(p.getInventory().getItemInMainHand());
        if (t != null && p.hasPermission("artifactsmp.use")) plugin.handler(t).onHit(p, victim, e);
    }

    /** Betaeubt / in der Zeit eingefroren: kein Essen, Trinken, Bogen, Perlen, Dreizack-Wurf ... */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onConsumeStunned(org.bukkit.event.player.PlayerItemConsumeEvent e) {
        if (plugin.stun().isStunned(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onUseStunned(PlayerInteractEvent e) {
        if (e.getAction().isRightClick() && plugin.stun().isStunned(e.getPlayer())) e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLaunchStunned(org.bukkit.event.entity.ProjectileLaunchEvent e) {
        if (e.getEntity().getShooter() instanceof Player p && plugin.stun().isStunned(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!plugin.stun().isStunned(e.getPlayer())) return;
        Location from = e.getFrom();
        Location to = e.getTo();
        if (from.getX() == to.getX() && from.getZ() == to.getZ() && to.getY() <= from.getY()) return;
        Location n = from.clone();
        n.setY(Math.min(from.getY(), to.getY()));
        n.setYaw(to.getYaw());
        n.setPitch(to.getPitch());
        e.setTo(n);
    }

    /** Katana faellt als Item auf den Boden (Q, Tod, Ausloggen im Kampf ...) -> Blutung verliert 2 Stufen. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemSpawn(org.bukkit.event.entity.ItemSpawnEvent e) {
        ItemStack it = e.getEntity().getItemStack();
        if (plugin.items().identify(it) == WeaponType.BLUTMOND_KATANA && plugin.handler(WeaponType.BLUTMOND_KATANA) instanceof KatanaHandler k) {
            ItemStack reset = k.resetBleeding(it);
            if (reset != it) e.getEntity().setItemStack(reset);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.stun().clear(e.getPlayer().getUniqueId());
        lastFire.remove(e.getPlayer().getUniqueId());
    }
}
