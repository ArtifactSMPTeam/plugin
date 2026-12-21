package de.artifactsmp;

import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Donnerhammer (Streitkolben): Blitzschlag, Statische Ladung, Schockwelle, Donnerschlag bei Smash-Treffern. */
public final class DonnerhammerHandler extends BaseHandler {

    private static final TextColor C = TextColor.color(0x5CC8FF);

    private static final class Charge {
        int hits;
    }

    private final Map<UUID, Charge> charges = new HashMap<>();

    public DonnerhammerHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.DONNERHAMMER);
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        if (is(t, "blitzschlag", Trigger.RIGHT_CLICK)) bolt(p);
        else if (is(t, "statische_ladung", Trigger.SNEAK_RIGHT_CLICK)) charge(p);
    }

    /** Blitz auf das anvisierte Ziel - ohne Ziel auf den anvisierten Block, Gegner dort werden mitgetroffen. */
    private void bolt(Player p) {
        if (!ready(p, "blitzschlag", "Blitzschlag")) return;
        double range = num("blitzschlag", "range", 20);
        LivingEntity t = Fx.target(p, range, 1.2);
        Location at;
        if (t != null) {
            at = t.getLocation();
        } else {
            org.bukkit.block.Block b = p.getTargetBlockExact((int) range);
            if (b == null) {
                info(p, msg(p, "no_target_range", (int) range));
                return;
            }
            at = b.getLocation().add(0.5, 1.0, 0.5);
        }
        start(p, "blitzschlag", 120);
        at.getWorld().strikeLightningEffect(at);
        double dmg = num("blitzschlag", "damage", 8.0);
        int stun = intv("blitzschlag", "stun_ticks", 40);
        java.util.Set<LivingEntity> victims = new java.util.HashSet<>(Fx.nearby(at, num("blitzschlag", "splash_radius", 2.5), p));
        if (t != null) victims.add(t);
        for (LivingEntity le : victims) {
            Dmg.deal(le, p, dmg);
            plugin.stun().stun(le, stun);
        }
        Fx.particle("ELECTRIC_SPARK", at.clone().add(0, 1, 0), 40, 0.6, 0.8, 0.6, 0.2);
        used(p, "blitzschlag", "Blitzschlag", C);
    }

    private void charge(Player p) {
        if (!ready(p, "statische_ladung", "Statische Ladung")) return;
        Charge c = new Charge();
        c.hits = intv("statische_ladung", "hits", 3);
        charges.put(p.getUniqueId(), c);
        start(p, "statische_ladung", 45);
        Fx.sound(p.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 0.6f, 1.8f);
        Fx.particle("ELECTRIC_SPARK", p.getLocation().add(0, 1, 0), 30, 0.4, 0.6, 0.4, 0.1);
        used(p, "statische_ladung", "Statische Ladung", C);
    }

    @Override
    public void onHit(Player p, LivingEntity v, EntityDamageByEntityEvent e) {
        boolean smash = p.getFallDistance() > num("donnerschlag", "min_fall", 1.5);
        // Smash-Treffer deckeln (Dichte + Staerke + Fallhoehe sonst One-Hit)
        double cap = num("donnerschlag", "max_smash_damage", 12.0);
        if (smash && cap > 0 && e.getDamage() > cap) e.setDamage(cap);
        // Statische Ladung: Bonus-Schaden auf die naechsten normalen Treffer (nicht auf Smash-Treffer)
        Charge c = smash && !flag("statische_ladung", "smash_hits", false) ? null : charges.get(p.getUniqueId());
        if (c != null) {
            e.setDamage(e.getDamage() + num("statische_ladung", "bonus_damage", 2.0));
            Fx.particle("ELECTRIC_SPARK", v.getLocation().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.1);
            if (--c.hits <= 0) charges.remove(p.getUniqueId());
            if (plugin.getConfig().getBoolean("debug.faehigkeiten", false))
                plugin.getLogger().info("[Faehigkeit-Debug] " + p.getName() + " statische_ladung Bonus +" + num("statische_ladung", "bonus_damage", 2.0) + " (noch " + Math.max(0, c.hits) + ")");
        }
        // Donnerschlag: jeder Smash-Treffer im Fallen ruft einen Blitz auf das Ziel
        if (enabled("donnerschlag") && smash) {
            boolean real = flag("donnerschlag", "real_lightning", false);
            double bonus = num("donnerschlag", "damage", 4.0);
            int fire = intv("donnerschlag", "fire_ticks", 60);
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!v.isValid()) return;
                if (real) {
                    v.getWorld().strikeLightning(v.getLocation());
                } else {
                    v.getWorld().strikeLightningEffect(v.getLocation());
                    Dmg.deal(v, p, bonus);
                    v.setFireTicks(Math.max(v.getFireTicks(), fire));
                }
            });
        }
    }

    /** Schockwelle beim Aufprall nach einem tiefen Sturz. */
    @Override
    public void onDamaged(Player p, EntityDamageEvent e) {
        if (e.getCause() != EntityDamageEvent.DamageCause.FALL || !enabled("schockwelle")) return;
        double fall = Math.max(p.getFallDistance(), e.getDamage() + 3.0);
        if (fall < num("schockwelle", "min_fall", 8) || !readyQuiet(p, "schockwelle")) return;
        start(p, "schockwelle", 90);
        Location c = p.getLocation();
        double r = num("schockwelle", "radius", 6.0);
        double kb = num("schockwelle", "knockback", 1.2);
        int slow = intv("schockwelle", "slow_ticks", 100);
        for (LivingEntity le : Fx.nearby(c, r, p)) {
            Vector away = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            le.setVelocity(away.normalize().multiply(kb).setY(0.4));
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slow, 1, false, true, true));
        }
        Fx.ring("ELECTRIC_SPARK", c, r, 48, 0.2);
        Fx.particle("EXPLOSION", c, 2, 0.5, 0.1, 0.5, 0);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1f, 1.2f);
        used(p, "schockwelle", "Schockwelle", C);
    }
}
