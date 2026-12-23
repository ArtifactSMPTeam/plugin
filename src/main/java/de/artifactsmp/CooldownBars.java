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
    private final Map<UUID, Map<String, BossBar>> shown = new HashMap<>();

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

    private Component title(Player p, String key, long leftMs) {
        int i = key.indexOf(':');
        WeaponType t = i > 0 ? WeaponType.byId(key.substring(0, i)) : null;
        String ability = i > 0 ? key.substring(i + 1) : key;
        String name = ability;
        if (t != null && plugin.config(t) != null) name = plugin.config(t).abilityName(ability, plugin.languages().of(p), ability);
        long s = (leftMs + 999) / 1000;
        String time = s >= 60 ? (s / 60) + ":" + String.format("%02d", s % 60) : s + "s";
        return Component.text(name, NamedTextColor.WHITE).append(Component.text("  " + time, NamedTextColor.GRAY));
    }

    /** Alle paar Ticks aufrufen. */
    void tick() {
        if (shown.isEmpty() && !plugin.cooldowns().anyBars()) return;       // niemand hat die Leisten eingeschaltet
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            boolean on = plugin.cooldowns().showsBars(p.getUniqueId());
            if (!on && !shown.containsKey(p.getUniqueId())) continue;
            Map<String, BossBar> mine = shown.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
            Map<String, long[]> act = on ? plugin.cooldowns().active(p) : Map.of();
            for (Iterator<Map.Entry<String, BossBar>> it = mine.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, BossBar> e = it.next();
                if (!act.containsKey(e.getKey())) {
                    p.hideBossBar(e.getValue());
                    it.remove();
                }
            }
            for (Map.Entry<String, long[]> e : act.entrySet()) {
                long[] v = e.getValue();
                float prog = Math.max(0f, Math.min(1f, (float) v[0] / v[1]));
                BossBar bar = mine.get(e.getKey());
                Component title = title(p, e.getKey(), v[0]);
                if (bar == null) {
                    int i = e.getKey().indexOf(':');
                    bar = BossBar.bossBar(title, prog, color(i > 0 ? WeaponType.byId(e.getKey().substring(0, i)) : null), BossBar.Overlay.PROGRESS);
                    mine.put(e.getKey(), bar);
                    p.showBossBar(bar);
                } else {
                    bar.name(title);
                    bar.progress(prog);
                }
            }
        }
        shown.entrySet().removeIf(en -> plugin.getServer().getPlayer(en.getKey()) == null || en.getValue().isEmpty() && !plugin.cooldowns().showsBars(en.getKey()));
    }

    void hideAll() {
        for (Map.Entry<UUID, Map<String, BossBar>> e : shown.entrySet()) {
            Player p = plugin.getServer().getPlayer(e.getKey());
            if (p != null) e.getValue().values().forEach(p::hideBossBar);
        }
        shown.clear();
    }
}
