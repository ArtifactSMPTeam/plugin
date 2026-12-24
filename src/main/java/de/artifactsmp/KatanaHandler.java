package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Blutmond-Katana: Iaido-Schnitt (echter Dash), Parade, Blutmond-Rausch, Blutung (Stufen per Blutritual). */
public final class KatanaHandler extends BaseHandler {

    private static final TextColor C = TextColor.color(0xFF3B5C);
    private final Map<UUID, Long> parade = new HashMap<>();
    private final org.bukkit.NamespacedKey levelKey;

    public KatanaHandler(ArtifactSMP plugin) {
        super(plugin, WeaponType.BLUTMOND_KATANA);
        this.levelKey = new org.bukkit.NamespacedKey(plugin, "blood_level");
    }

    // ------------------------------------------------------------------ Blutung: Stufen 0..max per Blutritual (Schleichen + F,
    // nur ausserhalb vom Kampf). Jede Stufe +1 Angriffsschaden (normaler Treffer, Ruestung zaehlt). Fallenlassen kostet 2 Stufen.

    private int maxLevel() { return Math.max(1, intv("bleeding", "max_level", 5)); }

    private int level(org.bukkit.persistence.PersistentDataContainer pdc) {
        return Math.max(0, Math.min(maxLevel(), pdc.getOrDefault(levelKey, org.bukkit.persistence.PersistentDataType.INTEGER, 0)));
    }

    private boolean debug() {
        return plugin.getConfig().getBoolean("debug.blutung", true);
    }

    @Override
    public double extraAttackDamage(org.bukkit.persistence.PersistentDataContainer pdc) {
        return enabled("bleeding") ? level(pdc) * num("bleeding", "damage_per_level", 1.0) : 0.0;
    }

    @Override
    public java.util.List<String> extraEnchantLines(org.bukkit.persistence.PersistentDataContainer pdc, Lang lang) {
        if (!enabled("bleeding")) return java.util.List.of();
        int lvl = level(pdc);
        java.util.List<String> out = new java.util.ArrayList<>();
        String name = Messages.t(lang, "bleeding_name");
        if (lvl > 0) out.add("<dark_red>" + name + " " + WeaponItems.roman(lvl) + " <gray>+" + fmt(lvl * num("bleeding", "damage_per_level", 1.0))
                + " " + Messages.t(lang, "bleeding_damage"));
        else out.add("<dark_red>" + name + " <dark_gray>- " + Messages.t(lang, "bleeding_none"));
        if (lvl < maxLevel()) out.add("<dark_gray>" + Messages.t(lang, "bleeding_next", WeaponItems.roman(lvl + 1)) + " " + costText(lvl + 1, lang));
        return out;
    }

    /** Kosten der Stufe: Material/custom:id -> Anzahl, in der Reihenfolge der Config. */
    private java.util.LinkedHashMap<String, Integer> costs(int lvl) {
        java.util.LinkedHashMap<String, Integer> m = new java.util.LinkedHashMap<>();
        org.bukkit.configuration.ConfigurationSection sec = cfg().yaml().getConfigurationSection("faehigkeiten.bleeding.costs." + lvl);
        if (sec != null) for (String k : sec.getKeys(false)) if (sec.getInt(k) > 0) m.put(k.toLowerCase(java.util.Locale.ROOT), sec.getInt(k));
        return m;
    }

    private static String itemName(String key, Lang lang) {
        if (key.startsWith("custom:")) {
            IngredientItems.Def d = IngredientItems.DEFS.get(key.substring(7));
            return d == null ? key : (lang == Lang.DE ? d.nameDe() : d.nameEn());
        }
        org.bukkit.Material mat = org.bukkit.Material.matchMaterial(key);
        return mat == null ? key : "<lang:" + mat.translationKey() + ">";
    }

    private String costText(int lvl, Lang lang) {
        java.util.List<String> parts = new java.util.ArrayList<>();
        costs(lvl).forEach((k, n) -> parts.add(n + "x " + itemName(k, lang)));
        return String.join(", ", parts);
    }

    private static boolean matches(ItemStack it, String key) {
        if (it == null || it.getType().isAir()) return false;
        if (key.startsWith("custom:")) return key.substring(7).equals(IngredientItems.idOf(it));
        org.bukkit.Material mat = org.bukkit.Material.matchMaterial(key);
        return mat != null && it.getType() == mat && !IngredientItems.isIngredient(it);
    }

