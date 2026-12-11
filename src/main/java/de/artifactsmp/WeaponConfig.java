package de.artifactsmp;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** Eine Waffen-Config (plugins/ArtifactSMP-plugin/<id>.yml). Wird beim ersten Start aus dem Plugin erstellt. */
public final class WeaponConfig {

    private final WeaponType type;
    private final YamlConfiguration yaml;

    private WeaponConfig(WeaponType type, YamlConfiguration yaml) {
        this.type = type;
        this.yaml = yaml;
    }

    public static WeaponConfig load(ArtifactSMP plugin, WeaponType t) {
        File file = new File(plugin.getDataFolder(), t.fileName());
        YamlConfiguration bundled = null;
        InputStream in = plugin.getResource(t.fileName());
        if (in != null) bundled = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        if (!file.exists()) {
            plugin.saveResource(t.fileName(), false);
        } else if (bundled != null) {
            // Neue Plugin-Version mit geaenderten Faehigkeiten: alte Datei sichern und neu anlegen
            int have = YamlConfiguration.loadConfiguration(file).getInt("config_version", 0);
            int want = bundled.getInt("config_version", 0);
            if (have < want) {
                File backup = backupFile(plugin, t.id + ".v" + have);
                if (file.renameTo(backup)) {
                    plugin.saveResource(t.fileName(), true);
                    plugin.getLogger().info(t.fileName() + " auf Version " + want + " aktualisiert (alte Datei: backups/" + backup.getName() + ")");
                }
            }
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        if (bundled != null) y.setDefaults(bundled);
        return new WeaponConfig(t, y);
    }

    public YamlConfiguration yaml() { return yaml; }

    /** Ordner fuer Sicherungen: plugins/ArtifactSMP-plugin/backups/ */
    public static File backupDir(ArtifactSMP plugin) {
        File dir = new File(plugin.getDataFolder(), "backups");
        if (!dir.isDirectory() && !dir.mkdirs()) plugin.getLogger().warning("Ordner backups/ konnte nicht angelegt werden");
        return dir;
    }

    /** Freier Dateiname im Backup-Ordner, z. B. bergspalter.v4.yml.bak (bei Doppelung mit Zeitstempel). */
    static File backupFile(ArtifactSMP plugin, String base) {
        File dir = backupDir(plugin);
        File f = new File(dir, base + ".yml.bak");
        if (f.exists()) f = new File(dir, base + "-" + new java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new java.util.Date()) + ".yml.bak");
        return f;
    }

    /** Alte .bak-Dateien aus dem Config-Ordner in backups/ verschieben (Sicherungen frueherer Versionen). */
    public static void moveOldBackups(ArtifactSMP plugin) {
        File[] old = plugin.getDataFolder().listFiles((d, n) -> n.endsWith(".bak"));
        if (old == null || old.length == 0) return;
        File dir = backupDir(plugin);
        int moved = 0;
        for (File f : old) {
            File dest = new File(dir, f.getName());
            if (dest.exists()) dest = new File(dir, f.getName().replace(".bak", "-" + f.lastModified() + ".bak"));
            if (f.renameTo(dest)) moved++;
        }
        if (moved > 0) plugin.getLogger().info(moved + " alte Sicherung(en) nach backups/ verschoben");
    }

    private String path(String ability, String key) { return "faehigkeiten." + ability + "." + key; }

    public double num(String a, String key, double def) { return yaml.getDouble(path(a, key), def); }
    public int integer(String a, String key, int def) { return yaml.getInt(path(a, key), def); }
    public boolean flag(String a, String key, boolean def) { return yaml.getBoolean(path(a, key), def); }
    public String text(String a, String key, String def) { return yaml.getString(path(a, key), def); }
    public ConfigurationSection abilities() { return yaml.getConfigurationSection("faehigkeiten"); }
    /** Text in der gewuenschten Sprache: 'pfad: {en: ..., de: ...}' oder ein einfacher String. */
    public String loc(String path, Lang lang, String def) {
        if (yaml.isConfigurationSection(path)) {
            org.bukkit.configuration.ConfigurationSection s = yaml.getConfigurationSection(path);
            String v = s.getString(lang.code);
            return v != null ? v : s.getString("en", def);
        }
        return yaml.getString(path, def);
    }

    public java.util.List<String> locList(String path, Lang lang) {
        if (yaml.isConfigurationSection(path)) {
            org.bukkit.configuration.ConfigurationSection s = yaml.getConfigurationSection(path);
            return s.isList(lang.code) ? s.getStringList(lang.code) : s.getStringList("en");
        }
        return yaml.getStringList(path);
    }

    public String abilityName(String ability, Lang lang, String def) {
        return loc("faehigkeiten." + ability + ".name", lang, def);
    }

    public String model() { return yaml.getString("item.model", "smp:" + type.id); }
}
