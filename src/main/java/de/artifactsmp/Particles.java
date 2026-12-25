package de.artifactsmp;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import com.destroystokyo.paper.event.server.ServerTickStartEvent;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;

import static java.lang.invoke.MethodType.methodType;

/**
 * Sammelt die Partikel und schickt sie jedem Spieler als ein Buendel. Die Effekte bestehen aus hunderten einzelnen Staubpunkten -
 * einzeln verschickt waere jeder davon eine eigene Sendung an jeden Spieler in der Naehe.
 * Aussehen, Anzahl und Reichweite (32 Bloecke) sind genau wie bei World.spawnParticle.
 * Gesendet wird praktisch sofort: nach einem Klick oder Treffer direkt danach ({@link #now}), sonst sobald die Aufgaben dieses Ticks durch
 * sind, spaetestens am Ende des Ticks.
 */
final class Particles implements Listener {

    private static final double RANGE = 32 * 32;
    private static final int BUNDLE_MAX = 4000;        // der Client nimmt hoechstens 4096 Pakete in einem Buendel an

    /** Ein Partikel mit allen Angaben. options = fertige Angaben fuer den Server, null = nur ueber die Bukkit-Schnittstelle */
    record Kind(Particle particle, Particle.DustOptions data, Object options) {
    }

    private static final Kind UNKNOWN = new Kind(null, null, null);
    private static final Map<String, Kind> NAMED = new HashMap<>();
    private static final Map<Long, Kind> DUST = new HashMap<>();

    /** Partikel, die nah beieinander liegen: Grenzen der Wolke, damit nicht fuer jeden Punkt jeder Spieler geprueft werden muss */
    private static final class Cloud {
        final World world;
        final List<Object> packets = new ArrayList<>();
        double[] at = new double[192];
        double x0, y0, z0, x1, y1, z1;
        List<Object> ready;

        Cloud(World world, double x, double y, double z) {
            this.world = world;
            x0 = x1 = x;
            y0 = y1 = y;
            z0 = z1 = z;
        }

        boolean near(World w, double x, double y, double z) {
            return w == world && x > x0 - 8 && x < x1 + 8 && y > y0 - 8 && y < y1 + 8 && z > z0 - 8 && z < z1 + 8;
        }

        void add(Object packet, double x, double y, double z) {
            int i = packets.size() * 3;
            if (i == at.length) at = java.util.Arrays.copyOf(at, i * 2);
            at[i] = x;
            at[i + 1] = y;
            at[i + 2] = z;
            packets.add(packet);
            x0 = Math.min(x0, x);
            y0 = Math.min(y0, y);
            z0 = Math.min(z0, z);
            x1 = Math.max(x1, x);
            y1 = Math.max(y1, y);
            z1 = Math.max(z1, z);
        }
    }

    private static final Location AT = new Location(null, 0, 0, 0);
    private static List<Cloud> clouds = new ArrayList<>();
    private static final Map<Player, List<Object>> single = new HashMap<>();
    private static ArtifactSMP plugin;
    private static boolean collecting, planned, inTick;
    private static int open;

    // ------------------------------------------------------------------ Klassen des Servers (gibt es sie nicht, wird einzeln gesendet)

    private static final MethodHandle OPTIONS, PACKET, BUNDLE;