    private static int count(Player p, String key) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents()) if (matches(it, key)) n += it.getAmount();
        ItemStack off = p.getInventory().getItemInOffHand();
        if (matches(off, key)) n += off.getAmount();
        return n;
    }

    private static void take(Player p, String key, int amount) {
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        ItemStack[] st = inv.getStorageContents();
        for (int i = 0; i < st.length && amount > 0; i++) {
            if (!matches(st[i], key)) continue;
            int t = Math.min(amount, st[i].getAmount());
            st[i].setAmount(st[i].getAmount() - t);
            if (st[i].getAmount() <= 0) st[i] = null;
            amount -= t;
        }
        inv.setStorageContents(st);
        ItemStack off = inv.getItemInOffHand();
        if (amount > 0 && matches(off, key)) {
            int t = Math.min(amount, off.getAmount());
            off.setAmount(off.getAmount() - t);
            inv.setItemInOffHand(off.getAmount() <= 0 ? null : off);
        }
    }

    /** Blutritual: Opfergaben aus dem Inventar nehmen und die Blutung eine Stufe hoeher setzen. */
    private void ritual(Player p) {
        ItemStack it = p.getInventory().getItemInMainHand();
        if (plugin.items().identify(it) != WeaponType.BLUTMOND_KATANA || !it.hasItemMeta()) return;
        int lvl = level(it.getItemMeta().getPersistentDataContainer());
        Lang lang = lang(p);
        net.kyori.adventure.text.minimessage.MiniMessage mm = net.kyori.adventure.text.minimessage.MiniMessage.miniMessage();
        if (lvl >= maxLevel()) {
            p.sendActionBar(Component.text(msg(p, "bleeding_max", WeaponItems.roman(lvl)), C));
            return;
        }
        int next = lvl + 1;
        java.util.LinkedHashMap<String, Integer> need = costs(next);
        java.util.List<String> missing = new java.util.ArrayList<>();
        need.forEach((k, n) -> {
            int have = count(p, k);
            if (have < n) missing.add((n - have) + "x " + itemName(k, lang));
        });
        if (!missing.isEmpty()) {
            p.sendMessage(mm.deserialize("<#ff3b5c>" + Messages.t(lang, "bleeding_missing", WeaponItems.roman(next)) + " <gray>" + String.join(", ", missing)));
            Fx.sound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
            if (debug()) plugin.getLogger().info("[Blutung-Debug] " + p.getName() + " Ritual fuer Stufe " + next + ": es fehlt " + String.join(", ", missing).replaceAll("<[^>]+>", "?"));
            return;
        }
        need.forEach((k, n) -> take(p, k, n));
        org.bukkit.inventory.meta.ItemMeta m = it.getItemMeta();
        m.getPersistentDataContainer().set(levelKey, org.bukkit.persistence.PersistentDataType.INTEGER, next);
        it.setItemMeta(m);
        p.getInventory().setItemInMainHand(plugin.items().rebuild(it, lang));
        p.sendMessage(Component.text(msg(p, "bleeding_up", WeaponItems.roman(next), fmt(next * num("bleeding", "damage_per_level", 1.0))), C));
        ritualFx(p, next);
        if (debug()) plugin.getLogger().info("[Blutung-Debug] " + p.getName() + " Ritual: Stufe " + lvl + " -> " + next);
    }

    /** Blutkreis am Boden, aufsteigende Blutsaeule, Herzschlag. */
    private void ritualFx(Player p, int lvl) {
        Pal pl = pal(p);
        Location base = p.getLocation();
        Fx.sound(base, Sound.ENTITY_WARDEN_HEARTBEAT, 1.2f, 0.7f);
        Fx.sound(base, Sound.BLOCK_BEACON_POWER_SELECT, 0.8f, 0.5f);
        Fx.sound(base, Sound.ENTITY_WITHER_AMBIENT, 0.4f, 0.6f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t++ >= 20 || !p.isOnline()) {
                    cancel();
                    return;
                }
                double r = 2.2 - t * 0.06;
                ring(base.clone().add(0, 0.1, 0), r, pl.dark(), 1.4f);
                for (int i = 0; i < lvl + 2; i++) {
                    double a = t * 0.4 + i * 2 * Math.PI / (lvl + 2);
                    dust(base.clone().add(Math.cos(a) * r, 0.1 + t * 0.1, Math.sin(a) * r), pl.main(), 1.3f, 1, 0);
                }
                if (t % 5 == 0) Fx.sound(base, Sound.ENTITY_WARDEN_HEARTBEAT, 0.9f, 0.8f);
                if (t == 20) dust(p.getLocation().add(0, 1, 0), pl.accent(), 1.6f, 40, 0.6);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private static String fmt(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.format(java.util.Locale.ROOT, "%.1f", d);
    }

    /** Katana faellt als Item auf den Boden: verliert drop_loss Stufen. Gibt dasselbe Objekt zurueck, wenn nichts zu tun ist. */
    public ItemStack resetBleeding(ItemStack it) {
        if (!it.hasItemMeta()) return it;
        int lvl = level(it.getItemMeta().getPersistentDataContainer());
        int to = Math.max(0, lvl - Math.max(0, intv("bleeding", "drop_loss", 2)));
        if (to == lvl) return it;
        ItemStack copy = it.clone();
        org.bukkit.inventory.meta.ItemMeta m = copy.getItemMeta();
        m.getPersistentDataContainer().set(levelKey, org.bukkit.persistence.PersistentDataType.INTEGER, to);
        copy.setItemMeta(m);
        if (debug()) plugin.getLogger().info("[Blutung-Debug] Katana fallen gelassen: Stufe " + lvl + " -> " + to);
        return plugin.items().rebuild(copy, plugin.items().langOf(copy));
    }

    /** Partikelfarben: normal Blutrot, fuer "worthy_players" Rot-Weiss. */
    private record Pal(int[] main, int[] accent, int[] dark, boolean worthy) {
    }

    private static final Pal BLOOD = new Pal(new int[]{230, 25, 55}, new int[]{255, 225, 230}, new int[]{150, 10, 30}, false);
    private static final Pal WORTHY = new Pal(new int[]{255, 255, 255}, new int[]{205, 8, 35}, new int[]{235, 235, 242}, true);

    private Pal pal(Player p) {
        for (String n : cfg().yaml().getStringList("worthy_players")) if (n.equalsIgnoreCase(plugin.apostles().realName(p))) return WORTHY;
        return BLOOD;
    }

    private static void dust(Location l, int[] c, float size, int count, double spread) {
        Fx.dust(l, c[0], c[1], c[2], size, count, spread);
    }

    @Override
    public void onTrigger(Player p, Trigger t, ItemStack item) {
        // im Kampf zaehlt Schleichen beim F nicht: dann ist es ein normales F (kein Ritual mitten im Kampf)
        if (t == Trigger.SNEAK_SWAP_HANDS && plugin.combat() != null && plugin.combat().inCombat(p)) t = Trigger.SWAP_HANDS;
        if (is(t, "bleeding", Trigger.SNEAK_SWAP_HANDS)) ritual(p);
        else if (is(t, "iaido", Trigger.SNEAK_RIGHT_CLICK)) iaido(p);
        else if (is(t, "parade", Trigger.RIGHT_CLICK)) parade(p);
        else if (is(t, "blutmond_rausch", Trigger.SWAP_HANDS)) rausch(p);
    }

    /** Dash: der Spieler wird ueber mehrere Ticks nach vorn geschoben und trifft alles auf dem Weg. */
    private void iaido(Player p) {
        if (!ready(p, "iaido", "Iaido-Schnitt")) return;
        double dist = num("iaido", "distance", 10);
        double dmg = num("iaido", "damage", 6.0);
        int ticks = Math.max(2, intv("iaido", "dash_ticks", 4));
        double speed = dist / ticks;
        Vector dir = Fx.flat(p.getLocation().getDirection());
        Location start = p.getLocation();
        start(p, "iaido", 50);
        plugin.fallGuard().add(p.getUniqueId(), 2500);
        Fx.sound(start, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.6f);
        Fx.sound(start, Sound.ITEM_TRIDENT_RIPTIDE_1, 0.7f, 1.4f);
        used(p, "iaido", "Iaido-Schnitt", C);
        Set<UUID> hit = new HashSet<>();
        Pal pl = pal(p);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead()) {
                    cancel();
                    return;
                }
                if (t++ >= ticks || p.getLocation().distanceSquared(start) >= dist * dist) {
                    p.setVelocity(dir.clone().multiply(0.15).setY(Math.min(p.getVelocity().getY(), 0)));
                    Location end = p.getLocation().add(0, 1.1, 0);
                    slash(end.clone().add(dir.clone().multiply(1.0)), dir, 2.4, 35, pl);     // grosser Abschluss-Schnitt
                    slash(end.clone().add(dir.clone().multiply(0.6)), dir, 1.9, -25, pl);
                    Fx.particle("SWEEP_ATTACK", end.clone().add(dir.clone().multiply(1.2)), 3, 0.6, 0.3, 0.6, 0);
                    Fx.sound(end, Sound.ENTITY_PLAYER_ATTACK_STRONG, 1f, 0.7f);
                    cancel();
                    return;
                }
                p.setVelocity(dir.clone().multiply(speed).setY(0.02));
                Location mid = p.getLocation().add(0, 1, 0);
                slash(mid.clone().add(dir.clone().multiply(1.1)), dir, 1.7, t % 2 == 0 ? 30 : -30, pl);
                dust(mid, pl.dark(), 1.8f, 10, 0.35);                    // Spur hinter dem Dash
                if (pl.worthy()) dust(mid, pl.accent(), 1.2f, 5, 0.3);
                for (LivingEntity le : Fx.nearby(mid.clone().add(dir.clone().multiply(0.8)), 1.8, p)) {
                    if (hit.add(le.getUniqueId())) Dmg.deal(le, p, dmg);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    /** Sichelfoermiger Schnitt quer vor dem Spieler (tilt = Neigung in Grad). */
    private static void slash(Location center, Vector dir, double radius, double tilt, Pal pl) {
        Vector fwd = dir.clone().normalize();
        Vector side = fwd.clone().crossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() < 1.0E-4) side = new Vector(1, 0, 0);
        side.normalize();
        double tr = Math.toRadians(tilt);
        Vector up = new Vector(0, 1, 0);
        Vector s2 = side.clone().multiply(Math.cos(tr)).add(up.clone().multiply(Math.sin(tr)));
        for (double a = -80; a <= 80; a += 6) {
            double r = Math.toRadians(a);
            double thick = 1 - Math.abs(a) / 95.0;
            Vector off = s2.clone().multiply(Math.sin(r) * radius).add(fwd.clone().multiply((Math.cos(r) - 0.7) * radius * 0.6));
            Location pt = center.clone().add(off);
            int[] ca = pl.worthy() ? pl.accent() : pl.main(), cb = pl.worthy() ? pl.main() : pl.accent();
            dust(pt, ca, (float) (0.8 + 1.2 * thick), 1, 0);
            dust(pt.clone().add(fwd.clone().multiply(0.18)), cb, (float) (0.5 + 0.6 * thick), 1, 0);
        }
    }

    private void parade(Player p) {
        if (!ready(p, "parade", "Parade")) return;
        long until = System.currentTimeMillis() + (long) (num("parade", "duration", 5) * 1000);
        parade.put(p.getUniqueId(), until);
        start(p, "parade", 80);
        Fx.sound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1f, 1.4f);
        Fx.sound(p.getLocation(), Sound.BLOCK_ANVIL_LAND, 0.35f, 2.0f);
        Pal pl = pal(p);
        // Aufstellen: zwei Ringe ziehen sich um den Spieler zusammen
        for (int i = 0; i < 2; i++) {
            final int k = i;
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) ring(p.getLocation().add(0, 0.2 + k * 1.4, 0), 1.3 - k * 0.2, k == 0 ? pl.main() : pl.accent(), 1.2f);
            }, i * 2L);
        }
        used(p, "parade", "Parade", C);
        // Waehrend der Parade: drehende Klingen-Abwehr vor dem Spieler
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                Long u = parade.get(p.getUniqueId());
                if (!p.isOnline() || p.isDead() || u == null || u != until || System.currentTimeMillis() > u) {
                    cancel();
                    return;
                }
                t++;
                guard(p, t, pl);
            }
        }.runTaskTimer(plugin, 1L, 2L);
    }

    /** Kreis aus Staub um einen Punkt (waagerecht). */
    private static void ring(Location c, double r, int[] col, float size) {
        for (int i = 0; i < 24; i++) {
            double a = 2 * Math.PI * i / 24;
            dust(c.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r), col, size, 1, 0);
        }
    }

    /** Abwehr-Kreis vor dem Spieler: zwei gegenlaeufige Klingenbogen, senkrecht zur Blickrichtung. */
    private static void guard(Player p, int t, Pal pl) {
        Location eye = p.getEyeLocation();
        Vector fwd = eye.getDirection().normalize();
        Vector side = fwd.clone().crossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() < 1.0E-4) side = new Vector(1, 0, 0);
        side.normalize();
        Vector up = side.clone().crossProduct(fwd).normalize();
        Location c = eye.clone().add(fwd.clone().multiply(0.9)).add(0, -0.35, 0);
        double r = 0.75;
        for (int arc = 0; arc < 2; arc++) {
            double base = (arc == 0 ? 1 : -1) * t * 0.55 + arc * Math.PI;
            for (int i = 0; i < 7; i++) {
                double a = base + i * 0.22;
                Location pt = c.clone().add(side.clone().multiply(Math.cos(a) * r)).add(up.clone().multiply(Math.sin(a) * r));
                dust(pt, arc == 0 ? pl.main() : pl.accent(), (float) (1.1 - i * 0.1), 1, 0);
            }
        }
        if (t % 3 == 0) Fx.particle("CRIT", c, 2, 0.3, 0.3, 0.3, 0.02);
    }

    /** Erfolgreich pariert: Funken und ein Ring, der nach aussen platzt. */
    private void parryFlash(Player victim) {
        Pal pl = pal(victim);
        Location eye = victim.getEyeLocation();
        Vector fwd = eye.getDirection().normalize();
        Location c = eye.clone().add(fwd.clone().multiply(0.8)).add(0, -0.3, 0);
        Fx.particle("CRIT", c, 25, 0.25, 0.25, 0.25, 0.45);
        Fx.particle("ENCHANTED_HIT", c, 15, 0.2, 0.2, 0.2, 0.3);
        Fx.particle("ELECTRIC_SPARK", c, 12, 0.2, 0.2, 0.2, 0.4);
        Fx.particle("SWEEP_ATTACK", c, 1, 0, 0, 0, 0);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t++ >= 4 || !victim.isOnline()) {
                    cancel();
                    return;
                }
                Vector side = fwd.clone().crossProduct(new Vector(0, 1, 0));
                if (side.lengthSquared() < 1.0E-4) side = new Vector(1, 0, 0);
                side.normalize();
                Vector up = side.clone().crossProduct(fwd).normalize();
                double r = 0.4 + t * 0.35;
                for (int i = 0; i < 20; i++) {
                    double a = 2 * Math.PI * i / 20;
                    Location pt = c.clone().add(side.clone().multiply(Math.cos(a) * r)).add(up.clone().multiply(Math.sin(a) * r));
                    dust(pt, i % 2 == 0 ? pl.main() : pl.accent(), (float) (1.3 - t * 0.2), 1, 0);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void rausch(Player p) {
        if (!ready(p, "blutmond_rausch", "Blutmond-Rausch")) return;
        int ticks = intv("blutmond_rausch", "duration", 8) * 20;
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 1, false, true, true));
        p.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, ticks, 2, false, true, true));
        start(p, "blutmond_rausch", 120);
        Fx.sound(p.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 0.6f, 1.6f);
        Pal pl = pal(p);
        dust(p.getLocation().add(0, 1, 0), pl.dark(), 1.5f, 40, 0.5);
        if (pl.worthy()) dust(p.getLocation().add(0, 1, 0), pl.accent(), 1.3f, 25, 0.6);
        used(p, "blutmond_rausch", "Blutmond-Rausch", C);
    }

    /** Pariert der Spieler gerade? (dann kann er selbst nicht angreifen) */
    public boolean parrying(Player p) {
        Long until = parade.get(p.getUniqueId());
        return until != null && until > System.currentTimeMillis();
    }

    /** Parade: jeden Schaden blocken, Angreifer betaeuben. */
    @Override
    public boolean absorbs(Player victim, EntityDamageEvent e) {
        Long until = parade.get(victim.getUniqueId());
        if (until == null) return false;
        if (System.currentTimeMillis() > until) {
            parade.remove(victim.getUniqueId());
            return false;
        }
        if (e instanceof EntityDamageByEntityEvent be) {
            Entity d = be.getDamager();
            if (d instanceof Projectile pr && pr.getShooter() instanceof LivingEntity shooter) d = shooter;
            if (d instanceof LivingEntity att && !att.equals(victim) && !TrustManager.trusted(victim, att)) plugin.stun().stun(att, intv("parade", "stun_ticks", 10));
        }
        Fx.sound(victim.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1f, 1f);
        Fx.sound(victim.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.4f, 1.8f);
        parryFlash(victim);
        return true;
    }

    /** Parade sichtbar halten. */
    @Override
    public void tick() {
        long now = System.currentTimeMillis();
        parade.entrySet().removeIf(en -> en.getValue() < now);
        for (UUID id : parade.keySet()) {
            Player p = plugin.getServer().getPlayer(id);
            if (p != null) dust(p.getLocation().add(0, 1, 0), pal(p).main(), 1.0f, 4, 0.5);
        }
    }
}
