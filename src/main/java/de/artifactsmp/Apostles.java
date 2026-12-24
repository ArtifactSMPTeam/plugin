package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Apostel aus dem eigenen Plugin Artifact-Apostel: fuer sie gelten die Server-Regeln nicht (wie /a rules off, aber nur fuer sie).
 * Es wird nur dessen oeffentliche Abfrage apostelVon(UUID) benutzt. Ohne das Plugin gibt es einfach keine Apostel.
 */
final class Apostles {

    private static final String NAME = "Artifact-Apostel";

    private final ArtifactSMP plugin;
    private Plugin source;             // Plugin, zu dem "query" gehoert
    private Method query;

    Apostles(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    boolean is(Entity who) {
        if (!(who instanceof Player p)) return false;
        Plugin now = Bukkit.getPluginManager().getPlugin(NAME);
        if (now == null || !now.isEnabled()) return false;
        if (now != source) {
            source = now;
            query = null;
            try {
                query = now.getClass().getMethod("apostelVon", UUID.class);
            } catch (NoSuchMethodException e) {
                failed(now, e);
            }
        }
        if (query == null) return false;
        try {
            return query.invoke(now, p.getUniqueId()) != null;
        } catch (ReflectiveOperationException e) {
            query = null;
            failed(now, e);
            return false;
        }
    }

    /** Nur einmal melden; bis zum naechsten Neustart gelten die Regeln dann auch fuer Apostel. */
    private void failed(Plugin p, Exception e) {
        plugin.getLogger().warning(NAME + " " + p.getPluginMeta().getVersion() + " laesst sich nicht abfragen, die Regeln gelten auch fuer Apostel: " + e);
    }
}
