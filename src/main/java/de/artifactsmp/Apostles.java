package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Apostel aus dem eigenen Plugin Artifact-Apostel: fuer sie gelten die Server-Regeln nicht (wie /a rules off, aber nur fuer sie).
 * Es wird nur dessen oeffentliche Abfrage apostelVon(UUID) benutzt. Ohne das Plugin gibt es einfach keine Apostel.
 */
final class Apostles implements Listener {

    private static final String NAME = "Artifact-Apostel";

    private final ArtifactSMP plugin;
    private Plugin source;             // Plugin, zu dem "query" gehoert
    private Method query;
    private boolean searched;          // Plugin schon gesucht? (die Abfrage laeuft bei fast jedem Event)

    Apostles(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onEnable(PluginEnableEvent e) {
        searched = false;
    }

    @EventHandler
    public void onDisable(PluginDisableEvent e) {
        searched = false;
    }

    boolean is(Entity who) {
        if (searched && query == null || !(who instanceof Player p)) return false;
        if (!searched) search();
        if (query == null || !source.isEnabled()) return false;
        try {
            return query.invoke(source, p.getUniqueId()) != null;
        } catch (ReflectiveOperationException e) {
            query = null;
            failed(source, e);
            return false;
        }
    }

    private void search() {
        searched = true;
        Plugin now = Bukkit.getPluginManager().getPlugin(NAME);
        if (now == source) return;
        source = now;
        query = null;
        if (now != null) try {
            query = now.getClass().getMethod("apostelVon", UUID.class);
        } catch (NoSuchMethodException e) {
            failed(now, e);
        }
    }

    /** Nur einmal melden; bis zum naechsten Neustart gelten die Regeln dann auch fuer Apostel. */
    private void failed(Plugin p, Exception e) {
        plugin.getLogger().warning(NAME + " " + p.getPluginMeta().getVersion() + " laesst sich nicht abfragen, die Regeln gelten auch fuer Apostel: " + e);
    }
}
