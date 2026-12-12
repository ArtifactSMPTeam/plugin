package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Chronos-Zepter: Zeitstopp (Zeitlupen-Zone), Zeitsprung, Rewind, Deja-vu. */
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
        final Set<UUID> inside = new HashSet<>();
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
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        if (is(t, "zeitstopp", Trigger.RIGHT_CLICK)) zeitstopp(p);
        else if (is(t, "zeitsprung", Trigger.SNEAK_RIGHT_CLICK)) zeitsprung(p);
        else if (is(t, "rewind", Trigger.SWAP_HANDS)) rewind(p);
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
            Set<UUID> now_inside = new HashSet<>();
            for (Entity e : z.center.getWorld().getNearbyEntities(z.center, z.radius, z.radius, z.radius)) {
                if (e.getLocation().distanceSquared(z.center) > z.radius * z.radius) continue;
                if (e instanceof Projectile pr) {
                    boolean own = pr.getShooter() instanceof Player sh && (sh.getUniqueId().equals(z.owner) || TrustManager.trusted(sh, Bukkit.getPlayer(z.owner)));
                    if (!own && z.slowedProjectiles.add(pr.getUniqueId())) pr.setVelocity(pr.getVelocity().multiply(1 - z.slow));
                    continue;
                }
                if (!(e instanceof LivingEntity le) || e.getUniqueId().equals(z.owner) || !Fx.valid(e, Bukkit.getPlayer(z.owner))) continue;
                if (!(e instanceof Player) && !z.mobs) continue;
                now_inside.add(e.getUniqueId());
                if (!z.inside.contains(e.getUniqueId())) slowDown(le, z);
                if (z.age % 10 == 0 && le instanceof Player pl) pl.sendActionBar(Component.text(Messages.t(plugin.languages().of(pl), "slow_motion"), C));
            }
            for (UUID id : z.inside) if (!now_inside.contains(id)) release(Bukkit.getEntity(id), z);
            z.inside.clear();
            z.inside.addAll(now_inside);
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
            // Zeitlupe: alles laeuft mit Faktor f. Schwerkraft mit f*f, damit Spruenge trotzdem normal hoch sind (nur langsam)
            double f = 1 - z.slow;
            double factor = a == Attribute.GRAVITY ? f * f : f;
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
        Location c = z.center.clone().add(0, 0.15, 0);
        double r = z.radius;
        int ring = (int) Math.max(24, r * 2 * Math.PI / 0.35);
        for (int i = 0; i < ring; i++) {
            double a = 2 * Math.PI * i / ring;
            Fx.dust(c.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r), 255, 30, 110, 1.5f, 1, 0);
            if (i % 2 == 0) Fx.dust(c.clone().add(Math.cos(a) * r * 0.86, 0, Math.sin(a) * r * 0.86), 255, 60, 140, 1.1f, 1, 0);
        }
        for (int h = 0; h < 12; h++) {
            double a = 2 * Math.PI * h / 12;
            for (double d = r * 0.86; d <= r; d += 0.25) Fx.dust(c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d), 255, 30, 110, 1.3f, 1, 0);
        }
        double t = (now - z.startMs) / 1000.0;
        hand(c, -Math.PI / 2 + t * 0.6, r * 0.9, 160, 60, 255);   // Minutenzeiger
        hand(c, -Math.PI / 2 + t * 0.1, r * 0.55, 120, 40, 230);  // Stundenzeiger
        Fx.dust(c, 255, 200, 255, 2.0f, 2, 0.05);
    }

    private void hand(Location c, double a, double len, int rr, int g, int b) {
        for (double d = 0; d <= len; d += 0.3) Fx.dust(c.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d), rr, g, b, 1.6f, 1, 0);
    }

    // ------------------------------------------------------------------ weitere Faehigkeiten

    // ------------------------------------------------------------------ Zeitsprung: zurueck an die Stelle von vor X Sekunden

    private record Spot(long time, Location loc) {
    }

    private final java.util.Map<UUID, java.util.ArrayDeque<Spot>> history = new java.util.HashMap<>();

    private void zeitsprung(Player p) {
        if (!ready(p, "zeitsprung", "Time Warp")) return;
        long back = (long) (num("zeitsprung", "seconds", 10) * 1000);
        java.util.ArrayDeque<Spot> h = history.get(p.getUniqueId());
        Location target = null;
        if (h != null) {
            long goal = System.currentTimeMillis() - back;
            for (Spot s : h) if (s.time() <= goal) target = s.loc();     // neuester Punkt, der alt genug ist
            if (target == null && !h.isEmpty()) target = h.peekFirst().loc();
        }
        if (target == null || target.getWorld() != p.getWorld()) {
            info(p, msg(p, "warp_none", title(p, "zeitsprung", "Time Warp")));
            return;
        }
        start(p, "zeitsprung", 60);
        Location from = p.getLocation();
        Fx.particle("REVERSE_PORTAL", from.clone().add(0, 1, 0), 60, 0.3, 0.8, 0.3, 0.05);
        Fx.ring("END_ROD", from, 1.2, 20, 0.1);
        Location dest = target.clone();
        dest.setYaw(from.getYaw());
        dest.setPitch(from.getPitch());
        p.setFallDistance(0f);
        plugin.fallGuard().add(p.getUniqueId(), 1500);
        p.teleport(dest);
        p.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
        Fx.particle("REVERSE_PORTAL", dest.clone().add(0, 1, 0), 60, 0.3, 0.8, 0.3, 0.05);
        Fx.ring("END_ROD", dest, 1.2, 20, 0.1);
        Fx.sound(from, Sound.BLOCK_BELL_RESONATE, 0.8f, 1.6f);
        Fx.sound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.7f);
        used(p, "zeitsprung", "Time Warp", C);
    }

    /** Alle 10 Ticks die Position jedes Spielers merken (fuer den Zeitsprung). */
    @Override
    public void tick() {
        long now = System.currentTimeMillis();
        long keep = (long) (num("zeitsprung", "seconds", 10) * 1000) + 5000;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead()) continue;
            java.util.ArrayDeque<Spot> h = history.computeIfAbsent(p.getUniqueId(), k -> new java.util.ArrayDeque<>());
            h.addLast(new Spot(now, p.getLocation()));
            while (!h.isEmpty() && now - h.peekFirst().time() > keep) h.pollFirst();
        }
        history.keySet().removeIf(id -> Bukkit.getPlayer(id) == null);
    }

    private void rewind(Player p) {
        if (!ready(p, "rewind", "Rewind")) return;
        RewindManager.Result r = plugin.rewind().rewind(p, intv("rewind", "minutes", 10), flag("rewind", "only_repair", true));
        if (r == null) {
            info(p, msg(p, "rewind_none", title(p, "rewind", "Rewind")));
            return;
        }
        start(p, "rewind", 900);
        Fx.particle("REVERSE_PORTAL", p.getLocation().add(0, 1, 0), 60, 0.4, 0.8, 0.4, 0.05);
        Fx.sound(p.getLocation(), Sound.ENTITY_ZOMBIE_VILLAGER_CURE, 0.7f, 1.6f);
        p.sendActionBar(Component.text(msg(p, "rewind_done", title(p, "rewind", "Rewind"), r.items(), r.minutes()), C));
    }

    /** Deja-vu: Chance, dass ein Treffer auf dich zurueckgespult wird. */
    @Override
    public void onDamaged(Player p, EntityDamageEvent e) {
        if (!enabled("deja_vu") || !(e instanceof EntityDamageByEntityEvent)) return;
        if (Math.random() >= num("deja_vu", "chance", 0.05)) return;
        e.setCancelled(true);
        // gut sichtbar machen: Titel, Uhr-Ring, Rueckspul-Partikel, Klang fuer beide Seiten
        org.bukkit.Location c = p.getLocation().add(0, 1, 0);
        Fx.particle("REVERSE_PORTAL", c, 80, 0.4, 0.8, 0.4, 0.08);
        Fx.particle("END_ROD", c, 25, 0.3, 0.6, 0.3, 0.06);
        for (int i = 0; i < 24; i++) {
            double ang = 2 * Math.PI * i / 24;
            Fx.dust(c.clone().add(Math.cos(ang) * 1.3, -0.2, Math.sin(ang) * 1.3), 255, 213, 79, 1.4f, 1, 0);
            Fx.dust(c.clone().add(Math.cos(ang) * 1.0, 0.6, Math.sin(ang) * 1.0), 126, 87, 194, 1.2f, 1, 0);
        }
        Fx.sound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.2f, 0.6f);
        Fx.sound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 0.9f, 1.8f);
        Fx.sound(p.getLocation(), Sound.ITEM_TRIDENT_RETURN, 1f, 0.6f);
        p.sendActionBar(Component.text(msg(p, "dejavu"), C));
        p.showTitle(net.kyori.adventure.title.Title.title(Component.text("Déjà-vu", C).decorate(net.kyori.adventure.text.format.TextDecoration.BOLD),
                Component.text(msg(p, "dejavu_sub"), net.kyori.adventure.text.format.NamedTextColor.GRAY),
                net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(100), java.time.Duration.ofMillis(900), java.time.Duration.ofMillis(300))));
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
    }
}
