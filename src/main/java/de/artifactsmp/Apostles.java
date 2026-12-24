package de.artifactsmp;

import com.destroystokyo.paper.event.server.PaperServerListPingEvent;
import com.destroystokyo.paper.profile.PlayerProfile;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * /apostel <1-8> set <spieler> | /apostel <1-8> remove | /apostel list
 *
 * Ein Apostel heisst fuer alle Apostel_1 bis Apostel_8 (Namensschild, Chat, Todesmeldungen, Befehle), steht nicht in der Tab-Liste
 * und betritt und verlaesst den Server ohne Nachricht. Gespeichert in apostel.yml, gilt also auch nach Neustart und Neubeitritt.
 * Der Name bekommt die Nummer, weil der Server jeden Namen nur einmal vergeben darf, und einen Unterstrich, weil Leerzeichen
 * in Spielernamen verboten sind (ein Spielerkopf mit so einem Namen liesse sich nicht speichern).
 */
final class Apostles implements Listener, TabExecutor {

    static final int COUNT = 8;

    /** friends = wer ihm schon vorher vertraut hat: sieht in /trust weiter den echten Namen, sonst waere klar, wer der Apostel ist. */
    private record Apostle(UUID id, String name, Set<UUID> friends) {
    }

    private final ArtifactSMP plugin;
    private final File file;
    private final Map<Integer, Apostle> apostles = new ConcurrentSkipListMap<>();      // die Server-Liste fragt nicht im Haupt-Thread
    private final Set<UUID> unlisted = new HashSet<>();                                // seit dem Start aus Tab-Listen genommen
    private boolean warned;

    Apostles(ArtifactSMP plugin) {
        this.plugin = plugin;
        file = new File(plugin.getDataFolder(), "apostel.yml");
        if (file.exists()) try {
            YamlConfiguration y = new YamlConfiguration();
            y.load(file);
            for (int nr = 1; nr <= COUNT; nr++) {
                String id = y.getString(nr + ".uuid");
                if (id == null) continue;
                Set<UUID> friends = new HashSet<>();
                for (String f : y.getStringList(nr + ".friends")) friends.add(UUID.fromString(f));
                apostles.put(nr, new Apostle(UUID.fromString(id), y.getString(nr + ".name", "?"), friends));
            }
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException e) {
            plugin.getLogger().severe("apostel.yml ist nicht lesbar: " + e.getMessage());
        }
        for (Player p : Bukkit.getOnlinePlayers()) if (number(p.getUniqueId()) > 0) mask(p);      // /a load mit neuer Version
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        apostles.forEach((nr, a) -> {
            y.set(nr + ".uuid", a.id.toString());
            y.set(nr + ".name", a.name);
            y.set(nr + ".friends", a.friends.stream().map(UUID::toString).toList());
        });
        String text = y.saveToString();
        plugin.files().save(file.toPath(), () -> text);
    }

    // ---------------------------------------------------------------- Namen

    private static String alias(int nr) {
        return "Apostel_" + nr;
    }

    /** 0 = kein Apostel. */
    private int number(UUID id) {
        for (Map.Entry<Integer, Apostle> e : apostles.entrySet()) if (e.getValue().id.equals(id)) return e.getKey();
        return 0;
    }

    /** Echter Name fuer Admin-Listen und Einstellungen, in denen Spielernamen stehen. */
    String realName(UUID id, String shown) {
        int nr = number(id);
        return nr == 0 ? shown : apostles.get(nr).name;
    }

    String realName(Player p) {
        return realName(p.getUniqueId(), p.getName());
    }

    /** Name eines Spielers fuer einen anderen Spieler, auch wenn er offline ist. */
    String nameFor(UUID viewer, UUID id, String shown) {
        int nr = number(id);
        if (nr == 0) return shown;
        Apostle a = apostles.get(nr);
        return a.friends.contains(viewer) ? a.name : alias(nr);
    }

    // ---------------------------------------------------------------- Verkleiden

    private void mask(Player p) {
        unlisted.add(p.getUniqueId());
        for (Player v : Bukkit.getOnlinePlayers()) v.unlistPlayer(p);          // zuerst, sonst blitzt der neue Name in der Tab-Liste auf
        rename(p, alias(number(p.getUniqueId())));
    }

    private void unmask(Player p, String realName) {
        rename(p, realName);
        list(p);
    }

    private void list(Player p) {
        if (!unlisted.remove(p.getUniqueId())) return;
        for (Player v : Bukkit.getOnlinePlayers()) if (v.canSee(p)) v.listPlayer(p);
    }

