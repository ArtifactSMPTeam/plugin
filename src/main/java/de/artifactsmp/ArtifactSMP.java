package de.artifactsmp;

import org.bukkit.Material;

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
    private CooldownBars cooldownBars;
    private StunManager stun;
    private FallGuard fallGuard;
    private WeaponItems items;
    private ResourcePackManager packs;
    private long jarStamp;
    private IngredientItems ingredients;
    private AltarManager altars;
    private NametagManager nametags;
    private Languages languages;
    private MaceManager maces;
    private CombatManager combat;
    private de.artifactsmp.structures.StructuresPlugin structures;
    private TempBlocks tempBlocks;
    private PlayerChecks checks;
    private WeaponTracker tracker;
    private AdminMenu adminMenu;
    private MasterAchievement achievement;
    private WeaponCompass compass;
    private final Apostles apostles = new Apostles(this);
    private FastConfig config;
    private String configError;        // Zeile des Tippfehlers in config.yml, null = in Ordnung
    private FileSaver files;

    @Override
    public org.bukkit.configuration.file.FileConfiguration getConfig() {
        if (config == null) reloadConfig();
        return config;
    }

    @Override
    public void reloadConfig() {
        FastConfig c = new FastConfig();
        configError = null;
        try {
            java.io.File f = new java.io.File(getDataFolder(), "config.yml");
            if (f.exists()) c.load(f);
        } catch (java.io.IOException | org.bukkit.configuration.InvalidConfigurationException e) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("line (\\d+), column").matcher(String.valueOf(e.getMessage()));
            configError = "?";
            while (m.find()) configError = m.group(1);
            getLogger().severe("config.yml ist fehlerhaft (Zeile " + configError + "), die Datei bleibt unveraendert und es gelten "
                    + (config == null ? "die Standardwerte" : "die bisherigen Werte") + ": " + e.getMessage());
            if (config != null) return;
        }
        try (java.io.InputStream in = getResource("config.yml")) {
            if (in != null) c.setDefaults(org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                    new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.io.IOException e) {
            getLogger().warning("Standard-Config nicht lesbar: " + e);
        }
        config = c;
    }

    /** Eine Datei mit Tippfehler nie ueberschreiben, sonst waeren alle eigenen Einstellungen weg. */
    @Override
    public void saveConfig() {
        if (configError != null) getLogger().warning("config.yml nicht gespeichert, erst den Fehler in Zeile " + configError + " beheben und /a load eingeben");
        else super.saveConfig();
    }

    @Override
    public void onEnable() {
        jarStamp = getFile().lastModified();
        files = new FileSaver(getLogger());
        // alte, liegengebliebene Jars dieses Plugins wegraeumen (sonst laedt der Server beim Neustart evtl. die falsche)
        for (java.io.File f : HotSwap.leftovers(this, getFile())) HotSwap.moveToOld(f, getDataFolder(), getLogger());
        saveDefaultConfig();
        addNewConfigKeys();
        reloadWeaponConfigs();
        languages = new Languages(this);
        cooldowns = new Cooldowns(new java.io.File(getDataFolder(), "cooldowns.yml"));
        stun = new StunManager(this);
        fallGuard = new FallGuard();
        items = new WeaponItems(this);
        new Particles().start(this);
        getServer().getPluginManager().registerEvents(apostles, this);
        tempBlocks = new TempBlocks(this);
        tempBlocks.load();
        getServer().getPluginManager().registerEvents(new CrystalLimit(this), this);
        // hoechstens 8 Endkristalle und 4 verzauberte Goldaepfel (OP-Gapples) im Inventar
        ItemLimit crystals = new ItemLimit(this, Material.END_CRYSTAL, "end_crystals.max_in_inventory", 8, "crystal_limit");
        ItemLimit gapples = new ItemLimit(this, Material.ENCHANTED_GOLDEN_APPLE, "enchanted_golden_apples.max_in_inventory", 4, "gap_limit");
        getServer().getPluginManager().registerEvents(crystals, this);
        getServer().getPluginManager().registerEvents(gapples, this);
        tracker = new WeaponTracker(this);
        getServer().getPluginManager().registerEvents(tracker, this);
        tracker.load();
        adminMenu = new AdminMenu(this);
        getServer().getPluginManager().registerEvents(adminMenu, this);

        register(new BergspalterHandler(this));
        register(new KatanaHandler(this));
        register(new DonnerhammerHandler(this));
        register(new ScytheHandler(this));
        register(new ZepterHandler(this));
        ShadowBladeHandler shadow = new ShadowBladeHandler(this);
        register(shadow);
        getServer().getPluginManager().registerEvents(shadow, this);
        CrossbowHandler crossbow = new CrossbowHandler(this);
        register(crossbow);
        getServer().getPluginManager().registerEvents(crossbow, this);
        TridentHandler trident = new TridentHandler(this);
        register(trident);
        getServer().getPluginManager().registerEvents(trident, this);

        getServer().getPluginManager().registerEvents(new AbilityListener(this), this);
        getServer().getPluginManager().registerEvents(new JoinHint(this), this);
        getServer().getPluginManager().registerEvents(new ZeitlupeKnockback(this), this);
        combat = new CombatManager(this);
        getServer().getPluginManager().registerEvents(combat, this);
        BanManager bans = new BanManager(this);
        getServer().getPluginManager().registerEvents(bans, this);
        maces = new MaceManager(this);
        getServer().getPluginManager().registerEvents(maces, this);
        getServer().getPluginManager().registerEvents(languages, this);
        TrustManager trust = new TrustManager(this);
        for (String c : new String[]{"trust", "untrust"}) {
            PluginCommand pc = getCommand(c);
            if (pc != null) {
                pc.setExecutor(trust);
                pc.setTabCompleter(trust);
            }
        }
        PluginCommand langCmd = getCommand("language");
        if (langCmd != null) {
            langCmd.setExecutor(languages);
            langCmd.setTabCompleter(languages);
        }
        achievement = new MasterAchievement(this);
        compass = new WeaponCompass(this);
        getServer().getPluginManager().registerEvents(achievement, this);
        checks = new PlayerChecks(this, bans, crystals, gapples);
        getServer().getPluginManager().registerEvents(checks, this);
        nametags = new NametagManager(this);
        getServer().getPluginManager().registerEvents(nametags, this);
        ingredients = new IngredientItems(this);
        getServer().getPluginManager().registerEvents(ingredients, this);
        ingredients.registerRecipes();
        altars = new AltarManager(this);
        // Strukturen (frueher eigenes Plugin ArtifactSMP-Structures) - werden nur per /astructure gebaut
        try {
            structures = new de.artifactsmp.structures.StructuresPlugin(this);
            structures.enable();
        } catch (Throwable t) {
            getLogger().log(java.util.logging.Level.SEVERE, "Strukturen konnten nicht gestartet werden", t);
        }
        getServer().getPluginManager().registerEvents(altars, this);
        altars.load();
        RecipeMenu recipeMenu = new RecipeMenu(this);
        getServer().getPluginManager().registerEvents(recipeMenu, this);
        PluginCommand recipesCmd = getCommand("rezepte");
        if (recipesCmd != null) {
            recipesCmd.setExecutor(recipeMenu);
            recipesCmd.setTabCompleter(recipeMenu);
        }
        // Altar-Animation/Partikel nur, wenn die Welt laeuft: bei /tick freeze stehen sie still wie alles andere
        // (der Plugin-Scheduler laeuft sonst in Echtzeit weiter und Partikel stauen sich)
        getServer().getScheduler().runTaskTimer(this, () -> {
            if (getServer().getServerTickManager().isRunningNormally()) altars.tick();
        }, 20L, 1L);
        cooldownBars = new CooldownBars(this);
        packs = new ResourcePackManager(this);
        packs.start();
        getServer().getPluginManager().registerEvents(packs, this);

        // Beitritt mit neueren Minecraft-Versionen (ViaVersion)
        new NewerClients(this).start();

        // alle Admin-Befehle unter /a
        PluginCommand art = getCommand("a");
        if (art != null) {
            ArtifactCommand ac = new ArtifactCommand(this, new WeaponCommand(this));
            art.setExecutor(ac);
            art.setTabCompleter(ac);
        }

        getServer().getScheduler().runTaskTimer(this, this::tick, 20L, 1L);
        getLogger().info("ArtifactSMP aktiv - " + handlers.size() + " Waffen geladen.");
        afterHotSwap();
    }

    private int ticks;

    /** Alles Regelmaessige: die Spieler reihum, der Rest auf verschiedene Ticks verteilt, damit nie alles zusammenkommt. */
    private void tick() {
        int t = ticks++;
        checks.tick();
        switch (t % 5) {
            case 0 -> cooldownBars.tick();
            case 1 -> nametags.tick();
            case 2 -> {
                if (t % 10 == 2) handlers.values().forEach(WeaponHandler::tick);
                else stun.tick();
            }
            case 3 -> {
                if (t % 10 == 3) combat.tick();
                else if (t % 20 == 8) tempBlocks.tick();
            }
            default -> {
                if (t % 200 == 4) ingredients.tick();
                else if (t % 200 == 104) tracker.tick();
            }
        }
    }

    /** Wurde diese Version per /load eingewechselt: Items/Pack der Online-Spieler aktualisieren und Bescheid geben. */
    private void afterHotSwap() {
        String from = System.getProperty(HotSwap.PROP_FROM);
        if (from == null) return;
        String oldHash = System.getProperty(HotSwap.PROP_HASH, "");
        String senderName = System.getProperty(HotSwap.PROP_SENDER, "");
        System.clearProperty(HotSwap.PROP_FROM);
        System.clearProperty(HotSwap.PROP_HASH);
        System.clearProperty(HotSwap.PROP_SENDER);
        getServer().getScheduler().runTask(this, () -> {
            int items = 0, resent = 0;
            boolean packChanged = packs != null && packs.ready() && !packs.hash().equals(oldHash);
            for (org.bukkit.entity.Player p : getServer().getOnlinePlayers()) {
                items += this.items.refresh(p);
                if (packChanged && packs.send(p)) resent++;
            }
            org.bukkit.command.CommandSender s = getServer().getPlayerExact(senderName);
            if (s == null) s = getServer().getConsoleSender();
            Lang l = languages.of(s);
            net.kyori.adventure.text.format.NamedTextColor g = net.kyori.adventure.text.format.NamedTextColor.GREEN;
            s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "update_done", from, getPluginMeta().getVersion()), g));
            s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "reloaded_items", items), g));
            s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "reloaded_pack", packs == null ? "-" : packs.status()), g));
            if (packChanged) s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "reloaded_sent", resent), g));
        });
    }

    @Override
    public void onDisable() {
        if (tempBlocks != null) tempBlocks.restoreAll();
        if (tracker != null) { tracker.scanOnline(); tracker.save(); }
        if (structures != null) structures.disable();
        if (altars != null) altars.shutdown();
        if (cooldownBars != null) cooldownBars.hideAll();
        if (nametags != null) nametags.shutdown();
        if (ingredients != null && !getServer().isStopping()) ingredients.unregisterRecipes();
        handlers.values().forEach(WeaponHandler::shutdown);
        if (combat != null) combat.shutdown();
        if (packs != null) packs.stop();
        Particles.stop();
        if (files != null) files.close();
    }

    /** /load und /waffe reload: Configs, Waffen-Configs und Resourcepack ohne Neustart neu laden. */
    public void reloadAll(org.bukkit.command.CommandSender s) {
        // Neue Plugin-Jar im plugins-Ordner? Dann ohne Neustart einwechseln (die neue Version laedt alles frisch)
        java.io.File newer = HotSwap.findNewer(this, getFile(), jarStamp);
        if (newer != null) {
            String[] d = HotSwap.describe(newer);
            String ver = d == null ? newer.getName() : d[1];
            getLogger().info("Neue Version " + ver + " (" + newer.getName() + ") wird ohne Neustart geladen ...");
            if (s != null) s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(languages.of(s), "update_found", ver),
                    net.kyori.adventure.text.format.NamedTextColor.YELLOW));
            HotSwap.swap(this, getFile(), newer, getDataFolder(), s, packs == null ? "" : packs.hash());
            return;
        }
        net.kyori.adventure.text.format.NamedTextColor g = net.kyori.adventure.text.format.NamedTextColor.GREEN;
        net.kyori.adventure.text.format.NamedTextColor y = net.kyori.adventure.text.format.NamedTextColor.YELLOW;
        saveDefaultConfig();
        reloadConfig();
        addNewConfigKeys();
        if (maces != null) maces.moveOldEnchants();
        reloadWeaponConfigs();
        if (ingredients != null) ingredients.ensureRecipes();
        if (altars != null) altars.reload();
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
        Lang l = languages.of(s);
        s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "reloaded"), g));
        if (configError != null) s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "config_error", configError),
                net.kyori.adventure.text.format.NamedTextColor.RED));
        if (altars != null) for (String wrong : altars.recipeErrors())
            s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "recipe_error", wrong), net.kyori.adventure.text.format.NamedTextColor.RED));
        s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "reloaded_configs", configs.size()), g));
        s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "reloaded_items", items), g));
        s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "reloaded_pack", packs == null ? "-" : packs.status()),
                packs != null && packs.ready() ? g : y));
        if (packChanged) s.sendMessage(net.kyori.adventure.text.Component.text(Messages.t(l, "reloaded_sent", resent), g));
    }

    /** Neue Einstellungen aus Plugin-Updates in die bestehende config.yml schreiben (vorhandene Werte bleiben). */
    private void addNewConfigKeys() {
        org.bukkit.configuration.file.FileConfiguration c = getConfig();
        if (configError == null) AltarRecipes.moveOld(this);           // vor den Standardwerten, sonst gaelten die statt der eigenen Rezepte
        c.options().copyDefaults(true);
        org.bukkit.configuration.Configuration d = c.getDefaults();
        if (d != null) for (String key : d.getKeys(true)) {
            if (c.contains(key, true)) continue;
            if (d.isConfigurationSection(key)) c.createSection(key);
            else c.set(key, d.get(key));
            c.setComments(key, d.getComments(key));               // copyDefaults allein laesst die Erklaerungen weg
            c.setInlineComments(key, d.getInlineComments(key));
        }
        saveConfig();
    }

    private void reloadWeaponConfigs() {
        WeaponConfig.moveOldBackups(this);
        for (WeaponType t : WeaponType.values()) configs.put(t, WeaponConfig.load(this, t));
        if (items != null) items.configChanged();
        if (tracker != null) tracker.configChanged();
        if (checks != null) checks.configChanged();
    }

    private void register(WeaponHandler h) {
        handlers.put(h.type(), h);
    }

    public FileSaver files() { return files; }
    public WeaponConfig config(WeaponType t) { return configs.get(t); }
    public Languages languages() { return languages; }
    public MaceManager maces() { return maces; }
    public CombatManager combat() { return combat; }
    public AltarManager altars() { return altars; }
    public de.artifactsmp.structures.StructuresPlugin structures() { return structures; }
    public IngredientItems ingredients() { return ingredients; }
    public TempBlocks tempBlocks() { return tempBlocks; }
    public WeaponTracker tracker() { return tracker; }
    public AdminMenu adminMenu() { return adminMenu; }
    MasterAchievement achievement() { return achievement; }
    WeaponCompass compass() { return compass; }
    Apostles apostles() { return apostles; }

    /** Block gehoert zu einer gebauten Struktur (Grundriss)? */
    public boolean inStructure(org.bukkit.block.Block b) {
        return structures != null && structures.inStructure(b);
    }

    /** Regeln/Beschraenkungen an (Bans, Kristall-Limit, Streitkolben-Regeln, Kampfmodus). /a rules on|off */
    public boolean rulesOn() {
        return getConfig().getBoolean("rules_enabled", true);
    }

    /** Gelten die Regeln fuer diesen Spieler? Fuer Apostel nie. */
    public boolean rulesFor(org.bukkit.entity.Entity who) {
        return rulesOn() && !apostles.is(who);
    }

    public void setRules(boolean on) {
        getConfig().set("rules_enabled", on);
        saveConfig();
        if (!on && combat != null) combat.untagAll();
        getLogger().info("[Regeln] Beschraenkungen " + (on ? "AN" : "AUS"));
    }

    /** Waffen- und Streitkolben-Texte im Inventar sofort an die Sprache des Spielers anpassen (sonst passiert das einmal pro Sekunde). */
    public void relocalize(org.bukkit.entity.Player p) {
        items.relocalize(p);
        maces.relocalize(p);
    }
    public WeaponHandler handler(WeaponType t) { return handlers.get(t); }
    public Collection<WeaponHandler> handlers() { return handlers.values(); }
    public Cooldowns cooldowns() { return cooldowns; }
    public StunManager stun() { return stun; }
    public FallGuard fallGuard() { return fallGuard; }
    public WeaponItems items() { return items; }
    public ResourcePackManager packs() { return packs; }
}
