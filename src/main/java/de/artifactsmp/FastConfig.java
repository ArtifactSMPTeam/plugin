package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Config, die sich gelesene Werte merkt. Eine normale Bukkit-Config zerlegt bei jedem Lesen den Pfad und sucht sich durch alle
 * Ebenen; das passiert hier bei fast jedem Event. Werte nur ueber {@link #set} aendern, nicht ueber Unterabschnitte.
 */
public final class FastConfig extends YamlConfiguration {
    private static final Object MISSING = new Object();
    private final Map<String, Object> seen = new ConcurrentHashMap<>();

    /** wie YamlConfiguration.loadConfiguration: fehlende oder kaputte Datei = leere Config (mit Fehlermeldung) */
    public static FastConfig read(File file) {
        FastConfig c = new FastConfig();
        try {
            if (file.exists()) c.load(file);
        } catch (IOException | InvalidConfigurationException e) {
            Bukkit.getLogger().log(Level.SEVERE, "Cannot load " + file, e);
        }
        return c;
    }

    @Override
    public Object get(String path, Object def) {
        if (seen == null || path.isEmpty()) return super.get(path, def);
        Object v = seen.get(path);
        if (v == null) {
            v = super.get(path, null);
            seen.put(path, v == null ? MISSING : v);
        }
        return v == null || v == MISSING ? def : v;
    }

    @Override
    public void set(String path, Object value) {
        super.set(path, value);
        if (seen != null) seen.clear();
    }

    @Override
    public ConfigurationSection createSection(String path) {
        ConfigurationSection s = super.createSection(path);
        if (seen != null) seen.clear();
        return s;
    }
}
