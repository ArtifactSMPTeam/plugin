package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Chronos-Zepter: Zeitstopp (Zeitlupen-Zone), Zeitfessel (Gegner einfrieren), Zeitkette (Teleport-Kette), Deja-vu. */
public final class ZepterHandler extends BaseHandler {

    private static final TextColor C = TextColor.color(0x4FE3FF);
    private static final Attribute[] SLOWED = {Attribute.MOVEMENT_SPEED, Attribute.ATTACK_SPEED, Attribute.JUMP_STRENGTH,
            Attribute.GRAVITY, Attribute.BLOCK_BREAK_SPEED};

    /** Eine aktive Zeitlupen-Zone. */
    private final class Zone {
        final UUID owner;
        final Location center;
        final double radius;
        final double slow;
        final boolean mobs;
        final long end;
        final long startMs = System.currentTimeMillis();
        Set<UUID> inside = new HashSet<>();
        final Set<UUID> slowedProjectiles = new HashSet<>();
        int age;

        Zone(Player owner, double radius, double slow, boolean mobs, int seconds) {
            this.owner = owner.getUniqueId();
            this.center = owner.getLocation().clone();
            this.radius = radius;
            this.slow = slow;
            this.mobs = mobs;
            this.end = startMs + seconds * 1000L;
        }
    }

    private final List<Zone> zones = new ArrayList<>();
    private final NamespacedKey slowKey;
    private BukkitTask zoneTask;

