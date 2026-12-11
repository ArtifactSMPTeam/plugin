package de.artifactsmp;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/** Schaden durch Faehigkeiten. Waehrend active() werden Treffer-Passiven nicht erneut ausgeloest. */
public final class Dmg {

    private static boolean active;

    private Dmg() {
    }

    public static boolean active() {
        return active;
    }

    public static void deal(LivingEntity target, Player source, double amount) {
        if (target == null || target.isDead() || amount <= 0) return;
        if (TrustManager.trusted(source, target)) return;
        active = true;
        try {
            target.setNoDamageTicks(0);
            target.damage(amount, source);
        } finally {
            active = false;
        }
    }
}
