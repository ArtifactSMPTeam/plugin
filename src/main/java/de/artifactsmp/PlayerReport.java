package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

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

/**
 * /a tracker [kills|tode|zeit]: alle Spieler, die je auf dem Server waren, mit Kills (nur Spieler), Toden und Spielzeit als .txt.
 * Die Werte kommen aus den Minecraft-Statistiken der Welt - sie gelten also rueckwirkend und auch fuer Offline-Spieler.
 */
final class PlayerReport {

    private static final long BUDGET_NANOS = 10_000_000L;   // hoechstens 10 ms je Tick, damit der Server nicht ruckelt

    private record Row(String name, int kills, int deaths, long ticks) {}

    private final ArtifactSMP plugin;
    private boolean running;

    PlayerReport(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    void command(CommandSender s, Lang l, String[] args) {
        Comparator<Row> order = switch (args.length == 0 ? "kills" : args[0].toLowerCase(Locale.ROOT)) {
            case "kills" -> Comparator.comparingInt(Row::kills).thenComparingLong(Row::ticks).reversed();
            case "tode", "deaths" -> Comparator.comparingInt(Row::deaths).thenComparingLong(Row::ticks).reversed();
            case "zeit", "spielzeit", "time", "playtime" -> Comparator.comparingLong(Row::ticks).reversed();
            default -> null;
        };
        if (order == null) {
            s.sendMessage(Component.text(Messages.t(l, "tracker_usage"), NamedTextColor.RED));
            return;
        }
        if (running) {
            s.sendMessage(Component.text(Messages.t(l, "tracker_running"), NamedTextColor.YELLOW));
            return;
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
                rows.sort(order.thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER));
                write(s, l, rows);
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private static Row row(OfflinePlayer offline) {
        // wer inzwischen online ist, hat die aktuellen Werte im Speicher
        Player online = Bukkit.getPlayer(offline.getUniqueId());
        OfflinePlayer p = online != null ? online : offline;
        String name = p.getName();
        return new Row(name == null ? p.getUniqueId().toString() : name, p.getStatistic(Statistic.PLAYER_KILLS),
                p.getStatistic(Statistic.DEATHS), p.getStatistic(Statistic.PLAY_ONE_MINUTE));   // heisst so, zaehlt aber Ticks
    }

    private void write(CommandSender s, Lang l, List<Row> rows) {
        ZonedDateTime now = ZonedDateTime.now();
        String[] head = Messages.t(l, "tracker_columns").split("\\|");
        int w = head[0].length();
        for (Row r : rows) w = Math.max(w, r.name.length());
        String fmt = "%4s  %-" + w + "s  %7s  %7s  %12s%n";
        StringBuilder b = new StringBuilder();
        b.append(Messages.t(l, "tracker_title", now.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm z", Locale.ROOT)), rows.size()))
                .append(System.lineSeparator()).append(System.lineSeparator());
        String header = String.format(Locale.ROOT, fmt, "#", head[0], head[1], head[2], head[3]);
        b.append(header).append("-".repeat(header.stripTrailing().length())).append(System.lineSeparator());
        int n = 0;
        for (Row r : rows) {
            long min = r.ticks / 20 / 60;
            b.append(String.format(Locale.ROOT, fmt, ++n, r.name, r.kills, r.deaths, String.format(Locale.ROOT, "%d h %02d min", min / 60, min % 60)));
        }
        Path file = plugin.getDataFolder().toPath().resolve("tracker")
                .resolve("spieler_" + now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")) + ".txt");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, b, StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().warning("Tracker: " + file + " konnte nicht geschrieben werden: " + e);
            s.sendMessage(Component.text(Messages.t(l, "tracker_failed", String.valueOf(e.getMessage())), NamedTextColor.RED));
            return;
        }
        String shown = "plugins/" + plugin.getDataFolder().getName() + "/tracker/" + file.getFileName();
        s.sendMessage(Component.text(Messages.t(l, "tracker_done", rows.size(), shown), NamedTextColor.GREEN));
    }
}
