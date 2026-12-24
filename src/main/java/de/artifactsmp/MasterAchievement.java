package de.artifactsmp;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.UnsafeValues;
import org.bukkit.advancement.AdvancementProgress;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAdvancementDoneEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Achievement "Master of the Artifacts": bekommt nur der Erste, der alle Waffen gleichzeitig im Inventar hat, danach niemand mehr.
 * Wer es hat, steht in achievements.yml; danach richtet sich, wer es im Spiel hat (nicht umgekehrt).
 * Das Achievement liegt nur im Speicher des Servers, in den Welt-Ordner wird nichts geschrieben.
 */
final class MasterAchievement implements Listener {

    private static final String PATH = "master_of_the_artifacts";
    private static final int ALL = (1 << WeaponType.values().length) - 1;

    private final ArtifactSMP plugin;
    private final NamespacedKey root, master;
    private final File file;
    private UUID winner;
    private String winnerName = "?";
    private long time;
    private boolean unreadable;        // achievements.yml kaputt: lieber niemandem geben als ein zweites Mal
    private boolean failed;            // Server kann das Achievement nicht laden
    private boolean quiet;             // gerade nur nachtragen, keine Chat-Nachricht

    MasterAchievement(ArtifactSMP plugin) {
        this.plugin = plugin;
        root = new NamespacedKey(plugin, "root");
        master = new NamespacedKey(plugin, PATH);
        file = new File(plugin.getDataFolder(), "achievements.yml");
        if (file.exists()) try {
            YamlConfiguration y = new YamlConfiguration();
            y.load(file);
            String id = y.getString(PATH + ".uuid");
            if (id != null) winner = UUID.fromString(id);
            winnerName = y.getString(PATH + ".name", "?");
            time = y.getLong(PATH + ".time");
        } catch (IOException | InvalidConfigurationException | IllegalArgumentException e) {
            unreadable = true;
            plugin.getLogger().severe("achievements.yml ist nicht lesbar, Master of the Artifacts wird nicht vergeben: " + e.getMessage());
        }
        loaded();                                                  // vor dem ersten Beitritt, sonst kennt der Server den gespeicherten Stand nicht
        Bukkit.getOnlinePlayers().forEach(this::syncQuiet);        // /a load mit neuer Version
    }