    static {
        MethodHandle o = null, p = null, b = null;
        try {
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            Class<?> options = Class.forName("net.minecraft.core.particles.ParticleOptions");
            o = l.findStatic(Class.forName(Bukkit.getServer().getClass().getPackageName() + ".CraftParticle"), "createParticleParam",
                    methodType(options, Particle.class, Object.class)).asType(methodType(Object.class, Particle.class, Object.class));
            p = l.findConstructor(Class.forName("net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket"),
                    methodType(void.class, options, boolean.class, boolean.class, double.class, double.class, double.class,
                            float.class, float.class, float.class, float.class, int.class))
                    .asType(methodType(Object.class, Object.class, boolean.class, boolean.class, double.class, double.class, double.class,
                            float.class, float.class, float.class, float.class, int.class));
            b = l.findConstructor(Class.forName("net.minecraft.network.protocol.game.ClientboundBundlePacket"), methodType(void.class, Iterable.class))
                    .asType(methodType(Object.class, Iterable.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            o = null;
            Bukkit.getLogger().info("[ArtifactSMP-plugin] Partikel werden auf diesem Server einzeln gesendet: " + e);
        }
        OPTIONS = o;
        PACKET = p;
        BUNDLE = b;
    }

    void start(ArtifactSMP owner) {
        plugin = owner;
        collecting = OPTIONS != null && Packets.ready();
        if (collecting) owner.getServer().getPluginManager().registerEvents(this, owner);
    }

    static void stop() {
        send();
        collecting = false;
    }

    @EventHandler
    public void onTickStart(ServerTickStartEvent e) {
        inTick = true;
    }

    /** fuer alles, was nach den Aufgaben noch dazukam (z. B. Treffer durch Pfeile und Mobs) */
    @EventHandler
    public void onTickEnd(ServerTickEndEvent e) {
        send();
        inTick = false;
    }

    /** Fuehrt aus, was ein Spieler gerade ausgeloest hat, und schickt alle Partikel dazu gleich danach zusammen los. */
    static void together(Runnable action) {
        open++;
        try {
            action.run();
        } finally {
            open--;
            now();
        }
    }

    /** Klicks und Treffer verarbeitet der Server auch zwischen zwei Ticks - die Partikel dazu sollen nicht bis zum naechsten warten. */
    static void now() {
        if (open == 0 && !inTick) send();
    }

    // ------------------------------------------------------------------ Partikel-Arten

    private static Kind kind(Particle p, Particle.DustOptions data) {
        Object options = null;
        if (OPTIONS != null) try {
            options = (Object) OPTIONS.invokeExact(p, (Object) data);
        } catch (Throwable e) {
            return UNKNOWN;                            // braucht Zusatzdaten - dann einfach weglassen
        }
        return new Kind(p, data, options);
    }

    static Kind named(String name) {
        Kind k = NAMED.get(name);
        if (k == null) {
            try {
                Particle p = Particle.valueOf(name);
                k = p.getDataType() == Void.class ? kind(p, null) : UNKNOWN;
            } catch (IllegalArgumentException e) {
                k = UNKNOWN;                           // gibt es in dieser Minecraft-Version nicht
            }
            NAMED.put(name, k);
        }
        return k;
    }

    static Kind dust(int rgb, float size) {
        long key = (long) rgb << 32 | Float.floatToIntBits(size);
        Kind k = DUST.get(key);
        if (k == null) {
            if (DUST.size() > 2000) DUST.clear();
            DUST.put(key, k = kind(Particle.DUST, new Particle.DustOptions(Color.fromRGB(rgb), size)));
        }
        return k;
    }

    // ------------------------------------------------------------------ sammeln und senden

    static void add(World w, Kind k, double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
        if (w == null || k.particle == null) return;
        if (!collecting || k.options == null) {
            w.spawnParticle(k.particle, x, y, z, count, dx, dy, dz, speed, k.data);
            return;
        }
        Object packet = packet(k, x, y, z, count, dx, dy, dz, speed);
        for (int i = clouds.size() - 1; i >= 0; i--) {
            if (!clouds.get(i).near(w, x, y, z)) continue;
            clouds.get(i).add(packet, x, y, z);
            return;
        }
        Cloud c = new Cloud(w, x, y, z);
        c.add(packet, x, y, z);
        clouds.add(c);
    }

    /** nur fuer einen Spieler sichtbar */
    static void addFor(Player viewer, Kind k, double x, double y, double z, int count, double spread) {
        if (k.particle == null) return;
        if (!collecting || k.options == null) viewer.spawnParticle(k.particle, x, y, z, count, spread, spread, spread, 0, k.data);
        else single.computeIfAbsent(viewer, v -> new ArrayList<>()).add(packet(k, x, y, z, count, spread, spread, spread, 0));
    }

    private static Object packet(Kind k, double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
        if (!planned && plugin.isEnabled()) {          // laeuft nach allen Aufgaben, die in diesem Tick schon anstehen
            planned = true;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                planned = false;
                send();
            });
        }
        try {
            return (Object) PACKET.invokeExact(k.options, false, false, x, y, z, (float) dx, (float) dy, (float) dz, (float) speed, count);
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Object> bundles(List<Object> packets) {
        if (packets.size() == 1) return packets;
        List<Object> out = new ArrayList<>(1);
        for (int i = 0; i < packets.size(); i += BUNDLE_MAX) {
            try {
                out.add((Object) BUNDLE.invokeExact((Iterable<?>) packets.subList(i, Math.min(packets.size(), i + BUNDLE_MAX))));
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        }
        return out;
    }

    private static double sq(double d) {
        return d * d;
    }

    private static void send() {
        if (clouds.isEmpty() && single.isEmpty()) return;
        List<Cloud> all = clouds;
        clouds = new ArrayList<>();
        try {
            for (Cloud c : all) for (Player p : c.world.getPlayers()) send(c, p);
            single.forEach((p, packets) -> {
                if (p.isOnline()) for (Object o : bundles(packets)) Packets.send(p, o);
            });
        } catch (RuntimeException e) {
            collecting = false;                        // ab jetzt wieder einzeln ueber die Bukkit-Schnittstelle
            Bukkit.getLogger().log(Level.WARNING, "[ArtifactSMP-plugin] Partikel-Buendel nicht moeglich, sende wieder einzeln", e);
        } finally {
            single.clear();
        }
    }

    private static void send(Cloud c, Player p) {
        p.getLocation(AT);
        double x = AT.getBlockX() + 0.5, y = AT.getBlockY() + 0.5, z = AT.getBlockZ() + 0.5;       // so misst auch der Server
        if (sq(Math.max(0, Math.max(c.x0 - x, x - c.x1))) + sq(Math.max(0, Math.max(c.y0 - y, y - c.y1))) + sq(Math.max(0, Math.max(c.z0 - z, z - c.z1))) >= RANGE) return;
        double far = sq(Math.max(x - c.x0, c.x1 - x)) + sq(Math.max(y - c.y0, c.y1 - y)) + sq(Math.max(z - c.z0, c.z1 - z));
        List<Object> out;
        if (far < RANGE) {
            if (c.ready == null) c.ready = bundles(c.packets);
            out = c.ready;
        } else {                                                                                    // am Rand der Reichweite: nur, was wirklich nah genug ist
            List<Object> some = new ArrayList<>();
            for (int i = 0, k = 0; i < c.packets.size(); i++, k += 3)
                if (sq(c.at[k] - x) + sq(c.at[k + 1] - y) + sq(c.at[k + 2] - z) < RANGE) some.add(c.packets.get(i));
            if (some.isEmpty()) return;
            out = bundles(some);
        }
        for (Object o : out) Packets.send(p, o);
    }
}
