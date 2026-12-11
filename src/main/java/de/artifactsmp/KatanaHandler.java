package de.artifactsmp;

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

    public KatanaHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.BLUTMOND_KATANA);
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
            if (d instanceof LivingEntity att && !att.equals(victim)) plugin.stun().stun(att, intv("parade", "stun_ticks", 40));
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
