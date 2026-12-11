package de.artifactsmp;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;

import java.io.File;
import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;

/**
 * /load mit neuer Plugin-Version: neue ArtifactSMP-Jar im plugins-Ordner finden, alte Version entladen,
 * alte Jar nach plugins/ArtifactSMP-plugin/old-jars/ verschieben und die neue laden - ohne Server-Neustart.
 *
 * Wichtig: Nach disablePlugin() ist unser ClassLoader geschlossen. Ab dort benutzt dieser Code nur noch
 * JDK-/Bukkit-Klassen und keine Lambdas oder weiteren eigenen Klassen.
 */
final class HotSwap {

    static final String PROP_HASH = "artifactsmp.hotswap.packhash";
    static final String PROP_SENDER = "artifactsmp.hotswap.sender";
    static final String PROP_FROM = "artifactsmp.hotswap.from";

    private HotSwap() {
    }

    /** Version-String -> Zahlenfolge zum Vergleichen ("1.14.2-b29" -> 1,14,2,29). */
    static int compare(String a, String b) {
        String[] x = a.replaceAll("[^0-9]+", " ").trim().split(" ");
        String[] y = b.replaceAll("[^0-9]+", " ").trim().split(" ");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length && !x[i].isEmpty() ? Long.parseLong(x[i]) : 0;
            long q = i < y.length && !y[i].isEmpty() ? Long.parseLong(y[i]) : 0;
            if (p != q) return Long.compare(p, q);
        }
        return 0;
    }

    /** name + version aus der plugin.yml einer Jar, oder null. */
    static String[] describe(File jar) {
        try (JarFile jf = new JarFile(jar)) {
            ZipEntry e = jf.getEntry("plugin.yml");
            if (e == null) return null;
            try (Reader r = new InputStreamReader(jf.getInputStream(e), StandardCharsets.UTF_8)) {
                YamlConfiguration y = YamlConfiguration.loadConfiguration(r);
                return new String[]{y.getString("name", ""), y.getString("version", "")};
            }
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * Neuere Version dieses Plugins im plugins-Ordner (andere Jar mit hoeherer Version) oder die eigene Jar,
     * wenn sie seit dem Start ueberschrieben wurde. Sonst null.
     */
    static File findNewer(Plugin self, File ownJar, long ownJarStamp) {
        if (ownJar.isFile() && ownJar.lastModified() != ownJarStamp) {
            String[] d = describe(ownJar);
            if (d != null && d[0].equalsIgnoreCase(self.getName())) return ownJar;
        }
        File dir = ownJar.getParentFile();
        File[] jars = dir == null ? null : dir.listFiles();
        if (jars == null) return null;
        File best = null;
        String bestVer = self.getPluginMeta().getVersion();
        for (File f : jars) {
            if (!f.isFile() || !f.getName().toLowerCase().endsWith(".jar") || f.equals(ownJar)) continue;
            String[] d = describe(f);
            if (d == null || !d[0].equalsIgnoreCase(self.getName())) continue;
            if (compare(d[1], bestVer) > 0) {
                best = f;
                bestVer = d[1];
            }
        }
        return best;
    }

    /** Alte Jars mit gleichem Plugin-Namen und niedrigerer Version (bleiben sonst als Doppel liegen). */
    static List<File> leftovers(Plugin self, File ownJar) {
        List<File> out = new ArrayList<>();
        File[] jars = ownJar.getParentFile() == null ? null : ownJar.getParentFile().listFiles();
        if (jars == null) return out;
        for (File f : jars) {
            if (!f.isFile() || !f.getName().toLowerCase().endsWith(".jar") || f.equals(ownJar)) continue;
            String[] d = describe(f);
            if (d != null && d[0].equalsIgnoreCase(self.getName()) && compare(d[1], self.getPluginMeta().getVersion()) <= 0) out.add(f);
        }
        return out;
    }

    static void moveToOld(File jar, File dataFolder, Logger log) {
        try {
            File old = new File(dataFolder, "old-jars");
            if (!old.isDirectory() && !old.mkdirs()) throw new java.io.IOException("cannot create " + old);
            Files.move(jar.toPath(), new File(old, jar.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
            log.info("Alte Jar verschoben: " + jar.getName() + " -> " + old.getName() + "/");
        } catch (Exception ex) {
            log.warning("Alte Jar " + jar.getName() + " konnte nicht verschoben werden (" + ex.getMessage()
                    + ") - bitte von Hand aus dem plugins-Ordner loeschen.");
        }
    }

    /** Fuehrt den Wechsel aus. Gibt false zurueck, wenn schon vor dem Entladen etwas schiefging. */
    static boolean swap(Plugin self, File ownJar, File newJar, File dataFolder, CommandSender sender, String packHash) {
        Logger log = Bukkit.getLogger();
        String name = self.getName();
        String from = self.getPluginMeta().getVersion();
        PluginManager pm = Bukkit.getPluginManager();
        CommandMap map = Bukkit.getCommandMap();

        System.setProperty(PROP_HASH, packHash == null ? "" : packHash);
        System.setProperty(PROP_SENDER, sender == null ? "" : sender.getName());
        System.setProperty(PROP_FROM, from);

        // 1) Unsere Befehle aus der CommandMap nehmen (sonst blieben die alten, toten Befehle registriert)
        try {
            Map<String, Command> known = map.getKnownCommands();
            Iterator<Map.Entry<String, Command>> it = known.entrySet().iterator();
            List<Command> removed = new ArrayList<>();
            while (it.hasNext()) {
                Map.Entry<String, Command> en = it.next();
                if (en.getValue() instanceof PluginCommand pc && pc.getPlugin() == self) {
                    removed.add(pc);
                    it.remove();
                }
            }
            for (Command c : removed) c.unregister(map);
        } catch (Throwable ex) {
            log.log(Level.WARNING, "[" + name + "] Befehle konnten nicht entfernt werden", ex);
        }

        // 2) Entladen (ab hier ist unser ClassLoader zu)
        pm.disablePlugin(self);
        try {
            forget(pm, self);
        } catch (Throwable ex) {
            log.log(Level.SEVERE, "[" + name + "] Alte Version konnte nicht aus dem Plugin-Manager entfernt werden - bitte Server neu starten", ex);
            return true;
        }

        // 3) Alte Jar wegraeumen (nicht, wenn die eigene Datei ueberschrieben wurde)
        if (!ownJar.equals(newJar)) {
            try {
                File old = new File(dataFolder, "old-jars");
                old.mkdirs();
                Files.move(ownJar.toPath(), new File(old, ownJar.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
                log.info("[" + name + "] Alte Jar verschoben: " + ownJar.getName() + " -> " + dataFolder.getName() + "/old-jars/");
            } catch (Throwable ex) {
                log.warning("[" + name + "] Alte Jar " + ownJar.getName() + " konnte nicht verschoben werden (" + ex
                        + ") - bitte von Hand aus dem plugins-Ordner loeschen, bevor der Server neu startet.");
            }
        }

        // 4) Neue Version laden und starten
        try {
            Plugin np = pm.loadPlugin(newJar);
            if (np == null) throw new IllegalStateException("loadPlugin lieferte null");
            np.onLoad();
            pm.enablePlugin(np);
            try {
                Method sync = Bukkit.getServer().getClass().getMethod("syncCommands");
                sync.invoke(Bukkit.getServer());
            } catch (Throwable ignored) {
                // aeltere Server: Befehle sind trotzdem da, nur die Tab-Vervollstaendigung kommt nach dem Rejoin
            }
        } catch (Throwable ex) {
            log.log(Level.SEVERE, "[" + name + "] Neue Version " + newJar.getName() + " konnte nicht geladen werden - bitte Server neu starten", ex);
            if (sender != null) {
                try {
                    sender.sendMessage("[ArtifactSMP] Update fehlgeschlagen: " + ex + " - bitte Server neu starten.");
                } catch (Throwable ignored) {
                }
            }
        }
        return true;
    }

    /** Altes Plugin aus Paper-/Bukkit-Plugin-Listen entfernen, damit die neue Version mit gleichem Namen laden kann. */
    @SuppressWarnings("unchecked")
    private static void forget(PluginManager pm, Plugin self) throws Exception {
        Object target = pm;
        Field paper = field(pm.getClass(), "paperPluginManager");
        if (paper != null) {
            Object ppm = paper.get(pm);
            Field im = ppm == null ? null : field(ppm.getClass(), "instanceManager");
            if (im != null) target = im.get(ppm);
        }
        Field plugins = field(target.getClass(), "plugins");
        Field names = field(target.getClass(), "lookupNames");
        if (plugins == null || names == null) throw new IllegalStateException("unbekannter Plugin-Manager " + target.getClass());
        ((Collection<Plugin>) plugins.get(target)).remove(self);
        Iterator<Plugin> it = ((Map<String, Plugin>) names.get(target)).values().iterator();
        while (it.hasNext()) {
            if (it.next() == self) it.remove();
        }
        Field tree = field(target.getClass(), "dependencyTree");
        if (tree != null) {
            Object t = tree.get(target);
            for (Method m : t.getClass().getMethods()) {
                if (m.getName().equals("remove") && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isInstance(self.getPluginMeta())) {
                    m.invoke(t, self.getPluginMeta());
                    break;
                }
            }
        }
    }

    private static Field field(Class<?> c, String name) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }
}
