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

/** /a waffe give <waffe> [spieler] | list | wo [waffe] | tracker <waffe> | reload | pack [spieler] | resetcd [spieler] */
public final class WeaponCommand implements CommandExecutor, TabCompleter {

    private final ArtifactSMP plugin;

    public WeaponCommand(ArtifactSMP plugin) {
        this.plugin = plugin;
    }

    private String t(CommandSender s, String key, Object... args) {
        return Messages.t(plugin.languages().of(s), key, args);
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
            case "wo", "where" -> {
                if (!admin(s)) return true;
                plugin.tracker().command(s, java.util.Arrays.copyOfRange(args, 1, args.length));
            }
            case "tracker", "track", "kompass", "compass" -> {
                if (!admin(s)) return true;
                plugin.compass().command(s, java.util.Arrays.copyOfRange(args, 1, args.length));
            }
            case "resetcd" -> {
                if (!admin(s)) return true;
                Player target = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : (s instanceof Player p ? p : null);
                if (target == null) {
                    s.sendMessage(Component.text(t(s, "player_not_found"), NamedTextColor.RED));
                    return true;
                }
                plugin.cooldowns().clear(target);
                s.sendMessage(Component.text(t(s, "cooldowns_reset", target.getName()), NamedTextColor.GREEN));
            }
            case "reload" -> {
                if (!admin(s)) return true;
                plugin.reloadAll(s);
            }
            case "pack" -> {
                Player target = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : (s instanceof Player p ? p : null);
                if (target == null) {
                    s.sendMessage(Component.text(t(s, "player_not_found"), NamedTextColor.RED));
                    return true;
                }
                boolean ok = plugin.packs().send(target);
                s.sendMessage(Component.text(ok ? t(s, "pack_sent") : t(s, "pack_not_ready"),
                        ok ? NamedTextColor.GREEN : NamedTextColor.RED));
            }
            default -> usage(s, label);
        }
        return true;
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission("artifactsmp.admin")) return true;
        s.sendMessage(Component.text(t(s, "no_permission"), NamedTextColor.RED));
        return false;
    }

    private void usage(CommandSender s, String label) {
        s.sendMessage(Component.text(t(s, "usage", label), NamedTextColor.GRAY));
    }

    private void give(CommandSender s, String[] args) {
        if (!admin(s)) return;
        if (args.length < 2) {
            s.sendMessage(Component.text(t(s, "which_weapon", "waffe"), NamedTextColor.RED));
            return;
        }
        WeaponType t = WeaponType.byId(args[1]);
        if (t == null) {
            s.sendMessage(Component.text(t(s, "unknown_weapon", args[1]), NamedTextColor.RED));
            return;
        }
        Player target = args.length >= 3 ? Bukkit.getPlayerExact(args[2]) : (s instanceof Player p ? p : null);
        if (target == null) {
            s.sendMessage(Component.text(t(s, "player_not_found"), NamedTextColor.RED));
            return;
        }
        ItemStack item = plugin.items().create(t, plugin.languages().of(target));
        for (ItemStack rest : target.getInventory().addItem(item).values()) target.getWorld().dropItemNaturally(target.getLocation(), rest);
        s.sendMessage(Component.text(t(s, "given", t.id, target.getName()), NamedTextColor.GREEN));
    }

    private void list(CommandSender s) {
        s.sendMessage(Component.text(t(s, "weapons"), NamedTextColor.GOLD));
        for (WeaponType t : WeaponType.values()) {
            String name = plugin.config(t).loc("item.name", plugin.languages().of(s), t.id);
            s.sendMessage(Component.text(" - " + t.id + "  ", NamedTextColor.GRAY).append(MiniMessage.miniMessage().deserialize(name)));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String o : List.of("give", "list", "wo", "tracker", "reload", "pack", "resetcd")) if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(o);
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("wo") || args[0].equalsIgnoreCase("where")
                || args[0].equalsIgnoreCase("tracker"))) {
            for (WeaponType t : WeaponType.values()) if (t.id.startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(t.id);
        } else if ((args.length == 3 && args[0].equalsIgnoreCase("give")) || (args.length == 2 && (args[0].equalsIgnoreCase("pack") || args[0].equalsIgnoreCase("resetcd")))) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        }
        return out;
    }
}
