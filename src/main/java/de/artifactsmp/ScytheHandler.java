package de.artifactsmp;

import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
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

/** Frost-Scythe: Frost-Nova, Scythe-Throw, Cyclone-Spin (Combo). */
public final class ScytheHandler extends BaseHandler {

    private static final TextColor C = TextColor.color(0x9ED6F7);

    private static final class Combo {
        int count;
        long last;
    }

    private final Map<UUID, Combo> combos = new HashMap<>();
    private final Set<ItemDisplay> flying = new HashSet<>();

    public ScytheHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.FROST_SCYTHE);
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        if (is(t, "frost_nova", Trigger.RIGHT_CLICK)) nova(p);
        else if (is(t, "scythe_throw", Trigger.SNEAK_RIGHT_CLICK)) throwScythe(p, item);
    }

    /** Eisexplosion: Schaden + Langsamkeit V im Umkreis, mit sich ausbreitender Frostwelle. */
    private void nova(Player p) {
        if (!ready(p, "frost_nova", "Frost-Nova")) return;
        double r = num("frost_nova", "radius", 6.0);
        double dmg = num("frost_nova", "damage", 2.0);
        int ticks = intv("frost_nova", "duration", 6) * 20;
        Location c = p.getLocation();
        for (LivingEntity le : Fx.nearby(c, r, p)) {
            Dmg.deal(le, p, dmg);
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 4, false, true, true));
            le.setFreezeTicks(Math.max(le.getFreezeTicks(), 140));
            Fx.particle("SNOWFLAKE", le.getLocation().add(0, 1, 0), 20, 0.3, 0.6, 0.3, 0.03);
        }
        start(p, "frost_nova", 45);
        Fx.particle("EXPLOSION", c.clone().add(0, 1, 0), 2, 0.3, 0.3, 0.3, 0);
        Fx.particle("SNOWFLAKE", c.clone().add(0, 1, 0), 120, 0.4, 0.4, 0.4, 0.45);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.6f);
        Fx.sound(c, Sound.BLOCK_GLASS_BREAK, 1f, 0.8f);
        Fx.sound(c, Sound.ENTITY_PLAYER_HURT_FREEZE, 1f, 0.8f);
        new BukkitRunnable() {   // Frostwelle laeuft nach aussen
            double rad = 0.8;

            @Override
            public void run() {
                if (rad > r) {
                    cancel();
                    return;
                }
                Fx.ring("SNOWFLAKE", c, rad, (int) (rad * 8) + 8, 0.2);
                for (int i = 0; i < 12; i++) {
                    double a = 2 * Math.PI * i / 12 + rad;
                    Particles.add(c.getWorld(), Particles.dust(0xAAE1FF, 1.4f), c.getX() + Math.cos(a) * rad, c.getY() + 0.3, c.getZ() + Math.sin(a) * rad, 1, 0.05, 0.05, 0.05, 0);
                }
                rad += 0.9;
            }
        }.runTaskTimer(plugin, 0L, 1L);
        used(p, "frost_nova", "Frost-Nova", C);
    }

    private void throwScythe(Player p, ItemStack item) {
        if (!ready(p, "scythe_throw", "Scythe-Throw")) return;
        start(p, "scythe_throw", 60);
        double range = num("scythe_throw", "range", 14.0);
        int hoverTicks = (int) Math.round(num("scythe_throw", "hover_seconds", 1.0) * 20);
        double backSpeed = num("scythe_throw", "return_speed", 1.0);
        double hitR = num("scythe_throw", "hit_radius", 1.125);
        double dmg = num("scythe_throw", "damage", 6.0);
        Vector dir = p.getEyeLocation().getDirection().normalize();
        Location start = p.getEyeLocation().add(0, -0.4, 0);
        start.setYaw(0f);
        start.setPitch(0f);
        float size = (float) num("scythe_throw", "size", 1.08);
        ItemDisplay disp = p.getWorld().spawn(start, ItemDisplay.class, d -> {
            d.setItemStack(item.clone());
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setPersistent(false);
            d.setTeleportDuration(1);
            d.setTransformation(spin(0f, size));
        });
        flying.add(disp);
        Fx.sound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.5f);
        used(p, "scythe_throw", "Scythe-Throw", C);
        new BukkitRunnable() {
            double travelled = 0;
            int phase = 0;                          // 0 = hinfliegen, 1 = am Wendepunkt schweben, 2 = zurueck zum Werfer
            int hover = 0;
            int age = 0;
            float spin = 0f;
            final Set<UUID> hit = new HashSet<>();

            @Override
            public void run() {
                if (!disp.isValid() || !p.isOnline() || age++ > 400) {
                    end();
                    return;
                }
                Location cur = disp.getLocation();
                Location next;
                if (phase == 0) {
                    next = cur.clone().add(dir);
                    travelled += 1.0;
                    if (!next.getBlock().isPassable()) {
                        phase = 1;
                        next = cur;
                    } else if (travelled >= range) {
                        phase = 1;
                    }
                } else if (phase == 1) {
                    next = cur.clone();
                    if (hover == 0) Fx.sound(cur, Sound.ITEM_TRIDENT_RETURN, 0.8f, 1.6f);
                    Fx.ring("SNOWFLAKE", cur, 1.3, 10, 0);
                    if (++hover >= hoverTicks) {
                        phase = 2;
                        hit.clear();                // auf dem Rueckweg kann sie wieder treffen
                        Fx.sound(cur, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.2f);
                    }
                } else {
                    Vector toPlayer = p.getEyeLocation().add(0, -0.4, 0).toVector().subtract(cur.toVector());
                    if (toPlayer.length() < backSpeed + 0.3) {
                        Fx.sound(p.getLocation(), Sound.ITEM_TRIDENT_RETURN, 1f, 1.2f);
                        end();
                        return;
                    }
                    next = cur.clone().add(toPlayer.normalize().multiply(backSpeed));
                }
                spin += phase == 1 ? 1.3f : 0.9f;  // flach rotieren wie ein geworfener Schild, am Wendepunkt schneller
                next.setYaw(0f);
                next.setPitch(0f);
                disp.teleport(next);
                disp.setInterpolationDelay(0);
                disp.setInterpolationDuration(1);
                disp.setTransformation(spin(spin, size));
                for (LivingEntity le : Fx.nearby(next, hitR + 1.0, p)) {
                    double dx = le.getX() - next.getX(), dy = le.getY() + le.getHeight() / 2 - next.getY(), dz = le.getZ() - next.getZ();
                    double reach = hitR + le.getWidth() / 2 + 0.3;
                    if (dx * dx + dy * dy + dz * dz <= reach * reach && hit.add(le.getUniqueId())) Dmg.deal(le, p, dmg);
                }
                Fx.particle("SNOWFLAKE", next, 4, 0.2, 0.2, 0.2, 0.01);
            }

            private void end() {
                cancel();
                if (disp.isValid()) disp.remove();
                flying.remove(disp);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Sense flach hinlegen (um X kippen) und um die senkrechte Achse drehen. */
    private static org.bukkit.util.Transformation spin(float angle, float size) {
        org.joml.Quaternionf rot = new org.joml.Quaternionf().rotateY(angle).rotateX((float) (Math.PI / 2));
        return new org.bukkit.util.Transformation(new org.joml.Vector3f(), rot, new org.joml.Vector3f(size, size, size), new org.joml.Quaternionf());
    }

    /** Cyclone-Spin nach X Treffern in Folge. */
    @Override
    public void onHit(Player p, LivingEntity v, EntityDamageByEntityEvent e) {
        if (!enabled("cyclone_spin")) return;
        Combo c = combos.computeIfAbsent(p.getUniqueId(), k -> new Combo());
        long now = System.currentTimeMillis();
        if (now - c.last > (long) (num("cyclone_spin", "combo_window_seconds", 1.5) * 1000)) c.count = 0;
        c.count++;
        c.last = now;
        if (c.count < intv("cyclone_spin", "combo", 5)) return;
        c.count = 0;
        int spins = Math.max(1, intv("cyclone_spin", "spins", 1));
        for (int k = 0; k < spins; k++) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && !p.isDead()) spinOnce(p);
            }, 1L + k * 4L);
        }
    }

    private void spinOnce(Player p) {
        Location c = p.getLocation();
        double r = num("cyclone_spin", "radius", 3.5);
        double dmg = num("cyclone_spin", "damage", 4.0);
        Fx.ring("SWEEP_ATTACK", c, r * 0.8, 16, 1.0);
        Fx.ring("SNOWFLAKE", c, r, 24, 0.9);
        Fx.sound(c, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.7f);
        for (LivingEntity le : Fx.nearby(c, r, p)) Dmg.deal(le, p, dmg);
        p.sendActionBar(net.kyori.adventure.text.Component.text(msg(p, "used", title(p, "cyclone_spin", "Cyclone-Spin")), C));
    }

    @Override
    public void shutdown() {
        for (ItemDisplay d : flying) if (d.isValid()) d.remove();
        flying.clear();
    }
}
