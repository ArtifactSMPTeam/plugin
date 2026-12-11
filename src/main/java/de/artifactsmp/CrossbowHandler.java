package de.artifactsmp;

import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Drachen-Armbrust: Feuerpfeil (Rechtsklick), Meteor (F), Hoellenfeuer (passiv: Feuer trotz Feuerresistenz). */
public final class CrossbowHandler extends BaseHandler implements Listener {

    private static final TextColor C = TextColor.color(0xFF7A1A);
    private static final int NORMAL = 1;
    private static final int FIRE_ARROW = 2;

    private final NamespacedKey arrowKey;
    private final Map<UUID, BukkitTask> burns = new HashMap<>();
    private final Map<UUID, Long> lastShot = new HashMap<>();
    private final Set<BlockDisplay> meteors = new HashSet<>();

    public CrossbowHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.DRAGONS_CROSSBOW);
        this.arrowKey = new NamespacedKey(plugin, "dragon_arrow");
    }

    /** Rechtsklick schiesst den Feuerpfeil, solange er bereit ist - sonst laedt die Armbrust ganz normal. */
    @Override
    public boolean blocksVanillaUse(Player p, Trigger t, ItemStack item) {
        if (!is(t, "feuerpfeil", Trigger.RIGHT_CLICK) || charged(item)) return false;
        Long last = lastShot.get(p.getUniqueId());           // doppeltes Klick-Event direkt nach dem Schuss
        return readyQuiet(p, "feuerpfeil") || (last != null && System.currentTimeMillis() - last < 400);
    }

    /** Geladene Armbrust schiesst zuerst ihren normalen Pfeil ab. */
    private static boolean charged(ItemStack item) {
        return item != null && item.getItemMeta() instanceof CrossbowMeta m && m.hasChargedProjectiles();
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        if (is(t, "feuerpfeil", Trigger.RIGHT_CLICK)) {
            if (readyQuiet(p, "feuerpfeil") && !charged(item)) fireArrow(p);
        } else if (is(t, "meteor", Trigger.SWAP_HANDS)) {
            meteor(p);
        }
    }

    // ------------------------------------------------------------------ Feuerpfeil

    private void fireArrow(Player p) {
        start(p, "feuerpfeil", 10);
        lastShot.put(p.getUniqueId(), System.currentTimeMillis());
        Vector v = p.getEyeLocation().getDirection().multiply(num("feuerpfeil", "speed", 3.15));
        Arrow a = p.launchProjectile(Arrow.class, v);
        a.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
        a.setCritical(true);
        a.setDamage(0);
        a.getPersistentDataContainer().set(arrowKey, PersistentDataType.INTEGER, FIRE_ARROW);
        trail(a, true);
        Fx.sound(p.getLocation(), Sound.ITEM_CROSSBOW_SHOOT, 1f, 0.8f);
        Fx.sound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.8f, 1.2f);
        used(p, "feuerpfeil", "Fire Arrow", C);
    }

    /** Flammen-Spur hinter dem Pfeil. */
    private void trail(Projectile pr, boolean big) {
        new BukkitRunnable() {
            int age = 0;

            @Override
            public void run() {
                if (!pr.isValid() || age++ > 100 || (pr instanceof AbstractArrow aa && aa.isInBlock())) {
                    cancel();
                    return;
                }
                Fx.particle("FLAME", pr.getLocation(), big ? 4 : 1, 0.05, 0.05, 0.05, 0.01);
                if (big) Fx.particle("SMALL_FLAME", pr.getLocation(), 2, 0.1, 0.1, 0.1, 0.01);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onProjectileHit(ProjectileHitEvent e) {
        Projectile pr = e.getEntity();
        Integer kind = pr.getPersistentDataContainer().get(arrowKey, PersistentDataType.INTEGER);
        if (kind == null || kind != FIRE_ARROW || !(pr.getShooter() instanceof Player p)) return;
        Entity hit = e.getHitEntity();
        if (hit == null) {                                  // Block getroffen: kurz stecken lassen, dann weg
            Fx.particle("FLAME", pr.getLocation(), 15, 0.2, 0.2, 0.2, 0.03);
            Bukkit.getScheduler().runTaskLater(plugin, pr::remove, 40L);
            return;
        }
        e.setCancelled(true);                               // kein normaler Pfeilschaden
        if (hit instanceof LivingEntity le && Fx.valid(le, p)) {
            Dmg.deal(le, p, num("feuerpfeil", "damage", 4.0));
            burn(le, p);
            Fx.particle("FLAME", le.getLocation().add(0, 1, 0), 25, 0.3, 0.5, 0.3, 0.05);
            Fx.sound(le.getLocation(), Sound.ENTITY_BLAZE_HURT, 0.8f, 1.4f);
            pr.remove();
        }
    }

    // ------------------------------------------------------------------ normale Pfeile: Hoellenfeuer

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player) || plugin.items().identify(e.getBow()) != type) return;
        Entity proj = e.getProjectile();
        proj.getPersistentDataContainer().set(arrowKey, PersistentDataType.INTEGER, NORMAL);
        if (proj instanceof Projectile pr) trail(pr, false);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArrowDamage(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Projectile pr) || !(e.getEntity() instanceof LivingEntity le)) return;
        Integer kind = pr.getPersistentDataContainer().get(arrowKey, PersistentDataType.INTEGER);
        if (kind == null || kind != NORMAL || !(pr.getShooter() instanceof Player p) || !Fx.valid(le, p)) return;
        Bukkit.getScheduler().runTask(plugin, () -> burn(le, p));
    }

    /** Brennen, das Feuerresistenz ignoriert: eigener Schaden pro Sekunde + Feuer-Optik. */
    private void burn(LivingEntity le, Player source) {
        if (!enabled("hoellenfeuer") || !le.isValid()) return;
        int secs = Math.max(1, intv("hoellenfeuer", "seconds", 3));
        double dps = num("hoellenfeuer", "damage_per_second", 1.0);
        BukkitTask old = burns.remove(le.getUniqueId());
        if (old != null) old.cancel();
        le.setVisualFire(true);
        UUID src = source.getUniqueId();
        BukkitTask task = new BukkitRunnable() {
            int n = 0;

            @Override
            public void run() {
                if (!le.isValid() || le.isDead() || n++ >= secs) {
                    if (le.isValid()) le.setVisualFire(false);
                    burns.remove(le.getUniqueId());
                    cancel();
                    return;
                }
                Player owner = Bukkit.getPlayer(src);
                if (owner != null) Dmg.deal(le, owner, dps);
                else {
                    le.setNoDamageTicks(0);
                    le.damage(dps);
                }
                Fx.particle("FLAME", le.getLocation().add(0, le.getHeight() / 2, 0), 10, 0.3, 0.5, 0.3, 0.02);
            }
        }.runTaskTimer(plugin, 20L, 20L);
        burns.put(le.getUniqueId(), task);
    }

    // ------------------------------------------------------------------ Meteor

    private void meteor(Player p) {
        if (!ready(p, "meteor", "Meteor")) return;
        double range = num("meteor", "range", 40);
        Location target;
        LivingEntity aimed = Fx.target(p, range, 1.0);
        if (aimed != null) {
            target = aimed.getLocation();
        } else {
            RayTraceResult r = p.getWorld().rayTraceBlocks(p.getEyeLocation(), p.getEyeLocation().getDirection(), range);
            if (r == null || r.getHitBlock() == null) {
                info(p, msg(p, "no_target_range", (int) range));
                return;
            }
            target = r.getHitPosition().toLocation(p.getWorld());
        }
        start(p, "meteor", 90);
        used(p, "meteor", "Meteor", C);
        int ticks = Math.max(5, intv("meteor", "fall_ticks", 20));
        Vector back = Fx.flat(p.getLocation().getDirection()).multiply(-7);
        Location start = target.clone().add(back).add(0, 20, 0);
        BlockDisplay bd = p.getWorld().spawn(start, BlockDisplay.class, d -> {
            d.setBlock(Material.MAGMA_BLOCK.createBlockData());
            d.setPersistent(false);
            d.setTeleportDuration(1);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(new Transformation(new Vector3f(-0.75f, -0.75f, -0.75f), new Quaternionf(),
                    new Vector3f(1.5f, 1.5f, 1.5f), new Quaternionf()));
        });
        meteors.add(bd);
        Vector step = target.toVector().subtract(start.toVector()).multiply(1.0 / ticks);
        Fx.sound(target, Sound.ENTITY_BLAZE_AMBIENT, 1.5f, 0.5f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!bd.isValid()) {
                    cancel();
                    return;
                }
                t++;
                Location loc = start.clone().add(step.clone().multiply(t));
                bd.teleport(loc);
                bd.setInterpolationDelay(0);
                bd.setInterpolationDuration(1);
                bd.setTransformation(new Transformation(new Vector3f(-0.75f, -0.75f, -0.75f),
                        new Quaternionf().rotateXYZ(t * 0.35f, t * 0.25f, 0f), new Vector3f(1.5f, 1.5f, 1.5f), new Quaternionf()));
                Fx.particle("FLAME", loc, 8, 0.4, 0.4, 0.4, 0.02);
                Fx.particle("LARGE_SMOKE", loc, 3, 0.3, 0.3, 0.3, 0.01);
                if (t % 2 == 0) Fx.particle("LAVA", loc, 1, 0.2, 0.2, 0.2, 0);
                if (t % 3 == 0) {                         // Warnkreis am Einschlagsort
                    Fx.ring("FLAME", target, num("meteor", "radius", 3.5), 28, 0.15);
                }
                if (t >= ticks) {
                    cancel();
                    bd.remove();
                    meteors.remove(bd);
                    impact(p, target);
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void impact(Player p, Location c) {
        double r = num("meteor", "radius", 3.5);
        double dmg = num("meteor", "damage", 8.0);
        Fx.particle("EXPLOSION", c, 4, 1.0, 0.4, 1.0, 0);
        Fx.particle("FLAME", c.clone().add(0, 0.5, 0), 90, 1.5, 0.6, 1.5, 0.15);
        Fx.particle("LAVA", c, 25, 1.2, 0.3, 1.2, 0);
        Fx.particle("LARGE_SMOKE", c.clone().add(0, 1, 0), 30, 1.2, 0.8, 1.2, 0.04);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.4f, 0.7f);
        Fx.sound(c, Sound.ENTITY_BLAZE_SHOOT, 1.2f, 0.6f);
        for (LivingEntity le : Fx.nearby(c, r, p)) {
            Dmg.deal(le, p, dmg);
            if (p.isOnline()) burn(le, p);
            Vector away = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            le.setVelocity(away.normalize().multiply(num("meteor", "knockback", 0.8)).setY(0.45));
        }
    }

    @Override
    public void shutdown() {
        for (BlockDisplay d : meteors) if (d.isValid()) d.remove();
        meteors.clear();
        burns.values().forEach(BukkitTask::cancel);
        burns.clear();
    }
}
