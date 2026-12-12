package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * /artifact – alle Admin-Befehle an einer Stelle:
 *   /artifact waffe|weapon give|list|pack|resetcd ...
 *   /artifact item give <item> [spieler] [anzahl] | item list
 *   /artifact altar place|remove|reset|list ...
 *   /artifact load
 */
public final class ArtifactCommand implements CommandExecutor, TabCompleter {

    private final ArtifactSMP plugin;
    private final WeaponCommand weapons;

    public ArtifactCommand(ArtifactSMP plugin, WeaponCommand weapons) {
        this.plugin = plugin;
        this.weapons = weapons;
    }

    private Lang lang(CommandSender s) {
        return plugin.languages().of(s);
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (!s.hasPermission("artifactsmp.admin")) {
            s.sendMessage(Component.text(Messages.t(lang(s), "no_permission"), NamedTextColor.RED));
            return true;
        }
        if (args.length == 0) {
            s.sendMessage(Component.text(Messages.t(lang(s), "artifact_help"), NamedTextColor.GRAY));
            return true;
        }
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "waffe", "waffen", "weapon", "weapons" -> weapons.onCommand(s, cmd, "artifact waffe", rest);
            case "altar", "altare", "altars" -> plugin.altars().onCommand(s, cmd, "artifact altar", rest);
            case "item", "items" -> item(s, rest);
            case "load", "reload" -> plugin.reloadAll(s);
            default -> s.sendMessage(Component.text(Messages.t(lang(s), "artifact_help"), NamedTextColor.GRAY));
        }
        return true;
    }

    private void item(CommandSender s, String[] a) {
        Lang l = lang(s);
        if (a.length >= 1 && a[0].equalsIgnoreCase("list")) {
            s.sendMessage(Component.text(String.join(", ", IngredientItems.DEFS.keySet()), NamedTextColor.GOLD));
            return;
        }
        if (a.length < 2 || !a[0].equalsIgnoreCase("give")) {
            s.sendMessage(Component.text(Messages.t(l, "item_usage"), NamedTextColor.GRAY));
            return;
        }
        String id = a[1].toLowerCase(Locale.ROOT);
        if (!IngredientItems.DEFS.containsKey(id)) {
            s.sendMessage(Component.text(Messages.t(l, "item_unknown", a[1]), NamedTextColor.RED));
            return;
        }
        Player target = a.length >= 3 ? Bukkit.getPlayerExact(a[2]) : (s instanceof Player p ? p : null);
        if (target == null) {
            s.sendMessage(Component.text(Messages.t(l, "player_not_found"), NamedTextColor.RED));
            return;
        }
        int n = 1;
        if (a.length >= 4) {
            try {
                n = Math.max(1, Math.min(64, Integer.parseInt(a[3])));
            } catch (NumberFormatException ignored) {
            }
        }
        Lang tl = plugin.languages().of(target);
        for (int i = 0; i < n; i++) {
            ItemStack it = plugin.ingredients().create(id, tl);
            for (ItemStack rest : target.getInventory().addItem(it).values()) target.getWorld().dropItemNaturally(target.getLocation(), rest);
        }
        String name = tl == Lang.DE ? IngredientItems.DEFS.get(id).nameDe() : IngredientItems.DEFS.get(id).nameEn();
        s.sendMessage(Component.text(Messages.t(l, "item_given", n, name, target.getName()), NamedTextColor.GREEN));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] args) {
        if (!s.hasPermission("artifactsmp.admin")) return List.of();
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String o : List.of("waffe", "item", "altar", "load")) if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(o);
            return out;
        }
        String[] rest = Arrays.copyOfRange(args, 1, args.length);
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "waffe", "waffen", "weapon", "weapons" -> {
                List<String> r = weapons.onTabComplete(s, cmd, alias, rest);
                return r == null ? List.of() : r;
            }
            case "altar", "altare", "altars" -> {
                return plugin.altars().onTabComplete(s, cmd, alias, rest);
            }
            case "item", "items" -> {
                if (rest.length == 1) {
                    for (String o : List.of("give", "list")) if (o.startsWith(rest[0].toLowerCase(Locale.ROOT))) out.add(o);
                } else if (rest.length == 2 && rest[0].equalsIgnoreCase("give")) {
                    for (String o : IngredientItems.DEFS.keySet()) if (o.startsWith(rest[1].toLowerCase(Locale.ROOT))) out.add(o);
                } else if (rest.length == 3 && rest[0].equalsIgnoreCase("give")) {
                    for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase(Locale.ROOT).startsWith(rest[2].toLowerCase(Locale.ROOT))) out.add(p.getName());
                }
            }
            default -> {
            }
        }
        return out;
    }
}
