package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Blutmond-Katana: Iaido-Schnitt (echter Dash), Parade, Blutmond-Rausch. */
public final class KatanaHandler extends BaseHandler {

    private static final TextColor C = TextColor.color(0xFF3B5C);
    private final Map<UUID, Long> parade = new HashMap<>();
    private final Map<UUID, long[]> combos = new HashMap<>();   // [Treffer, Zeit des letzten Treffers]
    private final org.bukkit.NamespacedKey levelKey;
    private final org.bukkit.NamespacedKey killsKey;

    public KatanaHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.BLUTMOND_KATANA);
        this.levelKey = new org.bukkit.NamespacedKey(plugin, "bleeding_level");
        this.killsKey = new org.bukkit.NamespacedKey(plugin, "bleeding_kills");
    }

    // ------------------------------------------------------------------ Bleeding

    private int startLevel() { return intv("bleeding", "start_level", 1); }
    private int maxLevel() { return intv("bleeding", "max_level", 3); }

    private int level(org.bukkit.persistence.PersistentDataContainer pdc) {
        return Math.max(1, Math.min(maxLevel(), pdc.getOrDefault(levelKey, org.bukkit.persistence.PersistentDataType.INTEGER, startLevel())));
    }

    private int kills(org.bukkit.persistence.PersistentDataContainer pdc) {
        return pdc.getOrDefault(killsKey, org.bukkit.persistence.PersistentDataType.INTEGER, 0);
    }

    @Override
    public java.util.List<String> extraEnchantLines(org.bukkit.persistence.PersistentDataContainer pdc, Lang lang) {
        if (!enabled("bleeding")) return java.util.List.of();
        int lvl = level(pdc);
        String line = "<dark_red>" + Messages.t(lang, "bleeding_name") + " " + WeaponItems.roman(lvl);
        if (lvl < maxLevel()) line += " <dark_gray>(" + Messages.t(lang, "bleeding_kills", kills(pdc), intv("bleeding", "kills_per_level", 4)) + ")";
        return java.util.List.of(line);
    }

    /** Combo: alle X Treffer in Folge +1 Angriffsschaden pro Bleeding-Stufe; bricht nach 1 s ohne Treffer ab. */
    @Override
    public void onHit(Player p, LivingEntity v, EntityDamageByEntityEvent e) {
        if (!enabled("bleeding")) return;
        long now = System.currentTimeMillis();
        long[] c = combos.computeIfAbsent(p.getUniqueId(), k -> new long[2]);
        if (now - c[1] > (long) (num("bleeding", "combo_window_seconds", 1.0) * 1000)) c[0] = 0;
        c[0]++;
        c[1] = now;
        ItemStack it = p.getInventory().getItemInMainHand();
        int lvl = it.hasItemMeta() ? level(it.getItemMeta().getPersistentDataContainer()) : startLevel();
        long steps = c[0] / Math.max(1, intv("bleeding", "hits_per_step", 3));
        double bonus = steps * lvl * num("bleeding", "damage_per_level", 1.0);
        double cap = num("bleeding", "max_bonus", 0);
        if (cap > 0) bonus = Math.min(bonus, cap);
        if (bonus > 0) {
            e.setDamage(e.getDamage() + bonus);
            Fx.dust(v.getLocation().add(0, v.getHeight() * 0.6, 0), 150, 0, 20, 1.3f, (int) Math.min(30, 6 + bonus * 2), 0.3);
        }
        if (c[0] >= 2) p.sendActionBar(Component.text(msg(p, "bleeding_combo", c[0], fmt(bonus)), C));
    }

    private static String fmt(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(java.util.Locale.ROOT, "%.1f", d);
    }

    public void onKill(Player killer, LivingEntity victim) {
        if (!enabled("bleeding")) return;
        if (!(victim instanceof Player) && !flag("bleeding", "count_mobs", false)) return;
        ItemStack it = killer.getInventory().getItemInMainHand();
        org.bukkit.inventory.meta.ItemMeta m = it.getItemMeta();
        int lvl = level(m.getPersistentDataContainer());
        if (lvl >= maxLevel()) return;
        int kills = kills(m.getPersistentDataContainer()) + 1;
        if (kills >= intv("bleeding", "kills_per_level", 4)) {
            lvl++;
            kills = 0;
            killer.sendMessage(Component.text(msg(killer, "bleeding_up", WeaponItems.roman(lvl)), C));
            Fx.sound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 0.6f);
        }
        m.getPersistentDataContainer().set(levelKey, org.bukkit.persistence.PersistentDataType.INTEGER, lvl);
        m.getPersistentDataContainer().set(killsKey, org.bukkit.persistence.PersistentDataType.INTEGER, kills);
        it.setItemMeta(m);
        killer.getInventory().setItemInMainHand(plugin.items().rebuild(it, lang(killer)));
    }

    /** Beim Fallenlassen zurueck auf die Startstufe. Gibt dasselbe Objekt zurueck, wenn nichts zu tun ist. */
    public ItemStack resetBleeding(ItemStack it) {
        if (!it.hasItemMeta()) return it;
        org.bukkit.persistence.PersistentDataContainer pdc = it.getItemMeta().getPersistentDataContainer();
        if (level(pdc) == startLevel() && kills(pdc) == 0) return it;
        ItemStack copy = it.clone();
        org.bukkit.inventory.meta.ItemMeta m = copy.getItemMeta();
        m.getPersistentDataContainer().set(levelKey, org.bukkit.persistence.PersistentDataType.INTEGER, startLevel());
        m.getPersistentDataContainer().set(killsKey, org.bukkit.persistence.PersistentDataType.INTEGER, 0);
        copy.setItemMeta(m);
        return plugin.items().rebuild(copy, plugin.items().langOf(copy));
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        if (is(t, "iaido", Trigger.RIGHT_CLICK)) iaido(p);
        else if (is(t, "parade", Trigger.SNEAK_RIGHT_CLICK)) parade(p);
        else if (is(t, "blutmond_rausch", Trigger.SWAP_HANDS)) rausch(p);
    }

    /** Dash: der Spieler wird ueber mehrere Ticks nach vorn geschoben und trifft alles auf dem Weg. */
    private void iaido(Player p) {
        if (!ready(p, "iaido", "Iaido-Schnitt")) return;
        double dist = num("iaido", "distance", 10);
        double dmg = num("iaido", "damage", 6.0);
        int ticks = Math.max(2, intv("iaido", "dash_ticks", 4));
        double speed = dist / ticks;
        Vector dir = Fx.flat(p.getLocation().getDirection());
        Location start = p.getLocation();
        start(p, "iaido", 50);
        plugin.fallGuard().add(p.getUniqueId(), 2500);
        Fx.sound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.6f);
        Fx.sound(start, Sound.ITEM_TRIDENT_RIPTIDE_1, 0.7f, 1.4f);
        used(p, "iaido", "Iaido-Schnitt", C);
        Set<UUID> hit = new HashSet<>();
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead()) {
                    cancel();
                    return;
                }
                if (t++ >= ticks || p.getLocation().distanceSquared(start) >= dist * dist) {
                    p.setVelocity(dir.clone().multiply(0.15).setY(Math.min(p.getVelocity().getY(), 0)));
                    Location end = p.getLocation().add(0, 1.1, 0);
                    slash(end.clone().add(dir.clone().multiply(1.0)), dir, 2.4, 35);     // grosser Abschluss-Schnitt
                    slash(end.clone().add(dir.clone().multiply(0.6)), dir, 1.9, -25);
                    Fx.particle("SWEEP_ATTACK", end.clone().add(dir.clone().multiply(1.2)), 3, 0.6, 0.3, 0.6, 0);
                    Fx.sound(end, Sound.ENTITY_PLAYER_ATTACK_STRONG, 1f, 0.7f);
                    cancel();
                    return;
                }
                p.setVelocity(dir.clone().multiply(speed).setY(0.02));
                Location mid = p.getLocation().add(0, 1, 0);
                slash(mid.clone().add(dir.clone().multiply(1.1)), dir, 1.7, t % 2 == 0 ? 30 : -30);
                Fx.dust(mid, 140, 10, 30, 1.8f, 10, 0.35);              // Blutspur hinter dem Dash
                for (LivingEntity le : Fx.nearby(mid.clone().add(dir.clone().multiply(0.8)), 1.8, p)) {
                    if (hit.add(le.getUniqueId())) Dmg.deal(le, p, dmg);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Sichelfoermiger Schnitt quer vor dem Spieler (tilt = Neigung in Grad). */
    private static void slash(Location center, Vector dir, double radius, double tilt) {
        Vector fwd = dir.clone().normalize();
        Vector side = fwd.clone().crossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() < 1.0E-4) side = new Vector(1, 0, 0);
        side.normalize();
        double tr = Math.toRadians(tilt);
        Vector up = new Vector(0, 1, 0);
        Vector s2 = side.clone().multiply(Math.cos(tr)).add(up.clone().multiply(Math.sin(tr)));
        for (double a = -80; a <= 80; a += 6) {
            double r = Math.toRadians(a);
            double thick = 1 - Math.abs(a) / 95.0;
            Vector off = s2.clone().multiply(Math.sin(r) * radius).add(fwd.clone().multiply((Math.cos(r) - 0.7) * radius * 0.6));
            Location pt = center.clone().add(off);
            Fx.dust(pt, 230, 25, 55, (float) (0.8 + 1.2 * thick), 1, 0);
            Fx.dust(pt.clone().add(fwd.clone().multiply(0.18)), 255, 225, 230, (float) (0.5 + 0.6 * thick), 1, 0);
        }
    }

    private void parade(Player p) {
        if (!ready(p, "parade", "Parade")) return;
        parade.put(p.getUniqueId(), System.currentTimeMillis() + (long) (num("parade", "duration", 5) * 1000));
        start(p, "parade", 80);
        Fx.sound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1f, 1.4f);
        Fx.dust(p.getLocation().add(0, 1, 0), 255, 40, 70, 1.6f, 30, 0.6);
        used(p, "parade", "Parade", C);
    }

    private void rausch(Player p) {
        if (!ready(p, "blutmond_rausch", "Blutmond-Rausch")) return;
        int ticks = intv("blutmond_rausch", "duration", 8) * 20;
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 1, false, true, true));
        p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, ticks, 2, false, true, true));
        start(p, "blutmond_rausch", 120);
        Fx.sound(p.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.6f, 1.6f);
        Fx.dust(p.getLocation().add(0, 1, 0), 180, 10, 30, 1.5f, 40, 0.5);
        used(p, "blutmond_rausch", "Blutmond-Rausch", C);
    }

    /** Parade: jeden Schaden blocken, Angreifer betaeuben. */
    @Override
    public boolean absorbs(Player victim, EntityDamageEvent e) {
        Long until = parade.get(victim.getUniqueId());
        if (until == null) return false;
        if (System.currentTimeMillis() > until) {
            parade.remove(victim.getUniqueId());
            return false;
        }
        if (e instanceof EntityDamageByEntityEvent be) {
            Entity d = be.getDamager();
            if (d instanceof Projectile pr && pr.getShooter() instanceof LivingEntity shooter) d = shooter;
            if (d instanceof LivingEntity att && !att.equals(victim) && !TrustManager.trusted(victim, att)) plugin.stun().stun(att, intv("parade", "stun_ticks", 40));
        }
        Fx.sound(victim.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1f, 1f);
        Fx.particle("CRIT", victim.getLocation().add(0, 1, 0), 10, 0.4, 0.5, 0.4, 0.1);
        return true;
    }

    /** Parade sichtbar halten. */
    @Override
    public void tick() {
        long now = System.currentTimeMillis();
        parade.entrySet().removeIf(en -> en.getValue() < now);
        for (UUID id : parade.keySet()) {
            Player p = plugin.getServer().getPlayer(id);
            if (p != null) Fx.dust(p.getLocation().add(0, 1, 0), 255, 40, 70, 1.2f, 8, 0.5);
        }
    }
}
