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
 * /a – alle Admin-Befehle an einer Stelle:
 *   /a waffe|weapon give|list|wo|tracker|pack|resetcd ...
 *   /a item give <item> [spieler] [anzahl] | item list
 *   /a altar place|remove|reset|list ...
 *   /a cooldown an|aus|status [spieler|all] | show [spieler]
 *   /a tracker [kills|tode|zeit]  (Spielerliste als .txt) | tracker reset [alles] | tracker confirm
 *   /a achievement [reset]  (wer hat Master of the Artifacts?)
 *   /a struktur ...  (wie /astructure, z. B. struktur rotate <id> <grad>)
 *   /a menu  (Admin-Menue der Waffen)
 *   /a load
 */
public final class ArtifactCommand implements CommandExecutor, TabCompleter {

    private final ArtifactSMP plugin;
    private final WeaponCommand weapons;
    private final PlayerReport report;

    public ArtifactCommand(ArtifactSMP plugin, WeaponCommand weapons) {
        this.plugin = plugin;
        this.weapons = weapons;
        this.report = new PlayerReport(plugin);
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
            case "cooldown", "cooldowns", "cd" -> cooldown(s, rest);
            case "debug" -> {
                boolean on = rest.length == 0 ? !plugin.getConfig().getBoolean("debug.resourcepack", true)
                        : rest[0].equalsIgnoreCase("on") || rest[0].equalsIgnoreCase("an");
                plugin.getConfig().set("debug.resourcepack", on);
                plugin.saveConfig();
                s.sendMessage(Component.text(Messages.t(lang(s), on ? "debug_on" : "debug_off"), on ? NamedTextColor.YELLOW : NamedTextColor.GREEN));
            }
            case "load", "reload" -> plugin.reloadAll(s);
            case "rules", "regeln", "rule" -> rules(s, rest);
            case "struktur", "strukturen", "structure", "structures", "struckture", "structur" -> plugin.structures().onCommand(s, cmd, "a struktur", rest);
            case "achievement", "achievements", "advancement", "erfolg" -> plugin.achievement().command(s, lang(s), rest);
            case "apostel", "apostle" -> plugin.apostles().command(s, rest);
            case "tracker", "spieler", "players" -> report.command(s, lang(s), rest);
            case "menu", "menue", "gui" -> {
                if (s instanceof Player p) plugin.adminMenu().open(p);
                else s.sendMessage(Component.text("Only for players.", NamedTextColor.RED));
            }
            default -> s.sendMessage(Component.text(Messages.t(lang(s), "artifact_help"), NamedTextColor.GRAY));
        }
        return true;
    }

    /** /a rules on|off|status: alle Beschraenkungen (Bans, Kristall-Limit, Streitkolben-Regeln, Kampfmodus) an/aus. */
    private void rules(CommandSender s, String[] a) {
        Lang l = lang(s);
        String mode = a.length >= 1 ? a[0].toLowerCase(Locale.ROOT) : "status";
        Boolean on = switch (mode) {
            case "on", "an", "enable", "true" -> true;
            case "off", "aus", "disable", "false" -> false;
            default -> null;
        };
        if (on == null) {
            s.sendMessage(Component.text(Messages.t(l, plugin.rulesOn() ? "rules_status_on" : "rules_status_off"), plugin.rulesOn() ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            return;
        }
        plugin.setRules(on);
        for (Player p : Bukkit.getOnlinePlayers())
            p.sendMessage(Component.text(Messages.t(plugin.languages().of(p), on ? "rules_on" : "rules_off"), on ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        if (!(s instanceof Player)) s.sendMessage(Component.text(Messages.t(l, on ? "rules_on" : "rules_off")));
    }

    private void cooldown(CommandSender s, String[] a) {
        Lang l = lang(s);
        Cooldowns cd = plugin.cooldowns();
        String mode = a.length >= 1 ? a[0].toLowerCase(Locale.ROOT) : "";
        if (mode.equals("show") || mode.equals("anzeigen") || mode.equals("bossbar")) {
            Player t = a.length >= 2 ? Bukkit.getPlayerExact(a[1]) : (s instanceof Player pl ? pl : null);
            if (t == null) {
                s.sendMessage(Component.text(Messages.t(l, "player_not_found"), NamedTextColor.RED));
                return;
            }
            boolean on = cd.toggleBars(t.getUniqueId());
            s.sendMessage(Component.text(Messages.t(l, on ? "cd_bars_on" : "cd_bars_off", t.getName()), on ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            return;
        }
        if (mode.equals("status") || mode.equals("list")) {
            List<String> names = new ArrayList<>();
            for (java.util.UUID u : cd.disabledPlayers()) {
                String n = Bukkit.getOfflinePlayer(u).getName();
                names.add(n == null ? u.toString() : n);
            }
            String all = cd.disabledForAll() ? (l == Lang.DE ? "AUS" : "OFF") : (l == Lang.DE ? "an" : "on");
            s.sendMessage(Component.text(Messages.t(l, "cd_status", all, names.isEmpty() ? "-" : String.join(", ", names)), NamedTextColor.GOLD));
            return;
        }
        Boolean off = switch (mode) {
            case "off", "aus", "disable", "false" -> true;
            case "on", "an", "enable", "true" -> false;
            default -> null;
        };
        if (off == null) {
            s.sendMessage(Component.text(Messages.t(l, "cd_usage"), NamedTextColor.GRAY));
            return;
        }
        String who = a.length >= 2 ? a[1] : (s instanceof Player ? s.getName() : "all");
        if (who.equalsIgnoreCase("all") || who.equalsIgnoreCase("alle") || who.equals("*")) {
            cd.setForAll(off);
            s.sendMessage(Component.text(Messages.t(l, off ? "cd_off_all" : "cd_on_all"), off ? NamedTextColor.YELLOW : NamedTextColor.GREEN));
            return;
        }
        org.bukkit.OfflinePlayer target = Bukkit.getPlayerExact(who);
        if (target == null) target = Bukkit.getOfflinePlayerIfCached(who);
        if (target == null) {
            s.sendMessage(Component.text(Messages.t(l, "player_not_found"), NamedTextColor.RED));
            return;
        }
        cd.set(target.getUniqueId(), off);
        String name = target.getName() == null ? who : target.getName();
        s.sendMessage(Component.text(Messages.t(l, off ? "cd_off_player" : "cd_on_player", name), off ? NamedTextColor.YELLOW : NamedTextColor.GREEN));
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
            for (String o : List.of("waffe", "item", "altar", "cooldown", "rules", "tracker", "achievement", "apostel", "struktur", "menu", "debug", "load")) if (o.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(o);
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
            case "struktur", "strukturen", "structure", "structures", "struckture", "structur" -> {
                return plugin.structures().onTabComplete(s, cmd, alias, rest);
            }
            case "tracker", "spieler", "players" -> {
                if (rest.length == 1) for (String o : List.of("kills", "tode", "zeit", "reset", "confirm")) if (o.startsWith(rest[0].toLowerCase(Locale.ROOT))) out.add(o);
                if (rest.length == 2 && rest[0].equalsIgnoreCase("reset") && "alles".startsWith(rest[1].toLowerCase(Locale.ROOT))) out.add("alles");
            }
            case "apostel", "apostle" -> {
                return plugin.apostles().onTabComplete(s, cmd, alias, rest);
            }
            case "achievement", "achievements", "advancement", "erfolg" -> {
                if (rest.length == 1 && "reset".startsWith(rest[0].toLowerCase(Locale.ROOT))) out.add("reset");
            }
            case "debug", "rules", "regeln" -> {
                if (rest.length == 1) for (String o : List.of("an", "aus", "on", "off", "status")) if (o.startsWith(rest[0].toLowerCase(Locale.ROOT))) out.add(o);
            }
            case "cooldown", "cooldowns", "cd" -> {
                if (rest.length == 1) {
                    for (String o : List.of("aus", "an", "off", "on", "show", "status")) if (o.startsWith(rest[0].toLowerCase(Locale.ROOT))) out.add(o);
                } else if (rest.length == 2 && !rest[0].equalsIgnoreCase("status")) {
                    if (!rest[0].equalsIgnoreCase("show") && "all".startsWith(rest[1].toLowerCase(Locale.ROOT))) out.add("all");
                    for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().toLowerCase(Locale.ROOT).startsWith(rest[1].toLowerCase(Locale.ROOT))) out.add(p.getName());
                }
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