    /** Jede Sekunde fuer jeden Spieler; sobald es vergeben ist, kostet das nichts mehr. */
    void check(Player p) {
        if (winner != null || unreadable || failed) return;
        // im Kreativmodus kann man sich alles holen, das zaehlt nicht
        if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) return;
        int have = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            WeaponType t = plugin.items().identify(it);
            if (t != null) have |= 1 << t.ordinal();
        }
        if (have != ALL || !loaded()) return;
        winner = p.getUniqueId();
        winnerName = plugin.apostles().realName(p);
        time = System.currentTimeMillis();
        save();
        plugin.getLogger().info("[Achievement] " + winnerName + " hat als Erster alle " + WeaponType.values().length + " Waffen: Master of the Artifacts");
        sync(p);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        if (winner != null) {
            y.set(PATH + ".uuid", winner.toString());
            y.set(PATH + ".name", winnerName);
            y.set(PATH + ".time", time);
        }
        String text = y.saveToString();
        plugin.files().save(file.toPath(), () -> text);
    }

    /** Spielstand an achievements.yml angleichen: der Gewinner hat es, sonst niemand. Der Tab selbst ist fuer alle sichtbar. */
    private void sync(Player p) {
        if (!loaded()) return;
        award(p, root);
        if (unreadable) return;
        if (p.getUniqueId().equals(winner)) award(p, master);
        else {
            AdvancementProgress pr = p.getAdvancementProgress(Bukkit.getAdvancement(master));
            for (String c : List.copyOf(pr.getAwardedCriteria())) pr.revokeCriteria(c);
        }
    }

    private static void award(Player p, NamespacedKey key) {
        AdvancementProgress pr = p.getAdvancementProgress(Bukkit.getAdvancement(key));
        for (String c : List.copyOf(pr.getRemainingCriteria())) pr.awardCriteria(c);
    }

    private void syncQuiet(Player p) {
        quiet = true;
        try {
            sync(p);
        } finally {
            quiet = false;
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        syncQuiet(e.getPlayer());
    }

    /** /minecraft:reload wirft alles weg, was nicht in einem Datapack steht. */
    @EventHandler
    public void onReload(io.papermc.paper.event.server.ServerResourcesReloadedEvent e) {
        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.getOnlinePlayers().forEach(this::syncQuiet));
    }

    /** Auch per /advancement grant bekommt es kein Zweiter. */
    @EventHandler
    public void onDone(PlayerAdvancementDoneEvent e) {
        if (!e.getAdvancement().getKey().equals(master)) return;
        Player p = e.getPlayer();
        boolean wrong = !unreadable && !p.getUniqueId().equals(winner);
        if (quiet || wrong) e.message(null);
        if (wrong) Bukkit.getScheduler().runTask(plugin, () -> syncQuiet(p));
    }

    /** /a achievement [reset] */
    void command(CommandSender s, Lang l, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("reset")) {
            winner = null;
            unreadable = false;
            save();
            Bukkit.getOnlinePlayers().forEach(this::syncQuiet);
            plugin.getLogger().info("[Achievement] Master of the Artifacts zurueckgesetzt von " + s.getName());
            s.sendMessage(Component.text(Messages.t(l, "master_reset"), NamedTextColor.GREEN));
        } else if (failed || unreadable) {
            s.sendMessage(Component.text(Messages.t(l, "master_error"), NamedTextColor.RED));
        } else if (winner == null) {
            s.sendMessage(Component.text(Messages.t(l, "master_free"), NamedTextColor.YELLOW));
        } else {
            String when = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm z").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time));
            s.sendMessage(Component.text(Messages.t(l, "master_taken", winnerName, when), NamedTextColor.GOLD));
        }
    }

    // ---------------------------------------------------------------- Achievement beim Server anmelden

    private boolean loaded() {
        if (failed) return false;
        Map<Key, String> missing = new LinkedHashMap<>();
        if (Bukkit.getAdvancement(root) == null) missing.put(root, json(null, "ArtifactSMP", "Forge the 8 artifact weapons at their altars",
                "{\"id\":\"minecraft:nether_star\"}", "task", false));
        if (Bukkit.getAdvancement(master) == null) missing.put(master, json(root, "Master of the Artifacts", "Be the first to hold all 8 artifact weapons at once",
                icon(WeaponType.DRAGONS_CROSSBOW), "challenge", true));
        if (missing.isEmpty()) return true;
        // der Server liest danach die Achievements aller Spieler neu von der Festplatte
        if (!Bukkit.getOnlinePlayers().isEmpty()) Bukkit.savePlayers();
        UnsafeValues server = Bukkit.getUnsafe();
        try {
            try {
                server.getClass().getMethod("loadAdvancements", Map.class, boolean.class).invoke(server, missing, false);      // false = nicht in die Welt schreiben
            } catch (NoSuchMethodException old) {
                for (Map.Entry<Key, String> e : missing.entrySet()) server.loadAdvancement((NamespacedKey) e.getKey(), e.getValue());
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            failed = true;
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Achievement Master of the Artifacts konnte nicht geladen werden", e);
        }
        return !failed;
    }

    private String icon(WeaponType t) {
        WeaponConfig c = plugin.config(t);
        org.bukkit.Material m = org.bukkit.Material.matchMaterial(c.yaml().getString("item.material", "NETHERITE_SWORD"));
        return "{\"id\":\"" + (m == null ? org.bukkit.Material.NETHERITE_SWORD : m).getKey() + "\",\"components\":{\"minecraft:item_model\":\"" + c.model() + "\"}}";
    }

    private static String json(NamespacedKey parent, String title, String text, String icon, String frame, boolean show) {
        return "{" + (parent == null ? "" : "\"parent\":\"" + parent + "\",")
                + "\"display\":{\"icon\":" + icon + ",\"title\":\"" + title + "\",\"description\":\"" + text + "\",\"frame\":\"" + frame + "\","
                + (parent == null ? "\"background\":\"minecraft:block/polished_blackstone_bricks\"," : "")
                + "\"show_toast\":" + show + ",\"announce_to_chat\":" + show + "},"
                + "\"criteria\":{\"done\":{\"trigger\":\"minecraft:impossible\"}}}";
    }
}
