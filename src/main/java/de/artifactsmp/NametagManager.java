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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Schleichen versteckt den Namen ueber dem Kopf komplett (Vanilla macht ihn nur blasser).
 * Dafuer kommt der Spieler waehrend des Schleichens in ein eigenes Scoreboard-Team ohne Namensschild;
 * ein vorheriges Team wird danach wiederhergestellt.
 * Jeder Wechsel geht an alle Spieler auf dem Server. Deshalb gibt es keinen, solange niemand in Sichtweite ist, und wer schnell
 * hintereinander schleicht (z. B. beim Bauen), bleibt zwischendurch im Team.
 */
public final class NametagManager implements Listener {

    private static final String TEAM = "asmp_sneak";
    private static final int PAUSE = 5;                         // so viele Ticks muss jemand wieder stehen, bis der Name zurueckkommt

    private final ArtifactSMP plugin;
    private final Map<Player, String> hidden = new HashMap<>(); // im Team -> vorheriges Team (oder null)
    private final Set<Player> alone = new HashSet<>();          // schleicht, aber niemand ist in Sichtweite
    private final Map<Player, Integer> standing = new HashMap<>();

    public NametagManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        Team t = team();
        for (String e : t.getEntries()) t.removeEntry(e);       // Reste nach Neustart
    }

    private boolean enabled() {
        return plugin.getConfig().getBoolean("sneak_hides_nametag", true);
    }

    private static Scoreboard scoreboard() {
        return Bukkit.getScoreboardManager().getMainScoreboard();
    }

    private static Team team() {
        Team t = scoreboard().getTeam(TEAM);
        if (t == null) t = scoreboard().registerNewTeam(TEAM);
        // nur setzen, wenn noetig: auch ohne Aenderung schickt der Server das Team sonst jedes Mal an alle
        if (t.getOption(Team.Option.NAME_TAG_VISIBILITY) != Team.OptionStatus.NEVER) t.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        return t;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent e) {
        Player p = e.getPlayer();
        if (!e.isSneaking()) {
            alone.remove(p);
            if (hidden.containsKey(p)) standing.put(p, Bukkit.getCurrentTick());
        } else if (enabled()) {
            standing.remove(p);
            if (!hidden.containsKey(p)) alone.add(p);
            hideSeen(p);
        }
    }

    private void hideSeen(Player p) {
        if (!alone.contains(p) || p.getTrackedBy().isEmpty()) return;
        alone.remove(p);
        Team t = team(), old = scoreboard().getEntryTeam(p.getName());
        hidden.put(p, old == null || old.getName().equals(TEAM) ? null : old.getName());
        t.addEntry(p.getName());
    }

    private void show(Player p) {
        standing.remove(p);
        if (!hidden.containsKey(p)) return;
        String before = hidden.remove(p);
        Team t = scoreboard().getTeam(TEAM);
        if (t == null || !t.hasEntry(p.getName())) return;
        t.removeEntry(p.getName());
        Team back = before == null ? null : scoreboard().getTeam(before);
        if (back != null) back.addEntry(p.getName());
    }

    /** Alle 5 Ticks: Kommt jemand in Sichtweite? Steht jemand lange genug? */
    void tick() {
        if (!alone.isEmpty()) for (Player p : Set.copyOf(alone)) hideSeen(p);
        int now = Bukkit.getCurrentTick();
        for (Player p : hidden.keySet()) if (!p.isSneaking()) standing.putIfAbsent(p, now);      // z. B. nach einem Tod, da gibt es kein Ereignis
        for (Player p : Set.copyOf(standing.keySet())) if (now - standing.get(p) >= PAUSE) show(p);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        alone.remove(e.getPlayer());
        show(e.getPlayer());
    }

    public void shutdown() {
        for (Player p : Set.copyOf(hidden.keySet())) show(p);
    }
}
