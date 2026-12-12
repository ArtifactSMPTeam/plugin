package de.artifactsmp;

import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Poseidons Dreizack: Flutwelle (Rechtsklick), Sturmflut-Riptide (F), Gezeitengriff (Treffer verlangsamen), Meeresgunst (passiv im Wasser). */
public final class TridentHandler extends BaseHandler implements Listener {

    private static final TextColor C = TextColor.color(0x3FB6E8);
    private final Set<BlockDisplay> displays = new HashSet<>();

    public TridentHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.POSEIDONS_TRIDENT);
    }

    /** Rechtsklick schickt die Welle, solange sie bereit ist - sonst wird ganz normal geworfen (Loyalty). */
    @Override
    public boolean blocksVanillaUse(Player p, Trigger t, ItemStack item) {
        return is(t, "flutwelle", Trigger.RIGHT_CLICK) && readyQuiet(p, "flutwelle") && !underwaterMode(p);
    }

    /** Im Wasser ist Rechtsklick normales Riptide (Gezeitenwechsel) statt Flutwelle. */
    private boolean underwaterMode(Player p) {
        return enabled("gezeitenwechsel") && p.isInWater();
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        if (is(t, "flutwelle", Trigger.RIGHT_CLICK)) {
            if (readyQuiet(p, "flutwelle") && !underwaterMode(p)) wave(p);
        } else if (is(t, "mahlstrom", Trigger.SWAP_HANDS)) {
            maelstrom(p);
        }
    }

    // ------------------------------------------------------------------ Meeresgunst (passiv)

    private org.bukkit.NamespacedKey modeKey() {
        return new org.bukkit.NamespacedKey(plugin, "trident_mode");
    }

    /** Gezeitenwechsel: im Riptide-Modus wird Loyalty durch Riptide ersetzt. */
    @Override
    public java.util.Map<String, Integer> enchantments(org.bukkit.persistence.PersistentDataContainer pdc, java.util.Map<String, Integer> fromConfig) {
        if (!"riptide".equals(pdc.get(modeKey(), org.bukkit.persistence.PersistentDataType.STRING))) return fromConfig;
        java.util.Map<String, Integer> m = new java.util.LinkedHashMap<>(fromConfig);
        m.remove("loyalty");
        m.put("riptide", Math.max(1, intv("gezeitenwechsel", "riptide_level", 4)));
        return m;
    }

    /** Dreizack in der Haupthand passend zum Wasser umbauen (Loyalty an Land, Riptide im Wasser). */
    private void updateMode(Player p, ItemStack it) {
        boolean wantRiptide = underwaterMode(p);
        org.bukkit.inventory.meta.ItemMeta meta = it.getItemMeta();
        boolean isRiptide = "riptide".equals(meta.getPersistentDataContainer().get(modeKey(), org.bukkit.persistence.PersistentDataType.STRING));
        if (wantRiptide == isRiptide || p.isHandRaised()) return;   // nicht waehrend man auflaedt
        meta.getPersistentDataContainer().set(modeKey(), org.bukkit.persistence.PersistentDataType.STRING, wantRiptide ? "riptide" : "loyalty");
        it.setItemMeta(meta);
        p.getInventory().setItemInMainHand(plugin.items().rebuild(it, plugin.items().langOf(it)));
        Fx.particle("BUBBLE_POP", p.getLocation().add(0, 1, 0), 15, 0.4, 0.5, 0.4, 0.05);
        Fx.sound(p.getLocation(), wantRiptide ? Sound.ITEM_TRIDENT_RIPTIDE_1 : Sound.ITEM_TRIDENT_RETURN, 0.6f, 1.3f);
    }

    @Override
    public void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            ItemStack hand = p.getInventory().getItemInMainHand();
            if (plugin.items().identify(hand) != type) continue;
            updateMode(p, hand);
            if (!enabled("meeresgunst")) continue;
            if (!p.isInWater() && !(flag("meeresgunst", "rain_counts", false) && p.isInRain())) continue;
            p.addPotionEffect(new PotionEffect(PotionEffectType.CONDUIT_POWER, 60, 0, true, false, true));
            if (flag("meeresgunst", "dolphins_grace", false)) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 60, 0, true, false, true));
            }
        }
    }


    // ------------------------------------------------------------------ Gezeitengriff: Treffer verlangsamen

    private void slow(LivingEntity le) {
        if (!enabled("gezeitengriff")) return;
        le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, (int) (num("gezeitengriff", "seconds", 2.0) * 20),
                Math.max(0, intv("gezeitengriff", "level", 2) - 1), false, true, true));
        Fx.particle("SPLASH", le.getLocation().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.1);
        Fx.particle("BUBBLE_POP", le.getLocation().add(0, 1, 0), 10, 0.3, 0.5, 0.3, 0.02);
    }

    @Override
    public void onHit(Player p, LivingEntity victim, EntityDamageByEntityEvent e) {
        slow(victim);
    }

    /** Geworfener Dreizack trifft. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onThrownHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Trident tr) || !(e.getEntity() instanceof LivingEntity le)) return;
        if (!(tr.getShooter() instanceof Player p) || plugin.items().identify(tr.getItemStack()) != type) return;
        if (Fx.valid(le, p)) slow(le);
    }

    // ------------------------------------------------------------------ Flutwelle

    private void wave(Player p) {
        start(p, "flutwelle", 60);
        used(p, "flutwelle", "Tidal Wave", C);
        double speed = num("flutwelle", "speed", 0.8);
        double range = num("flutwelle", "range", 16);
        double width = num("flutwelle", "width", 5);
        double damage = num("flutwelle", "damage", 6.0);
        double push = num("flutwelle", "knockback", 1.3);
        int slowTicks = (int) (num("flutwelle", "slow_seconds", 3.0) * 20);
        Vector dir = Fx.flat(p.getLocation().getDirection()).normalize();
        Vector side = new Vector(-dir.getZ(), 0, dir.getX());
        float yaw = p.getLocation().getYaw();
        Location origin = p.getLocation().add(dir.clone().multiply(1.2));
        origin.setYaw(yaw);
        origin.setPitch(0);

        // Wellenkoerper: Saeulen aus Glas (blau/hellblau), oben eine nach vorn kippende Schaumkrone
        int cols = Math.max(3, (int) Math.round(width));
        List<BlockDisplay> parts = new ArrayList<>();
        List<Double> offsets = new ArrayList<>();
        for (int i = 0; i < cols; i++) {
            double off = (i - (cols - 1) / 2.0);
            double edge = Math.abs(off) / Math.max(1, (cols - 1) / 2.0);
            float h = (float) (2.6 - 1.1 * edge * edge);
            parts.add(spawnPart(origin, off, side, Material.BLUE_STAINED_GLASS,
                    new Transformation(new Vector3f(-0.5f, 0f, -0.35f), new Quaternionf(), new Vector3f(1.02f, h * 0.65f, 0.7f), new Quaternionf())));
            offsets.add(off);
            parts.add(spawnPart(origin, off, side, Material.LIGHT_BLUE_STAINED_GLASS,
                    new Transformation(new Vector3f(-0.5f, h * 0.6f, -0.3f), new Quaternionf().rotateX(0.35f), new Vector3f(1.02f, h * 0.45f, 0.6f), new Quaternionf())));
            offsets.add(off);
            parts.add(spawnPart(origin, off, side, Material.WHITE_STAINED_GLASS,
                    new Transformation(new Vector3f(-0.5f, h * 0.95f, 0.0f), new Quaternionf().rotateX(0.9f), new Vector3f(1.02f, 0.25f, 0.55f), new Quaternionf())));
            offsets.add(off);
        }
        Fx.sound(origin, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 1.4f, 0.6f);
        Fx.sound(origin, Sound.ITEM_TRIDENT_RIPTIDE_3, 1.0f, 0.7f);
        Fx.sound(origin, Sound.WEATHER_RAIN, 1.5f, 0.6f);

        Set<UUID> hit = new HashSet<>();
        int maxTicks = (int) Math.ceil(range / speed);
        new BukkitRunnable() {
            int t = 0;
            final Location cur = origin.clone();

            @Override
            public void run() {
                if (t++ >= maxTicks || !p.isOnline()) {
                    end();
                    return;
                }
                Location next = cur.clone().add(dir.clone().multiply(speed));
                // Gelaende folgen: eine Stufe hoch oder runter, an Waenden bricht die Welle
                Block feet = next.getBlock();
                if (feet.getType().isSolid()) {
                    if (feet.getRelative(0, 1, 0).getType().isSolid() || feet.getRelative(0, 2, 0).getType().isSolid()) {
                        end();
                        return;
                    }
                    next.add(0, 1, 0);
                } else if (!feet.getRelative(0, -1, 0).getType().isSolid() && !feet.getRelative(0, -1, 0).isLiquid()) {
                    next.add(0, -1, 0);
                }
                cur.setX(next.getX());
                cur.setY(next.getY());
                cur.setZ(next.getZ());
                for (int i = 0; i < parts.size(); i++) {
                    BlockDisplay d = parts.get(i);
                    if (!d.isValid()) continue;
                    Location l = cur.clone().add(side.clone().multiply(offsets.get(i)));
                    l.setYaw(yaw);
                    d.teleport(l);
                }
                // Gischt und Tropfen
                for (int i = 0; i < cols; i++) {
                    Location l = cur.clone().add(side.clone().multiply(i - (cols - 1) / 2.0));
                    Fx.particle("SPLASH", l.clone().add(0, 0.3, 0), 6, 0.4, 0.2, 0.4, 0.2);
                    Fx.particle("FALLING_WATER", l.clone().add(0, 2.2, 0), 2, 0.4, 0.2, 0.3, 0);
                    if (t % 2 == 0) Fx.particle("BUBBLE_POP", l.clone().add(0, 1.2, 0), 3, 0.4, 0.6, 0.3, 0.05);
                }
                if (t % 4 == 0) Fx.sound(cur, Sound.ENTITY_GENERIC_SPLASH, 0.9f, 0.8f);
                // Treffer
                for (LivingEntity le : Fx.nearby(cur.clone().add(0, 1, 0), width / 2 + 1.5, p)) {
                    if (hit.contains(le.getUniqueId())) continue;
                    Vector rel = le.getLocation().toVector().subtract(cur.toVector());
                    double along = rel.dot(dir), lateral = Math.abs(rel.dot(side)), dy = rel.getY();
                    if (Math.abs(along) > 1.3 || lateral > width / 2 + 0.6 || dy < -1 || dy > 3) continue;
                    hit.add(le.getUniqueId());
                    Dmg.deal(le, p, damage);
                    le.setVelocity(dir.clone().multiply(push).setY(0.45));
                    le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, 1, false, true, true));
                    le.setFireTicks(0);
                    Fx.particle("SPLASH", le.getLocation().add(0, 1, 0), 40, 0.4, 0.6, 0.4, 0.3);
                }
            }

            private void end() {
                cancel();
                for (BlockDisplay d : parts) {
                    if (d.isValid()) {
                        Fx.particle("SPLASH", d.getLocation().add(0, 1, 0), 25, 0.4, 0.8, 0.4, 0.3);
                        d.remove();
                    }
                    displays.remove(d);
                }
                Fx.sound(cur, Sound.ENTITY_PLAYER_SPLASH, 1.2f, 0.8f);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private BlockDisplay spawnPart(Location origin, double off, Vector side, Material m, Transformation tr) {
        Location l = origin.clone().add(side.clone().multiply(off));
        BlockDisplay d = origin.getWorld().spawn(l, BlockDisplay.class, b -> {
            b.setBlock(m.createBlockData());
            b.setPersistent(false);
            b.setTeleportDuration(1);
            b.setBrightness(new Display.Brightness(15, 15));
            b.setTransformation(tr);
        });
        displays.add(d);
        return d;
    }

    // ------------------------------------------------------------------ Sturmflut (Riptide ueberall)

    /** Mahlstrom: Strudel am Zielort, zieht Gegner in die Mitte, Schaden pro Sekunde, am Ende Wasserfontaene. */
    private void maelstrom(Player p) {
        if (!ready(p, "mahlstrom", "Maelstrom")) return;
        double range = num("mahlstrom", "range", 20);
        Location c;
        LivingEntity aimed = Fx.target(p, range, 1.0);
        if (aimed != null) {
            c = aimed.getLocation();
        } else {
            org.bukkit.util.RayTraceResult r = p.getWorld().rayTraceBlocks(p.getEyeLocation(), p.getEyeLocation().getDirection(), range);
            c = r != null ? r.getHitPosition().toLocation(p.getWorld())
                    : p.getLocation().add(Fx.flat(p.getLocation().getDirection()).multiply(8));
        }
        final Location center = c.clone();
        start(p, "mahlstrom", 45);
        used(p, "mahlstrom", "Maelstrom", C);
        double radius = num("mahlstrom", "radius", 4.5);
        int ticks = (int) (num("mahlstrom", "seconds", 4) * 20);
        double dps = num("mahlstrom", "damage_per_second", 2.0);
        double burst = num("mahlstrom", "final_damage", 4.0);
        double pull = num("mahlstrom", "pull", 0.14);
        Fx.sound(center, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 1.5f, 0.5f);
        Fx.sound(center, Sound.BLOCK_BUBBLE_COLUMN_WHIRLPOOL_INSIDE, 1.5f, 0.8f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || t++ >= ticks) {
                    cancel();
                    finish();
                    return;
                }
                // Strudel: drei Spiralarme, die sich nach innen drehen
                for (int arm = 0; arm < 3; arm++) {
                    for (int k = 0; k < 6; k++) {
                        double rr = radius * (1 - k / 6.0) + 0.3;
                        double ang = t * 0.35 + arm * 2.094 + k * 0.5;
                        Location pt = center.clone().add(Math.cos(ang) * rr, 0.15 + k * 0.12, Math.sin(ang) * rr);
                        Fx.particle(k % 2 == 0 ? "SPLASH" : "BUBBLE_POP", pt, 2, 0.05, 0.05, 0.05, 0.02);
                    }
                }
                if (t % 3 == 0) Fx.particle("FALLING_WATER", center.clone().add(0, 0.5, 0), 8, radius * 0.5, 0.3, radius * 0.5, 0);
                if (t % 10 == 0) Fx.sound(center, Sound.BLOCK_BUBBLE_COLUMN_WHIRLPOOL_AMBIENT, 1.2f, 0.7f);
                for (LivingEntity le : Fx.nearby(center, radius, p)) {
                    Vector to = center.toVector().subtract(le.getLocation().toVector()).setY(0);
                    if (to.lengthSquared() > 0.04) {
                        Vector side = new Vector(-to.getZ(), 0, to.getX()).normalize().multiply(0.08);   // mitdrehen
                        le.setVelocity(le.getVelocity().multiply(0.6).add(to.normalize().multiply(pull)).add(side).setY(-0.05));
                    }
                    if (t % 20 == 0) {
                        Dmg.deal(le, p, dps);
                        le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 1, false, true, true));
                    }
                }
            }

            private void finish() {
                Fx.particle("SPLASH", center.clone().add(0, 0.5, 0), 120, 0.6, 1.5, 0.6, 0.4);
                Fx.particle("BUBBLE_COLUMN_UP", center.clone().add(0, 0.5, 0), 60, 0.4, 1.2, 0.4, 0.2);
                Fx.sound(center, Sound.ENTITY_GENERIC_SPLASH, 1.5f, 0.6f);
                Fx.sound(center, Sound.ITEM_TRIDENT_RIPTIDE_3, 1.2f, 0.8f);
                if (!p.isOnline()) return;
                for (LivingEntity le : Fx.nearby(center, radius * 0.7, p)) {
                    Dmg.deal(le, p, burst);
                    le.setVelocity(new Vector(0, 0.9, 0));
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    @Override
    public void shutdown() {
        for (BlockDisplay d : displays) if (d.isValid()) d.remove();
        displays.clear();
    }
}
