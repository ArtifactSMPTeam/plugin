package de.artifactsmp;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Abklingzeiten pro Spieler und Faehigkeit. Admins koennen sie fuer alle oder einzelne Spieler abschalten. */
public final class Cooldowns {

    private final Map<UUID, Map<String, Long>> ends = new HashMap<>();
    private final Map<UUID, Map<String, Long>> totals = new HashMap<>();   // Gesamtdauer in ms (fuer die Bossbar)
    private final Set<UUID> bars = new HashSet<>();                       // Spieler mit Cooldown-Bossbars
    private final File file;
    private boolean offForAll;
    private final Set<UUID> offFor = new HashSet<>();

    public Cooldowns(File file) {
        this.file = file;
        if (file.isFile()) {
            YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
            offForAll = y.getBoolean("disabled_for_all", false);
            for (String u : y.getStringList("disabled_players")) {
                try {
                    offFor.add(UUID.fromString(u));
                } catch (IllegalArgumentException ignored) {
                }
            }
            for (String u : y.getStringList("bossbar_players")) {
                try {
                    bars.add(UUID.fromString(u));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("disabled_for_all", offForAll);
        List<String> l = new ArrayList<>();
        for (UUID u : offFor) l.add(u.toString());
        y.set("disabled_players", l);
        List<String> b = new ArrayList<>();
        for (UUID u : bars) b.add(u.toString());
        y.set("bossbar_players", b);
        try {
            file.getParentFile().mkdirs();
            y.save(file);
        } catch (Exception ignored) {
        }
    }

    /** true = dieser Spieler hat gerade keine Abklingzeiten. */
    public boolean disabled(Player p) {
        return offForAll || offFor.contains(p.getUniqueId());
    }

    public boolean disabledForAll() {
        return offForAll;
    }

    public Set<UUID> disabledPlayers() {
        return offFor;
    }

    public void setForAll(boolean off) {
        offForAll = off;
        if (off) ends.clear();
        save();
    }

    public void set(UUID id, boolean off) {
        if (off) {
            offFor.add(id);
            ends.remove(id);
        } else {
            offFor.remove(id);
        }
        save();
    }

    /** Bossbars an/aus fuer einen Spieler. Gibt den neuen Zustand zurueck. */
    public boolean toggleBars(UUID id) {
        boolean on = bars.add(id);
        if (!on) bars.remove(id);
        save();
        return on;
    }

    public boolean anyBars() {
        return !bars.isEmpty();
    }

    public boolean showsBars(UUID id) {
        return bars.contains(id);
    }

    /** Laufende Abklingzeiten: key -> {restMs, gesamtMs}. */
    public Map<String, long[]> active(Player p) {
        Map<String, long[]> out = new java.util.LinkedHashMap<>();
        Map<String, Long> m = ends.get(p.getUniqueId());
        if (m == null || disabled(p)) return out;
        long now = System.currentTimeMillis();
        Map<String, Long> t = totals.getOrDefault(p.getUniqueId(), Map.of());
        for (Map.Entry<String, Long> e : m.entrySet()) {
            long left = e.getValue() - now;
            if (left > 0) out.put(e.getKey(), new long[]{left, Math.max(left, t.getOrDefault(e.getKey(), left))});
        }
        return out;
    }

    public long remainingMs(Player p, String key) {
        if (disabled(p)) return 0;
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
        if (seconds <= 0 || disabled(p)) return;
        ends.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(key, System.currentTimeMillis() + seconds * 1000L);
        totals.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>()).put(key, seconds * 1000L);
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
