package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Endkristalle: nur auf Grundgestein und nach dem Setzen kurze Abklingzeit (Standard 5 s). Gilt nicht fuer Apostel.
 * Die Hoechstzahl im Inventar steht in {@link ItemLimit}.
 */
public final class CrystalLimit implements Listener {

    private final ArtifactSMP plugin;
    private final Map<UUID, Long> lastPlace = new HashMap<>();

    public CrystalLimit(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    private long cooldownMs() {
        return (long) (plugin.getConfig().getDouble("end_crystals.place_cooldown_seconds", 5) * 1000);
    }

    private boolean exempt(Player p) {
        return p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR || plugin.apostles().is(p);
    }

    private Lang lang(Player p) {
        return plugin.languages().of(p);
    }

    // ------------------------------------------------------------------ Abklingzeit nach dem Setzen

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlace(EntityPlaceEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        if (!(e.getEntity() instanceof EnderCrystal) || e.getPlayer() == null) return;
        Player p = e.getPlayer();
        // nur auf Grundgestein (nicht auf Obsidian)
        if (plugin.getConfig().getBoolean("end_crystals.bedrock_only", true) && !exempt(p) && e.getBlock().getType() != Material.BEDROCK) {
            e.setCancelled(true);
            p.sendActionBar(Component.text(Messages.t(lang(p), "crystal_bedrock"), NamedTextColor.RED));
            return;
        }
        long cd = cooldownMs();
        if (cd <= 0 || exempt(p)) return;
        long now = System.currentTimeMillis();
        Long last = lastPlace.get(p.getUniqueId());
        if (last != null && now - last < cd) {
            e.setCancelled(true);
            double left = Math.ceil((cd - (now - last)) / 100.0) / 10.0;
            p.sendActionBar(Component.text(Messages.t(lang(p), "crystal_cooldown", left), NamedTextColor.RED));
            return;
        }
        lastPlace.put(p.getUniqueId(), now);
        p.setCooldown(Material.END_CRYSTAL, (int) (cd / 50));      // Anzeige im Hotbar-Slot wie bei Enderperlen
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        lastPlace.remove(e.getPlayer().getUniqueId());
    }
}
