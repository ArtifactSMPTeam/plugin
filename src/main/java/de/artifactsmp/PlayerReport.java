package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * /a tracker [kills|tode|zeit]: alle Spieler, die je auf dem Server waren, mit Kills (nur Spieler), Toden und Spielzeit als .txt.
 * Die Werte kommen aus den Minecraft-Statistiken der Welt - sie gelten also rueckwirkend und auch fuer Offline-Spieler.
 *
 * /a tracker reset [alles] + /a tracker confirm: Spielzeit (mit "alles" auch Kills und Tode) aller Spieler ab jetzt neu zaehlen.
 * Die Minecraft-Statistiken bleiben unveraendert: Der Stand beim Reset steht in tracker/reset.yml und wird abgezogen.
 */
final class PlayerReport {

    private static final long BUDGET_NANOS = 10_000_000L;   // hoechstens 10 ms je Tick, damit der Server nicht ruckelt

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm z", Locale.ROOT);
    private static final long CONFIRM_MILLIS = 60_000L;

    private record Row(UUID id, String name, int kills, int deaths, long ticks) {}

    private record Pending(String sender, boolean all, long until) {}

    private final ArtifactSMP plugin;
    private boolean running;
    private Pending pending;

    PlayerReport(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    void command(CommandSender s, Lang l, String[] args) {
        String mode = args.length == 0 ? "kills" : args[0].toLowerCase(Locale.ROOT);
        switch (mode) {
            case "reset" -> {
                String what = args.length < 2 ? "" : args[1].toLowerCase(Locale.ROOT);
                boolean all = what.equals("alles") || what.equals("all");
                if (!all && !what.isEmpty()) {
                    s.sendMessage(Component.text(Messages.t(l, "tracker_usage"), NamedTextColor.RED));
                    return;
                }
                pending = new Pending(s.getName(), all, System.currentTimeMillis() + CONFIRM_MILLIS);
                s.sendMessage(Component.text(Messages.t(l, all ? "tracker_reset_ask_all" : "tracker_reset_ask"), NamedTextColor.YELLOW));
                return;
            }
            case "confirm", "bestätigen", "bestaetigen" -> {
                Pending p = pending;
                if (p == null || !p.sender.equals(s.getName()) || System.currentTimeMillis() > p.until) {
                    s.sendMessage(Component.text(Messages.t(l, "tracker_reset_none"), NamedTextColor.RED));
                    return;
                }
                if (collect(s, l, raw -> reset(s, l, raw, p.all))) pending = null;
                return;
            }
            default -> {
            }
        }
        Comparator<Row> order = switch (mode) {
            case "kills" -> BY_KILLS;
            case "tode", "deaths" -> Comparator.comparingInt(Row::deaths).thenComparingLong(Row::ticks).reversed();
            case "zeit", "spielzeit", "time", "playtime" -> Comparator.comparingLong(Row::ticks).reversed();
            default -> null;
        };
        if (order == null) {
            s.sendMessage(Component.text(Messages.t(l, "tracker_usage"), NamedTextColor.RED));
            return;
        }
        collect(s, l, raw -> write(s, l, raw, order));
    }

    private static final Comparator<Row> BY_KILLS = Comparator.comparingInt(Row::kills).thenComparingLong(Row::ticks).reversed();

    /** Statistiken aller Spieler ueber mehrere Ticks verteilt lesen. false = laeuft gerade schon. */
    private boolean collect(CommandSender s, Lang l, Consumer<List<Row>> then) {
        if (running) {
            s.sendMessage(Component.text(Messages.t(l, "tracker_running"), NamedTextColor.YELLOW));
            return false;
        }
        running = true;
        Map<UUID, OfflinePlayer> all = new LinkedHashMap<>();
        for (OfflinePlayer p : Bukkit.getOfflinePlayers()) all.put(p.getUniqueId(), p);
        for (Player p : Bukkit.getOnlinePlayers()) all.put(p.getUniqueId(), p);
        Deque<OfflinePlayer> todo = new ArrayDeque<>(all.values());
        List<Row> rows = new ArrayList<>();
        new BukkitRunnable() {
            @Override
            public void run() {
                long end = System.nanoTime() + BUDGET_NANOS;
                while (!todo.isEmpty() && System.nanoTime() < end) {
                    OfflinePlayer p = todo.poll();
                    try {
                        rows.add(row(p));
                    } catch (RuntimeException e) {
                        plugin.getLogger().warning("Tracker: Statistik von " + p.getUniqueId() + " nicht lesbar: " + e);
                    }
                }
                if (!todo.isEmpty()) return;
                cancel();
                running = false;
                then.accept(rows);
            }
        }.runTaskTimer(plugin, 1L, 1L);
        return true;
    }

    private Path dir() {
        return plugin.getDataFolder().toPath().resolve("tracker");
    }

    /** Alte Liste sichern, dann den jetzigen Stand als neuen Nullpunkt speichern. */
    private void reset(CommandSender s, Lang l, List<Row> raw, boolean all) {
        if (!write(s, l, raw, BY_KILLS)) return;   // ohne Sicherung kein Reset
        File file = dir().resolve("reset.yml").toFile();
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        String now = ZonedDateTime.now().format(DATE);
        y.set("zeit_seit", now);
        if (all) y.set("kills_tode_seit", now);
        for (Row r : raw) {
            y.set("spieler." + r.id + ".ticks", r.ticks);
            if (!all) continue;
            y.set("spieler." + r.id + ".kills", r.kills);
            y.set("spieler." + r.id + ".tode", r.deaths);
        }
        try {
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Tracker: " + file + " konnte nicht geschrieben werden: " + e);
            s.sendMessage(Component.text(Messages.t(l, "tracker_failed", String.valueOf(e.getMessage())), NamedTextColor.RED));
            return;
        }
        plugin.getLogger().info("Tracker: " + s.getName() + " hat " + (all ? "Spielzeit, Kills und Tode" : "die Spielzeit") + " von " + raw.size() + " Spielern zurueckgesetzt.");
        s.sendMessage(Component.text(Messages.t(l, all ? "tracker_reset_done_all" : "tracker_reset_done", raw.size()), NamedTextColor.GREEN));
    }

    /** Wert seit dem Reset. Ist die Statistik kleiner als der gemerkte Stand (neue Welt), zaehlt sie ganz. */
    private static long since(long value, long base) {
        return value >= base ? value - base : value;
    }

    private Row row(OfflinePlayer offline) {
        // wer inzwischen online ist, hat die aktuellen Werte im Speicher
        Player online = Bukkit.getPlayer(offline.getUniqueId());
        OfflinePlayer p = online != null ? online : offline;
        String name = plugin.apostles().realName(p.getUniqueId(), p.getName());
        return new Row(p.getUniqueId(), name == null ? p.getUniqueId().toString() : name, p.getStatistic(Statistic.PLAYER_KILLS),
                p.getStatistic(Statistic.DEATHS), p.getStatistic(Statistic.PLAY_ONE_MINUTE));   // heisst so, zaehlt aber Ticks
    }

    private boolean write(CommandSender s, Lang l, List<Row> raw, Comparator<Row> order) {
        YamlConfiguration base = YamlConfiguration.loadConfiguration(dir().resolve("reset.yml").toFile());
        List<Row> rows = new ArrayList<>();
        for (Row r : raw) {
            String k = "spieler." + r.id + ".";
            rows.add(new Row(r.id, r.name, (int) since(r.kills, base.getInt(k + "kills")), (int) since(r.deaths, base.getInt(k + "tode")),
                    since(r.ticks, base.getLong(k + "ticks"))));
        }
        rows.sort(order.thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER));
        ZonedDateTime now = ZonedDateTime.now();
        String[] head = Messages.t(l, "tracker_columns").split("\\|");
        int w = head[0].length();
        for (Row r : rows) w = Math.max(w, r.name.length());
        String fmt = "%4s  %-" + w + "s  %7s  %7s  %12s%n";
        StringBuilder b = new StringBuilder();
        b.append(Messages.t(l, "tracker_title", now.format(DATE), rows.size())).append(System.lineSeparator());
        if (base.isString("zeit_seit")) b.append(Messages.t(l, "tracker_since_time", base.getString("zeit_seit"))).append(System.lineSeparator());
        if (base.isString("kills_tode_seit")) b.append(Messages.t(l, "tracker_since_kills", base.getString("kills_tode_seit"))).append(System.lineSeparator());
        b.append(System.lineSeparator());
        String header = String.format(Locale.ROOT, fmt, "#", head[0], head[1], head[2], head[3]);
        b.append(header).append("-".repeat(header.stripTrailing().length())).append(System.lineSeparator());
        int n = 0;
        for (Row r : rows) {
            long min = r.ticks / 20 / 60;
            b.append(String.format(Locale.ROOT, fmt, ++n, r.name, r.kills, r.deaths, String.format(Locale.ROOT, "%d h %02d min", min / 60, min % 60)));
        }
        Path file = dir().resolve("spieler_" + now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".txt");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, b, StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().warning("Tracker: " + file + " konnte nicht geschrieben werden: " + e);
            s.sendMessage(Component.text(Messages.t(l, "tracker_failed", String.valueOf(e.getMessage())), NamedTextColor.RED));
            return false;
        }
        String shown = "plugins/" + plugin.getDataFolder().getName() + "/tracker/" + file.getFileName();
        s.sendMessage(Component.text(Messages.t(l, "tracker_done", rows.size(), shown), NamedTextColor.GREEN));
        return true;
    }
}
