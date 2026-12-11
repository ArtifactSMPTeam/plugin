package de.artifactsmp;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Verhindert "Attribute Swapping": Item wechseln und im selben Moment zuschlagen, damit Werte/Verzauberungen
 * des einen Items (z. B. Streitkolben, Axt) mit dem Angriff eines anderen kombiniert werden.
 * Ein Nahkampftreffer kurz nach einem Hotbar- oder Hand-Wechsel zaehlt nicht.
 */
public final class AttributeSwapGuard implements Listener {

    private final ArtifactSMP plugin;
    private final Map<UUID, Long> lastSwitch = new HashMap<>();

    public AttributeSwapGuard(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("combat.block_attribute_swapping", true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeld(PlayerItemHeldEvent e) {
        lastSwitch.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent e) {
        lastSwitch.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!enabled() || Dmg.active() || !(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && e.getCause() != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;
        Long last = lastSwitch.get(p.getUniqueId());
        long ms = plugin.getConfig().getLong("combat.attribute_swap_ms", 150);
        if (last != null && System.currentTimeMillis() - last < ms) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastSwitch.remove(e.getPlayer().getUniqueId());
    }
}
