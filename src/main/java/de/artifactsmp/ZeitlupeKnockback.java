package de.artifactsmp;

import io.papermc.paper.event.entity.EntityKnockbackEvent;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.util.Vector;

/**
 * In der Zeitlupe (Chronos-Zeitstopp) ist die Schwerkraft stark verringert - normaler Rueckstoss nach oben
 * wuerde Spieler meterhoch schleudern. Deshalb gibt es dort nur waagerechten Rueckstoss.
 */
final class ZeitlupeKnockback implements Listener {

    private final NamespacedKey slowKey;
    private final ArtifactSMP plugin;

    ZeitlupeKnockback(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.slowKey = new NamespacedKey(plugin, "zeitlupe");
    }

    static boolean slowed(LivingEntity le, NamespacedKey key) {
        AttributeInstance g = le.getAttribute(Attribute.GRAVITY);
        return g != null && g.getModifier(key) != null;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onKnockback(EntityKnockbackEvent e) {
        if (!(e.getEntity() instanceof LivingEntity le) || !slowed(le, slowKey)) return;
        Vector k = e.getKnockback();
        if (k.getY() > 0) {
            e.setKnockback(new Vector(k.getX(), 0, k.getZ()));
            if (plugin.getConfig().getBoolean("debug.mace", true))
                plugin.getLogger().info(String.format(java.util.Locale.ROOT, "[Zeitlupe-Debug] Rueckstoss fuer %s in der Zeitlupe nur waagerecht (y %.2f -> 0)",
                        le.getName(), k.getY()));
        }
    }
}
