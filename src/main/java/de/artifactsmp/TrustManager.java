package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * /trust: Zwei Spieler vertrauen sich gegenseitig (nach Anfrage + Annahme) und sind dann immun gegen
 * die Faehigkeiten der Spezialwaffen des anderen. /untrust beendet das sofort fuer beide.
 */
public final class TrustManager implements CommandExecutor, TabCompleter {

    private static TrustManager instance;

    private final ArtifactSMP plugin;
    private final File file;
    private final Map<UUID, Set<UUID>> trust = new HashMap<>();
    /** Offene Anfragen: Empfaenger -> (Absender -> Zeitpunkt). */
    private final Map<UUID, Map<UUID, Long>> requests = new HashMap<>();

    public TrustManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "trust.yml");
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String key : y.getKeys(false)) {
            try {
                Set<UUID> set = new HashSet<>();
                for (String s : y.getStringList(key)) set.add(UUID.fromString(s));
                trust.put(UUID.fromString(key), set);
            } catch (IllegalArgumentException ignored) {
                // kaputter Eintrag
            }
        }
        instance = this;
    }

    /** Vertrauen sich a und b gegenseitig? (fuer Faehigkeiten: dann kein Ziel) */
    public static boolean trusted(Entity a, Entity b) {
        if (instance == null || !(a instanceof Player) || !(b instanceof Player) || a.equals(b)) return false;
        Set<UUID> s = instance.trust.get(a.getUniqueId());
        return s != null && s.contains(b.getUniqueId());
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, Set<UUID>> en : trust.entrySet()) {
            if (en.getValue().isEmpty()) continue;
            List<String> list = new ArrayList<>();
            for (UUID id : en.getValue()) list.add(id.toString());
            y.set(en.getKey().toString(), list);
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("trust.yml konnte nicht gespeichert werden: " + ex.getMessage());
        }
    }

    private void link(UUID a, UUID b) {
        trust.computeIfAbsent(a, k -> new HashSet<>()).add(b);
        trust.computeIfAbsent(b, k -> new HashSet<>()).add(a);
        save();
    }

    private boolean unlink(UUID a, UUID b) {
        boolean had = trust.getOrDefault(a, Set.of()).contains(b) || trust.getOrDefault(b, Set.of()).contains(a);
        if (trust.containsKey(a)) trust.get(a).remove(b);
        if (trust.containsKey(b)) trust.get(b).remove(a);
        save();
        return had;
    }

    private String t(CommandSender s, String key, Object... args) {
        return Messages.t(plugin.languages().of(s), key, args);
    }

    /** So heisst "id" fuer "viewer" (ein Apostel wird auch hier nicht verraten). */
    private String name(Player viewer, UUID id) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return plugin.apostles().nameFor(viewer.getUniqueId(), id, op.getName() != null ? op.getName() : id.toString().substring(0, 8));
    }

    Set<UUID> partners(UUID id) {
        return new HashSet<>(trust.getOrDefault(id, Set.of()));
    }

    private static Component button(String label, NamedTextColor color, String command, String hover) {
        return Component.text(label, color, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(hover, NamedTextColor.GRAY)));
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        if (cmd.getName().equalsIgnoreCase("untrust")) {
            untrust(p, args);
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("list")) {
            list(p);
            return true;
        }
        if (args[0].equalsIgnoreCase("accept") && args.length >= 2) {
            answer(p, args[1], true);
            return true;
        }
        if (args[0].equalsIgnoreCase("deny") && args.length >= 2) {
            answer(p, args[1], false);
            return true;
        }
        request(p, args[0]);
        return true;
    }

    private void request(Player p, String targetName) {
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null) {
            p.sendMessage(Component.text(t(p, "trust_offline", targetName), NamedTextColor.RED));
            return;
        }
        if (target.equals(p)) {
            p.sendMessage(Component.text(t(p, "trust_self"), NamedTextColor.RED));
            return;
        }
        if (trusted(p, target)) {
            p.sendMessage(Component.text(t(p, "trust_already", target.getName()), NamedTextColor.YELLOW));
            return;
        }
        // Hat der andere schon angefragt? Dann direkt annehmen.
        Map<UUID, Long> mine = requests.get(p.getUniqueId());
        if (mine != null && mine.containsKey(target.getUniqueId()) && !expired(mine.get(target.getUniqueId()))) {
            answer(p, name(p, target.getUniqueId()), true);
            return;
        }
        requests.computeIfAbsent(target.getUniqueId(), k -> new HashMap<>()).put(p.getUniqueId(), System.currentTimeMillis());
        p.sendMessage(Component.text(t(p, "trust_sent", target.getName()), NamedTextColor.GREEN));
        target.sendMessage(Component.text(t(target, "trust_request", p.getName()), NamedTextColor.GOLD));
        target.sendMessage(Component.text("  ")
                .append(button(t(target, "trust_accept_btn"), NamedTextColor.GREEN, "/trust accept " + p.getName(), t(target, "trust_accept_btn")))
                .append(Component.text("   "))
                .append(button(t(target, "trust_deny_btn"), NamedTextColor.RED, "/trust deny " + p.getName(), t(target, "trust_deny_btn"))));
    }

    private boolean expired(long time) {
        return System.currentTimeMillis() - time > plugin.getConfig().getInt("trust.request_seconds", 120) * 1000L;
    }

    private void answer(Player p, String fromName, boolean accept) {
        Map<UUID, Long> mine = requests.get(p.getUniqueId());
        UUID from = null;
        if (mine != null) for (UUID id : mine.keySet()) if (name(p, id).equalsIgnoreCase(fromName)) from = id;
        if (from == null || expired(mine.get(from))) {
            if (from != null) mine.remove(from);
            p.sendMessage(Component.text(t(p, "trust_no_request", fromName), NamedTextColor.RED));
            return;
        }
        mine.remove(from);
        Player other = Bukkit.getPlayer(from);
        if (accept) {
            link(p.getUniqueId(), from);
            p.sendMessage(Component.text(t(p, "trust_accepted", name(p, from)), NamedTextColor.GREEN));
            if (other != null) other.sendMessage(Component.text(t(other, "trust_accepted", name(other, p.getUniqueId())), NamedTextColor.GREEN));
        } else {
            p.sendMessage(Component.text(t(p, "trust_denied_self"), NamedTextColor.YELLOW));
            if (other != null) other.sendMessage(Component.text(t(other, "trust_denied", name(other, p.getUniqueId())), NamedTextColor.RED));
        }
    }

    private void untrust(Player p, String[] args) {
        if (args.length == 0) {
            p.sendMessage(Component.text("/untrust <player>", NamedTextColor.GRAY));
            return;
        }
        UUID other = null;
        for (UUID id : trust.getOrDefault(p.getUniqueId(), Set.of())) if (name(p, id).equalsIgnoreCase(args[0])) other = id;
        if (other == null || !unlink(p.getUniqueId(), other)) {
            p.sendMessage(Component.text(t(p, "trust_not", args[0]), NamedTextColor.RED));
            return;
        }
        p.sendMessage(Component.text(t(p, "trust_removed", name(p, other)), NamedTextColor.YELLOW));
        Player o = Bukkit.getPlayer(other);
        if (o != null) o.sendMessage(Component.text(t(o, "trust_removed_other", name(o, p.getUniqueId())), NamedTextColor.RED));
    }

    private void list(Player p) {
        Set<UUID> s = trust.getOrDefault(p.getUniqueId(), Set.of());
        if (s.isEmpty()) {
            p.sendMessage(Component.text(t(p, "trust_none"), NamedTextColor.GRAY));
            p.sendMessage(Component.text(t(p, "trust_usage"), NamedTextColor.GRAY));
            return;
        }
        List<String> names = new ArrayList<>();
        for (UUID id : s) names.add(name(p, id));
        p.sendMessage(Component.text(t(p, "trust_list", String.join(", ", names)), NamedTextColor.GREEN));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!(s instanceof Player p) || args.length == 0) return out;
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (cmd.getName().equalsIgnoreCase("untrust")) {
            if (args.length == 1) for (UUID id : trust.getOrDefault(p.getUniqueId(), Set.of())) if (name(p, id).toLowerCase(Locale.ROOT).startsWith(typed)) out.add(name(p, id));
            return out;
        }
        if (args.length == 1) {
            for (String o : List.of("list", "accept", "deny")) if (o.startsWith(typed)) out.add(o);
            for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(p) && o.getName().toLowerCase(Locale.ROOT).startsWith(typed)) out.add(o.getName());
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("accept") || args[0].equalsIgnoreCase("deny"))) {
            for (UUID id : requests.getOrDefault(p.getUniqueId(), Map.of()).keySet()) if (name(p, id).toLowerCase(Locale.ROOT).startsWith(typed)) out.add(name(p, id));
        }
        return out;
    }
}
