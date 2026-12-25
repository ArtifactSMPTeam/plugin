package de.artifactsmp;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;

/** Faehigkeiten einer Waffe. */
public interface WeaponHandler {

    WeaponType type();

    /** Taste gedrueckt, Waffe in der Haupthand. */
    default void onTrigger(Player p, Trigger t, ItemStack item) {
    }

    /** true = normale Item-Benutzung (z. B. Armbrust laden) bei diesem Rechtsklick verhindern. */
    default boolean blocksVanillaUse(Player p, Trigger t, ItemStack item) {
        return false;
    }

    /** Nahkampftreffer mit der Waffe in der Haupthand. */
    default void onHit(Player p, LivingEntity victim, EntityDamageByEntityEvent e) {
    }

    /** Traeger (Waffe in der Haupthand) bekommt Schaden. */
    default void onDamaged(Player p, EntityDamageEvent e) {
    }

    /** Wird immer geprueft, auch ohne Waffe in der Hand (z. B. laufende Parade). true = Schaden abblocken. */
    default boolean absorbs(Player victim, EntityDamageEvent e) {
        return false;
    }

    /** Zusaetzlicher Angriffsschaden des Items (z. B. Blutung des Katanas), steckt im Angriffsschaden-Attribut. */
    default double extraAttackDamage(org.bukkit.persistence.PersistentDataContainer pdc) {
        return 0.0;
    }

    /** Zusaetzliche Zeilen im Tooltip unter den Verzauberungen (MiniMessage), z. B. Blutungs-Stufe. */
    default java.util.List<String> extraEnchantLines(org.bukkit.persistence.PersistentDataContainer pdc, Lang lang) {
        return java.util.List.of();
    }

    /** Verzauberungen beim Bauen des Items anpassen (z. B. je nach gespeichertem Zustand). */
    default java.util.Map<String, Integer> enchantments(org.bukkit.persistence.PersistentDataContainer pdc, java.util.Map<String, Integer> fromConfig) {
        return fromConfig;
    }

    /** Alle 10 Ticks. */
    default void tick() {
    }

    /** Alle 10 Ticks fuer jeden Spieler, der diese Waffe irgendwo im Inventar hat. */
    default void visit(Player p) {
    }

    default void shutdown() {
    }
}
