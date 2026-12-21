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
        double hp0 = target.getHealth(), ab0 = target.getAbsorptionAmount();
        try {
            target.setNoDamageTicks(0);
            target.damage(amount, source);
        } finally {
            active = false;
        }
        org.bukkit.plugin.Plugin pl = org.bukkit.Bukkit.getPluginManager().getPlugin("ArtifactSMP-plugin");
        if (pl != null && pl.getConfig().getBoolean("debug.schaden", false))
            pl.getLogger().info(String.format(java.util.Locale.ROOT, "[Dmg-Debug] %s -> %s: Soll %.2f, Leben %.2f -> %.2f, Absorption %.2f -> %.2f",
                    source.getName(), target.getName(), amount, hp0, target.isDead() ? 0.0 : target.getHealth(), ab0, target.getAbsorptionAmount()));
    }
}
