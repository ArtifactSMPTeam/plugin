package de.artifactsmp;

import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Abklingzeiten pro Spieler und Faehigkeit. */
public final class Cooldowns {

    private final Map<UUID, Map<String, Long>> ends = new HashMap<>();

    public long remainingMs(Player p, String key) {
        Map<String, Long> m = ends.get(p.getUniqueId());
        if (m == null) return 0;
        Long end = m.get(key);
        if (end == null) return 0;
        long left = end - System.currentTimeMillis();
        if (left <= 0) {
            m.remove(key);
            return 0;
        }
        return left;
    }

    public void start(Player p, String key, int seconds) {
        if (seconds <= 0) return;
        ends.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(key, System.currentTimeMillis() + seconds * 1000L);
    }

    public void clear(Player p) {
        ends.remove(p.getUniqueId());
    }

    /** Alle laufenden Abklingzeiten verkuerzen. */
    public void reduceAll(Player p, long ms) {
        Map<String, Long> m = ends.get(p.getUniqueId());
        if (m != null) m.replaceAll((k, v) -> v - ms);
    }
}
