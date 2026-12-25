package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Betaeubung: Spieler koennen sich nicht bewegen/angreifen/Faehigkeiten nutzen, Mobs verlieren ihre KI. */
public final class StunManager implements Listener {

    private final ArtifactSMP plugin;
    private final Map<UUID, Long> until = new HashMap<>();
    /** Bewegungen melden alle Spieler staendig - deshalb nur zuhoeren, solange jemand betaeubt ist. */
    private final RegisteredListener moves;
    private boolean listening;

    public StunManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.moves = new RegisteredListener(this, (l, e) -> { if (e instanceof PlayerMoveEvent m) hold(m); }, EventPriority.NORMAL, plugin, true);
    }

    private void listen(boolean on) {
        if (on == listening) return;
        listening = on;
        if (on) PlayerMoveEvent.getHandlerList().register(moves);
        else PlayerMoveEvent.getHandlerList().unregister(moves);
    }

    /** Alle 10 Ticks: abgelaufene Betaeubungen vergessen. */
    void tick() {
        if (until.isEmpty() && !listening) return;
        long now = System.currentTimeMillis();
        until.values().removeIf(end -> end <= now);
        if (until.isEmpty()) listen(false);
    }

    private void hold(PlayerMoveEvent e) {
        if (!isStunned(e.getPlayer())) return;
        Location from = e.getFrom();
        Location to = e.getTo();
        if (from.getX() == to.getX() && from.getZ() == to.getZ() && to.getY() <= from.getY()) return;
        Location n = from.clone();
        n.setY(Math.min(from.getY(), to.getY()));
        n.setYaw(to.getYaw());
        n.setPitch(to.getPitch());
        e.setTo(n);
    }

    public boolean isStunned(Entity e) {
        if (until.isEmpty()) return false;              // Normalfall
        Long u = until.get(e.getUniqueId());
        if (u == null) return false;
        if (System.currentTimeMillis() >= u) {
            until.remove(e.getUniqueId());
            return false;
        }
        return true;
    }

    public void stun(LivingEntity e, int ticks) {
        stun(e, ticks, 0);
    }

    /** delayTicks: erst Rueckstoss wirken lassen, dann betaeuben. */
    public void stun(LivingEntity e, int ticks, int delayTicks) {
        if (delayTicks > 0) plugin.getServer().getScheduler().runTaskLater(plugin, () -> apply(e, ticks), delayTicks);
        else apply(e, ticks);
    }

    private void apply(LivingEntity e, int ticks) {
        if (!e.isValid() || ticks <= 0) return;
        long now = System.currentTimeMillis();
        until.put(e.getUniqueId(), now + ticks * 50L);
        if (e instanceof Player) listen(true);
        if (plugin.getConfig().getBoolean("debug.faehigkeiten", false))
            plugin.getLogger().info("[Stun-Debug] " + e.getName() + " betaeubt fuer " + ticks + " Ticks");
        e.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 6, false, false, true));
        if (e instanceof Mob mob) {
            mob.setAware(false);
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (mob.isValid() && !isStunned(mob)) mob.setAware(true);
            }, ticks + 1L);
        }
        if (e instanceof Player p) p.sendActionBar(Component.text(Messages.t(plugin.languages().of(p), "stunned"), NamedTextColor.RED));
        Fx.particle("CRIT", e.getLocation().add(0, e.getHeight() + 0.3, 0), 12, 0.25, 0.1, 0.25, 0.05);
    }

    public void clear(UUID id) {
        until.remove(id);
    }
}
