package de.artifactsmp;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Schreibt Dateien im Hintergrund, damit der Server nicht auf die Festplatte warten muss. Mehrere Auftraege fuer dieselbe Datei
 * werden zusammengefasst. {@link #close} schreibt beim Abschalten alles Offene sofort.
 */
public final class FileSaver {
    private final Logger log;
    private final Map<Path, Supplier<String>> open = new LinkedHashMap<>();
    private Thread thread;
    private boolean closed;

    public FileSaver(Logger log) {
        this.log = log;
    }

    /** text wird im Hintergrund aufgerufen und darf nur auf unveraenderliche Daten zugreifen; null = Datei loeschen */
    public synchronized void save(Path file, Supplier<String> text) {
        open.remove(file);
        open.put(file, text);
        if (closed) {
            work();
        } else if (thread == null) {
            thread = new Thread(this::work, "ArtifactSMP-Dateien");
            thread.setDaemon(true);
            thread.start();
        }
    }

    private void work() {
        while (true) {
            Path file;
            Supplier<String> text;
            synchronized (this) {
                Iterator<Map.Entry<Path, Supplier<String>>> it = open.entrySet().iterator();
                if (!it.hasNext()) {
                    thread = null;
                    return;
                }
                Map.Entry<Path, Supplier<String>> e = it.next();
                file = e.getKey();
                text = e.getValue();
                it.remove();
            }
            try {
                String s = text.get();
                if (s == null) {
                    Files.deleteIfExists(file);
                    continue;
                }
                // erst daneben schreiben, dann austauschen: bei einem Absturz bleibt die alte Datei ganz
                Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
                Files.writeString(tmp, s);
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException e) {
                log.warning(file.getFileName() + " konnte nicht gespeichert werden: " + e);
            }
        }
    }

    public void close() {
        Thread t;
        synchronized (this) {
            closed = true;
            t = thread;
        }
        if (t != null) {
            try {
                t.join(5000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        work();
    }
}
