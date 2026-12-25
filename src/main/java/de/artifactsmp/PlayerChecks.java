package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;

/**
 * Alle regelmaessigen Pruefungen der Spieler in einem Rundgang: Jeder ist alle 10 Ticks dran, aber pro Tick nur ein Zehntel der Spieler.
 * Das Inventar wird dabei einmal durchgesehen; die einzelnen Pruefungen laufen nur, wenn etwas dabei ist, das sie angeht.
 */
final class PlayerChecks implements Listener {

    private static final int GROUPS = 10;
    private static final int WEAPON = 1, MACE = 2, COMPASS = 4, CRYSTAL = 8, GAPPLE = 16, BUNDLE = 32;

    private static final class Entry {
        final Player player;
        int round;

        Entry(Player player, int round) {
            this.player = player;
            this.round = round;
        }
    }

    private final ArtifactSMP plugin;
    private final BanManager bans;
    private final ItemLimit crystals, gapples;
    private final List<List<Entry>> groups = new ArrayList<>();
    private final byte[] kinds = new byte[Material.values().length];       // Item-Art -> fuer welche Pruefungen sie wichtig ist
    private int tick, joined;

    PlayerChecks(ArtifactSMP plugin, BanManager bans, ItemLimit crystals, ItemLimit gapples) {
        this.plugin = plugin;
        this.bans = bans;
        this.crystals = crystals;
        this.gapples = gapples;
        for (int i = 0; i < GROUPS; i++) groups.add(new ArrayList<>());
        configChanged();
        Bukkit.getOnlinePlayers().forEach(this::add);
    }

    /** nach dem Neuladen der Waffen-Configs: welche Item-Arten koennen Waffen sein? */
    void configChanged() {
        Arrays.fill(kinds, (byte) 0);
        for (Material m : plugin.items().materials()) kinds[m.ordinal()] |= WEAPON;
        for (Material m : ItemScan.BUNDLES) kinds[m.ordinal()] |= BUNDLE;
        kinds[Material.MACE.ordinal()] |= MACE;
        kinds[Material.COMPASS.ordinal()] |= COMPASS;
        kinds[Material.END_CRYSTAL.ordinal()] |= CRYSTAL;
        kinds[Material.ENCHANTED_GOLDEN_APPLE.ordinal()] |= GAPPLE;
    }

    private void add(Player p) {
        List<Entry> smallest = groups.get(0);
        for (List<Entry> g : groups) if (g.size() < smallest.size()) smallest = g;
        smallest.add(new Entry(p, joined++ % 20));          // versetzt anfangen, damit auch die selteneren Pruefungen verteilt sind
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent e) {
        add(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        for (List<Entry> g : groups) g.removeIf(x -> x.player.equals(e.getPlayer()));
    }

    void tick() {
        List<Entry> group = groups.get(tick++ % GROUPS);
        for (int i = 0; i < group.size(); i++) {
            Entry e = group.get(i);
            try {
                check(e.player, e.round++);
            } catch (RuntimeException ex) {
                plugin.getLogger().log(Level.WARNING, "Pruefung von " + e.player.getName() + " fehlgeschlagen", ex);
            }
        }
    }

    private void check(Player p, int round) {
        ItemStack[] inventory = p.getInventory().getContents();              // die echten Items, keine Kopien
        int seen = 0, weapons = 0;                                           // weapons: ein Bit fuer jede Waffe, die er dabei hat
        for (ItemStack it : inventory) {
            int k = it == null ? 0 : kinds[it.getType().ordinal()];
            if (k == 0) continue;
            seen |= k;
            WeaponType t = (k & WEAPON) == 0 ? null : plugin.items().identify(it);
            if (t != null) weapons |= 1 << t.ordinal();
        }
        if (round % 4 == 0) {                                                // alle 2 Sekunden: Banns und Hoechstzahlen
            bans.check(p, inventory);
            int held = seen | kinds[p.getItemOnCursor().getType().ordinal()];
            if ((held & (CRYSTAL | BUNDLE)) != 0) crystals.enforce(p);
            if ((held & (GAPPLE | BUNDLE)) != 0) gapples.enforce(p);
        }
        if (round % 2 == 1) {                                                // jede Sekunde: Texte in der Sprache des Spielers, Achievement, Waffen-Kompass
            if (weapons != 0) {
                plugin.items().relocalize(p, inventory);
                plugin.achievement().check(p, weapons);
            }
            if ((seen & MACE) != 0) plugin.maces().relocalize(p);
            if ((seen & COMPASS) != 0) plugin.compass().update(p);
        }
        if (round % 20 == 10) plugin.tracker().scan(p);                      // alle 10 Sekunden: wo sind die Waffen?
        if (weapons != 0) for (WeaponHandler h : plugin.handlers()) if ((weapons & 1 << h.type().ordinal()) != 0) h.visit(p);
    }
}
