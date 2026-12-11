package de.artifactsmp;

import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

/** Hauptklasse: laedt die Waffen-Configs, registriert Faehigkeiten, Listener, Befehl und Resourcepack. */
public final class ArtifactSMP extends JavaPlugin {

    private final Map<WeaponType, WeaponConfig> configs = new EnumMap<>(WeaponType.class);
    private final Map<WeaponType, WeaponHandler> handlers = new EnumMap<>(WeaponType.class);
    private Cooldowns cooldowns;
    private StunManager stun;
    private FallGuard fallGuard;
    private WeaponItems items;
    private RewindManager rewind;
    private ResourcePackManager packs;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        addNewConfigKeys();
        reloadWeaponConfigs();
        cooldowns = new Cooldowns();
        stun = new StunManager(this);
        fallGuard = new FallGuard();
        items = new WeaponItems(this);
        rewind = new RewindManager(this);

        register(new BergspalterHandler(this));
        register(new KatanaHandler(this));
        register(new DonnerhammerHandler(this));
        register(new ScytheHandler(this));
        register(new ZepterHandler(this));
        register(new ShadowBladeHandler(this));

        getServer().getPluginManager().registerEvents(new AbilityListener(this), this);
        getServer().getPluginManager().registerEvents(new MaceManager(this), this);
        packs = new ResourcePackManager(this);
        packs.start();
        getServer().getPluginManager().registerEvents(packs, this);

        PluginCommand cmd = getCommand("waffe");
        if (cmd != null) {
            WeaponCommand wc = new WeaponCommand(this);
            cmd.setExecutor(wc);
            cmd.setTabCompleter(wc);
        }
        PluginCommand load = getCommand("load");
        if (load != null) {
            load.setExecutor((sender, c, label, args) -> {
                if (!sender.hasPermission("artifactsmp.admin")) {
                    sender.sendMessage(net.kyori.adventure.text.Component.text("Dafür hast du keine Rechte.",
                            net.kyori.adventure.text.format.NamedTextColor.RED));
                    return true;
                }
                reloadAll(sender);
                return true;
            });
            load.setTabCompleter((sender, c, label, args) -> java.util.List.of());
        }

        long interval = Math.max(10L, getConfig().getLong("rewind.snapshot_interval_seconds", 60L)) * 20L;
        getServer().getScheduler().runTaskTimer(this, () -> rewind.snapshotAll(), 100L, interval);
        getServer().getScheduler().runTaskTimer(this, () -> handlers.values().forEach(WeaponHandler::tick), 20L, 10L);
        getLogger().info("ArtifactSMP aktiv - " + handlers.size() + " Waffen geladen.");
    }

    @Override
    public void onDisable() {
        handlers.values().forEach(WeaponHandler::shutdown);
        if (packs != null) packs.stop();
    }

    /** /load und /waffe reload: Configs, Waffen-Configs und Resourcepack ohne Neustart neu laden. */
    public void reloadAll(org.bukkit.command.CommandSender s) {
        net.kyori.adventure.text.format.NamedTextColor g = net.kyori.adventure.text.format.NamedTextColor.GREEN;
        net.kyori.adventure.text.format.NamedTextColor y = net.kyori.adventure.text.format.NamedTextColor.YELLOW;
        saveDefaultConfig();
        reloadConfig();
        addNewConfigKeys();
        reloadWeaponConfigs();
        String oldHash = packs == null ? "" : packs.hash();
        if (packs != null) {
            packs.stop();
            packs.start();
        }
        int items = 0;
        int resent = 0;
        boolean packChanged = packs != null && packs.ready() && !packs.hash().equals(oldHash);
        for (org.bukkit.entity.Player p : getServer().getOnlinePlayers()) {
            items += this.items.refresh(p);
            if (packChanged && packs.send(p)) resent++;
        }
        if (s == null) return;
        s.sendMessage(net.kyori.adventure.text.Component.text("ArtifactSMP neu geladen:", g));
        s.sendMessage(net.kyori.adventure.text.Component.text(" - config.yml + " + configs.size() + " Waffen-Configs", g));
        s.sendMessage(net.kyori.adventure.text.Component.text(" - " + items + " Waffen in Inventaren aktualisiert", g));
        s.sendMessage(net.kyori.adventure.text.Component.text(" - Resourcepack: " + (packs == null ? "-" : packs.status()),
                packs != null && packs.ready() ? g : y));
        if (packChanged) s.sendMessage(net.kyori.adventure.text.Component.text(" - neues Pack an " + resent + " Spieler gesendet", g));
    }

    /** Neue Einstellungen aus Plugin-Updates in die bestehende config.yml schreiben (vorhandene Werte bleiben). */
    private void addNewConfigKeys() {
        getConfig().options().copyDefaults(true);
        saveConfig();
    }

    private void reloadWeaponConfigs() {
        for (WeaponType t : WeaponType.values()) configs.put(t, WeaponConfig.load(this, t));
    }

    private void register(WeaponHandler h) {
        handlers.put(h.type(), h);
    }

    public WeaponConfig config(WeaponType t) { return configs.get(t); }
    public WeaponHandler handler(WeaponType t) { return handlers.get(t); }
    public Collection<WeaponHandler> handlers() { return handlers.values(); }
    public Cooldowns cooldowns() { return cooldowns; }
    public StunManager stun() { return stun; }
    public FallGuard fallGuard() { return fallGuard; }
    public WeaponItems items() { return items; }
    public RewindManager rewind() { return rewind; }
    public ResourcePackManager packs() { return packs; }
}
