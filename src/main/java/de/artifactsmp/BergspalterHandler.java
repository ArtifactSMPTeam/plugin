package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/** Bergspalter: Zweihaender (Resistenz I im Inventar, kein Schild), Damage Immunity, Stun-Slam, Yeet. */
public final class BergspalterHandler extends BaseHandler {

    private static final TextColor C = TextColor.color(0xFF7A1A);

    public BergspalterHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.BERGSPALTER);
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        if (is(t, "damage_immunity", Trigger.RIGHT_CLICK)) immunity(p);
        else if (is(t, "stun_slam", Trigger.SNEAK_RIGHT_CLICK)) slam(p);
        else if (is(t, "yeet", Trigger.SWAP_HANDS)) yeet(p);
    }

    private void immunity(Player p) {
        if (!ready(p, "damage_immunity", "Damage Immunity")) return;
        int ticks = intv("damage_immunity", "duration", 10) * 20;
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 9, false, true, true));
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, 9, false, true, true));
        start(p, "damage_immunity", 150);
        Fx.sound(p.getLocation(), Sound.BLOCK_ANVIL_PLACE, 1f, 0.6f);
        Fx.particle("FLAME", p.getLocation().add(0, 1, 0), 40, 0.5, 0.8, 0.5, 0.02);
        used(p, "damage_immunity", "Damage Immunity", C);
    }

    private void slam(Player p) {
        if (!ready(p, "stun_slam", "Stun-Slam")) return;
        double minFall = num("stun_slam", "min_fall", 0);   // 0 = jederzeit
        boolean ground = Fx.onGround(p);
        if (minFall > 0 && (ground || p.getFallDistance() < minFall)) {
            info(p, msg(p, "stun_slam_fall", title(p, "stun_slam", "Stun-Slam"), (int) minFall));
            return;
        }
        start(p, "stun_slam", 600);
        if (ground) {                       // am Boden: sofort einschlagen
            used(p, "stun_slam", "Stun-Slam", C);
            impact(p);
            return;
        }
        plugin.fallGuard().add(p.getUniqueId(), 8000);
        used(p, "stun_slam", "Stun-Slam", C);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || t++ > 160) {
                    cancel();
                    return;
                }
                if (Fx.onGround(p) || p.isInWater()) {
                    impact(p);
                    cancel();
                    return;
                }
                Vector v = p.getVelocity();
                p.setVelocity(new Vector(v.getX() * 0.3, Math.min(v.getY(), -1.6), v.getZ() * 0.3));
                Fx.particle("FLAME", p.getLocation(), 6, 0.3, 0.3, 0.3, 0.01);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void impact(Player p) {
        Location c = p.getLocation();
        double r = num("stun_slam", "radius", 5.0);
        double dmg = num("stun_slam", "damage", 6.0);
        double kb = num("stun_slam", "knockback", 1.5);
        int stun = intv("stun_slam", "stun_ticks", 60);
        for (LivingEntity le : Fx.nearby(c, r, p)) {
            Dmg.deal(le, p, dmg);
            Vector away = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            le.setVelocity(away.normalize().multiply(kb).setY(0.45));
            plugin.stun().stun(le, stun, 8);
        }
        plugin.fallGuard().add(p.getUniqueId(), 1500);
        Fx.particle("EXPLOSION", c, 3, 1, 0.2, 1, 0);
        Fx.ring("FLAME", c, r, 40, 0.2);
        Fx.ring("LAVA", c, r * 0.6, 12, 0.3);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
        Fx.sound(c, Sound.BLOCK_ANVIL_LAND, 1f, 0.5f);
    }

    private void yeet(Player p) {
        if (!ready(p, "yeet", "Yeet")) return;
        LivingEntity t = Fx.target(p, num("yeet", "range", 5.0), 0.6);
        if (t == null) {
            info(p, msg(p, "no_target"));
            return;
        }
        start(p, "yeet", 60);
        Vector back = Fx.flat(t.getLocation().toVector().subtract(p.getLocation().toVector()));
        Dmg.deal(t, p, num("yeet", "damage", 4.0));
        double vy = num("yeet", "velocity", 1.34);
        Vector v = back.multiply(horizontalFor(num("yeet", "distance", 8.0), vy)).setY(vy);
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (t.isValid()) t.setVelocity(v);
        });
        Fx.particle("CLOUD", t.getLocation(), 20, 0.3, 0.1, 0.3, 0.05);
        Fx.sound(t.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1f, 1.2f);
        used(p, "yeet", "Yeet", C);
    }

    /** Horizontales Tempo, damit ein Ziel mit Sprungtempo vy genau 'distance' Bloecke weit fliegt (Luftreibung 0.91/Tick). */
    static double horizontalFor(double distance, double vy) {
        double y = 0;
        double v = vy;
        int ticks = 0;
        while (ticks < 400) {
            y += v;
            v = (v - 0.08) * 0.98;
            ticks++;
            if (y <= 0 && v < 0) break;
        }
        return distance * 0.09 / (1 - Math.pow(0.91, ticks));
    }

    /** Traegt der Spieler den Bergspalter irgendwo im Inventar? */
    public boolean carries(Player p) {
        for (ItemStack it : p.getInventory().getContents()) if (plugin.items().identify(it) == type) return true;
        return false;
    }

    public boolean blocksShield(Player p) {
        return enabled("zweihand") && flag("zweihand", "block_shield", true) && carries(p);
    }

    /** Zweihaender: Resistenz solange im Inventar, Schild aus der Zweithand nehmen. */
    @Override
    public void tick() {
        if (!enabled("zweihand")) return;
        int amp = Math.max(0, intv("zweihand", "resistance_level", 1) - 1);
        boolean noShield = flag("zweihand", "block_shield", true);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!carries(p)) continue;
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 40, amp, true, false, true));
            if (!noShield) continue;
            ItemStack off = p.getInventory().getItemInOffHand();
            if (off.getType() != Material.SHIELD) continue;
            p.getInventory().setItemInOffHand(null);
            for (ItemStack rest : p.getInventory().addItem(off).values()) p.getWorld().dropItemNaturally(p.getLocation(), rest);
            String weapon = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(
                    net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(cfg().loc("item.name", lang(p), "Bergspalter")));
            p.sendActionBar(Component.text(msg(p, "two_hands", weapon), NamedTextColor.RED));
        }
    }
}
