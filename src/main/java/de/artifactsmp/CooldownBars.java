package de.artifactsmp;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Zeigt Spielern (per /a cooldown show) fuer jede laufende Abklingzeit eine Bossbar. */
final class CooldownBars {

    private final ArtifactSMP plugin;
    private final Map<UUID, Map<String, Shown>> shown = new HashMap<>();

    CooldownBars(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    private static BossBar.Color color(WeaponType t) {
        if (t == null) return BossBar.Color.WHITE;
        return switch (t) {
            case BLUTMOND_KATANA -> BossBar.Color.RED;
            case DRAGONS_CROSSBOW, DONNERHAMMER -> BossBar.Color.YELLOW;
            case SHADOW_BLADE -> BossBar.Color.PURPLE;
            case POSEIDONS_TRIDENT, FROST_SCYTHE -> BossBar.Color.BLUE;
            case CHRONOS_ZEPTER -> BossBar.Color.PINK;
            default -> BossBar.Color.WHITE;
        };
    }

    /** seconds = Restzeit, die gerade auf der Leiste steht */
    private static final class Shown {
        final BossBar bar;
        long seconds;

        Shown(BossBar bar, long seconds) {
            this.bar = bar;
            this.seconds = seconds;
        }
    }

    private Component title(Player p, String key, long s) {
        int i = key.indexOf(':');
        WeaponType t = i > 0 ? WeaponType.byId(key.substring(0, i)) : null;
        String ability = i > 0 ? key.substring(i + 1) : key;
        String name = ability;
        if (t != null && plugin.config(t) != null) name = plugin.config(t).abilityName(ability, plugin.languages().of(p), ability);
        String time = s >= 60 ? (s / 60) + ":" + String.format("%02d", s % 60) : s + "s";
        return Component.text(name, NamedTextColor.WHITE).append(Component.text("  " + time, NamedTextColor.GRAY));
    }

    /** Alle paar Ticks aufrufen. */
    void tick() {
        if (shown.isEmpty() && !plugin.cooldowns().anyBars()) return;       // niemand hat die Leisten eingeschaltet
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            boolean on = plugin.cooldowns().showsBars(p.getUniqueId());
            if (!on && !shown.containsKey(p.getUniqueId())) continue;
            Map<String, Shown> mine = shown.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
            Map<String, long[]> act = on ? plugin.cooldowns().active(p) : Map.of();
            for (Iterator<Map.Entry<String, Shown>> it = mine.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Shown> e = it.next();
                if (!act.containsKey(e.getKey())) {
                    p.hideBossBar(e.getValue().bar);
                    it.remove();
                }
            }
            for (Map.Entry<String, long[]> e : act.entrySet()) {
                long[] v = e.getValue();
                float prog = Math.max(0f, Math.min(1f, (float) v[0] / v[1]));
                long seconds = (v[0] + 999) / 1000;
                Shown now = mine.get(e.getKey());
                if (now == null) {
                    int i = e.getKey().indexOf(':');
                    now = new Shown(BossBar.bossBar(title(p, e.getKey(), seconds), prog, color(i > 0 ? WeaponType.byId(e.getKey().substring(0, i)) : null),
                            BossBar.Overlay.PROGRESS), seconds);
                    mine.put(e.getKey(), now);
                    p.showBossBar(now.bar);
                } else {
                    if (now.seconds != seconds) now.bar.name(title(p, e.getKey(), now.seconds = seconds));
                    now.bar.progress(prog);
                }
            }
        }
        shown.entrySet().removeIf(en -> plugin.getServer().getPlayer(en.getKey()) == null || en.getValue().isEmpty() && !plugin.cooldowns().showsBars(en.getKey()));
    }

    void hideAll() {
        for (Map.Entry<UUID, Map<String, Shown>> e : shown.entrySet()) {
            Player p = plugin.getServer().getPlayer(e.getKey());
            if (p != null) for (Shown s : e.getValue().values()) p.hideBossBar(s.bar);
        }
        shown.clear();
    }
}
