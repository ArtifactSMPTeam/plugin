package de.artifactsmp;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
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

    public static void particle(String name, Location l, int count, double dx, double dy, double dz, double speed) {
        Particles.add(l.getWorld(), Particles.named(name), l.getX(), l.getY(), l.getZ(), count, dx, dy, dz, speed);
    }

    public static void dust(Location l, int r, int g, int b, float size, int count, double spread) {
        dust(l, r << 16 | g << 8 | b, size, count, spread);
    }

    public static void dust(Location l, int rgb, float size, int count, double spread) {
        Particles.add(l.getWorld(), Particles.dust(rgb, size), l.getX(), l.getY(), l.getZ(), count, spread, spread, spread, 0);
    }

    /** Ein einzelner Staubpunkt genau an dieser Stelle. */
    static void dot(World w, double x, double y, double z, int rgb, float size) {
        Particles.add(w, Particles.dust(rgb, size), x, y, z, 1, 0, 0, 0, 0);
    }

    /** Staubpartikel, die nur ein Spieler sieht (z. B. Markierungen). */
    public static void dustFor(Player viewer, Location l, int r, int g, int b, float size, int count, double spread) {
        if (l.getWorld() == viewer.getWorld()) Particles.addFor(viewer, Particles.dust(r << 16 | g << 8 | b, size), l.getX(), l.getY(), l.getZ(), count, spread);
    }

    public static void ring(String name, Location center, double radius, int points, double y) {
        Particles.Kind k = Particles.named(name);
        double cx = center.getX(), cy = center.getY() + y, cz = center.getZ();
        for (int i = 0; i < points; i++) {
            double a = 2 * Math.PI * i / points;
            Particles.add(center.getWorld(), k, cx + Math.cos(a) * radius, cy, cz + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    /** Kreis aus einzelnen Staubpunkten. */
    static void dustRing(Location center, double radius, int points, double y, int rgb, float size) {
        Particles.Kind k = Particles.dust(rgb, size);
        double cx = center.getX(), cy = center.getY() + y, cz = center.getZ();
        for (int i = 0; i < points; i++) {
            double a = 2 * Math.PI * i / points;
            Particles.add(center.getWorld(), k, cx + Math.cos(a) * radius, cy, cz + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    /** Linie aus Staubpunkten: vom Punkt aus in Richtung dir (Laenge 1), von/bis in Bloecken. */
    static void dustLine(World w, double x, double y, double z, Vector dir, double from, double to, double step, int rgb, float size) {
        Particles.Kind k = Particles.dust(rgb, size);
        double dx = dir.getX(), dy = dir.getY(), dz = dir.getZ();
        for (double s = from; s < to; s += step) Particles.add(w, k, x + dx * s, y + dy * s, z + dz * s, 1, 0, 0, 0, 0);
    }

    public static void sound(Location l, Sound s, float volume, float pitch) {
        if (l.getWorld() != null) l.getWorld().playSound(l, s, volume, pitch);
    }

    /** Fuesse und Kopf frei. */
    public static boolean passable(Location l) {
        org.bukkit.block.Block b = l.getBlock();
        return b.isPassable() && b.getRelative(0, 1, 0).isPassable();
    }

    @SuppressWarnings("deprecation")
    public static boolean onGround(Player p) {
        return p.isOnGround() || p.getLocation().subtract(0, 0.15, 0).getBlock().getType().isSolid();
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
            double dx = e.getX() - c.getX(), dy = e.getY() - c.getY(), dz = e.getZ() - c.getZ();
            if (dx * dx + dy * dy + dz * dz <= radius * radius + 1.0 && valid(e, self)) out.add((LivingEntity) e);
        }
        return out;
    }
}
