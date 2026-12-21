package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;

/** Gemeinsame Helfer: Werte aus der Waffen-Config, Abklingzeiten, Meldungen. */
abstract class BaseHandler implements WeaponHandler {

    protected final ArtifactSMP plugin;
    protected final WeaponType type;

    protected BaseHandler(ArtifactSMP plugin, WeaponType type) {
        this.plugin = plugin;
        this.type = type;
    }

    @Override
    public WeaponType type() {
        return type;
    }

    protected WeaponConfig cfg() { return plugin.config(type); }
    protected double num(String a, String k, double def) { return cfg().num(a, k, def); }
    protected int intv(String a, String k, int def) { return cfg().integer(a, k, def); }
    protected boolean flag(String a, String k, boolean def) { return cfg().flag(a, k, def); }
    protected boolean enabled(String a) { return cfg().flag(a, "enabled", true); }
    protected Lang lang(Player p) { return plugin.languages().of(p); }
    protected String title(Player p, String a, String def) { return cfg().abilityName(a, lang(p), def); }
    protected String msg(Player p, String key, Object... args) { return Messages.t(lang(p), key, args); }

    /** Passt die gedrueckte Taste zur Faehigkeit (laut Config)? */
    protected boolean is(Trigger t, String a, Trigger def) {
        return enabled(a) && t == Trigger.parse(cfg().text(a, "trigger", null), def);
    }

    private String key(String a) {
        return type.id + ":" + a;
    }

    protected boolean ready(Player p, String a, String def) {
        long left = plugin.cooldowns().remainingMs(p, key(a));
        if (left <= 0) return true;
        p.sendActionBar(Component.text(msg(p, "cooldown", title(p, a, def), (left + 999) / 1000), NamedTextColor.RED));
        return false;
    }

    protected boolean readyQuiet(Player p, String a) {
        return plugin.cooldowns().remainingMs(p, key(a)) <= 0;
    }

    protected void start(Player p, String a, int defSeconds) {
        int secs = cfg().integer(a, "cooldown", defSeconds);
        plugin.cooldowns().start(p, key(a), secs);
        if (plugin.getConfig().getBoolean("debug.faehigkeiten", false))
            plugin.getLogger().info("[Faehigkeit-Debug] " + p.getName() + " nutzt " + key(a) + " (Abklingzeit " + secs + " s)");
    }

    protected void info(Player p, String msg) {
        p.sendActionBar(Component.text(msg, NamedTextColor.GRAY));
    }

    protected void used(Player p, String a, String def, TextColor color) {
        p.sendActionBar(Component.text(msg(p, "used", title(p, a, def)), color));
    }
}
