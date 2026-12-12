package de.artifactsmp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.enchantments.EnchantmentOffer;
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
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Iterator;
import java.util.List;

/**
 * Gebannte Items: Speere (alle *_SPEAR, ab Minecraft 1.21.11) komplett, Verzauberung "Lunge" aus allem Loot.
 * Speere und Lunge werden ueber ihre Namen erkannt, damit das Plugin auch auf Versionen ohne sie laeuft.
 */
public final class BanManager implements Listener {

    private final ArtifactSMP plugin;
    private final Enchantment lunge;

    public BanManager(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.lunge = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("lunge"));
        Bukkit.getScheduler().runTaskTimer(plugin, this::sweepPlayers, 40L, 40L);
    }

    private boolean spearsBanned() {
        return plugin.getConfig().getBoolean("bans.spears", true);
    }

    private boolean lungeBanned() {
        return lunge != null && plugin.getConfig().getBoolean("bans.lunge", true);
    }

    public static boolean isSpear(Material m) {
        return m != null && m.name().endsWith("_SPEAR");
    }

    private boolean spear(ItemStack it) {
        return spearsBanned() && it != null && isSpear(it.getType()) && !IngredientItems.isIngredient(it);
    }

    /** Lunge entfernen. null = Item ist danach wertlos (leeres Verzauberungsbuch) und soll verschwinden. */
    private ItemStack stripLunge(ItemStack it) {
        if (!lungeBanned() || it == null || !it.hasItemMeta()) return it;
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

    /** Liste von Items saeubern: Speere raus, Lunge entfernen. */
    private void clean(List<ItemStack> items) {
        Iterator<ItemStack> it = items.iterator();
        while (it.hasNext()) {
            ItemStack s = it.next();
            if (spear(s) || stripLunge(s) == null) it.remove();
        }
    }

    private void tell(Player p, String key) {
        p.sendActionBar(Component.text(Messages.t(plugin.languages().of(p), key), NamedTextColor.RED));
    }

    // ------------------------------------------------------------------ Herstellen

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareCraft(PrepareItemCraftEvent e) {
        if (spear(e.getInventory().getResult())) e.getInventory().setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (spear(e.getRecipe().getResult())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafter(CrafterCraftEvent e) {
        if (spear(e.getResult())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onSmithing(PrepareSmithingEvent e) {
        if (spear(e.getResult())) e.setResult(null);
    }

    // ------------------------------------------------------------------ Loot, Handel, Angeln, Mobs

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLoot(LootGenerateEvent e) {
        List<ItemStack> loot = new java.util.ArrayList<>(e.getLoot());
        clean(loot);
        e.setLoot(loot);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTrade(VillagerAcquireTradeEvent e) {
        ItemStack res = e.getRecipe().getResult();
        if (spear(res) || stripLunge(res.clone()) == null) {
            e.setCancelled(true);
            return;
        }
        if (lungeBanned() && res.hasItemMeta()) {
            ItemStack fixed = stripLunge(res.clone());
            if (fixed != null && !fixed.equals(res)) {
                org.bukkit.inventory.MerchantRecipe r = e.getRecipe();
                org.bukkit.inventory.MerchantRecipe nr = new org.bukkit.inventory.MerchantRecipe(fixed, r.getUses(), r.getMaxUses(),
                        r.hasExperienceReward(), r.getVillagerExperience(), r.getPriceMultiplier());
                nr.setIngredients(r.getIngredients());
                e.setRecipe(nr);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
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
        clean(e.getDrops());
    }

    /** Mobs (z. B. Zombies, Husks) spawnen ohne Speer. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!spearsBanned()) return;
        LivingEntity le = e.getEntity();
        Bukkit.getScheduler().runTask(plugin, () -> {
            EntityEquipment eq = le.getEquipment();
            if (eq == null || !le.isValid()) return;
            if (isSpear(eq.getItemInMainHand().getType())) eq.setItemInMainHand(null);
            if (isSpear(eq.getItemInOffHand().getType())) eq.setItemInOffHand(null);
        });
    }

    // ------------------------------------------------------------------ Spieler

    @EventHandler(priority = EventPriority.HIGH)
    public void onPickup(EntityPickupItemEvent e) {
        ItemStack s = e.getItem().getItemStack();
        if (spear(s)) {
            e.setCancelled(true);
            e.getItem().remove();
            return;
        }
        if (lungeBanned() && s.hasItemMeta()) {
            ItemStack fixed = stripLunge(s.clone());
            if (fixed == null) {
                e.setCancelled(true);
                e.getItem().setItemStack(new ItemStack(Material.BOOK, s.getAmount()));
            } else if (!fixed.equals(s)) {
                e.getItem().setItemStack(fixed);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL || !spear(e.getItem())) return;
        e.setCancelled(true);
        e.getPlayer().getInventory().remove(e.getItem().getType());
        tell(e.getPlayer(), "spear_banned");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof LivingEntity d && d.getEquipment() != null && spear(d.getEquipment().getItemInMainHand())) {
            e.setCancelled(true);
            if (d instanceof Player p) tell(p, "spear_banned");
        }
    }

    // ------------------------------------------------------------------ Verzaubern

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareEnchant(PrepareItemEnchantEvent e) {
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
        if (!lungeBanned()) return;
        e.getEnchantsToAdd().remove(lunge);
        if (e.getEnchantsToAdd().isEmpty()) e.setCancelled(true);
    }

    /** Speere aus Inventaren entfernen, Lunge von Items entfernen (alle 2 s). */
    private void sweepPlayers() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerInventory inv = p.getInventory();
            ItemStack[] contents = inv.getContents();
            boolean removed = false;
            for (int i = 0; i < contents.length; i++) {
                ItemStack s = contents[i];
                if (s == null || s.getType().isAir()) continue;
                if (spear(s)) {
                    inv.setItem(i, null);
                    removed = true;
                } else if (lungeBanned() && s.hasItemMeta()) {
                    ItemStack fixed = stripLunge(s.clone());
                    if (fixed == null) inv.setItem(i, new ItemStack(Material.BOOK, s.getAmount()));
                    else if (!fixed.equals(s)) inv.setItem(i, fixed);
                }
            }
            if (removed) tell(p, "spear_banned");
        }
    }
}
