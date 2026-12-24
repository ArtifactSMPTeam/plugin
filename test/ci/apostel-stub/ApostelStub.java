import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Platzhalter fuer das Plugin Artifact-Apostel: nur dessen Abfrage apostelVon(UUID), umschaltbar mit /apostelstub <spieler> an|aus. */
public final class ApostelStub extends JavaPlugin {

    private final Set<UUID> apostel = new HashSet<>();

    public Integer apostelVon(UUID id) {
        return apostel.contains(id) ? 1 : null;
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        UUID id = Bukkit.getPlayerExact(a[0]).getUniqueId();
        if (a[1].equals("an")) apostel.add(id);
        else apostel.remove(id);
        return true;
    }
}
