package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

/** Sprache pro Spieler (gespeichert am Spieler), Abfrage beim ersten Beitritt, /language. */
public final class Languages implements Listener, CommandExecutor, TabCompleter {

    private final ArtifactSMP plugin;
    private final NamespacedKey key;

    public Languages(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "language");
    }

    private String defText;
    private Lang def = Lang.EN;

    public Lang def() {
        String text = plugin.getConfig().getString("language.default", "en");
        if (text != defText) {                       // Config neu geladen
            defText = text;
            def = Lang.parse(text, Lang.EN);
        }
        return def;
    }

    public Lang of(CommandSender s) {
        return s instanceof Player p ? of(p) : def();
    }

    public Lang of(Player p) {
        Lang own = Lang.parse(p.getPersistentDataContainer().get(key, PersistentDataType.STRING), null);
        return own != null ? own : def();
    }

    public boolean chosen(Player p) {
        return p.getPersistentDataContainer().has(key, PersistentDataType.STRING);
    }

    public void set(Player p, Lang l) {
        p.getPersistentDataContainer().set(key, PersistentDataType.STRING, l.code);
        plugin.relocalize(p);
        if (plugin.altars() != null) plugin.altars().updateVisibility(p);
    }

    public void prompt(Player p) {
        Component en = button("[English]", "/language en", Messages.t(Lang.EN, "lang_hover"));
        Component de = button("[Deutsch]", "/language de", Messages.t(Lang.DE, "lang_hover"));
        p.sendMessage(Component.text(Messages.t(Lang.EN, "lang_prompt") + " / " + Messages.t(Lang.DE, "lang_prompt"), NamedTextColor.GOLD));
        p.sendMessage(Component.text("  ").append(en).append(Component.text("   ")).append(de));
    }

    private static Component button(String label, String command, String hover) {
        return Component.text(label, NamedTextColor.GREEN, TextDecoration.BOLD)
                .clickEvent(ClickEvent.runCommand(command))
                .hoverEvent(HoverEvent.showText(Component.text(hover, NamedTextColor.GRAY)));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (chosen(p) || !plugin.getConfig().getBoolean("language.ask_on_first_join", true)) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && !chosen(p)) prompt(p);
        }, 60L);
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] args) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        if (args.length == 0) {
            prompt(p);
            return true;
        }
        Lang l = Lang.parse(args[0], null);
        if (l == null) {
            p.sendMessage(Component.text(Messages.t(of(p), "lang_usage"), NamedTextColor.RED));
            return true;
        }
        set(p, l);
        p.sendMessage(Component.text(Messages.t(l, "lang_set"), NamedTextColor.GREEN));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) for (String o : List.of("en", "de")) if (o.startsWith(args[0].toLowerCase())) out.add(o);
        return out;
    }
}
