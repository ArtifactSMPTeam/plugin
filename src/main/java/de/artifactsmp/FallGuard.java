package de.artifactsmp;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Kurzzeitig kein Fallschaden (Shadow Leap, Stun-Slam). */
public final class FallGuard {

    private final Map<UUID, Long> until = new HashMap<>();

    public void add(UUID id, long ms) {
        long now = System.currentTimeMillis();
        until.values().removeIf(end -> end <= now);
        until.put(id, now + ms);
    }

    public boolean active(UUID id) {
        Long u = until.get(id);
        if (u == null) return false;
        if (System.currentTimeMillis() > u) {
            until.remove(id);
            return false;
        }
        return true;
    }
}
