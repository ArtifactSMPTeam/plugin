package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /waffe give <waffe> [spieler] | list | reload | pack [spieler] */
public final class WeaponCommand implements CommandExecutor, TabCompleter {

    private final ArtifactSMP plugin;

    public WeaponCommand(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (args.length == 0) {
            usage(s, label);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "give" -> give(s, args);
            case "list" -> list(s);
            case "reload" -> {
                if (!admin(s)) return true;
                plugin.reloadAll(s);
            }
            case "pack" -> {
                Player target = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : (s instanceof Player p ? p : null);
                if (target == null) {
                    s.sendMessage(Component.text("Spieler nicht gefunden.", NamedTextColor.RED));
                    return true;
                }
                boolean ok = plugin.packs().send(target);
                s.sendMessage(Component.text(ok ? "Resourcepack gesendet." : "Resourcepack ist nicht eingerichtet (config.yml).",
                        ok ? NamedTextColor.GREEN : NamedTextColor.RED));
            }
            default -> usage(s, label);
        }
        return true;
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission("artifactsmp.admin")) return true;
        s.sendMessage(Component.text("Dafür hast du keine Rechte.", NamedTextColor.RED));
        return false;
    }

    private void usage(CommandSender s, String label) {
        s.sendMessage(Component.text("/" + label + " give <waffe> [spieler] | list | reload | pack [spieler]", NamedTextColor.GRAY));
    }

    private void give(CommandSender s, String[] args) {
        if (!admin(s)) return;
        if (args.length < 2) {
            s.sendMessage(Component.text("Welche Waffe? /waffe list", NamedTextColor.RED));
            return;
        }
        WeaponType t = WeaponType.byId(args[1]);
        if (t == null) {
            s.sendMessage(Component.text("Unbekannte Waffe: " + args[1], NamedTextColor.RED));
            return;
        }
        Player target = args.length >= 3 ? Bukkit.getPlayerExact(args[2]) : (s instanceof Player p ? p : null);
        if (target == null) {
            s.sendMessage(Component.text("Spieler nicht gefunden.", NamedTextColor.RED));
            return;
        }
        ItemStack item = plugin.items().create(t);
        for (ItemStack rest : target.getInventory().addItem(item).values()) target.getWorld().dropItemNaturally(target.getLocation(), rest);
        s.sendMessage(Component.text(t.id + " an " + target.getName() + " gegeben.", NamedTextColor.GREEN));
    }

    private void list(CommandSender s) {
        s.sendMessage(Component.text("Waffen:", NamedTextColor.GOLD));
        for (WeaponType t : WeaponType.values()) {
            String name = plugin.config(t).yaml().getString("item.name", t.id);
            s.sendMessage(Component.text(" - " + t.id + "  ", NamedTextColor.GRAY).append(MiniMessage.miniMessage().deserialize(name)));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String o : List.of("give", "list", "reload", "pack")) if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(o);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            for (WeaponType t : WeaponType.values()) if (t.id.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(t.id);
        } else if ((args.length == 3 && args[0].equalsIgnoreCase("give")) || (args.length == 2 && args[0].equalsIgnoreCase("pack"))) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        }
        return out;
    }
}
