package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Shadow-Blade (Dolch): Dagger Slash (X-Projektil), Shadow Leap, Schattenschritt, Backstab (passiv). */
public final class ShadowBladeHandler extends BaseHandler implements org.bukkit.event.Listener {

    private static final TextColor C = TextColor.color(0xC08CFF);

    private record Mark(UUID target, long until) {
    }

    /** Markierung pro Spieler - nur dieser Spieler sieht sie. */
    private final Map<UUID, Mark> marks = new HashMap<>();

    public ShadowBladeHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.SHADOW_BLADE);
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        if (is(t, "dagger_slash", Trigger.RIGHT_CLICK)) slash(p);
        else if (is(t, "shadow_leap", Trigger.SNEAK_RIGHT_CLICK)) leap(p);
        else if (is(t, "schattenschritt", Trigger.SWAP_HANDS)) shadowStep(p);
    }

    /** Ein fliegendes X aus Schatten - trifft das erste Lebewesen auf dem Weg. */
    private void slash(Player p) {
        if (!ready(p, "dagger_slash", "Dagger Slash")) return;
        start(p, "dagger_slash", 45);
        double range = num("dagger_slash", "range", 16);
        double speed = num("dagger_slash", "speed", 1.2);
        Vector dir = p.getEyeLocation().getDirection().normalize();
        Vector right = dir.clone().crossProduct(new Vector(0, 1, 0));
        if (right.lengthSquared() < 1.0E-4) right = new Vector(1, 0, 0);
        right.normalize();
        Vector up = right.clone().crossProduct(dir).normalize();
        Vector r = right, u = up;
        Location pos = p.getEyeLocation().add(dir.clone().multiply(0.8));
        Fx.sound(pos, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.8f);
        Fx.sound(pos, Sound.ENTITY_PHANTOM_FLAP, 1f, 1.4f);
        used(p, "dagger_slash", "Dagger Slash", C);
        new BukkitRunnable() {
            double travelled = 0;
            float angle = 0;

            @Override
            public void run() {
                if (!p.isOnline() || travelled > range || !pos.getBlock().isPassable()) {
                    Fx.particle("LARGE_SMOKE", pos, 8, 0.2, 0.2, 0.2, 0.02);
                    cancel();
                    return;
                }
                drawX(pos, r, u, angle);
                angle += 0.35f;
                for (Entity e : pos.getWorld().getNearbyEntities(pos, 1.0, 1.2, 1.0)) {
                    if (!Fx.valid(e, p)) continue;
                    LivingEntity le = (LivingEntity) e;
                    le.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, intv("dagger_slash", "blind_seconds", 15) * 20, 0));
                    double dmg = num("dagger_slash", "damage", 0.0);
                    if (dmg > 0) Dmg.deal(le, p, dmg);
                    mark(p, le);
                    Fx.particle("SQUID_INK", le.getEyeLocation(), 25, 0.3, 0.3, 0.3, 0.05);
                    Fx.sound(le.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.6f, 1.8f);
                    cancel();
                    return;
                }
                pos.add(dir.clone().multiply(speed));
                travelled += speed;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private static void drawX(Location c, Vector right, Vector up, float angle) {
        double ca = Math.cos(angle), sa = Math.sin(angle);
        Vector a = right.clone().multiply(ca).add(up.clone().multiply(sa));
        Vector b = right.clone().multiply(-sa).add(up.clone().multiply(ca));
        Vector d1 = a.clone().add(b).normalize(), d2 = a.subtract(b).normalize();
        double x = c.getX(), y = c.getY(), z = c.getZ();
        for (double s = -0.9; s <= 0.9; s += 0.15) {
            Fx.dot(c.getWorld(), x + d1.getX() * s, y + d1.getY() * s, z + d1.getZ() * s, 0x963CFF, 1.3f);
            Fx.dot(c.getWorld(), x + d2.getX() * s, y + d2.getY() * s, z + d2.getZ() * s, 0x963CFF, 1.3f);
        }
        Fx.dot(c.getWorld(), x, y, z, 0x280046, 1.8f);
    }

    private void leap(Player p) {
        if (!ready(p, "shadow_leap", "Shadow Leap")) return;
        Vector v = p.getLocation().getDirection().multiply(num("shadow_leap", "speed", 1.2));
        v.setY(Math.max(0.55, v.getY() + 0.35));
        p.setVelocity(v);
        plugin.fallGuard().add(p.getUniqueId(), 4000);
        start(p, "shadow_leap", 60);
        Fx.particle("LARGE_SMOKE", p.getLocation(), 20, 0.3, 0.2, 0.3, 0.02);
        Fx.sound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 0.6f, 1.6f);
        used(p, "shadow_leap", "Shadow Leap", C);
    }

    /** Teleport hinter den markierten Gegner (oder den anvisierten). */
    private void shadowStep(Player p) {
        if (!ready(p, "schattenschritt", "Schattenschritt")) return;
        double range = num("schattenschritt", "range", 30);
        LivingEntity t = marked(p, range);
        if (t == null) t = Fx.target(p, range, 0.8);
        if (t == null) {
            info(p, msg(p, "no_mark"));
            return;
        }
        Location tl = t.getLocation();
        Location dest = tl.clone().add(Fx.flat(tl.getDirection()).multiply(-1.3));
        if (!Fx.passable(dest)) dest = tl.clone();
        Vector look = tl.toVector().subtract(dest.toVector());
        if (look.lengthSquared() > 1.0E-4) dest.setDirection(look);
        Fx.particle("LARGE_SMOKE", p.getLocation().add(0, 1, 0), 25, 0.3, 0.6, 0.3, 0.02);
        p.teleport(dest);
        Fx.particle("PORTAL", dest.clone().add(0, 1, 0), 40, 0.3, 0.6, 0.3, 0.2);
        Fx.sound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.8f);
        if (marks.remove(p.getUniqueId()) != null) dbg("Markierung von " + p.getName() + " durch Teleport verbraucht");
        start(p, "schattenschritt", 60);
        used(p, "schattenschritt", "Schattenschritt", C);
    }

    /** Markieren geht nur bei Spielern (und nur ueber den Dagger Slash). */
    private void mark(Player p, LivingEntity t) {
        if (!(t instanceof Player) || t.equals(p)) return;
        long ms = (long) (num("schattenschritt", "mark_seconds", 15) * 1000);
        marks.put(p.getUniqueId(), new Mark(t.getUniqueId(), System.currentTimeMillis() + ms));
        dbg(p.getName() + " markiert " + t.getName());
    }

    private LivingEntity marked(Player p, double range) {
        Mark m = marks.get(p.getUniqueId());
        if (m == null || System.currentTimeMillis() > m.until()) return null;
        Entity e = Bukkit.getEntity(m.target());
        if (!(e instanceof LivingEntity le) || !le.isValid() || le.getWorld() != p.getWorld()) return null;
        return le.getLocation().distance(p.getLocation()) <= range ? le : null;
    }

    @Override
    public void onHit(Player p, LivingEntity v, EntityDamageByEntityEvent e) {
        // Backstab (passiv): Treffer in den Ruecken - gegen jedes Lebewesen
        if (!enabled("backstab")) return;
        if (flag("backstab", "only_players", false) && !(v instanceof Player)) return;
        Vector facing = Fx.flat(v.getLocation().getDirection());
        Vector toAttacker = Fx.flat(p.getLocation().toVector().subtract(v.getLocation().toVector()));
        if (facing.dot(toAttacker) > -num("backstab", "back_angle", 0.35)) return;   // nicht von hinten
        if (!readyQuiet(p, "backstab")) return;
        start(p, "backstab", 15);
        double mult = num("backstab", "multiplier", 2.0);
        e.setDamage(e.getDamage() * mult);
        Fx.particle("CRIT", v.getLocation().add(0, 1, 0), 30, 0.3, 0.5, 0.3, 0.25);
        Fx.dust(v.getLocation().add(0, 1.2, 0), 120, 40, 220, 1.6f, 20, 0.4);
        Fx.sound(v.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.6f);
        p.sendActionBar(Component.text(msg(p, "backstab", title(p, "backstab", "Backstab"), mult == Math.rint(mult) ? String.valueOf((long) mult) : String.valueOf(mult)), C));
    }

    private void dbg(String m) {
        if (plugin.getConfig().getBoolean("debug.shadow", true)) plugin.getLogger().info("[Shadow-Debug] " + m);
    }

    /** Ist dieser Spieler gerade von irgendwem markiert? */
    private boolean isMarked(UUID target) {
        long now = System.currentTimeMillis();
        for (Mark m : marks.values()) if (m.target().equals(target) && m.until() >= now) return true;
        return false;
    }

    /** Markierte Spieler nehmen von allem etwas mehr Schaden (Standard +10 %). */
    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.HIGH, ignoreCancelled = true)
    public void onMarkedDamaged(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player v) || !isMarked(v.getUniqueId())) return;
        // /kill und Void: riesiger Schaden - mal 1,1 wuerde ueberlaufen (unendlich) und der Spieler stirbt nicht
        if (e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.KILL
                || e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.VOID || e.getDamage() > 1.0e6) return;
        double bonus = num("schattenschritt", "marked_damage_taken", 0.10);
        if (bonus > 0) {
            double before = e.getDamage();
            e.setDamage(before * (1 + bonus));
            dbg(String.format(java.util.Locale.ROOT, "%s ist markiert: Schaden %.2f -> %.2f", v.getName(), before, e.getDamage()));
        }
    }

    /** Tod: Markierung auf dem Spieler (und seine eigene) verschwindet. */
    @org.bukkit.event.EventHandler
    public void onDeath(org.bukkit.event.entity.PlayerDeathEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (isMarked(id)) dbg("Markierung auf " + e.getPlayer().getName() + " durch Tod entfernt");
        marks.values().removeIf(m -> m.target().equals(id));
        marks.remove(id);
    }

    @org.bukkit.event.EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        marks.values().removeIf(m -> m.target().equals(id));
        marks.remove(id);
    }

    /** Markierungen zeichnen - nur der markierende Spieler sieht sie. */
    @Override
    public void tick() {
        if (marks.isEmpty()) return;
        long now = System.currentTimeMillis();
        marks.entrySet().removeIf(en -> en.getValue().until() < now);
        for (Map.Entry<UUID, Mark> en : marks.entrySet()) {
            Player viewer = Bukkit.getPlayer(en.getKey());
            Entity e = Bukkit.getEntity(en.getValue().target());
            if (viewer == null || !(e instanceof LivingEntity le) || !le.isValid()) continue;
            Location head = le.getLocation().add(0, le.getHeight() + 0.5, 0);
            for (int i = 0; i < 10; i++) {
                double a = 2 * Math.PI * i / 10;
                Fx.dustFor(viewer, head.clone().add(Math.cos(a) * 0.45, 0, Math.sin(a) * 0.45), 170, 70, 255, 1.0f, 1, 0);
            }
            Fx.dustFor(viewer, head.clone().add(0, 0.25, 0), 210, 140, 255, 1.4f, 2, 0.05);
            Fx.dustFor(viewer, le.getLocation().add(0, le.getHeight() / 2, 0), 120, 40, 220, 0.9f, 6, 0.35);
        }
    }
}