    public ZepterHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.CHRONOS_ZEPTER);
        this.slowKey = new NamespacedKey(plugin, "zeitlupe");
        this.hoverKey = new NamespacedKey(plugin, "zeitkette_schweben");
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        // laufende Zeitkette: Rechtsklick (oder die Taste der Faehigkeit) springt zum naechsten anvisierten Gegner
        Chain c = chains.get(p.getUniqueId());
        if (c != null && c.open() && (t == Trigger.RIGHT_CLICK || is(t, "zeitkette", Trigger.SWAP_HANDS))) {
            hop(p, c);
            return;
        }
        if (is(t, "zeitstopp", Trigger.RIGHT_CLICK)) zeitstopp(p);
        else if (is(t, "zeitfessel", Trigger.SNEAK_RIGHT_CLICK)) zeitfessel(p);
        else if (is(t, "zeitkette", Trigger.SWAP_HANDS)) zeitkette(p);
    }

    // ------------------------------------------------------------------ Zeitstopp: Zeitlupen-Zone

    private void zeitstopp(Player p) {
        if (!ready(p, "zeitstopp", "Zeitstopp")) return;
        Zone z = new Zone(p, num("zeitstopp", "radius", 6.0), Math.max(0, Math.min(0.95, num("zeitstopp", "slow", 0.75))),
                flag("zeitstopp", "include_mobs", true), intv("zeitstopp", "duration", 10));
        zones.add(z);
        if (zoneTask == null) zoneTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickZones, 1L, 1L);
        start(p, "zeitstopp", 180);
        Fx.sound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1f, 0.5f);
        Fx.sound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 1f, 0.7f);
        used(p, "zeitstopp", "Zeitstopp", C);
    }

    private void tickZones() {
        long now = System.currentTimeMillis();
        Iterator<Zone> it = zones.iterator();
        while (it.hasNext()) {
            Zone z = it.next();
            if (now >= z.end || z.center.getWorld() == null) {
                for (UUID id : z.inside) release(Bukkit.getEntity(id), z);
                Fx.sound(z.center, Sound.BLOCK_BEACON_DEACTIVATE, 1f, 0.7f);
                it.remove();
                continue;
            }
            z.age++;
            Player owner = Bukkit.getPlayer(z.owner);
            double cx = z.center.getX(), cy = z.center.getY(), cz = z.center.getZ();
            Set<UUID> nowInside = new HashSet<>();
            for (Entity e : z.center.getWorld().getNearbyEntities(z.center, z.radius, z.radius, z.radius)) {
                double dx = e.getX() - cx, dy = e.getY() - cy, dz = e.getZ() - cz;
                if (dx * dx + dy * dy + dz * dz > z.radius * z.radius) continue;
                UUID id = e.getUniqueId();
                if (e instanceof Projectile pr) {
                    boolean own = pr.getShooter() instanceof Player sh && (sh.getUniqueId().equals(z.owner) || TrustManager.trusted(sh, owner));
                    if (!own && z.slowedProjectiles.add(id)) pr.setVelocity(pr.getVelocity().multiply(1 - z.slow));
                    continue;
                }
                if (!(e instanceof LivingEntity le) || id.equals(z.owner) || !Fx.valid(e, owner)) continue;
                if (!(e instanceof Player) && !z.mobs) continue;
                nowInside.add(id);
                if (!z.inside.contains(id)) slowDown(le, z);
                if (z.age % 10 == 0 && le instanceof Player pl) pl.sendActionBar(Component.text(Messages.t(plugin.languages().of(pl), "slow_motion"), C));
            }
            for (UUID id : z.inside) if (!nowInside.contains(id)) release(Bukkit.getEntity(id), z);
            z.inside = nowInside;
            if (z.age % 3 == 0) drawClock(z, now);
        }
        if (zones.isEmpty() && zoneTask != null) {
            zoneTask.cancel();
            zoneTask = null;
        }
    }

    private void slowDown(LivingEntity le, Zone z) {
        for (Attribute a : SLOWED) {
            AttributeInstance inst = le.getAttribute(a);
            if (inst == null || inst.getModifier(slowKey) != null) continue;
            // Zeitlupe: Laufen/Angreifen/Abbauen mit Faktor f. Schwerkraft nur leicht verringert (sonst schleudert jeder
            // Stoss nach oben meterhoch = "fliegen"), Sprungkraft passend dazu, damit Spruenge normal hoch bleiben.
            double f = 1 - z.slow;
            double g = Math.max(0.2, Math.min(1.0, num("zeitstopp", "gravity_factor", 0.6)));
            double factor = a == Attribute.GRAVITY ? g : (a == Attribute.JUMP_STRENGTH ? Math.sqrt(g) : f);
            inst.addTransientModifier(new AttributeModifier(slowKey, factor - 1, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        }
        Fx.particle("END_ROD", le.getLocation().add(0, 1, 0), 8, 0.3, 0.5, 0.3, 0.01);
    }

    private void release(Entity e, Zone z) {
        if (!(e instanceof LivingEntity le)) return;
        for (Zone other : zones) if (other != z && other.inside.contains(e.getUniqueId())) return;   // noch in anderer Zone
        for (Attribute a : SLOWED) {
            AttributeInstance inst = le.getAttribute(a);
            if (inst != null) inst.removeModifier(slowKey);
        }
    }

    /** Uhr auf dem Boden: zwei Ringe, Stundenstriche, zwei langsam drehende Zeiger. */
    private void drawClock(Zone z, long now) {
        World w = z.center.getWorld();
        double x = z.center.getX(), y = z.center.getY() + 0.15, k = z.center.getZ(), r = z.radius;
        int ring = (int) Math.max(24, r * 2 * Math.PI / 0.35);
        for (int i = 0; i < ring; i++) {
            double a = 2 * Math.PI * i / ring, cos = Math.cos(a), sin = Math.sin(a);
            Fx.dot(w, x + cos * r, y, k + sin * r, 0xFF1E6E, 1.5f);
            if (i % 2 == 0) Fx.dot(w, x + cos * r * 0.86, y, k + sin * r * 0.86, 0xFF3C8C, 1.1f);
        }
        for (int h = 0; h < 12; h++) flatLine(w, x, y, k, 2 * Math.PI * h / 12, r * 0.86, r, 0.25, 0xFF1E6E, 1.3f);
        double t = (now - z.startMs) / 1000.0;
        flatLine(w, x, y, k, -Math.PI / 2 + t * 0.6, 0, r * 0.9, 0.3, 0xA03CFF, 1.6f);     // Minutenzeiger
        flatLine(w, x, y, k, -Math.PI / 2 + t * 0.1, 0, r * 0.55, 0.3, 0x7828E6, 1.6f);    // Stundenzeiger
        Particles.add(w, Particles.dust(0xFFC8FF, 2.0f), x, y, k, 2, 0.05, 0.05, 0.05, 0);
    }

    /** Waagerechte Linie im Winkel a, von/bis (einschliesslich) in Bloecken vom Mittelpunkt. */
    private static void flatLine(World w, double x, double y, double z, double a, double from, double to, double step, int rgb, float size) {
        Fx.dustLine(w, x, y, z, new Vector(Math.cos(a), 0, Math.sin(a)), from, Math.nextUp(to), step, rgb, size);
    }

    // ------------------------------------------------------------------ Zeitfessel: anvisierten Gegner in der Zeit einfrieren

    private void zeitfessel(Player p) {
        if (!ready(p, "zeitfessel", "Time Lock")) return;
        LivingEntity t = Fx.target(p, num("zeitfessel", "range", 16.0), 0.8);
        if (t == null) {
            info(p, msg(p, "chain_no_target", title(p, "zeitfessel", "Time Lock")));
            return;
        }
        int ticks = Math.max(1, intv("zeitfessel", "duration_ticks", 50));
        start(p, "zeitfessel", 60);
        plugin.stun().stun(t, ticks);
        Location from = p.getEyeLocation();
        Vector d = t.getEyeLocation().toVector().subtract(from.toVector());
        double len = d.length();
        if (len > 0.1) Fx.dustLine(from.getWorld(), from.getX(), from.getY(), from.getZ(), d.normalize(), 0.8, len, 0.5, 0xFFD278, 1.0f);
        Fx.sound(t.getLocation(), Sound.BLOCK_BELL_RESONATE, 1f, 1.3f);
        Fx.sound(t.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1f, 0.6f);
        if (t instanceof Player tp) tp.sendActionBar(Component.text(msg(tp, "time_locked", fmtSec(ticks / 20.0)), C));
        // Uhr um den Gefesselten, solange er eingefroren ist
        new org.bukkit.scheduler.BukkitRunnable() {
            int k = 0;

            @Override
            public void run() {
                if (k++ * 2 >= ticks || !t.isValid() || t.isDead()) {
                    cancel();
                    return;
                }
                Location c = t.getLocation();
                World w = c.getWorld();
                double r = Math.max(0.8, t.getWidth() * 1.2), up = c.getY() + 0.4 + (k % 10) * t.getHeight() / 10;
                Fx.dustRing(c, r, 16, 0.1, 0xFFC85A, 1.1f);
                flatLine(w, c.getX(), c.getY() + 0.1, c.getZ(), -Math.PI / 2 + k * 0.35, 0, r, 0.25, 0x4FE3FF, 1.0f);
                for (int i = 0; i < 3; i++) {
                    double a = k * 0.3 + i * 2 * Math.PI / 3;
                    Fx.dot(w, c.getX() + Math.cos(a) * r, up, c.getZ() + Math.sin(a) * r, 0xFFF0C8, 0.9f);
                }
            }
        }.runTaskTimer(plugin, 0L, 2L);
        used(p, "zeitfessel", "Time Lock", C);
        if (debug()) plugin.getLogger().info("[Zeitfessel-Debug] " + p.getName() + " fesselt " + t.getName() + " fuer " + ticks + " Ticks");
    }

    private static String fmtSec(double s) {
        return s == Math.rint(s) ? String.valueOf((long) s) : String.format(java.util.Locale.ROOT, "%.1f", s);
    }

    // ------------------------------------------------------------------ Zeitkette: Teleport zum anvisierten Gegner, Schaden,
    // kurz schweben; innerhalb von window Sekunden zum naechsten Gegner (Rechtsklick), bis zu hits Spruenge

    private final NamespacedKey hoverKey;

    private final class Chain {
        int hits;
        long until;            // bis dahin darf weitergesprungen werden
        long hoverUntil;
        final Set<UUID> hit = new HashSet<>();
        BukkitTask task;

        boolean open() {
            return hits < intv("zeitkette", "hits", 3) && System.currentTimeMillis() <= until;
        }
    }

    private final java.util.Map<UUID, Chain> chains = new java.util.HashMap<>();

    private boolean debug() {
        return plugin.getConfig().getBoolean("debug.zeitkette", true);
    }

    private LivingEntity aim(Player p, Chain c) {
        double range = num("zeitkette", "range", 16.0);
        Location eye = p.getEyeLocation();
        org.bukkit.util.RayTraceResult r = p.getWorld().rayTrace(eye, eye.getDirection(), range, org.bukkit.FluidCollisionMode.NEVER, true, 0.7,
                e -> Fx.valid(e, p) && !c.hit.contains(e.getUniqueId()));
        return r != null && r.getHitEntity() instanceof LivingEntity le ? le : null;
    }

    private void zeitkette(Player p) {
        if (!ready(p, "zeitkette", "Time Chain")) return;
        Chain c = new Chain();
        LivingEntity t = aim(p, c);
        if (t == null) {
            info(p, msg(p, "chain_no_target", title(p, "zeitkette", "Time Chain")));
            return;
        }
        start(p, "zeitkette", 180);
        chains.put(p.getUniqueId(), c);
        hop(p, c, t);
    }

    private void hop(Player p, Chain c) {
        LivingEntity t = aim(p, c);
        if (t == null) {
            info(p, msg(p, "chain_no_target", title(p, "zeitkette", "Time Chain")));
            return;
        }
        hop(p, c, t);
    }

    private void hop(Player p, Chain c, LivingEntity t) {
        Location from = p.getLocation();
        Location dest = spotBehind(t);
        // Blick auf den Gegner
        Vector look = t.getEyeLocation().toVector().subtract(dest.clone().add(0, p.getEyeHeight(), 0).toVector());
        if (look.lengthSquared() > 1e-6) dest.setDirection(look);
        p.setFallDistance(0f);
        plugin.fallGuard().add(p.getUniqueId(), 5000);
        p.teleport(dest);
        p.setVelocity(new Vector(0, 0, 0));
        double before = t.getHealth();
        Dmg.deal(t, p, num("zeitkette", "damage", 6.0));
        c.hits++;
        c.hit.add(t.getUniqueId());
        long now = System.currentTimeMillis();
        c.until = now + (long) (num("zeitkette", "window_seconds", 2.0) * 1000);
        c.hoverUntil = now + intv("zeitkette", "hover_ticks", 20) * 50L;
        hover(p, c);
        // Effekte: Zeit-Spur vom Start zum Ziel, Uhr-Ring am Ziel
        Vector d = dest.toVector().subtract(from.toVector());
        double len = d.length();
        if (from.getWorld() == dest.getWorld() && len > 0.1)
            Fx.dustLine(from.getWorld(), from.getX(), from.getY() + 1, from.getZ(), d.normalize(), 0, len, 0.6, 0x4FE3FF, 1.2f);
        Fx.particle("REVERSE_PORTAL", t.getLocation().add(0, 1, 0), 40, 0.3, 0.6, 0.3, 0.05);
        Fx.ring("END_ROD", dest, 1.0, 16, 0.05);
        Fx.sound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1.4f);
        Fx.sound(dest, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 0.8f + 0.3f * c.hits);
        int max = intv("zeitkette", "hits", 3);
        double win = num("zeitkette", "window_seconds", 2.0);
        if (c.hits < max) p.sendActionBar(Component.text(msg(p, "chain_next", title(p, "zeitkette", "Time Chain"), c.hits, max,
                win == Math.rint(win) ? String.valueOf((long) win) : String.valueOf(win)), C));
        else p.sendActionBar(Component.text(msg(p, "chain_done", title(p, "zeitkette", "Time Chain"), c.hits), C));
        if (debug()) plugin.getLogger().info("[Zeitkette-Debug] " + p.getName() + " Sprung " + c.hits + "/" + max + " zu " + t.getName()
                + String.format(java.util.Locale.ROOT, ", Leben %.2f -> %.2f, Abstand %.1f", before, t.getHealth(), p.getLocation().distance(t.getLocation())));
    }

    /** Freier Platz hinter dem Gegner (etwas erhoeht, man schwebt kurz). Sonst vor/neben ihm, sonst ueber ihm. */
    private Location spotBehind(LivingEntity t) {
        Location base = t.getLocation();
        Vector back = base.getDirection().setY(0);
        if (back.lengthSquared() < 1e-6) back = new Vector(0, 0, 1);
        back.normalize().multiply(-1.6);
        double up = num("zeitkette", "hover_height", 1.0);
        Vector[] tries = {back, back.clone().multiply(-1), new Vector(-back.getZ(), 0, back.getX()),
                new Vector(back.getZ(), 0, -back.getX())};
        for (double dy : new double[]{up, 0.0}) {
            for (Vector off : tries) {
                Location l = base.clone().add(off).add(0, dy, 0);
                if (free(l)) return l;
            }
        }
        Location top = base.clone().add(0, t.getHeight() + 0.2, 0);
        return free(top) ? top : base.clone();
    }

    private static boolean free(Location l) {
        org.bukkit.block.Block b = l.getBlock();
        return b.isPassable() && b.getRelative(0, 1, 0).isPassable() && !b.isLiquid() && !b.getRelative(0, 1, 0).isLiquid();
    }

    /** Schwebt kurz: Schwerkraft 0 bis hoverUntil, danach normal (Fallschaden ist abgefangen). */
    private void hover(Player p, Chain c) {
        AttributeInstance g = p.getAttribute(Attribute.GRAVITY);
        if (g != null && g.getModifier(hoverKey) == null)
            g.addTransientModifier(new AttributeModifier(hoverKey, -1, AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.ANY));
        if (c.task != null) return;
        c.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            boolean gone = !p.isOnline() || p.isDead();
            if (gone || now >= c.hoverUntil) {
                AttributeInstance gi = p.getAttribute(Attribute.GRAVITY);
                if (gi != null) gi.removeModifier(hoverKey);
            }
            if (gone || (now >= c.hoverUntil && !c.open())) {
                c.task.cancel();
                c.task = null;
                chains.remove(p.getUniqueId(), c);
            } else if (now < c.hoverUntil && p.getVelocity().getY() < -0.05) {
                p.setVelocity(p.getVelocity().setY(0));
            }
        }, 1L, 1L);
    }

    /** Deja-vu: Chance, dass ein Treffer auf dich zurueckgespult wird. */
    @Override
    public void onDamaged(Player p, EntityDamageEvent e) {
        if (!enabled("deja_vu") || !(e instanceof EntityDamageByEntityEvent)) return;
        if (Math.random() >= num("deja_vu", "chance", 0.05)) return;
        e.setCancelled(true);
        // gut sichtbar machen (ohne Titel-Popup): Uhr-Ring, Rueckspul-Partikel, Klang fuer beide Seiten
        org.bukkit.Location c = p.getLocation().add(0, 1, 0);
        Fx.particle("REVERSE_PORTAL", c, 80, 0.4, 0.8, 0.4, 0.08);
        Fx.particle("END_ROD", c, 25, 0.3, 0.6, 0.3, 0.06);
        Fx.dustRing(c, 1.3, 24, -0.2, 0xFFD54F, 1.4f);
        Fx.dustRing(c, 1.0, 24, 0.6, 0x7E57C2, 1.2f);
        Fx.sound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 0.6f);
        Fx.sound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.9f, 1.8f);
        Fx.sound(p.getLocation(), Sound.ITEM_TRIDENT_RETURN, 1f, 0.6f);
        p.sendActionBar(Component.text(msg(p, "dejavu"), C));
        if (((EntityDamageByEntityEvent) e).getDamager() instanceof Player att) {
            att.sendActionBar(Component.text(msg(att, "dejavu_attacker", p.getName()), C));
            att.playSound(att.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.6f);
        }
    }

    @Override
    public void shutdown() {
        for (Zone z : zones) for (UUID id : z.inside) {
            Entity e = Bukkit.getEntity(id);
            if (e instanceof LivingEntity le) for (Attribute a : SLOWED) {
                AttributeInstance inst = le.getAttribute(a);
                if (inst != null) inst.removeModifier(slowKey);
            }
        }
        zones.clear();
        if (zoneTask != null) zoneTask.cancel();
        zoneTask = null;
        for (java.util.Map.Entry<UUID, Chain> en : chains.entrySet()) {
            if (en.getValue().task != null) en.getValue().task.cancel();
            Player p = Bukkit.getPlayer(en.getKey());
            AttributeInstance g = p == null ? null : p.getAttribute(Attribute.GRAVITY);
            if (g != null) g.removeModifier(hoverKey);
        }
        chains.clear();
    }
}
