package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.configuration.Configuration;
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
    private final Map<String, Object> standard = new ConcurrentHashMap<>();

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

    /** Standardwert aus der mitgelieferten Datei - wird bei fast jedem Lesen mitgesucht, auch wenn der eigene Wert da ist */
    @Override
    protected Object getDefault(String path) {
        if (standard == null) return super.getDefault(path);
        Object v = standard.get(path);
        if (v == null) {
            v = super.getDefault(path);
            standard.put(path, v == null ? MISSING : v);
        }
        return v == MISSING ? null : v;
    }

    private void changed() {
        if (seen != null) seen.clear();
        if (standard != null) standard.clear();
    }

    @Override
    public void setDefaults(Configuration defaults) {
        super.setDefaults(defaults);
        changed();
    }

    @Override
    public void set(String path, Object value) {
        super.set(path, value);
        changed();
    }

    @Override
    public ConfigurationSection createSection(String path) {
        ConfigurationSection s = super.createSection(path);
        changed();
        return s;
    }
}
