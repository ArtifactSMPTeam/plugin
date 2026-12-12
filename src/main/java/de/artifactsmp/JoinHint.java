package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/** Hinweis beim Beitritt: nicht mit GUI-Skalierung 4 spielen (der Server kann die Skalierung nicht auslesen/erzwingen). */
final class JoinHint implements Listener {

    private final ArtifactSMP plugin;

    JoinHint(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (!plugin.getConfig().getBoolean("join_hint.enabled", true)) return;
        Player p = e.getPlayer();
        long delay = Math.max(0, plugin.getConfig().getLong("join_hint.delay_seconds", 5)) * 20L;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            Lang l = plugin.languages().of(p);
            p.sendMessage(Component.text(Messages.t(l, "gui_hint_title"), NamedTextColor.GOLD, TextDecoration.BOLD)
                    .append(Component.text(" " + Messages.t(l, "gui_hint"), NamedTextColor.YELLOW).decoration(TextDecoration.BOLD, false)));
        }, delay);
    }
}
