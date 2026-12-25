package de.artifactsmp;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import io.papermc.paper.datacomponent.item.LodestoneTracker;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * /a waffe tracker <waffe>: Leitstein-Kompass, der auf die Waffe zeigt - liegt sie bei einem Spieler, der offline ist, auf dessen Logout-Ort.
 * Ist sie noch nicht gecraftet, zeigt er auf ihren Altar.
 * Dimension und Koordinaten stehen in der Beschreibung. Der Kompass wandert mit, aber nur im Inventar eines Admins.
 */
final class WeaponCompass {

    private static final int OFF_HAND = 40;
    private static final double NEAR = 64;

    private final ArtifactSMP plugin;
    private final NamespacedKey weaponKey, stateKey;

    WeaponCompass(ArtifactSMP plugin) {
        this.plugin = plugin;
        weaponKey = new NamespacedKey(plugin, "tracker");
        stateKey = new NamespacedKey(plugin, "tracker_state");
    }

    void command(CommandSender s, String[] a) {
        Lang l = plugin.languages().of(s);
        if (!(s instanceof Player p)) {
            s.sendMessage(Component.text("Only for players.", NamedTextColor.RED));
            return;
        }
        WeaponType t = a.length == 0 ? null : WeaponType.byId(a[0].toLowerCase(Locale.ROOT));
        if (t == null) {
            s.sendMessage(Component.text(a.length == 0 ? Messages.t(l, "compass_usage") : Messages.t(l, "unknown_weapon", a[0]), NamedTextColor.RED));
            return;
        }
        plugin.tracker().scanOnline();
        WeaponTracker.Spot spot = plugin.tracker().spot(t, p, l);
        if (spot == null) {
            s.sendMessage(plugin.items().displayName(t, l).append(Component.text(": " + nowhere(t, l), NamedTextColor.GRAY)));
            return;
        }
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (weapon(it) != t) continue;
            write(it, t, spot, p, l);
            s.sendMessage(Component.text(Messages.t(l, "compass_have"), NamedTextColor.YELLOW));
            return;
        }
        ItemStack it = new ItemStack(Material.COMPASS);
        it.setData(DataComponentTypes.MAX_STACK_SIZE, 1);
        it.editPersistentDataContainer(c -> c.set(weaponKey, PersistentDataType.STRING, t.id));
        write(it, t, spot, p, l);
        for (ItemStack rest : inv.addItem(it).values()) p.getWorld().dropItemNaturally(p.getLocation(), rest);
        s.sendMessage(Component.text(Messages.t(l, "compass_given"), NamedTextColor.GREEN).append(plugin.items().displayName(t, l)));
    }

    /** Jede Sekunde fuer jeden Spieler mit einem Kompass. */
    void update(Player p) {
        if (!p.hasPermission("artifactsmp.admin")) return;
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            WeaponType t = weapon(it);
            if (t == null) continue;
            Lang l = plugin.languages().of(p);
            WeaponTracker.Spot spot = plugin.tracker().spot(t, p, l);
            // bei jeder Aenderung zuckt die Hand: mit dem Kompass in der Hand bei weiten Zielen nur alle 3 Sekunden
            boolean inHand = i == inv.getHeldItemSlot() || i == OFF_HAND;
            if (inHand && Bukkit.getCurrentTick() / 20 % 3 != 0 && (spot == null || !near(p, spot.at()))) continue;
            write(it, t, spot, p, l);
        }
    }

    private static boolean near(Player p, Location at) {
        return at != null && at.getWorld() == p.getWorld() && at.distanceSquared(p.getLocation()) < NEAR * NEAR;
    }

    private WeaponType weapon(ItemStack it) {
        if (it == null || it.getType() != Material.COMPASS) return null;
        String id = it.getPersistentDataContainer().get(weaponKey, PersistentDataType.STRING);
        return id == null ? null : WeaponType.byId(id);
    }

    private String nowhere(WeaponType t, Lang l) {
        return Messages.t(l, plugin.altars().crafted(t) > 0 ? "compass_unseen" : "compass_nowhere");
    }

    /** s = null: Waffe weder gesehen noch an einem Altar zu haben - dann keine alten Angaben stehen lassen. */
    private void write(ItemStack it, WeaponType t, WeaponTracker.Spot s, Player viewer, Lang l) {
        if (s == null) {
            String text = nowhere(t, l);
            put(it, t, l, l.code + "|" + text, List.of(plain(text, NamedTextColor.GRAY)), null);
            return;
        }
        String dimension = dimension(s, l), coords = s.x() + " " + s.y() + " " + s.z();
        boolean other = s.at() == null || s.at().getWorld() != viewer.getWorld();
        String state = l.code + "|" + dimension + "|" + coords + "|" + s.text() + "|" + other;
        List<Component> lore = new ArrayList<>();
        lore.add(line(Messages.t(l, "compass_dimension"), dimension));
        lore.add(line(Messages.t(l, "compass_coords"), coords));
        lore.add(plain(s.text(), s.color()));
        if (other) lore.add(plain(Messages.t(l, "compass_other_dimension"), NamedTextColor.DARK_GRAY));
        put(it, t, l, state, lore, s.at() == null ? null : new Location(s.at().getWorld(), s.x(), s.y(), s.z()));
    }

    /** Nur schreiben, wenn sich etwas geaendert hat. */
    private void put(ItemStack it, WeaponType t, Lang l, String state, List<Component> lore, Location target) {
        if (state.equals(it.getPersistentDataContainer().get(stateKey, PersistentDataType.STRING))) return;
        it.editPersistentDataContainer(c -> c.set(stateKey, PersistentDataType.STRING, state));
        it.setData(DataComponentTypes.CUSTOM_NAME, plain("Tracker: ", NamedTextColor.WHITE).append(plugin.items().displayName(t, l)));
        it.setData(DataComponentTypes.LORE, ItemLore.lore(lore));
        it.setData(DataComponentTypes.LODESTONE_TRACKER, LodestoneTracker.lodestoneTracker(target, false));      // false = braucht keinen echten Leitstein
    }

    private static Component line(String what, String value) {
        return plain(what + " ", NamedTextColor.GRAY).append(Component.text(value, NamedTextColor.AQUA));
    }

    private static Component plain(String text, TextColor c) {
        return Component.text(text, c).decoration(TextDecoration.ITALIC, false);
    }

    private static String dimension(WeaponTracker.Spot s, Lang l) {
        World w = s.at() == null ? null : s.at().getWorld();
        return switch (w == null ? s.world() : w.getKey().asString()) {
            case "minecraft:overworld" -> l == Lang.DE ? "Oberwelt" : "Overworld";
            case "minecraft:the_nether" -> "Nether";
            case "minecraft:the_end" -> l == Lang.DE ? "Ende" : "The End";
            default -> w == null ? s.world() : w.getName();
        };
    }
}
