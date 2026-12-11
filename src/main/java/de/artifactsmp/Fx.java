package de.artifactsmp;

import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/** Helfer fuer Partikel, Sounds, Zielsuche und Bewegung. */
public final class Fx {

    private Fx() {
    }

    public static Particle particle(String name) {
        try {
            return Particle.valueOf(name);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public static void particle(String name, Location l, int count, double dx, double dy, double dz, double speed) {
        Particle p = particle(name);
        if (p == null || l.getWorld() == null) return;
        try {
            l.getWorld().spawnParticle(p, l, count, dx, dy, dz, speed);
        } catch (IllegalArgumentException ignored) {
            // Partikel braucht Zusatzdaten - dann einfach weglassen
        }
    }

    public static void dust(Location l, int r, int g, int b, float size, int count, double spread) {
        Particle p = particle("DUST");
        if (p == null) p = particle("REDSTONE");
        if (p == null || l.getWorld() == null) return;
        l.getWorld().spawnParticle(p, l, count, spread, spread, spread, 0, new Particle.DustOptions(Color.fromRGB(r, g, b), size));
    }

    /** Staubpartikel, die nur ein Spieler sieht (z. B. Markierungen). */
    public static void dustFor(Player viewer, Location l, int r, int g, int b, float size, int count, double spread) {
        Particle p = particle("DUST");
        if (p == null || l.getWorld() != viewer.getWorld()) return;
        viewer.spawnParticle(p, l, count, spread, spread, spread, 0, new Particle.DustOptions(Color.fromRGB(r, g, b), size));
    }

    public static void ring(String name, Location center, double radius, int points, double y) {
        for (int i = 0; i < points; i++) {
            double a = 2 * Math.PI * i / points;
            particle(name, center.clone().add(Math.cos(a) * radius, y, Math.sin(a) * radius), 1, 0, 0, 0, 0);
        }
    }

    public static void sound(Location l, Sound s, float volume, float pitch) {
        if (l.getWorld() != null) l.getWorld().playSound(l, s, volume, pitch);
    }

    /** Fuesse und Kopf frei. */
    public static boolean passable(Location l) {
        return l.getBlock().isPassable() && l.clone().add(0, 1, 0).getBlock().isPassable();
    }

    @SuppressWarnings("deprecation")
    public static boolean onGround(Player p) {
        return p.isOnGround() || p.getLocation().clone().subtract(0, 0.15, 0).getBlock().getType().isSolid();
    }

    public static Vector flat(Vector v) {
        Vector f = v.clone().setY(0);
        if (f.lengthSquared() < 1.0E-6) return new Vector(0, 0, 1);
        return f.normalize();
    }

    public static boolean valid(Entity e, Entity self) {
        if (!(e instanceof LivingEntity le) || e.equals(self) || e instanceof ArmorStand || le.isDead()) return false;
        if (TrustManager.trusted(self, e)) return false;           // /trust: Freunde sind kein Ziel
        return !(e instanceof Player pl) || (pl.getGameMode() != GameMode.SPECTATOR && pl.getGameMode() != GameMode.CREATIVE);
    }

    /** Anvisiertes Lebewesen (mit Sichtlinie). */
    public static LivingEntity target(Player p, double range, double raySize) {
        Location eye = p.getEyeLocation();
        RayTraceResult r = p.getWorld().rayTraceEntities(eye, eye.getDirection(), range, raySize, e -> valid(e, p));
        if (r == null || !(r.getHitEntity() instanceof LivingEntity le)) return null;
        return p.hasLineOfSight(le) ? le : null;
    }

    public static List<LivingEntity> nearby(Location c, double radius, Entity self) {
        List<LivingEntity> out = new ArrayList<>();
        if (c.getWorld() == null) return out;
        for (Entity e : c.getWorld().getNearbyEntities(c, radius, radius, radius)) {
            if (valid(e, self) && e.getLocation().distanceSquared(c) <= radius * radius + 1.0) out.add((LivingEntity) e);
        }
        return out;
    }
}
