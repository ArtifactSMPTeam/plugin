package de.artifactsmp;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemContainerContents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Merkt sich, wo jede Waffe zuletzt gesehen wurde: bei einem Spieler, in seiner Endertruhe, in einer Kiste,
 * am Boden, in einem Rahmen/Ruestungsstaender - oder ob sie verloren ging (Lava, Void, verschwunden ...).
 * Grundlage fuer /a waffe wo und das Admin-Menue. Kein Dupe-Schutz.
 */
public final class WeaponTracker implements Listener {

    public enum Kind { PLAYER, ENDER_CHEST, CONTAINER, GROUND, ENTITY, LOST }

    /** worldId: Kennung der Welt, null bei Eintraegen von vor 2.0.43. Eine neue Welt mit gleichem Namen hat eine andere. */
    public record Sighting(WeaponType type, Kind kind, UUID holder, String holderName, String world, UUID worldId, double x, double y, double z,
                           long time, String detail) {
        public Location location() {
            World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z);
        }
    }

    private final ArtifactSMP plugin;
    private final File file;
    private final Map<WeaponType, Sighting> last = new EnumMap<>(WeaponType.class);
    private final Map<UUID, String> itemDamage = new HashMap<>();   // Item-Entity -> letzte Schadensursache
    private final Set<UUID> pickedUp = new HashSet<>();
    /** Was die Waffe gerade traegt und sich bewegen kann: Item am Boden, Mob, Truhenboot ... */
    private final Map<WeaponType, Entity> carrier = new EnumMap<>(WeaponType.class);
    private boolean dirty;

    public WeaponTracker(ArtifactSMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "weapon-tracking.yml");
    }

    // ------------------------------------------------------------------ Speichern

    public void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection s = y.getConfigurationSection("weapons");
        if (s == null) return;
        for (String id : s.getKeys(false)) {
            WeaponType t = WeaponType.byId(id);
            ConfigurationSection c = s.getConfigurationSection(id);
            if (t == null || c == null) continue;
            try {
                String h = c.getString("holder"), w = c.getString("world_id");
                last.put(t, new Sighting(t, Kind.valueOf(c.getString("kind", "LOST")), h == null || h.isEmpty() ? null : UUID.fromString(h),
                        c.getString("holder_name"), c.getString("world", "world"), w == null ? null : UUID.fromString(w), c.getDouble("x"), c.getDouble("y"), c.getDouble("z"),
                        c.getLong("time"), c.getString("detail", "")));
            } catch (IllegalArgumentException ignored) {
            }
        }
        watchHoppers();
    }

    public void save() {
        if (!dirty) return;
        dirty = false;
        List<Sighting> all = List.copyOf(last.values());
        plugin.files().save(file.toPath(), () -> text(all));
    }

    private static String text(List<Sighting> all) {
        YamlConfiguration y = new YamlConfiguration();
        for (Sighting s : all) {
            String p = "weapons." + s.type().id + ".";
            y.set(p + "kind", s.kind().name());
            y.set(p + "holder", s.holder() == null ? "" : s.holder().toString());
            y.set(p + "holder_name", s.holderName());
            y.set(p + "world", s.world());
            y.set(p + "world_id", s.worldId() == null ? null : s.worldId().toString());
            y.set(p + "x", Math.round(s.x() * 10) / 10.0);
            y.set(p + "y", Math.round(s.y() * 10) / 10.0);
            y.set(p + "z", Math.round(s.z() * 10) / 10.0);
            y.set(p + "time", s.time());
            y.set(p + "detail", s.detail());
        }
        return y.saveToString();
    }

    private void record(WeaponType t, Kind k, UUID holder, String holderName, Location at, String detail) {
        if (at == null || at.getWorld() == null) return;
        carrier.remove(t);
        Sighting old = last.get(t);
        // gleicher Ort/Art wie bisher -> Zeitpunkt nur bei Spielern aktualisieren (sonst "seit" erhalten)
        boolean same = old != null && old.kind() == k && java.util.Objects.equals(old.holder(), holder) && at.getWorld().getUID().equals(old.worldId())
                && Math.abs(old.x() - at.getX()) < 2 && Math.abs(old.y() - at.getY()) < 2 && Math.abs(old.z() - at.getZ()) < 2
                && java.util.Objects.equals(old.detail(), detail);
        if (same && k != Kind.PLAYER) return;
        if (holderName == null && holder != null) holderName = Bukkit.getOfflinePlayer(holder).getName();
        last.put(t, new Sighting(t, k, holder, holderName, at.getWorld().getName(), at.getWorld().getUID(), at.getX(), at.getY(), at.getZ(), System.currentTimeMillis(), detail));
        dirty = true;
        watchHoppers();
    }

    /**
     * Trichter melden jede einzelne Bewegung, sobald irgendein Plugin darauf hoert - auf einem Server mit vielen Trichtern teuer.
     * Deshalb nur zuhoeren, solange ueberhaupt eine Waffe in einem Behaelter liegt.
     */
    private final Listener hoppers = new Listener() {
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onMove(InventoryMoveItemEvent e) {
            WeaponType t = plugin.items().identify(e.getItem());
            if (t == null || e.getDestination().getLocation() == null) return;
            record(t, Kind.CONTAINER, null, null, e.getDestination().getLocation(), e.getDestination().getType().name().toLowerCase(java.util.Locale.ROOT));
            save();
        }
    };
    private boolean watching;

    private void watchHoppers() {
        boolean need = false;
        for (Sighting s : last.values()) if (s.kind() == Kind.CONTAINER) { need = true; break; }
        if (need == watching) return;
        watching = need;
        if (need) Bukkit.getPluginManager().registerEvents(hoppers, plugin);
        else org.bukkit.event.HandlerList.unregisterAll(hoppers);
    }

    /** Letzter Fundort, aber nur aus der jetzigen Welt. Nach einem Welt-Reset gelten die alten Orte nicht mehr. */
    private Sighting known(WeaponType t) {
        Sighting s = last.get(t);
        if (s == null) return null;
        if (s.worldId() == null) return plugin.altars().crafted(t) > 0 ? s : null;      // alte Datei: ungecraftet kann nur von frueher sein
        World w = Bukkit.getWorld(s.world());
        return w == null || w.getUID().equals(s.worldId()) ? s : null;
    }

    /** Altar, an dem die Waffe noch zu haben ist: der naechste in der Welt des Spielers, sonst irgendeiner. null = keiner. */
    private Location altar(WeaponType t, Player viewer) {
        if (!plugin.altars().forgeable(t)) return null;
        Location best = null;
        double bd = 0;
        for (Location a : plugin.altars().altarLocations(t)) {
            double d = viewer != null && a.getWorld() == viewer.getWorld() ? a.distanceSquared(viewer.getLocation()) : Double.MAX_VALUE;
            if (best == null || d < bd) {
                best = a;
                bd = d;
            }
        }
        return best;
    }

    /** Ort nachtragen, wenn sich das Item, der Mob oder das Boot mit der Waffe bewegt hat. */
    private void follow(WeaponType t) {
        Entity e = carrier.get(t);
        Sighting s = last.get(t);
        if (e == null || s == null) return;
        Location at = e.getLocation();
        if (s.world().equals(at.getWorld().getName()) && Math.abs(s.x() - at.getX()) < 0.5 && Math.abs(s.y() - at.getY()) < 0.5 && Math.abs(s.z() - at.getZ()) < 0.5) return;
        last.put(t, new Sighting(t, s.kind(), s.holder(), s.holderName(), at.getWorld().getName(), at.getWorld().getUID(), at.getX(), at.getY(), at.getZ(), s.time(), s.detail()));
        dirty = true;
    }

    private void followAll() {
        for (WeaponType t : carrier.keySet()) if (carrier.get(t).isValid()) follow(t);
    }

    // ------------------------------------------------------------------ Waffen in Items finden (auch in Shulkern/Buendeln)

    /**
     * Kisteninhalte, in denen sicher keine Waffe steckt. Der Inhalt einer Shulkerkiste im Inventar ist unveraenderlich (aendert er sich, gibt es
     * einen neuen) - so muss jede Kiste nur einmal ausgepackt werden und nicht bei jeder Suche.
     */
    private final Set<ItemContainerContents> harmless = new HashSet<>();

    private boolean each(ItemStack it, String where, BiConsumer<WeaponType, String> f, int depth) {
        if (it == null || it.isEmpty()) return false;
        WeaponType t = plugin.items().identify(it);
        if (t != null) {
            f.accept(t, where);
            return true;
        }
        if (depth > 2) return false;
        boolean found = false;
        for (ItemStack in : ItemScan.inBundle(it)) found |= each(in, "bundle", f, depth + 1);
        ItemContainerContents box = it.hasData(DataComponentTypes.CONTAINER) ? it.getData(DataComponentTypes.CONTAINER) : null;
        if (box == null || harmless.contains(box)) return found;
        boolean inside = false;
        for (ItemStack in : box.contents()) inside |= each(in, "shulker", f, depth + 1);
        if (!inside && depth == 0) {
            if (harmless.size() >= 1000) harmless.clear();
            harmless.add(box);
        }
        return found | inside;
    }

    private void eachIn(ItemStack[] items, String where, BiConsumer<WeaponType, String> f) {
        for (ItemStack it : items) each(it, where, f, 0);
    }

    /** nach dem Neuladen der Waffen-Configs: was eine Waffe ist, kann sich geaendert haben */
    void configChanged() {
        harmless.clear();
    }

    /** Alle 10 Sekunden. */
    void tick() {
        followAll();
        save();
    }

    /** Alle Online-Spieler (Inventar, Cursor, Endertruhe) durchsehen. */
    public void scanOnline() {
        for (Player p : Bukkit.getOnlinePlayers()) scan(p);
        tick();
    }

    void scan(Player p) {
        Location at = p.getLocation();
        BiConsumer<WeaponType, String> inv = (t, w) -> record(t, Kind.PLAYER, p.getUniqueId(), p.getName(), at, w.equals("inv") ? "" : w);
        eachIn(p.getInventory().getContents(), "inv", inv);
        each(p.getItemOnCursor(), "inv", inv, 0);
        eachIn(p.getEnderChest().getContents(), "ender", (t, w) -> record(t, Kind.ENDER_CHEST, p.getUniqueId(), p.getName(), at, w.equals("ender") ? "" : w));
    }

    /** Waffen, die gerade online bei Spielern sind (live). */
    public Map<WeaponType, List<Player>> liveHolders() {
        Map<WeaponType, List<Player>> out = new EnumMap<>(WeaponType.class);
        for (Player p : Bukkit.getOnlinePlayers()) {
            BiConsumer<WeaponType, String> f = (t, w) -> out.computeIfAbsent(t, k -> new ArrayList<>()).add(p);
            eachIn(p.getInventory().getContents(), "inv", f);
            each(p.getItemOnCursor(), "inv", f, 0);
        }
        return out;
    }

    // ------------------------------------------------------------------ Ereignisse

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        scan(e.getPlayer());
        save();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        Inventory top = e.getView().getTopInventory();
        InventoryType tt = top.getType();
        if (tt == InventoryType.CRAFTING || tt == InventoryType.CREATIVE || tt == InventoryType.PLAYER || tt == InventoryType.ENDER_CHEST) return;
        if (top.getHolder() == null || top.getHolder() instanceof org.bukkit.entity.HumanEntity) return;
        Location at = top.getLocation();
        if (at == null) return;
        Player p = e.getPlayer() instanceof Player pl ? pl : null;
        String what = tt.name().toLowerCase(java.util.Locale.ROOT);
        eachIn(top.getContents(), what, (t, w) -> {
            record(t, Kind.CONTAINER, p == null ? null : p.getUniqueId(), p == null ? null : p.getName(), at, w.equals(what) ? what : what + "/" + w);
            if (top.getHolder() instanceof Entity cart) carrier.put(t, cart);
        });
        if (p != null) scan(p);
        save();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHopperPickup(InventoryPickupItemEvent e) {
        WeaponType t = plugin.items().identify(e.getItem().getItemStack());
        if (t == null || e.getInventory().getLocation() == null) return;
        pickedUp.add(e.getItem().getUniqueId());
        record(t, Kind.CONTAINER, null, null, e.getInventory().getLocation(), e.getInventory().getType().name().toLowerCase(java.util.Locale.ROOT));
        save();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent e) {
        WeaponType t = plugin.items().identify(e.getEntity().getItemStack());
        if (t == null) return;
        String thrower = e.getEntity().getThrower() == null ? null : Bukkit.getOfflinePlayer(e.getEntity().getThrower()).getName();
        record(t, Kind.GROUND, e.getEntity().getThrower(), thrower, e.getLocation(), "");
        carrier.put(t, e.getEntity());
        save();
    }

    /** Waffe am Boden taucht auf: Chunk wieder geladen oder durch ein Portal gefallen. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdd(EntityAddToWorldEvent e) {
        if (!(e.getEntity() instanceof Item it)) return;
        WeaponType t = plugin.items().identify(it.getItemStack());
        if (t == null) return;
        Sighting s = known(t);
        boolean known = s != null && s.kind() == Kind.GROUND;
        record(t, Kind.GROUND, known ? s.holder() : null, known ? s.holderName() : null, it.getLocation(), "");
        carrier.put(t, it);
        save();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent e) {
        WeaponType t = plugin.items().identify(e.getItem().getItemStack());
        if (t == null) return;
        pickedUp.add(e.getItem().getUniqueId());
        if (e.getEntity() instanceof Player p) record(t, Kind.PLAYER, p.getUniqueId(), p.getName(), p.getLocation(), "");
        else {
            record(t, Kind.ENTITY, null, null, e.getEntity().getLocation(), e.getEntity().getType().name().toLowerCase(java.util.Locale.ROOT));
            carrier.put(t, e.getEntity());
        }
        save();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Item it && plugin.items().identify(it.getItemStack()) != null)
            itemDamage.put(it.getUniqueId(), e.getCause().name().toLowerCase(java.util.Locale.ROOT));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDespawn(ItemDespawnEvent e) {
        if (plugin.items().identify(e.getEntity().getItemStack()) != null) itemDamage.put(e.getEntity().getUniqueId(), "despawn");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemove(EntityRemoveFromWorldEvent e) {
        if (!carrier.isEmpty() && carrier.containsValue(e.getEntity())) for (WeaponType t : WeaponType.values()) if (carrier.get(t) == e.getEntity()) {
            follow(t);                                 // letzter Ort, bevor der Chunk entladen wird
            carrier.remove(t);
            if (dirty) save();
        }
        if (!(e.getEntity() instanceof Item it)) return;
        UUID id = it.getUniqueId();
        boolean picked = pickedUp.remove(id);
        String cause = itemDamage.remove(id);
        WeaponType t = plugin.items().identify(it.getItemStack());
        if (t == null || picked) return;
        Location at = it.getLocation();
        if (at.getY() < at.getWorld().getMinHeight()) cause = "void";
        else if (!it.isDead()) return;                 // nur Chunk entladen -> liegt noch dort
        record(t, Kind.LOST, null, null, at, cause == null ? "destroyed" : cause);
        save();
        plugin.getLogger().warning("Waffe verloren: " + t.id + " (" + (cause == null ? "zerstoert" : cause) + ") bei "
                + at.getWorld().getName() + " " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFrame(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof ItemFrame f)) return;
        WeaponType t = plugin.items().identify(e.getPlayer().getInventory().getItem(e.getHand()));
        if (t != null && (f.getItem() == null || f.getItem().getType().isAir()))
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (plugin.items().identify(f.getItem()) == t) {
                    record(t, Kind.ENTITY, e.getPlayer().getUniqueId(), e.getPlayer().getName(), f.getLocation(), "item_frame");
                    save();
                }
            });
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStand(PlayerArmorStandManipulateEvent e) {
        WeaponType t = plugin.items().identify(e.getPlayerItem());
        ArmorStand st = e.getRightClicked();
        if (t != null) {
            record(t, Kind.ENTITY, e.getPlayer().getUniqueId(), e.getPlayer().getName(), st.getLocation(), "armor_stand");
            save();
        }
    }

    // ------------------------------------------------------------------ Ausgabe

    private static String ago(Lang l, long since) {
        long s = Math.max(0, (System.currentTimeMillis() - since) / 1000);
        if (s < 60) return l == Lang.DE ? "gerade eben" : "just now";
        long m = s / 60, h = m / 60, d = h / 24;
        if (d > 0) return l == Lang.DE ? "vor " + d + (d == 1 ? " Tag" : " Tagen") : d + (d == 1 ? " day ago" : " days ago");
        if (h > 0) return l == Lang.DE ? "vor " + h + " Std." : h + " h ago";
        return l == Lang.DE ? "vor " + m + " Min." : m + " min ago";
    }

    private static String coords(Location at) {
        return at.getWorld().getName() + " " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ();
    }

    private static String where(Lang l, String d) {
        if (d == null || d.isEmpty()) return "";
        int in = d.indexOf('/');                               // z. B. Shulkerkiste in einer Truhe
        if (in > 0) return where(l, d.substring(0, in)) + ", " + where(l, d.substring(in + 1));
        String x = switch (d) {
            case "chest" -> l == Lang.DE ? "einer Truhe" : "a chest";
            case "barrel" -> l == Lang.DE ? "einem Fass" : "a barrel";
            case "shulker_box" -> l == Lang.DE ? "einer Shulkerkiste" : "a shulker box";
            case "hopper" -> l == Lang.DE ? "einem Trichter" : "a hopper";
            case "shulker" -> l == Lang.DE ? "in einer Shulkerkiste" : "in a shulker box";
            case "bundle" -> l == Lang.DE ? "in einem Bündel" : "in a bundle";
            case "item_frame" -> l == Lang.DE ? "Rahmen" : "item frame";
            case "armor_stand" -> l == Lang.DE ? "Rüstungsständer" : "armor stand";
            default -> d.replace('_', ' ');
        };
        return x;
    }

    private String lastSeen(Lang l, UUID u) {
        if (u == null) return "";
        OfflinePlayer op = Bukkit.getOfflinePlayer(u);
        if (op.isOnline()) return "online";
        long seen = op.getLastSeen();
        return seen <= 0 ? "offline" : (l == Lang.DE ? "offline, zuletzt online " : "offline, last online ") + ago(l, seen);
    }

    /** Ziel fuer den Kompass; at = null, wenn die Welt nicht geladen ist. */
    record Spot(Location at, String world, int x, int y, int z, String text, NamedTextColor color) {
    }

    private static Spot spot(Location at, String text, NamedTextColor c) {
        return new Spot(at, at.getWorld().getName(), at.getBlockX(), at.getBlockY(), at.getBlockZ(), text, c);
    }

    private static Spot altarSpot(Location altar, Lang l) {
        return spot(altar, l == Lang.DE ? "am Altar, noch nicht gecraftet" : "at its altar, not crafted yet", NamedTextColor.AQUA);
    }

    private Map<WeaponType, List<Player>> live = Map.of();
    private int liveTick = -1;

    /**
     * Wohin der Kompass zeigt: solange die Waffe nicht gecraftet ist, zu ihrem Altar (auch wenn es Kopien aus /a waffe give gibt).
     * Danach zum naechsten Spieler, der sie traegt, sonst zum letzten bekannten Ort. null = kein Altar und noch nie gesehen.
     */
    Spot spot(WeaponType t, Player viewer, Lang l) {
        Location altar = altar(t, viewer);
        if (altar != null && plugin.altars().crafted(t) == 0) return altarSpot(altar, l);
        if (liveTick != Bukkit.getCurrentTick()) {             // einmal pro Tick reicht fuer alle Kompasse
            liveTick = Bukkit.getCurrentTick();
            live = liveHolders();
        }
        boolean de = l == Lang.DE;
        Player holder = null;
        double best = 0;
        for (Player p : live.getOrDefault(t, List.of())) {
            if (p == viewer) continue;
            double d = p.getWorld() == viewer.getWorld() ? p.getLocation().distanceSquared(viewer.getLocation()) : Double.MAX_VALUE;
            if (holder == null || d < best) {
                holder = p;
                best = d;
            }
        }
        if (holder != null) return spot(holder.getLocation(), (de ? "bei " : "held by ") + holder.getName() + " (online)", NamedTextColor.GREEN);
        follow(t);
        Sighting s = known(t);
        if (altar != null && (s == null || s.kind() == Kind.LOST)) return altarSpot(altar, l);     // weg, aber noch einmal zu haben
        if (s == null) return null;
        String who = s.holderName() == null ? "?" : s.holderName(), d = where(l, s.detail());
        Player online = s.holder() == null ? null : Bukkit.getPlayer(s.holder());
        String inside = d.isEmpty() ? "" : " (" + d + ")";
        NamedTextColor c = s.kind() == Kind.LOST ? NamedTextColor.RED : s.kind() == Kind.PLAYER ? NamedTextColor.YELLOW : NamedTextColor.GOLD;
        String text = switch (s.kind()) {
            case PLAYER -> online == viewer ? (de ? "du hast sie selbst" : "you have it yourself") + inside
                    : online != null ? (de ? "zuletzt bei " : "last seen with ") + who + inside
                    : (de ? "Logout-Ort von " : "logout spot of ") + who + inside;
            case ENDER_CHEST -> (de ? "in der Endertruhe von " : "in the ender chest of ") + who + inside
                    + (online != null ? " (online)" : de ? ", hier ausgeloggt" : ", logged out here");
            case CONTAINER -> "in " + d;
            case GROUND -> de ? "liegt am Boden" : "on the ground";
            case ENTITY -> (de ? "im " : "in ") + d;
            case LOST -> (de ? "VERLOREN (" : "LOST (") + s.detail() + ")";
        };
        if (s.kind() == Kind.ENDER_CHEST && online != null) return spot(online.getLocation(), text, c);
        Location at = s.location();
        return at != null ? spot(at, text, c)
                : new Spot(null, s.world(), (int) Math.floor(s.x()), (int) Math.floor(s.y()), (int) Math.floor(s.z()), text, c);
    }

    /** Eine Zeile Text "wo ist die Waffe" (ohne Waffenname). Liefert auch den Zielort fuer einen Teleport. */
    public record Status(String text, NamedTextColor color, Location target) {
    }

    public Status status(WeaponType t, Lang l, Map<WeaponType, List<Player>> live) {
        List<Player> holders = live.get(t);
        if (holders != null && !holders.isEmpty()) {
            List<String> names = new ArrayList<>();
            for (Player p : holders) names.add(p.getName());
            Player p = holders.get(0);
            return new Status((l == Lang.DE ? "bei " : "held by ") + String.join(", ", names) + " (online) – " + coords(p.getLocation()),
                    NamedTextColor.GREEN, p.getLocation());
        }
        Sighting s = known(t);
        int done = plugin.altars().crafted(t);
        Location altar = altar(t, null);
        if (altar != null && (done == 0 || s == null || s.kind() == Kind.LOST))
            return new Status((l == Lang.DE ? "am Altar, noch nicht gecraftet – " : "at its altar, not crafted yet – ") + coords(altar), NamedTextColor.AQUA,
                    altar.clone().add(0, 0, 2));
        if (s == null) {
            return done > 0
                    ? new Status(l == Lang.DE ? "geschmiedet, aber noch nicht gesehen" : "forged, but not seen yet", NamedTextColor.GRAY, null)
                    : new Status(l == Lang.DE ? "noch nicht geschmiedet" : "not forged yet", NamedTextColor.DARK_GRAY, null);
        }
        Location at = s.location();
        String pos = at == null ? s.world() : coords(at);
        String who = s.holderName() == null ? "?" : s.holderName();
        String d = where(l, s.detail());
        String txt = switch (s.kind()) {
            case PLAYER -> (l == Lang.DE ? "bei " : "held by ") + who + (d.isEmpty() ? "" : " (" + d + ")") + " – " + lastSeen(l, s.holder())
                    + " – " + (l == Lang.DE ? "zuletzt bei " : "last at ") + pos;
            case ENDER_CHEST -> (l == Lang.DE ? "in der Endertruhe von " : "in the ender chest of ") + who + (d.isEmpty() ? "" : " (" + d + ")")
                    + " – " + lastSeen(l, s.holder());
            case CONTAINER -> (l == Lang.DE ? "in " : "in ") + d + " " + pos + (s.holderName() == null ? "" : (l == Lang.DE ? " (zuletzt geöffnet von " : " (last opened by ") + who + ")")
                    + " – " + ago(l, s.time());
            case GROUND -> (l == Lang.DE ? "liegt am Boden " : "on the ground ") + pos + " – " + ago(l, s.time());
            case ENTITY -> (l == Lang.DE ? "im " : "in ") + d + " " + pos + " – " + ago(l, s.time());
            case LOST -> (l == Lang.DE ? "VERLOREN (" : "LOST (") + s.detail() + ") " + pos + " – " + ago(l, s.time())
                    + (l == Lang.DE ? " – Altar freigeben: /a altar reset " : " – free the altar: /a altar reset ") + t.id;
        };
        NamedTextColor c = switch (s.kind()) {
            case PLAYER -> NamedTextColor.YELLOW;
            case LOST -> NamedTextColor.RED;
            default -> NamedTextColor.GOLD;
        };
        return new Status(txt, c, at);
    }

    /** /a waffe wo [waffe] */
    public void command(CommandSender s, String[] args) {
        Lang l = plugin.languages().of(s);
        scanOnline();
        Map<WeaponType, List<Player>> live = liveHolders();
        List<WeaponType> list = new ArrayList<>();
        if (args.length >= 1) {
            WeaponType t = WeaponType.byId(args[0].toLowerCase(java.util.Locale.ROOT));
            if (t == null) {
                s.sendMessage(Component.text(Messages.t(l, "unknown_weapon", args[0]), NamedTextColor.RED));
                return;
            }
            list.add(t);
        } else list.addAll(List.of(WeaponType.values()));
        s.sendMessage(Component.text(Messages.t(l, "where_title"), NamedTextColor.GOLD));
        for (WeaponType t : list) {
            Status st = status(t, l, live);
            int max = plugin.altars().maxCrafts(t);
            Component line = Component.text(" - ", NamedTextColor.GRAY).append(plugin.items().displayName(t, l))
                    .append(Component.text(" [" + plugin.altars().crafted(t) + "/" + (max > 0 ? max : "∞") + "] ", NamedTextColor.DARK_GRAY))
                    .append(Component.text(st.text(), st.color()));
            if (st.target() != null && s instanceof Player) {
                Location at = st.target();
                String tp = "/execute in " + at.getWorld().getKey().asString() + " run tp @s " + at.getBlockX() + " " + (at.getBlockY() + 1) + " " + at.getBlockZ();
                line = line.clickEvent(ClickEvent.runCommand(tp)).hoverEvent(HoverEvent.showText(Component.text(Messages.t(l, "where_click_tp"))));
            }
            s.sendMessage(line);
        }
    }
}
