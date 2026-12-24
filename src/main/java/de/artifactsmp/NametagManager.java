package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Schleichen versteckt den Namen ueber dem Kopf komplett (Vanilla macht ihn nur blasser).
 * Dafuer kommt der Spieler waehrend des Schleichens in ein eigenes Scoreboard-Team ohne Namensschild;
 * ein vorheriges Team wird danach wiederhergestellt.
 */
public final class NametagManager implements Listener {

    private static final String TEAM = "asmp_sneak";
    private final ArtifactSMP plugin;
    private final Map<UUID, String> previous = new HashMap<>();

    public NametagManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        Team t = team();
        if (t != null) for (String e : t.getEntries()) t.removeEntry(e);   // Reste nach Neustart
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("sneak_hides_nametag", true);
    }

    private Team team() {
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Team t = sb.getTeam(TEAM);
        if (t == null) {
            t = sb.registerNewTeam(TEAM);
        }
        t.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        return t;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent e) {
        Player p = e.getPlayer();
        if (e.isSneaking()) {
            if (enabled()) hide(p);
        } else {
            show(p);
        }
    }

    private void hide(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Team old = sb.getEntryTeam(p.getName());
        if (old != null && old.getName().equals(TEAM)) return;
        if (old != null) previous.put(p.getUniqueId(), old.getName());
        team().addEntry(p.getName());
    }

    private void show(Player p) {
        Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        Team t = sb.getTeam(TEAM);
        if (t == null || !t.hasEntry(p.getName())) return;
        t.removeEntry(p.getName());
        String prev = previous.remove(p.getUniqueId());
        if (prev != null) {
            Team back = sb.getTeam(prev);
            if (back != null) back.addEntry(p.getName());
        }
    }

    /** Name wechselt (Apostel): der Eintrag im Team haengt am Namen und muss mit. */
    void rename(Player p, Runnable change) {
        show(p);
        change.run();
        if (p.isSneaking() && enabled()) hide(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        show(e.getPlayer());
    }

    public void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) show(p);
    }
}