    private void rename(Player p, String name) {
        if (p.getName().equals(name)) return;
        plugin.nametags().rename(p, () -> {
            String old = p.getName();
            p.setPlayerProfile(profile(p, name));
            p.displayName(null);                                               // null = wie der (neue) Name
            serverKnowsAs(p, old, name);
        });
    }

    private static PlayerProfile profile(Player p, String name) {
        PlayerProfile pr = Bukkit.createProfileExact(p.getUniqueId(), name);
        pr.setProperties(p.getPlayerProfile().getProperties());                // Skin
        return pr;
    }

    /** Der Server sucht Spieler fuer Befehle wie /msg ueber eine eigene Namensliste; ohne das ginge dort weiter der echte Name. */
    private void serverKnowsAs(Player p, String old, String now) {
        try {
            Object players = handle(Bukkit.getServer()), player = handle(p);
            @SuppressWarnings("unchecked")
            Map<String, Object> byName = (Map<String, Object>) field(players, "playersByName").get(players);
            byName.remove(old.toLowerCase(Locale.ROOT), player);
            byName.put(now.toLowerCase(Locale.ROOT), player);
        } catch (ReflectiveOperationException | RuntimeException e) {
            warn(e);
        }
    }

    /** Beim Verlassen den echten Namen zuruecksetzen, damit er so gespeichert wird - ohne dass es jemand gesendet bekommt. */
    private void restoreSilently(Player p) {
        String shown = p.getName(), real = realName(p);
        if (shown.equals(real)) return;
        try {
            Object player = handle(p);
            Field announced = field(player, "sentListPacket");
            announced.setBoolean(player, false);                               // solange false, aendert der Server nur den Namen
            p.setPlayerProfile(profile(p, real));
            announced.setBoolean(player, true);
            serverKnowsAs(p, shown, real);
        } catch (ReflectiveOperationException | RuntimeException e) {
            warn(e);
        }
    }

    private static Object handle(Object craft) throws ReflectiveOperationException {
        return craft.getClass().getMethod("getHandle").invoke(craft);
    }

