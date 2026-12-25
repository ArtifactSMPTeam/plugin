package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

import static java.lang.invoke.MethodType.methodType;

/** Schickt einem einzelnen Spieler ein fertiges Paket. Dafuer gibt es keine Bukkit-Schnittstelle, deshalb ueber die Klassen des Servers. */
final class Packets {

    private static final MethodHandle SEND;

    static {
        MethodHandle send = null;
        try {
            MethodHandles.Lookup l = MethodHandles.publicLookup();
            Class<?> player = Class.forName("net.minecraft.server.level.ServerPlayer"), line = Class.forName("net.minecraft.server.network.ServerGamePacketListenerImpl");
            MethodHandle handle = l.findVirtual(Class.forName(Bukkit.getServer().getClass().getPackageName() + ".entity.CraftPlayer"), "getHandle", methodType(player));
            MethodHandle connection = MethodHandles.filterReturnValue(handle, l.findGetter(player, "connection", line));
            send = MethodHandles.filterArguments(l.findVirtual(line, "send", methodType(void.class, Class.forName("net.minecraft.network.protocol.Packet"))), 0, connection)
                    .asType(methodType(void.class, Player.class, Object.class));
        } catch (ReflectiveOperationException | LinkageError e) {
            Bukkit.getLogger().info("[ArtifactSMP-plugin] Pakete lassen sich auf diesem Server nicht direkt senden: " + e);
        }
        SEND = send;
    }

    private Packets() {
    }

    static boolean ready() {
        return SEND != null;
    }

    static void send(Player p, Object packet) {
        try {
            SEND.invokeExact(p, packet);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
