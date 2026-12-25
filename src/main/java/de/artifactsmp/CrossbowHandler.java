package de.artifactsmp;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ChargedProjectiles;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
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
    private final Map<UUID, Integer> heat = new HashMap<>();
    private final Set<BlockDisplay> meteors = new HashSet<>();

    public CrossbowHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.DRAGONS_CROSSBOW);
        this.arrowKey = new NamespacedKey(plugin, "dragon_arrow");
    }

    /** Rechtsklick schiesst den Feuerpfeil, solange er bereit ist - sonst laedt die Armbrust ganz normal. */
    @Override
    public boolean blocksVanillaUse(Player p, Trigger t, ItemStack item) {
        if (!is(t, "feuerpfeil", Trigger.RIGHT_CLICK) || charged(item) || p.hasCooldown(item)) return false;
        Long last = lastShot.get(p.getUniqueId());           // doppeltes Klick-Event direkt nach dem Schuss
        return readyQuiet(p, "feuerpfeil") || (last != null && System.currentTimeMillis() - last < 400);
    }

    /** Geladene Armbrust schiesst zuerst ihren normalen Pfeil ab. */
    private static boolean charged(ItemStack item) {
        if (item == null || item.getType() != Material.CROSSBOW) return false;
        ChargedProjectiles c = item.getData(DataComponentTypes.CHARGED_PROJECTILES);
        return c != null && !c.projectiles().isEmpty();
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        if (is(t, "feuerpfeil", Trigger.RIGHT_CLICK)) {
            if (readyQuiet(p, "feuerpfeil") && !charged(item) && !p.hasCooldown(item)) fireArrow(p);
        } else if (is(t, "meteor", Trigger.SWAP_HANDS)) {
            meteor(p);
        }
    }

    // ------------------------------------------------------------------ Feuerpfeil

    /** Ueberhitzung: nach X Schuessen (normal + Feuerpfeil) ist die Armbrust Y Sekunden gesperrt. */
    private void addHeat(Player p, ItemStack bow) {
        if (!enabled("ueberhitzung") || bow == null || plugin.cooldowns().disabled(p)) return;
        int max = Math.max(1, intv("ueberhitzung", "shots", 5));
        int n = heat.merge(p.getUniqueId(), 1, Integer::sum);
        if (n >= max) {
            heat.remove(p.getUniqueId());
            int secs = Math.max(1, intv("ueberhitzung", "seconds", 10));
            Bukkit.getScheduler().runTask(plugin, () -> p.setCooldown(bow, secs * 20));
            p.sendActionBar(net.kyori.adventure.text.Component.text(msg(p, "overheated", secs), net.kyori.adventure.text.format.NamedTextColor.RED));
            Fx.sound(p.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 1f, 0.7f);
            Fx.sound(p.getLocation(), Sound.BLOCK_LAVA_EXTINGUISH, 0.8f, 1.2f);
            Fx.particle("LARGE_SMOKE", p.getEyeLocation().add(p.getLocation().getDirection().multiply(0.6)), 20, 0.2, 0.2, 0.2, 0.03);
        } else {
            p.sendActionBar(net.kyori.adventure.text.Component.text(msg(p, "heat_bar", n, max),
                    n >= max - 1 ? net.kyori.adventure.text.format.NamedTextColor.GOLD : net.kyori.adventure.text.format.NamedTextColor.YELLOW));
        }
    }

    private void fireArrow(Player p) {
        start(p, "feuerpfeil", 10);
        addHeat(p, p.getInventory().getItemInMainHand());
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
                Location at = pr.getLocation();
                Fx.particle("FLAME", at, big ? 4 : 1, 0.05, 0.05, 0.05, 0.01);
                if (big) Fx.particle("SMALL_FLAME", at, 2, 0.1, 0.1, 0.1, 0.01);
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
        addHeat((Player) e.getEntity(), e.getBow());
        Particles.now();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onArrowDamage(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Projectile pr) || !(e.getEntity() instanceof LivingEntity le)) return;
        Integer kind = pr.getPersistentDataContainer().get(arrowKey, PersistentDataType.INTEGER);
        if (kind == null || kind != NORMAL || !(pr.getShooter() instanceof Player p) || !Fx.valid(le, p)) return;
        Bukkit.getScheduler().runTask(plugin, () -> burn(le, p));
    }

    /** Tod: Hoellenfeuer sofort beenden (kein Weiterbrennen nach dem Respawn). */
    public void stopBurn(LivingEntity le) {
        BukkitTask t = burns.remove(le.getUniqueId());
        if (t != null) t.cancel();
        le.setVisualFire(false);
        le.setFireTicks(0);
        if (le instanceof Player && plugin.getConfig().getBoolean("debug.hoellenfeuer", true))
            plugin.getLogger().info("[Hoellenfeuer-Debug] " + le.getName() + " gestorben - Brennen beendet" + (t == null ? " (lief nicht mehr)" : ""));
    }

    /** Brennen, das Feuerresistenz ignoriert: eigener Schaden pro Sekunde + Feuer-Optik. */
    private void burn(LivingEntity le, Player source) {
        if (!enabled("hoellenfeuer") || !le.isValid()) return;
        int secs = Math.max(1, intv("hoellenfeuer", "seconds", 2));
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
                    le.setVisualFire(false);                 // auch bei Toten, sonst brennt der Spieler nach dem Respawn weiter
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

    /** Meteor wird aus der Armbrust abgefeuert, fliegt im leichten Bogen und explodiert beim Aufprall. */
    private void meteor(Player p) {
        if (!ready(p, "meteor", "Meteor")) return;
        start(p, "meteor", 90);
        used(p, "meteor", "Meteor", C);
        double speed = num("meteor", "speed", 1.6);
        double gravity = num("meteor", "gravity", 0.02);
        int maxTicks = (int) Math.ceil(num("meteor", "range", 40) / speed) + 10;
        Location eye = p.getEyeLocation();
        Vector vel = eye.getDirection().multiply(speed);
        Location pos = eye.clone().add(eye.getDirection().multiply(0.8)).add(Fx.flat(eye.getDirection()).crossProduct(new Vector(0, 1, 0)).multiply(0.3)).add(0, -0.25, 0);
        BlockDisplay bd = p.getWorld().spawn(pos, BlockDisplay.class, d -> {
            d.setBlock(Material.MAGMA_BLOCK.createBlockData());
            d.setPersistent(false);
            d.setTeleportDuration(1);
            d.setBrightness(new Display.Brightness(15, 15));
            d.setTransformation(meteorShape(0));
        });
        meteors.add(bd);
        Fx.sound(p.getLocation(), Sound.ITEM_CROSSBOW_SHOOT, 1.2f, 0.5f);
        Fx.sound(p.getLocation(), Sound.ENTITY_GHAST_SHOOT, 1.0f, 0.6f);
        p.setVelocity(p.getVelocity().add(eye.getDirection().multiply(-0.35)));   // Rueckstoss
        new BukkitRunnable() {
            int t = 0;
            final Location cur = pos.clone();
            final Vector v = vel.clone();

            @Override
            public void run() {
                if (!bd.isValid() || !p.isOnline() || t++ > maxTicks) {
                    finish(null);
                    return;
                }
                double len = v.length();
                RayTraceResult hit = cur.getWorld().rayTrace(cur, v.clone().normalize(), len, FluidCollisionMode.NEVER, true, 0.6,
                        e -> e instanceof LivingEntity le && e != p && Fx.valid(le, p));
                if (hit != null) {
                    finish(hit.getHitPosition().toLocation(cur.getWorld()));
                    return;
                }
                cur.add(v);
                v.setY(v.getY() - gravity);
                bd.teleport(cur);
                bd.setInterpolationDelay(0);
                bd.setInterpolationDuration(1);
                bd.setTransformation(meteorShape(t));
                Fx.particle("FLAME", cur, 10, 0.35, 0.35, 0.35, 0.03);
                Fx.particle("LARGE_SMOKE", cur, 3, 0.25, 0.25, 0.25, 0.01);
                if (t % 2 == 0) Fx.particle("LAVA", cur, 1, 0.2, 0.2, 0.2, 0);
                if (t % 4 == 0) Fx.sound(cur, Sound.ENTITY_BLAZE_BURN, 0.8f, 0.6f);
            }

            private void finish(Location at) {
                cancel();
                bd.remove();
                meteors.remove(bd);
                if (at == null) at = cur;        // Reichweite zu Ende: explodiert in der Luft
                if (p.isOnline()) impact(p, at);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private static Transformation meteorShape(int t) {
        return new Transformation(new Vector3f(-0.6f, -0.6f, -0.6f), new Quaternionf().rotateXYZ(t * 0.35f, t * 0.25f, 0f),
                new Vector3f(1.2f, 1.2f, 1.2f), new Quaternionf());
    }

    private void impact(Player p, Location c) {
        double r = num("meteor", "radius", 3.0);
        double dmg = num("meteor", "damage", 8.0);
        Fx.particle("EXPLOSION_EMITTER", c, 1, 0, 0, 0, 0);
        Fx.particle("EXPLOSION", c, 6, 1.2, 0.6, 1.2, 0);
        Fx.particle("FLAME", c.clone().add(0, 0.5, 0), 120, 1.6, 0.8, 1.6, 0.2);
        Fx.particle("LAVA", c, 30, 1.4, 0.4, 1.4, 0);
        Fx.particle("LARGE_SMOKE", c.clone().add(0, 1, 0), 40, 1.4, 1.0, 1.4, 0.05);
        Fx.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 1.6f, 0.7f);
        Fx.sound(c, Sound.ENTITY_BLAZE_SHOOT, 1.2f, 0.6f);
        for (LivingEntity le : Fx.nearby(c, r, p)) {
            Dmg.deal(le, p, dmg);
            burn(le, p);
            Vector away = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            le.setVelocity(away.normalize().multiply(num("meteor", "knockback", 0.8)).setY(0.45));
        }
        if (flag("meteor", "replace_blocks", true)) scorch(c, r);
    }

    /**
     * Krater: Bloecke im Radius werden fuer kurze Zeit (crater_seconds) zu Magma, Netherrack, Obsidian und etwas Lava,
     * dazu Feuer. Danach ist alles wie vorher. Kisten & Co., Goldbloecke und Strukturen bleiben unberuehrt.
     */
    private void scorch(Location c, double r) {
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        double lava = num("meteor", "lava_chance", 0.08);
        double fire = num("meteor", "fire_chance", 0.4);
        long ms = (long) (num("meteor", "crater_seconds", 30) * 1000);
        TempBlocks temp = plugin.tempBlocks();
        int ri = (int) Math.ceil(r);
        org.bukkit.World w = c.getWorld();
        int cx = c.getBlockX(), cy = c.getBlockY(), cz = c.getBlockZ();
        java.util.List<org.bukkit.block.Block> changed = new java.util.ArrayList<>();
        for (int x = -ri; x <= ri; x++) {
            for (int y = -ri; y <= ri; y++) {
                for (int z = -ri; z <= ri; z++) {
                    double d = Math.sqrt(x * x + y * y + z * z);
                    if (d > r + 0.3 || (d > r - 0.7 && rnd.nextDouble() < 0.5)) continue;   // ausgefranster Rand
                    org.bukkit.block.Block b = w.getBlockAt(cx + x, cy + y, cz + z);
                    Material m = b.getType();
                    if (m.isAir() || !m.isSolid() || m.getHardness() < 0 || b.getState() instanceof org.bukkit.block.TileState) continue;
                    if (m == Material.GOLD_BLOCK || plugin.inStructure(b)) continue;
                    double roll = rnd.nextDouble();
                    Material to;
                    if (roll < lava && d < r - 1 && b.getRelative(org.bukkit.block.BlockFace.UP).getType().isAir()) to = Material.LAVA;
                    else if (roll < 0.40) to = Material.NETHERRACK;
                    else if (roll < 0.72) to = Material.MAGMA_BLOCK;
                    else to = Material.OBSIDIAN;
                    temp.set(b, to, ms);
                    changed.add(b);
                }
            }
        }
        for (org.bukkit.block.Block b : changed) {
            org.bukkit.block.Block up = b.getRelative(org.bukkit.block.BlockFace.UP);
            if (b.getType() != Material.LAVA && up.getType().isAir() && rnd.nextDouble() < fire) temp.set(up, Material.FIRE, ms);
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
