package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.enchantments.EnchantmentOffer;
import org.bukkit.entity.AbstractVillager;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.VillagerAcquireTradeEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.inventory.SmithItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.SmithingInventory;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Iterator;
import java.util.List;

/**
 * Gebannte Items: Speere (alle *_SPEAR, ab Minecraft 1.21.11) komplett, Verzauberung "Lunge" aus allem Loot,
 * Traenke aus bans.potions (Gift, Schaden ...): nicht braubar, kein Loot, werden aus Inventaren entfernt.
 * Schmiedetisch: aus Diamant-Ausruestung wird kein Netherit (die Vorlagen selbst, Ruestungsbesaetze und fertiges Netherit bleiben).
 * Speere und Lunge werden ueber ihre Namen erkannt, damit das Plugin auch auf Versionen ohne sie laeuft.
 */
public final class BanManager implements Listener {

    private final ArtifactSMP plugin;
    private final Enchantment lunge;

    public BanManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.lunge = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("lunge"));
    }

    private boolean spearsBanned() {
        return plugin.getConfig().getBoolean("bans.spears", true);
    }

    private boolean lungeBanned() {
        return lunge != null && plugin.getConfig().getBoolean("bans.lunge", true);
    }

    private static final java.util.Set<Material> SPEARS = java.util.EnumSet.noneOf(Material.class);

    static {
        for (Material m : Material.values()) if (!m.isLegacy() && m.name().endsWith("_SPEAR")) SPEARS.add(m);
    }

    public static boolean isSpear(Material m) {
        return m != null && SPEARS.contains(m);
    }

    private boolean spear(ItemStack it) {
        return it != null && isSpear(it.getType()) && spearsBanned() && !IngredientItems.isIngredient(it);
    }

    private boolean hasLunge(ItemStack it) {
        return it != null && lungeBanned() && ItemScan.enchanted(it, lunge);
    }

    /** Lunge entfernen. null = Item ist danach wertlos (leeres Verzauberungsbuch) und soll verschwinden. */
    private ItemStack stripLunge(ItemStack it) {
        if (!hasLunge(it)) return it;
        ItemMeta m = it.getItemMeta();
        if (m instanceof EnchantmentStorageMeta book && book.hasStoredEnchant(lunge)) {
            book.removeStoredEnchant(lunge);
            if (!book.hasStoredEnchants()) return null;
            it.setItemMeta(book);
        } else if (m.hasEnchant(lunge)) {
            m.removeEnchant(lunge);
            it.setItemMeta(m);
        }
        return it;
    }

    // ------------------------------------------------------------------ gebannte Traenke

    private static final java.util.Map<String, org.bukkit.potion.PotionEffectType[]> EFFECT_OF = java.util.Map.of(
            "poison", new org.bukkit.potion.PotionEffectType[]{org.bukkit.potion.PotionEffectType.POISON},
            "harming", new org.bukkit.potion.PotionEffectType[]{org.bukkit.potion.PotionEffectType.INSTANT_DAMAGE});

    private Object bannedFrom;
    private java.util.Set<String> banned = java.util.Set.of();

    private java.util.Set<String> bannedPotionTypes() {
        Object now = plugin.getConfig().get("bans.potions");
        if (now != bannedFrom) {                     // Config wurde neu geladen
            java.util.Set<String> out = new java.util.HashSet<>();
            for (String t : plugin.getConfig().getStringList("bans.potions")) out.add(t.toLowerCase(java.util.Locale.ROOT).replace("minecraft:", ""));
            banned = out;
            bannedFrom = now;
        }
        return banned;
    }

    /** Trank (normal, Wurf, Verweil; optional Pfeile) mit gebanntem Typ oder gebannter Wirkung? */
    public boolean bannedPotion(ItemStack it) {
        if (it == null) return false;
        Material m = it.getType();
        boolean arrow = m == Material.TIPPED_ARROW && plugin.getConfig().getBoolean("bans.potions_tipped_arrows", false);
        if (m != Material.POTION && m != Material.SPLASH_POTION && m != Material.LINGERING_POTION && !arrow) return false;
        return bannedEffect(it);
    }

    /** Pfeil mit gebannter Wirkung, den Dorfbewohner (Pfeilmacher) nicht verkaufen sollen. */
    private boolean bannedVillagerArrow(ItemStack it) {
        return it != null && it.getType() == Material.TIPPED_ARROW && plugin.getConfig().getBoolean("bans.villager_arrows", true) && bannedEffect(it);
    }

    private boolean bannedEffect(ItemStack it) {
        java.util.Set<String> banned = bannedPotionTypes();
        if (banned.isEmpty()) return false;
        io.papermc.paper.datacomponent.item.PotionContents pm = it.getData(io.papermc.paper.datacomponent.DataComponentTypes.POTION_CONTENTS);
        if (pm == null) return false;
        if (pm.potion() != null && banned.contains(pm.potion().getKey().getKey())) return true;
        // eigene Wirkungen (z. B. per Befehl oder aus fremdem Loot): Gift / Schaden, wenn deren Grundtrank gebannt ist
        for (org.bukkit.potion.PotionEffect fx : pm.customEffects()) {
            for (var en : EFFECT_OF.entrySet()) {
                if (!java.util.Arrays.asList(en.getValue()).contains(fx.getType())) continue;
                String base = en.getKey();
                if (fx.getAmplifier() == 0 && (banned.contains(base) || banned.contains("long_" + base))) return true;
                if (fx.getAmplifier() == 1 && banned.contains("strong_" + base)) return true;
            }
        }
        return false;
    }

    /** Braustand: gebannter Trank als Ergebnis -> Brauen abbrechen, Zutat wieder ausgeben, Spieler in der Naehe informieren. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBrew(org.bukkit.event.inventory.BrewEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        boolean bad = false;
        for (ItemStack r : e.getResults()) if (bannedPotion(r)) { bad = true; break; }
        if (!bad) return;
        org.bukkit.block.Block b = e.getBlock();
        List<Player> near = b.getWorld().getPlayers().stream().filter(p -> p.getLocation().distanceSquared(b.getLocation()) < 12 * 12).toList();
        if (near.stream().anyMatch(plugin.apostles()::is)) return;      // ein Apostel am Braustand darf
        e.setCancelled(true);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!(b.getState() instanceof org.bukkit.block.BrewingStand bs)) return;
            org.bukkit.inventory.BrewerInventory inv = bs.getInventory();
            ItemStack ing = inv.getIngredient();
            if (ing == null || ing.getType().isAir()) return;
            inv.setIngredient(null);
            b.getWorld().dropItem(b.getLocation().add(0.5, 1.1, 0.5), ing).setVelocity(new org.bukkit.util.Vector(0, 0.15, 0));
        });
        for (Player p : near) tell(p, "potion_banned");
        if (plugin.getConfig().getBoolean("debug.traenke", true))
            plugin.getLogger().info("[Trank-Debug] Brauen von gebanntem Trank verhindert bei " + b.getX() + " " + b.getY() + " " + b.getZ());
    }

    /** Liste von Items saeubern: Speere und gebannte Traenke raus, Lunge entfernen. */
    private void clean(List<ItemStack> items) {
        Iterator<ItemStack> it = items.iterator();
        while (it.hasNext()) {
            ItemStack s = it.next();
            if (spear(s) || bannedPotion(s) || stripLunge(s) == null) it.remove();
        }
    }

    private void tell(Player p, String key) {
        p.sendActionBar(Component.text(Messages.t(plugin.languages().of(p), key), NamedTextColor.RED));
    }

    // ------------------------------------------------------------------ Herstellen

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareCraft(PrepareItemCraftEvent e) {
        if (!plugin.rulesFor(e.getView().getPlayer())) return;
        if (spear(e.getInventory().getResult())) e.getInventory().setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (!plugin.rulesFor(e.getWhoClicked())) return;
        if (spear(e.getRecipe().getResult())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        if (spear(e.getResult())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSmithing(PrepareSmithingEvent e) {
        if (!plugin.rulesFor(e.getView().getPlayer())) return;
        boolean upgrade = netheriteUpgrade(e.getInventory(), e.getResult());
        if (upgrade || spear(e.getResult())) e.setResult(null);
        if (upgrade && e.getView().getPlayer() instanceof Player p) tell(p, "netherite_banned");
    }

    /** Falls das Ergebnis schon im Schmiedetisch lag, als die Regeln angingen. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSmith(SmithItemEvent e) {
        if (!netheriteUpgrade(e.getInventory(), e.getInventory().getResult()) || !plugin.rulesFor(e.getWhoClicked())) return;
        e.setCancelled(true);
        if (e.getWhoClicked() instanceof Player p) tell(p, "netherite_banned");
    }

    /** Diamant rein, Netherit raus: Werkzeug, Waffen, Ruestung, auch fuer Pferd und Nautilus. */
    private boolean netheriteUpgrade(SmithingInventory inv, ItemStack result) {
        ItemStack base = inv.getInputEquipment();
        return result != null && base != null && result.getType().name().startsWith("NETHERITE_") && base.getType().name().startsWith("DIAMOND_")
                && plugin.getConfig().getBoolean("bans.netherite_upgrade", true);
    }

    // ------------------------------------------------------------------ Loot, Handel, Angeln, Mobs

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLoot(LootGenerateEvent e) {
        if (!plugin.rulesFor(e.getEntity())) return;
        List<ItemStack> loot = new java.util.ArrayList<>(e.getLoot());
        clean(loot);
        e.setLoot(loot);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTrade(VillagerAcquireTradeEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        ItemStack res = e.getRecipe().getResult();
        if (spear(res) || bannedVillagerArrow(res) || stripLunge(res.clone()) == null) {
            e.setCancelled(true);
            return;
        }
        if (hasLunge(res)) {
            ItemStack fixed = stripLunge(res.clone());
            if (fixed != null && !fixed.equals(res)) {
                MerchantRecipe r = e.getRecipe();
                MerchantRecipe nr = new MerchantRecipe(fixed, r.getUses(), r.getMaxUses(),
                        r.hasExperienceReward(), r.getVillagerExperience(), r.getPriceMultiplier());
                nr.setIngredients(r.getIngredients());
                e.setRecipe(nr);
            }
        }
    }

    /** Dorfbewohner, die so einen Pfeil schon im Angebot haben, verlieren ihn beim Anklicken - bevor sich das Fenster oeffnet. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVillager(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof AbstractVillager v) || !plugin.rulesFor(e.getPlayer())) return;
        List<MerchantRecipe> trades = new java.util.ArrayList<>(v.getRecipes());
        if (trades.removeIf(r -> bannedVillagerArrow(r.getResult()))) v.setRecipes(trades);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (!plugin.rulesFor(e.getPlayer())) return;
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(e.getCaught() instanceof Item item)) return;
        ItemStack s = item.getItemStack();
        if (spear(s)) {
            item.remove();
            return;
        }
        ItemStack fixed = stripLunge(s);
        if (fixed == null) item.setItemStack(new ItemStack(Material.BOOK));
        else item.setItemStack(fixed);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        clean(e.getDrops());
    }

    /** Mobs (z. B. Zombies, Husks) spawnen ohne Speer. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!plugin.rulesOn()) return;                 // /a rules off: keine Beschraenkungen
        if (!spearsBanned()) return;
        LivingEntity le = e.getEntity();
        // nur Mobs, die etwas in der Hand halten koennen (bei Tieren und Monsterfarmen sonst hunderte Aufgaben umsonst)
        if (!(le instanceof org.bukkit.entity.Zombie || le instanceof org.bukkit.entity.AbstractSkeleton || le instanceof org.bukkit.entity.PiglinAbstract)) {
            EntityEquipment held = le.getEquipment();
            if (held == null || !isSpear(held.getItemInMainHand().getType()) && !isSpear(held.getItemInOffHand().getType())) return;
        }
        if (spawned.isEmpty()) Bukkit.getScheduler().runTask(plugin, this::disarm);
        spawned.add(le);
    }

    private final List<LivingEntity> spawned = new java.util.ArrayList<>();       // Mobs aus diesem Tick, eine Aufgabe fuer alle

    private void disarm() {
        List<LivingEntity> all = List.copyOf(spawned);
        spawned.clear();
        for (LivingEntity le : all) {
            EntityEquipment eq = le.getEquipment();
            if (eq == null || !le.isValid()) continue;
            if (isSpear(eq.getItemInMainHand().getType())) eq.setItemInMainHand(null);
            if (isSpear(eq.getItemInOffHand().getType())) eq.setItemInOffHand(null);
        }
    }

    // ------------------------------------------------------------------ Spieler

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(EntityPickupItemEvent e) {
        ItemStack s = e.getItem().getItemStack();
        boolean potion = bannedPotion(s), banned = potion || spear(s);
        if (!banned && !hasLunge(s) || !plugin.rulesFor(e.getEntity())) return;
        if (banned) {
            e.setCancelled(true);
            e.getItem().remove();
            if (potion && e.getEntity() instanceof Player p) tell(p, "potion_banned");
            return;
        }
        ItemStack fixed = stripLunge(s.clone());
        if (fixed == null) {
            e.setCancelled(true);
            e.getItem().setItemStack(new ItemStack(Material.BOOK, s.getAmount()));
        } else if (!fixed.equals(s)) {
            e.getItem().setItemStack(fixed);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL || !spear(e.getItem()) || !plugin.rulesFor(e.getPlayer())) return;
        e.setCancelled(true);
        e.getPlayer().getInventory().remove(e.getItem().getType());
        tell(e.getPlayer(), "spear_banned");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof LivingEntity d && d.getEquipment() != null && spear(d.getEquipment().getItemInMainHand()) && plugin.rulesFor(d)) {
            e.setCancelled(true);
            if (d instanceof Player p) tell(p, "spear_banned");
        }
    }

    // ------------------------------------------------------------------ Verzaubern

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareEnchant(PrepareItemEnchantEvent e) {
        if (!plugin.rulesFor(e.getEnchanter())) return;
        if (spear(e.getItem())) {
            e.setCancelled(true);
            return;
        }
        if (!lungeBanned()) return;
        EnchantmentOffer[] offers = e.getOffers();
        for (int i = 0; i < offers.length; i++) if (offers[i] != null && offers[i].getEnchantment().equals(lunge)) offers[i] = null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEnchant(EnchantItemEvent e) {
        if (!plugin.rulesFor(e.getEnchanter())) return;
        if (!lungeBanned()) return;
        e.getEnchantsToAdd().remove(lunge);
        if (e.getEnchantsToAdd().isEmpty()) e.setCancelled(true);
    }

    /** Speere aus Inventaren entfernen, Lunge von Items entfernen (alle 2 s). */
    void check(Player p, ItemStack[] contents) {
        if (!plugin.rulesFor(p)) return;
        PlayerInventory inv = p.getInventory();
        boolean noLunge = lungeBanned(), removed = false, potion = false;
        for (int i = 0; i < contents.length; i++) {
            ItemStack s = contents[i];
            if (s == null) continue;
            if (spear(s)) {
                inv.setItem(i, null);
                removed = true;
            } else if (bannedPotion(s)) {
                inv.setItem(i, null);
                potion = true;
            } else if (noLunge && ItemScan.enchanted(s, lunge)) {
                ItemStack fixed = stripLunge(s.clone());
                if (fixed == null) inv.setItem(i, new ItemStack(Material.BOOK, s.getAmount()));
                else if (!fixed.equals(s)) inv.setItem(i, fixed);
            }
        }
        if (removed) tell(p, "spear_banned");
        if (potion) {
            tell(p, "potion_banned");
            if (plugin.getConfig().getBoolean("debug.traenke", true)) plugin.getLogger().info("[Trank-Debug] gebannten Trank aus dem Inventar von " + p.getName() + " entfernt");
        }
    }
}