    private static Field field(Object o, String name) throws NoSuchFieldException {
        for (Class<?> c = o.getClass(); c != null; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (!f.getName().equals(name)) continue;
                f.setAccessible(true);
                return f;
            }
        }
        throw new NoSuchFieldException(name);
    }

    private void warn(Exception e) {
        if (!warned) plugin.getLogger().warning("Apostel: Namensliste des Servers nicht erreichbar, der echte Name geht in Befehlen weiter (" + e + ")");
        warned = true;
    }

    /** Server faehrt herunter: Namen vor dem Speichern der Spieler zuruecksetzen. */
    void shutdown() {
        if (!Bukkit.isStopping()) return;
        for (Player p : Bukkit.getOnlinePlayers()) if (number(p.getUniqueId()) > 0) restoreSilently(p);
    }

    // ---------------------------------------------------------------- Beitreten und Verlassen

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        for (Player other : Bukkit.getOnlinePlayers()) if (number(other.getUniqueId()) > 0) p.unlistPlayer(other);
        int nr = number(p.getUniqueId());
        if (nr == 0) {
            list(p);                                                           // war Apostel und wurde offline entfernt
            return;
        }
        Apostle a = apostles.get(nr);
        if (!a.name.equals(p.getName())) {                                     // hat sich bei Mojang umbenannt
            apostles.put(nr, new Apostle(a.id, p.getName(), a.friends));
            save();
        }
        mask(p);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoined(PlayerJoinEvent e) {
        if (number(e.getPlayer().getUniqueId()) > 0) e.joinMessage(null);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        if (number(e.getPlayer().getUniqueId()) == 0) return;
        e.quitMessage(null);
        restoreSilently(e.getPlayer());
    }

    // ---------------------------------------------------------------- andere Spielerlisten

    /** Server-Liste im Hauptmenue: weder mitzaehlen noch beim Drueberhovern zeigen. */
    @EventHandler
    public void onPing(PaperServerListPingEvent e) {
        e.getListedPlayers().removeIf(i -> number(i.id()) > 0);
        int hidden = 0;
        for (Player p : Bukkit.getOnlinePlayers()) if (number(p.getUniqueId()) > 0) hidden++;
        if (hidden > 0) e.setNumPlayers(Math.max(0, e.getNumPlayers() - hidden));
    }

    /** /list ohne Apostel, ausser fuer Admins. */
    @EventHandler(ignoreCancelled = true)
    public void onList(PlayerCommandPreprocessEvent e) {
        String c = e.getMessage().split(" ")[0].toLowerCase(Locale.ROOT);
        Player viewer = e.getPlayer();
        if (!c.equals("/list") && !c.equals("/minecraft:list") || viewer.hasPermission("artifactsmp.admin")) return;
        List<String> names = new ArrayList<>();
        boolean hidden = false;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (number(p.getUniqueId()) > 0) hidden = true;
            else if (viewer.canSee(p)) names.add(p.getName());
        }
        if (!hidden) return;
        e.setCancelled(true);
        viewer.sendMessage(Component.translatable("commands.list.players", Component.text(names.size()), Component.text(Bukkit.getMaxPlayers()),
                Component.text(String.join(", ", names))));
    }

    // ---------------------------------------------------------------- Befehl

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        command(s, args);
        return true;
    }

    void command(CommandSender s, String[] a) {
        Lang l = plugin.languages().of(s);
        if (a.length == 0 || a[0].equalsIgnoreCase("list")) {
            if (apostles.isEmpty()) say(s, NamedTextColor.GRAY, Messages.t(l, "apostle_none"));
            apostles.forEach((nr, x) -> say(s, NamedTextColor.GOLD, alias(nr) + ": " + x.name + (Bukkit.getPlayer(x.id) == null ? " (offline)" : " (online)")));
            if (a.length == 0) say(s, NamedTextColor.GRAY, Messages.t(l, "apostle_usage"));
            return;
        }
        int nr = a[0].matches("[1-" + COUNT + "]") ? Integer.parseInt(a[0]) : 0;
        if (nr > 0 && a.length == 3 && a[1].equalsIgnoreCase("set")) set(s, l, nr, a[2]);
        else if (nr > 0 && a.length == 2 && a[1].equalsIgnoreCase("remove")) remove(s, l, nr);
        else say(s, NamedTextColor.RED, Messages.t(l, "apostle_usage"));
    }

    private void set(CommandSender s, Lang l, int nr, String who) {
        Player online = Bukkit.getPlayerExact(who);
        OfflinePlayer t = online != null ? online : Bukkit.getOfflinePlayerIfCached(who);
        if (t == null || t.getName() == null) {
            say(s, NamedTextColor.RED, Messages.t(l, "apostle_unknown", who));
            return;
        }
        UUID id = t.getUniqueId();
        int before = number(id);
        Apostle there = apostles.get(nr);
        if (there != null) {
            boolean same = there.id.equals(id);
            say(s, same ? NamedTextColor.YELLOW : NamedTextColor.RED, Messages.t(l, same ? "apostle_already" : "apostle_taken", there.name, alias(nr), nr));
            return;
        }
        Apostle a = before > 0 ? apostles.remove(before) : new Apostle(id, t.getName(), plugin.trust().partners(id));
        apostles.put(nr, a);
        save();
        plugin.getLogger().info("[Apostel] " + s.getName() + ": " + a.name + " ist jetzt " + alias(nr));
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            mask(p);
            say(p, NamedTextColor.GOLD, Messages.t(plugin.languages().of(p), "apostle_you", alias(nr)));
        }
        say(s, NamedTextColor.GREEN, Messages.t(l, p == null ? "apostle_set_offline" : "apostle_set", a.name, alias(nr)));
    }

    private void remove(CommandSender s, Lang l, int nr) {
        Apostle a = apostles.remove(nr);
        if (a == null) {
            say(s, NamedTextColor.RED, Messages.t(l, "apostle_free", alias(nr)));
            return;
        }
        save();
        plugin.getLogger().info("[Apostel] " + s.getName() + ": " + a.name + " ist nicht mehr " + alias(nr));
        Player p = Bukkit.getPlayer(a.id);
        if (p != null) {
            unmask(p, a.name);
            say(p, NamedTextColor.YELLOW, Messages.t(plugin.languages().of(p), "apostle_you_removed", a.name));
        }
        say(s, NamedTextColor.GREEN, Messages.t(l, "apostle_removed", a.name, alias(nr)));
    }

    private static void say(CommandSender s, NamedTextColor c, String text) {
        s.sendMessage(Component.text(text, c));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] a) {
        List<String> all = new ArrayList<>();
        if (a.length == 1) {
            for (int nr = 1; nr <= COUNT; nr++) all.add(String.valueOf(nr));
            all.add("list");
        } else if (a.length == 2 && !a[0].equalsIgnoreCase("list")) {
            all.add("set");
            all.add("remove");
        } else if (a.length == 3 && a[1].equalsIgnoreCase("set")) {
            for (Player p : Bukkit.getOnlinePlayers()) all.add(p.getName());
        }
        String typed = a[a.length - 1].toLowerCase(Locale.ROOT);
        all.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(typed));
        return all;
    }
}
