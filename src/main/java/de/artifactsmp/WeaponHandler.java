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

    /** Alle 10 Ticks. */
    default void tick() {
    }

    default void shutdown() {
    }
}
