"""Frostfeste: verfallene Bergfestung auf einem verschneiten Berg (inspiriert vom Frosted Prison / Maledictus).
Ein Turm ist eingestuerzt; in seinem offenen Stumpf liegt der Goldblock fuer den Frostsense-Altar."""
import math

import numpy as np

from lib import Vol, AIR, stair, slab, underpin
from parts import tube, round_tower, square_tower, wall_seg, gable_roof, gothic_window, table, chairs_along, rubble_pile

META = dict(id="frost_scythe", name="Frost Citadel", anchor="surface", ground=12, blend=8,
            biomes=["snowy_taiga:1.0", "snowy_plains:0.85", "ice_spikes:0.85", "snowy_slopes:0.8", "grove:0.8", "frozen_peaks:0.75",
                    "jagged_peaks:0.75", "snowy_beach:0.6", "frozen_river:0.5"], min_biome_score=0.5,
            weapon="Frostsense")

STONE_GRAD = ["cobbled_deepslate", "deepslate_bricks", "tuff_bricks", "cracked_stone_bricks", "stone_bricks",
              "stone_bricks", "polished_andesite"]

WALL = "stone_bricks"
TRIM = "polished_andesite"


def _opening(v, cx, cz, r, a, y0, h, w=1):
    """Tuer/Durchgang durch eine runde Turmmauer in Richtung a (Breite 2*w+1)."""
    px, pz = -math.sin(a), math.cos(a)
    for rr in np.arange(r - 3.0, r + 1.6, 0.5):
        for o in range(-w, w + 1):
            x = cx + math.cos(a) * rr + px * o * 0.8
            z = cz + math.sin(a) * rr + pz * o * 0.8
            for y in range(y0, y0 + h):
                v.set(x, y, z, "air")


def _near(a, doors, tol=0.55):
    return any(abs((a - d + math.pi) % (2 * math.pi) - math.pi) < tol for d in doors)


def frost_tower(v, cx, cz, F, r, h, ground=None, walk=(), ladder=True, roof_h=None, furnish=None):
    """Runder Mauerturm: Etagen auf F (Hof), F+11 (Wehrgang) und F+20, Kegeldach mit Spitze."""
    rin = r - 2 + 0.2
    v.fill(v.cyl(cx, cz, r, F - 4, F + h - 1), WALL)
    v.fill(v.cyl(cx, cz, r + 1, F - 4, F + 1, r_in=r - 0.5), WALL)          # Sockel
    v.fill(v.cyl(cx, cz, r + 1, F + 2, F + 2, r_in=r - 0.5), TRIM)
    v.fill(v.cyl(cx, cz, rin, F, F + h - 1), "air")
    v.fill(v.cyl(cx, cz, rin, F - 1, F - 1), "spruce_planks")
    levels = [y for y in (F + 11, F + 20) if y < F + h - 4]
    for y in levels:
        v.fill(v.cyl(cx, cz, r + 0.6, y, y, r_in=r - 0.6), TRIM)
        v.fill(v.cyl(cx, cz, rin, y, y), "spruce_planks")
        v.set(cx, y - 1, cz, "soul_lantern[hanging=true,waterlogged=false]")
    # Schiessscharten
    for y in [F + 3] + [l + 3 for l in levels]:
        for ang in range(0, 360, 60):
            a = math.radians(ang + 30)
            for rr in np.arange(rin, r + 0.6, 0.5):
                v.box(int(round(cx + math.cos(a) * rr)), y, int(round(cz + math.sin(a) * rr)),
                      int(round(cx + math.cos(a) * rr)), y + 2, int(round(cz + math.sin(a) * rr)), "air")
    top = F + h
    v.fill(v.cyl(cx, cz, r + 1, top - 2, top - 1, r_in=r - 0.6), TRIM)         # Kranzgesims
    v.fill(v.cyl(cx, cz, rin, top - 1, top - 1), "spruce_planks")
    rh = roof_h or int(r * 2.4)
    for i in range(rh):
        rr = (r + 1.6) * (1 - i / rh)
        v.fill(v.cyl(cx, cz, rr, top + i, top + i, r_in=max(-1, rr - 1.6)), "deepslate_tiles")
    v.set(cx, top + rh, cz, "lightning_rod")
    v.set(cx, top + rh - 1, cz, "deepslate_tiles")
    # Tueren
    if ground is not None:
        _opening(v, cx, cz, r, ground, F, 3)
    for a in walk:
        _opening(v, cx, cz, r, a, F + 12, 3)
    if ladder:
        # an der Nordwand; geht dort eine Tuer zum Wehrgang hinaus, an der Suedwand
        south = any(math.sin(a) < -0.9 for a in walk)
        lz = int(math.ceil(cz + rin)) - 1 if south else int(cz - rin) + 1
        if south and v.a[cx - 1, F, lz] > AIR:
            lz -= 1
        for y in range(F, top - 1):
            v.set(cx - 1, y, lz, f"ladder[facing={'north' if south else 'south'},waterlogged=false]")
    # Einrichtung
    if furnish and r >= 6:
        rng = np.random.default_rng(cx * 7 + cz)
        doors = ([ground] if ground is not None else []) + list(walk)
        ring = [(cx + int(round(math.cos(a) * (rin - 1))), cz + int(round(math.sin(a) * (rin - 1)))) for a in np.linspace(0, 2 * math.pi, 10, endpoint=False) if not _near(a, doors)]
        stock = {"wache": ["barrel[facing=up,open=false]", "smithing_table", "grindstone[face=floor,facing=north]", "barrel[facing=up,open=false]"],
                 "lager": ["barrel[facing=up,open=false]", "hay_block[axis=y]", "barrel[facing=up,open=false]", "composter[level=0]"],
                 "schlaf": ["barrel[facing=up,open=false]", "cartography_table", "barrel[facing=up,open=false]", "loom[facing=north]"]}[furnish]
        for k, (x, z) in enumerate(ring):
            for y in (F, F + 12, F + 21):
                if y >= top - 1 or v.a[x, y, z] > AIR or v.a[x, y - 1, z] <= AIR:
                    continue
                if (x, z) in ((cx - 1, int(cz - rin) + 1), (cx - 1, lz), (cx - 1, lz - 1)) or k % 3 == 1:
                    continue
                v.set(x, y, z, stock[(k + y) % len(stock)])


def keep(v, x0, z0, s, F, WALK):
    """Bergfried: 6 eingerichtete Etagen, Leiter durch alle Boeden, Erker an den Ecken, Wehrgang mit Pechnasen,
    steiles Walmdach. Tuer zum Hof (Sueden) und auf Wehrgang-Hoehe zur Nordmauer."""
    x1, z1 = x0 + s - 1, z0 + s - 1
    cx, czm = (x0 + x1) // 2, (z0 + z1) // 2
    LV = [F, F + 12, F + 21, F + 30, F + 39, F + 48]          # Standhoehen der Etagen
    top = F + 57                                              # Wehrgang oben
    v.box(x0, F - 4, z0, x1, top - 1, z1, WALL)
    v.box(x0 + 2, F, z0 + 2, x1 - 2, top - 1, z1 - 2, "air")
    for y in LV:
        v.box(x0 + 2, y - 1, z0 + 2, x1 - 2, y - 1, z1 - 2, "spruce_planks" if y > F else "polished_andesite")
        if y > F:
            v.box(x0 - 1, y - 1, z0 - 1, x1 + 1, y - 1, z1 + 1, TRIM)              # Gesims je Etage
    # Strebepfeiler an den Ecken, nach aussen gestuft
    for (bx, bz) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
        sx = -1 if bx == x0 else 1; sz = -1 if bz == z0 else 1
        for k, hh in enumerate((top - 3, F + 18, F + 8)):        # innerster reicht bis unter die Pechnasen
            x, z = bx + sx * (1 + k), bz + sz * (1 + k)
            v.box(x, F - 4, z, x, hh, z, WALL)
            v.set(x, hh + 1, z, "stone_brick_slab[type=bottom,waterlogged=false]")
    # Fenster je Etage (Spitzbogen mit blauen Scheiben), auf jeder Seite zwei
    for y in LV[1:]:
        for o in (-3, 3):
            for (wx, wz, axis, inw) in ((cx + o, z0, "x", 1), (cx + o, z1, "x", -1), (x0, czm + o, "z", 1), (x1, czm + o, "z", -1)):
                gothic_window(v, wx, y + 1, wz, axis, w=1, h=5, depth=2, inward=inw, fill="air")
                for k in range(5):                                   # ganze Oeffnung verglast
                    v.set(wx, y + 1 + k, wz, "light_blue_stained_glass_pane")
    # Tuer zum Hof (Sueden) mit Rahmen, Tuer zum Steg (Norden) auf Wehrgang-Hoehe
    v.box(cx - 1, F, z1 - 1, cx + 1, F + 3, z1, "air")
    v.box(cx - 2, F + 4, z1, cx + 2, F + 4, z1 + 1, "chiseled_stone_bricks")
    v.box(cx - 2, F, z1 + 1, cx - 2, F + 3, z1 + 1, TRIM); v.box(cx + 2, F, z1 + 1, cx + 2, F + 3, z1 + 1, TRIM)
    v.box(cx - 1, WALK, z0, cx + 1, WALK + 2, z0 + 1, "air")
    # Leiter in der Nordwest-Ecke durch alle Boeden bis aufs Dach
    for y in range(F, top + 1):
        v.set(x0 + 2, y, z0 + 2, "ladder[facing=south,waterlogged=false]")
    for y in LV:                                              # Licht
        v.set(cx, y + 6, czm, "soul_lantern[hanging=true,waterlogged=false]")
    # --- Einrichtung
    B = lambda x, y, z, n: v.set(x, y, z, n) if v.a[x, y, z] <= AIR else None
    xa, xb, za, zb = x0 + 2, x1 - 2, z0 + 2, z1 - 2
    y = LV[0]                                                 # Eingangshalle / Wache
    for z in range(za + 2, zb - 2, 2):
        B(xb, y, z, "barrel[facing=west,open=false]")
    B(xa, y, zb, "crafting_table"); B(xa + 1, y, zb, "furnace[facing=north,lit=false]")
    for x in range(xa + 3, xb - 1):
        B(x, y - 1 + 0, za, "red_carpet") if False else None
    y = LV[1]                                                 # Ruestkammer
    B(xb, y, za + 2, "smithing_table"); B(xb, y, za + 3, "grindstone[face=floor,facing=west]"); B(xb, y, za + 4, "anvil[facing=north]")
    for z in range(za + 6, zb + 1, 2):
        B(xb, y, z, "barrel[facing=west,open=false]")
    for x in range(xa + 3, xb - 1):
        B(x, y + 2, za, "iron_bars")
    B(cx, y, czm, "decorated_pot")
    y = LV[2]                                                 # Bibliothek
    for z in range(za + 2, zb + 1):
        if abs(z - czm) > 3:
            v.box(xa, y, z, xa, y + 2, z, "bookshelf") if v.a[xa, y, z] <= AIR else None
            v.box(xb, y, z, xb, y + 2, z, "bookshelf")
    for x in range(xa + 2, xb):
        if abs(x - cx) > 3:
            v.box(x, y, zb, x, y + 2, zb, "bookshelf")
    B(cx, y, czm, "lectern[facing=south,has_book=false,powered=false]"); B(cx, y, czm + 2, "spruce_slab[type=top,waterlogged=false]"); B(cx, y + 1, czm + 2, "candle[candles=4,lit=true,waterlogged=false]")
    B(cx - 2, y, czm - 2, "chiseled_bookshelf[facing=south,slot_0_occupied=true,slot_1_occupied=false,slot_2_occupied=true,slot_3_occupied=true,slot_4_occupied=false,slot_5_occupied=true]")
    y = LV[3]                                                 # Schlafgemach
    v.set(xb, y, czm, "blue_bed[facing=east,occupied=false,part=head]"); v.set(xb - 1, y, czm, "blue_bed[facing=east,occupied=false,part=foot]")
    v.set(xb, y, czm + 1, "blue_bed[facing=east,occupied=false,part=head]"); v.set(xb - 1, y, czm + 1, "blue_bed[facing=east,occupied=false,part=foot]")
    for x in range(cx - 2, cx + 3):
        for z in range(czm - 2, czm + 4):
            B(x, y, z, "light_blue_carpet")
    B(xb, y, czm - 1, "barrel[facing=up,open=false]"); B(xb, y, czm + 2, "barrel[facing=up,open=false]")
    B(xa + 2, y, zb, "flower_pot")
    y = LV[4]                                                 # Vorratskammer / Kueche
    B(xb, y, za + 2, "smoker[facing=west,lit=false]"); B(xb, y, za + 3, "furnace[facing=west,lit=false]")
    B(xb, y, za + 4, "water_cauldron[level=3]")
    for z in range(za + 6, zb + 1):
        B(xb, y, z, "barrel[facing=up,open=false]")
    for x in range(xa + 2, xa + 5):
        B(x, y, zb, "hay_block[axis=x]"); B(x, y + 1, zb, "hay_block[axis=x]") if x < xa + 4 else None
    y = LV[5]                                                 # Kartenraum
    v.box(cx - 2, y, czm - 1, cx + 2, y, czm, stair("spruce", "north", "top"))
    for x in range(cx - 2, cx + 3):
        v.set(x, y, czm, stair("spruce", "south", "top"))
    B(cx - 1, y + 1, czm, "candle[candles=2,lit=true,waterlogged=false]")
    B(xb, y, za + 2, "cartography_table"); B(xb, y, za + 3, "loom[facing=west]")
    # --- Krone: Pechnasen (Kragsteine) und Zinnen um den Wehrgang, darauf ein runder Turmaufsatz mit Kegeldach
    for x in range(x0 - 1, x1 + 2):
        for z in range(z0 - 1, z1 + 2):
            edge = x in (x0 - 1, x1 + 1) or z in (z0 - 1, z1 + 1)
            if edge:
                f = "north" if z == z0 - 1 else "south" if z == z1 + 1 else "west" if x == x0 - 1 else "east"
                v.set(x, top - 2, z, stair("stone_brick", {"north": "south", "south": "north", "west": "east", "east": "west"}[f], "top"))
                v.set(x, top - 1, z, WALL)
                if (x + z) % 2 == 0:
                    v.set(x, top, z, WALL)
    for (bx, bz) in ((x0 - 1, z0 - 1), (x1 + 1, z0 - 1), (x0 - 1, z1 + 1), (x1 + 1, z1 + 1)):
        v.box(bx, top - 2, bz, bx, top, bz, WALL)                             # volle Eckzinnen
    v.box(x0, top - 1, z0, x1, top - 1, z1, TRIM)
    v.set(x0 + 2, top - 1, z0 + 2, "ladder[facing=south,waterlogged=false]")
    # Turmzimmer: runder Aufsatz (Radius 5.5) mitten auf dem Wehrgang, Tuer zur Leiter (Nordwesten), Fenster
    R, rin = 5.5, 4.2
    H = 8                                                     # Wandhoehe
    v.fill(v.cyl(cx, czm, R, top, top + H - 1), WALL)
    v.fill(v.cyl(cx, czm, rin, top, top + H + 20), "air")
    v.fill(v.cyl(cx, czm, rin, top - 1, top - 1), "spruce_planks")
    v.fill(v.cyl(cx, czm, R + 0.6, top, top, r_in=R - 0.6), TRIM)             # Sockel
    v.fill(v.cyl(cx, czm, R + 0.6, top + H - 1, top + H - 1, r_in=R - 0.6), TRIM)   # Gesims unter dem Dach
    door = math.atan2(-1, -1)                                 # Richtung Leiter (Nordwest-Ecke)
    _opening(v, cx, czm, R, door, top, 3, w=0)
    v.set(cx + int(round(math.cos(door) * R)), top + 3, czm + int(round(math.sin(door) * R)), "chiseled_stone_bricks")
    for ang in range(0, 360, 60):                             # sechs schmale Fenster mit blauem Glas
        a = math.radians(ang + 15)
        if _near(a, [door], 0.5):
            continue
        for rr in np.arange(rin + 0.2, R + 0.6, 0.4):
            x, z = int(round(cx + math.cos(a) * rr)), int(round(czm + math.sin(a) * rr))
            v.box(x, top + 2, z, x, top + 4, z, "light_blue_stained_glass_pane")
    # Kegeldach: steil, ragt ueber den Wehrgang, hohl (das Zimmer ist bis unter die Spitze offen)
    rh = 16
    base = top + H
    for k in range(rh):
        rr = (R + 1.6) * (1 - k / rh)
        v.fill(v.cyl(cx, czm, rr, base + k, base + k, r_in=max(-1, rr - 1.6)), "deepslate_tiles")
    v.fill(v.cyl(cx, czm, R + 1.6, base, base, r_in=R + 0.6), "deepslate_tile_slab[type=bottom,waterlogged=false]")   # Traufe
    v.set(cx, base + rh, czm, "deepslate_tiles")
    v.box(cx, base + rh + 1, czm, cx, base + rh + 2, czm, "lightning_rod")
    # Kronleuchter unter der Spitze
    for y in range(base + 3, base + rh - 3):
        v.set(cx, y, czm, "iron_chain[axis=y,waterlogged=false]")
    v.set(cx, base + 2, czm, "soul_lantern[hanging=true,waterlogged=false]")
    for (dx, dz) in ((2, 0), (-2, 0), (0, 2), (0, -2)):
        v.set(cx + dx, top + H, czm + dz, "soul_lantern[hanging=true,waterlogged=false]")
    # Einrichtung: Schreibtisch des Burgherrn, Bett, Buecher, Truhe (Beute)
    T = lambda x, z, n, y=top: v.set(x, y, z, n) if v.a[x, y, z] <= AIR else None
    v.fill(v.cyl(cx, czm, 2.2, top, top), "light_blue_carpet")
    table(v, cx - 1, czm, cx + 1, czm, top - 1)               # Tisch (Fuesse auf dem Boden, Platte auf Hoehe top)
    v.box(cx - 1, top, czm, cx + 1, top, czm, "spruce_slab[type=top,waterlogged=false]")
    v.set(cx - 1, top + 1, czm, "candle[candles=3,lit=true,waterlogged=false]")
    v.set(cx + 1, top + 1, czm, "flower_pot")
    v.set(cx, top, czm - 1, stair("spruce", "south")); v.set(cx, top, czm + 1, stair("spruce", "north"))
    v.set(cx + 4, top, czm - 1, "blue_bed[facing=east,occupied=false,part=head]"); v.set(cx + 3, top, czm - 1, "blue_bed[facing=east,occupied=false,part=foot]")
    T(cx + 4, czm + 1, "barrel[facing=up,open=false]")
    for (x, z) in ((cx - 1, czm + 4), (cx, czm + 4), (cx + 1, czm + 4)):
        v.box(x, top, z, x, top + 2, z, "bookshelf")
    T(cx + 2, czm + 3, "lectern[facing=north,has_book=false,powered=false]")
    T(cx - 3, czm + 3, "brewing_stand[has_bottle_0=false,has_bottle_1=false,has_bottle_2=false]")
    T(cx + 3, czm - 3, "anvil[facing=east]")
    T(cx - 4, czm + 1, "cartography_table")
    return [(cx + 4, top, czm, "west")]                       # Beutetruhe im Turmzimmer (zwischen Bett und Fass)


def build():
    W = L = 180; H = 172; g = 12
    v = Vol(W, H, L, seed=11)
    P = g + 32                      # Plateau-Hoehe (Burghof)
    PX, PZ = 90, 112                # Plateau-Mitte
    KX, KZ = 92, 58                 # Berggipfel (Norden)

    # ------------------------------------------------------------------ Berg
    xs = np.arange(W)[:, None]; zs = np.arange(L)[None, :]
    d = np.sqrt((xs - KX) ** 2 + ((zs - KZ) * 1.1) ** 2)
    n1 = v.noise2(26, 1, 4); n2 = v.noise2(9, 2, 2)
    f = np.clip(1 - d / 92, 0, 1)
    hm = g + 116 * f ** 1.8 + (n1 - 0.5) * 34 * f + (n2 - 0.5) * 8 + np.abs(np.sin((xs - KX) * 0.11 + n1 * 6) * np.cos((zs - KZ) * 0.09 + n1 * 4)) * 22 * f
    # scharfe Gipfelnadel
    hm += np.clip(1 - d / 16, 0, 1) ** 1.3 * 18
    e = np.sqrt(((xs - PX) / 46.0) ** 2 + ((zs - PZ) / 36.0) ** 2)
    hplat = P - np.clip((e - 1) * 46, 0, None) * 1.05 + (n2 - 0.5) * 4
    h = np.maximum(hm, hplat)
    h = np.where(e <= 1.0, np.minimum(np.maximum(h, P), np.where(hm > P, hm, P)), h)
    h = np.where(e <= 1.0, np.where(hm > P + 2, hm, P), h)
    # Rand ausfransen, damit der Berg weich ins Gelaende uebergeht
    rc = np.sqrt((xs - 90) ** 2 + (zs - 90) ** 2) + (n1 - 0.5) * 18
    edge = np.clip((88 - rc) / 16.0, 0, 1)
    h = g + (h - g) * edge
    foot = h > g + 0.6
    hi = np.round(h).astype(int)
    v.fill((v.Y <= hi[:, None, :]) & foot[:, None, :] & (v.Y >= 0), "stone")
    # Gesteinsschichten
    rock = np.isin(v.a, [v.b("stone")])
    nn = v.noise3(7, 5)
    layers = np.array([v.b(b) for b in ["deepslate", "tuff", "stone", "andesite", "stone", "calcite", "stone", "diorite"]], np.uint16)
    li = ((v.Y + nn * 10) / 9).astype(int) % len(layers)
    v.a[rock] = np.broadcast_to(layers[li], v.a.shape)[rock]
    # Schnee + Eis auf den Hangflaechen
    gx, gz = np.gradient(h)
    slope = np.hypot(gx, gz)
    from scipy.ndimage import gaussian_filter
    slope = gaussian_filter(slope, 3.0)
    snow_top = (slope < 2.4) | (h > g + 70)
    for x in range(W):
        for z in range(L):
            if not foot[x, z]:
                continue
            y = hi[x, z]
            if snow_top[x, z] and y < H:
                v.a[x, y, z] = v.b("snow_block")
                if y - 1 >= 0:
                    v.a[x, y - 1, z] = v.b("snow_block")
            elif y > g + 20:
                v.a[x, y, z] = v.b("packed_ice") if n2[x, z] > 0.6 else v.b("stone")
    # Eisadern im Fels
    ice = (nn > 0.78) & (v.a > AIR) & (v.Y > g + 10)
    v.a[ice & (v.noise3(5, 9) > 0.5)] = v.b("packed_ice")

    # ------------------------------------------------------------------ Burg auf dem Plateau
    F = P + 1
    v.fill(v.ybetween(F, H - 1) & (np.broadcast_to(e[:, None, :] <= 0.97, v.a.shape)) & (v.a > AIR) & np.broadcast_to((hm <= P + 2)[:, None, :], v.a.shape), "air")
    # Hofboden: Schnee mit etwas Pflaster, Wege kommen spaeter darueber
    court = (e <= 0.97)
    # Luft ueber dem Hof fest vorgeben (sonst bleibt dort hoeheres Gelaende der Welt stehen und versperrt Tueren)
    v.fill(v.ybetween(F, F + 30) & np.broadcast_to(court[:, None, :], v.a.shape) & (v.a == 0), "air")
    for x, z in zip(*np.nonzero(court & (hm <= P + 2))):
        v.a[x, P, z] = v.b(("snow_block" if np.random.default_rng(x * 999 + z).random() < 0.9 else "polished_andesite"))

    # Wehrmauer (Rechteck im Plateau) mit Wehrgang (begehbar auf F+12)
    X0, X1, Z0, Z1 = 52, 128, 86, 140
    WALK = F + 12
    wall_seg(v, X0, Z1, X1, Z1, F, 12, wall="stone_bricks")
    wall_seg(v, X0, Z0, X0, Z1, F, 12, wall="stone_bricks")
    wall_seg(v, X1, Z0, X1, Z1, F, 12, wall="stone_bricks")
    wall_seg(v, X0, Z0, X1, Z0, F, 12, wall="stone_bricks")
    E, S, Wd, N = 0.0, math.pi / 2, math.pi, -math.pi / 2
    # Ecktuerme: unten Tuer zum Hof, auf Wehrgang-Hoehe Tueren zu beiden Mauern, Leiter, Kegeldach
    frost_tower(v, X0, Z0, F, 7, 28, ground=math.pi / 4, walk=(E, S), furnish="wache")
    frost_tower(v, X1, Z0, F, 7, 28, ground=3 * math.pi / 4, walk=(Wd, S), furnish="lager")
    frost_tower(v, X1, Z1, F, 7, 28, ground=-3 * math.pi / 4, walk=(Wd, N), furnish="schlaf")
    # Torhaus (Sueden): zwei Tuerme, ueber dem Tor laeuft der Wehrgang weiter
    for sx in (-7, 7):
        frost_tower(v, PX + sx, Z1, F, 4, 20, ground=N, walk=(E, Wd), ladder=False, roof_h=8)
    v.box(PX - 2, F, Z1 - 3, PX + 2, F + 6, Z1 + 3, "air")
    v.box(PX - 3, F + 7, Z1 - 2, PX + 3, F + 10, Z1 + 2, "stone_bricks")
    v.box(PX - 3, F + 11, Z1 - 3, PX + 3, F + 11, Z1 + 3, "polished_andesite")
    for k in range(-2, 3):
        v.set(PX + k, F + 6, Z1 - 3, "iron_bars"); v.set(PX + k, F + 6, Z1 + 3, "iron_bars")
    for k in (-2, 2):                                    # Torbogen
        v.set(PX + k, F + 6, Z1 - 2, stair("stone_brick", "east" if k < 0 else "west", "top"))
        v.set(PX + k, F + 6, Z1 + 2, stair("stone_brick", "east" if k < 0 else "west", "top"))
    for x in range(PX - 3, PX + 4):
        if x % 2 == 0:
            v.set(x, WALK, Z1 - 3, "stone_bricks"); v.set(x, WALK, Z1 + 3, "stone_bricks")
    # Treppen vom Hof auf den Wehrgang (Sued- und Ostmauer)
    for i in range(12):
        x = 106 + i
        v.box(x, F, Z1 - 4, x, F + i - 1, Z1 - 3, "stone_bricks") if i > 0 else None
        v.box(x, F + i, Z1 - 4, x, F + i, Z1 - 3, stair("stone_brick", "east"))
        v.box(x, F + i + 1, Z1 - 4, x, F + i + 4, Z1 - 3, "air")
        z = 108 + i
        v.box(X1 - 4, F, z, X1 - 3, F + i - 1, z, "stone_bricks") if i > 0 else None
        v.box(X1 - 4, F + i, z, X1 - 3, F + i, z, stair("stone_brick", "south"))
        v.box(X1 - 4, F + i + 1, z, X1 - 3, F + i + 4, z, "air")
    for (x, z) in ((117, Z1 - 2), (X1 - 2, 119)):       # Durchgang in den Zinnen am Treppenende
        v.box(x, WALK, z, x, WALK + 2, z, "air")

    # Bergfried (Hauptturm) im Nordosten: jede Etage eingerichtet, Tuer zum Hof und Steg zur Nordmauer
    keep_chests = keep(v, 102, 90, 15, F, WALK)
    v.box(108, F + 11, Z0 + 2, 110, F + 11, 89, "polished_andesite")          # Steg Bergfried <-> Wehrgang
    v.box(108, WALK, Z0 + 2, 110, WALK + 2, 89, "air")
    for z in (Z0 + 2, 89):
        v.set(107, WALK, z, "stone_brick_wall"); v.set(111, WALK, z, "stone_brick_wall")

    # Grosse Halle mit Spitzbogengewoelbe
    HX0, HX1, HZ0, HZ1 = 65, 99, 96, 120
    cz = (HZ0 + HZ1) // 2
    HDX = HX0 + 4 + 6 * 2 + 3          # Eingang mittig zwischen zwei Strebepfeilern (nicht vor einer Saeule)
    v.box(HX0, F - 1, HZ0, HX1, F + 17, HZ1, "stone_bricks")
    v.box(HX0 + 2, F, HZ0 + 2, HX1 - 2, F + 17, HZ1 - 2, "air")
    v.box(HX0 + 2, F - 1, HZ0 + 2, HX1 - 2, F - 1, HZ1 - 2, "polished_andesite")
    for x in range(HX0 + 2, HX1 - 1):
        for z in range(HZ0 + 2, HZ1 - 1):
            if (x + z) % 2 == 0:
                v.set(x, F - 1, z, "polished_diorite")
    v.box(HX0 + 4, F - 1, cz - 1, HX1 - 4, F - 1, cz + 1, "blue_ice")   # Eisteppich
    # Strebepfeiler + Spitzbogenfenster
    for x in range(HX0 + 4, HX1 - 2, 6):
        for zz, sgn in ((HZ0, -1), (HZ1, 1)):
            v.box(x, F - 3, zz + sgn, x, F + 13, zz + sgn * 2, "stone_bricks")
            v.set(x, F + 14, zz + sgn, stair("stone_brick", "north" if sgn < 0 else "south"))
            gothic_window(v, x + 3, F + 3, zz, "x", w=2, h=8, depth=2, inward=-sgn)
            if not (zz == HZ1 and x + 3 == HDX):                     # verglast (ausser ueber dem Eingang)
                gothic_window(v, x + 3, F + 3, zz, "x", w=2, h=7, depth=1, inward=-sgn, fill="light_blue_stained_glass_pane")
    # Gewoelbe: Spitzbogen quer zur Halle, Gurtboegen ueber jeder Saeule, Firstrippe, Kronleuchter
    half = (HZ1 - HZ0 - 4) / 2 + 0.5
    def vault_y(z):
        d = min(1.0, abs(z - cz) / half)
        return int(round(F + 12 + 9 * (1 - d ** 1.7)))
    PILLAR_Z = (HZ0 + 4, HZ1 - 4)
    PILLAR_X = list(range(HX0 + 5, HX1 - 3, 6))
    for x in range(HX0 + 2, HX1 - 1):
        for z in range(HZ0 + 2, HZ1 - 1):
            c = vault_y(z)
            v.box(x, c, z, x, c + 1, z, "deepslate_bricks")
            v.box(x, c + 2, z, x, F + 22, z, "air")
    for x in PILLAR_X:                                   # Gurtboegen
        for z in range(HZ0 + 2, HZ1 - 1):
            v.set(x, vault_y(z) - 1, z, "polished_andesite")
    for x in range(HX0 + 2, HX1 - 1):                    # Firstrippe
        v.set(x, vault_y(cz) - 1, cz, "chiseled_stone_bricks" if x in PILLAR_X else "polished_andesite")
    for x in PILLAR_X:                                   # Saeulen bis ans Gewoelbe (verbunden)
        for z in PILLAR_Z:
            top = vault_y(z) - 2
            v.box(x, F, z, x, top, z, "polished_deepslate")
            v.set(x, F, z, "chiseled_stone_bricks"); v.set(x, top, z, "chiseled_stone_bricks")
            for (dx, dz, f) in ((1, 0, "west"), (-1, 0, "east"), (0, 1, "north"), (0, -1, "south")):
                v.set(x + dx, top, z + dz, stair("polished_deepslate", f, "top"))     # Kapitell
    for x in PILLAR_X[:-1]:                              # Kronleuchter zwischen den Gurtboegen
        xm = x + 3
        for y in range(F + 13, vault_y(cz) - 1):
            v.set(xm, y, cz, "iron_chain[axis=y,waterlogged=false]")
        v.set(xm, F + 12, cz, "soul_lantern[hanging=true,waterlogged=false]")
        for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            v.set(xm + dx, F + 13, cz + dz, "soul_lantern[hanging=false,waterlogged=false]") if False else None
    # Tafeln: Tischplatte aus umgedrehten Treppen (sieht nach Tisch mit Zarge aus, nichts schwebt), Stuehle mit
    # der Lehne vom Tisch weg
    for zt in (cz - 5, cz + 4):
        x0t, x1t = HX0 + 8, HX1 - 10
        v.box(x0t, F, zt, x1t, F, zt, stair("dark_oak", "north", "top"))
        v.box(x0t, F, zt + 1, x1t, F, zt + 1, stair("dark_oak", "south", "top"))
        v.set(x0t - 1, F, zt, stair("dark_oak", "west", "top")); v.set(x0t - 1, F, zt + 1, stair("dark_oak", "west", "top"))
        v.set(x1t + 1, F, zt, stair("dark_oak", "east", "top")); v.set(x1t + 1, F, zt + 1, stair("dark_oak", "east", "top"))
        for x in range(x0t, x1t + 1, 2):
            v.set(x, F, zt - 1, stair("dark_oak", "north"))
            v.set(x, F, zt + 2, stair("dark_oak", "south"))
        for x in range(x0t + 1, x1t, 4):
            v.set(x, F + 1, zt + (x // 4) % 2, "candle[candles=3,lit=true,waterlogged=false]")
    # Thron
    v.box(HX1 - 6, F, cz - 3, HX1 - 3, F, cz + 3, "polished_blackstone")
    v.box(HX1 - 4, F + 1, cz - 2, HX1 - 3, F + 1, cz + 2, "polished_blackstone")
    v.set(HX1 - 4, F + 2, cz, stair("polished_blackstone", "east"))
    v.box(HX1 - 3, F + 2, cz - 1, HX1 - 3, F + 6, cz + 1, "polished_blackstone_bricks")
    v.set(HX1 - 3, F + 7, cz, "soul_lantern[hanging=false]")
    for z in (cz - 3, cz + 3):
        v.set(HX1 - 5, F + 1, z, "soul_campfire[lit=true,signal_fire=false,waterlogged=false,facing=north]")
    # Satteldach ueber dem Gewoelbe
    gable_roof(v, HX0, HZ0, HX1, HZ1, F + 18, "deepslate_tile", axis="x", overhang=1, fill_gable="stone_bricks", hollow=True)
    # Eingang zur Halle (Sueden) mit Vordach
    v.box(HDX - 1, F, HZ1 - 1, HDX + 1, F + 4, HZ1 + 1, "air")
    gothic_window(v, HDX, F + 5, HZ1, "x", w=2, h=5, depth=1, inward=-1, fill="light_blue_stained_glass_pane")   # Oberlicht
    v.box(HDX - 2, F + 5, HZ1 + 1, HDX + 2, F + 5, HZ1 + 2, "polished_andesite")
    for k in (-2, 2):
        v.box(HDX + k, F, HZ1 + 2, HDX + k, F + 4, HZ1 + 2, "stone_brick_wall")

    # Gefangenentrakt an der Westmauer (Zellen mit Gittern zum Gang)
    for i, z in enumerate(range(96, 132, 6)):
        v.box(X0 + 2, F, z, X0 + 8, F + 5, z + 5, "stone_bricks")
        v.box(X0 + 3, F, z + 1, X0 + 7, F + 4, z + 4, "air")
        v.box(X0 + 8, F, z + 1, X0 + 8, F + 3, z + 4, "iron_bars")
        for half, dy in (("lower", 0), ("upper", 1)):          # Zellentuer: jede zweite steht offen (auch die mit der Truhe)
            v.set(X0 + 8, F + dy, z + 2, f"iron_door[facing=east,half={half},hinge=left,open={'true' if i % 2 == 0 else 'false'},powered=false]")
        v.set(X0 + 4, F + 4, z + 2, "soul_lantern[hanging=true]") if i % 2 == 0 else v.set(X0 + 3, F, z + 1, "cobweb")
        v.set(X0 + 5, F, z + 3, "bone_block[axis=x]" if i % 3 == 0 else "cobweb")

    # Wege im Hof: verbinden Tor, Halle, Bergfried, alle Tuerme, Treppen, Zellen und den eingestuerzten Turm
    PATH = [("stone_bricks", 4), ("cracked_stone_bricks", 2), ("polished_andesite", 2), ("cobblestone", 1), ("andesite", 1)]
    def path(x0, z0, x1, z1, w=1):
        for x in range(min(x0, x1) - w, max(x0, x1) + w + 1):
            for z in range(min(z0, z1) - w, max(z0, z1) + w + 1):
                if 0 <= x < W and 0 <= z < L and v.a[x, P, z] > AIR and v.a[x, F, z] <= AIR and court[x, z]:
                    v.a[x, P, z] = v.pick(PATH, 1)[0]
    MZ = 128                                               # Hauptweg Ost-West
    path(62, MZ, 121, MZ)
    path(PX, MZ, PX, Z1 - 4)                               # Tor
    path(HDX, HZ1 + 2, HDX, MZ)                            # Halle
    path(109, 105, 109, MZ)                                # Bergfried
    path(62, 92, 62, 137)                                  # Westgang: NW-Turm, Zellen, Bresche
    path(57, 92, 62, 92)
    path(121, 92, 121, 136)                                # Ostgang: NE-Turm, Mauertreppe, SE-Turm
    path(121, 92, 124, 92); path(121, 135, 124, 135)
    path(PX - 7, MZ, PX - 7, Z1 - 5); path(PX + 7, MZ, PX + 7, Z1 - 5)   # Torhaustuerme
    path(103, MZ, 106, Z1 - 4)                             # Sued-Mauertreppe
    path(103, MZ, 103, Z1 - 4)

    # ------------------------------------------------------------------ Eingestuerzter Turm (Altarplatz)
    TX, TZ, TR = X0, Z1, 9
    round_tower(v, TX, TZ, F, 40, TR, roof=None, crown=False, windows=True, floors=False, ladder=False, light=None)
    # Krone weg: Stumpf mit gezackter Bruchkante (3 bis 15 Bloecke hoch)
    rng = np.random.default_rng(7)
    for ang in range(0, 360, 2):
        a = math.radians(ang)
        hcut = int(F + 7 + 14 * (0.5 + 0.5 * math.sin(a + 2.4)) + rng.integers(0, 4))
        for rr in np.arange(TR - 2.2, TR + 1.6, 0.5):
            x, z = int(round(TX + math.cos(a) * rr)), int(round(TZ + math.sin(a) * rr))
            v.box(x, hcut, z, x, F + 45, z, "air")
    v.box(TX - TR, F + 1, TZ - TR, TX + TR, H - 1, TZ + TR, "air") if False else None
    v.fill(v.cyl(TX, TZ, TR - 2, F + 1, H - 1), "air")
    # Bresche zum Hof
    v.box(TX + TR - 3, F, TZ - 6, TX + TR + 1, F + 5, TZ - 2, "air")
    v.box(TX - 1, F, TZ - TR - 1, TX + 3, F + 5, TZ - TR + 2, "air")
    # Boden: zerbrochenes Mosaik, Podest mit Goldblock
    v.fill(v.cyl(TX, TZ, TR - 2, F - 1, F - 1), [("polished_deepslate", 3), ("deepslate_tiles", 2), ("cracked_deepslate_tiles", 2), ("blue_ice", 1)])
    v.fill(v.cyl(TX, TZ, 3.2, F, F), "chiseled_stone_bricks")
    v.fill(v.cyl(TX, TZ, 2.2, F + 1, F + 1), "polished_andesite")
    v.set(TX, F + 1, TZ, "gold_block")
    for (dx, dz) in ((4, 0), (-4, 0), (0, 4), (0, -4)):
        v.set(TX + dx, F, TZ + dz, "soul_campfire[lit=true,signal_fire=false,waterlogged=false,facing=north]")
    # Fundamente unter Mauern/Tuermen bis auf den Fels
    underpin(v, P - 6, [("stone_bricks", 3), ("cobbled_deepslate", 2), ("andesite", 1)], region=(e < 1.5))

    # Truemmer des eingestuerzten Turms liegen im Hof und am Hang (aufliegend, nichts schwebt)
    for (rx, rz, rr) in ((72, 135, 5), (TX - 4, TZ + 10, 6), (TX - 12, TZ + 14, 5), (TX + 2, TZ + 18, 5)):
        rubble_pile(v, rx, rz, rr, ["cobblestone", "cracked_stone_bricks", "stone_bricks", "andesite", "tuff_bricks"], seed=rx + rz, max_h=4)
    rubble_pile(v, 70, 123, 4, ["cobblestone", "cracked_stone_bricks", "stone_bricks", "andesite", "snow_block"], seed=9)

    # ------------------------------------------------------------------ Weg nach unten (Treppe vom Tor nach Sueden)
    for i in range(0, 44):
        z = Z1 + 4 + i
        y = P - i
        if z >= L:
            break
        for x in range(PX - 2, PX + 3):
            v.box(x, max(0, y - 30), z, x, y - 1, z, "stone_bricks" if abs(x - PX) == 2 else "cobblestone")
            v.a[x, y, z] = v.b(stair("stone_brick", "north")) if abs(x - PX) < 2 else v.b("stone_bricks")
            v.box(x, y + 1, z, x, H - 1, z, "air")          # offener Einschnitt statt Tunnel
        if i % 6 == 0:
            for x in (PX - 3, PX + 3):
                v.box(x, max(0, y - 30), z, x, y + 1, z, "stone_bricks")
                v.set(x, y + 2, z, "soul_lantern[hanging=false]")
        if y <= g:
            break
    # unten flach bis zum Rand weiterfuehren (das Plugin gleicht das Gelaende dort an)
    for zz in range(z + 1, L):
        for x in range(PX - 2, PX + 3):
            v.set(x, g, zz, "cobblestone" if abs(x - PX) < 2 else "stone_bricks")
            v.box(x, g + 1, zz, x, H - 1, zz, "air")
    v.box(PX - 2, F, Z1 + 1, PX + 2, F + 6, Z1 + 4, "air")
    v.box(PX - 2, P, Z1 + 1, PX + 2, P, Z1 + 4, "stone_bricks")

    # ------------------------------------------------------------------ Verfall, Gradient, Schnee, Eis
    for (x, y, z, r) in ((X0 - 1, F + 5, 112, 3), (X0 - 1, F + 5, 126, 3), (96, F + 5, Z0 - 1, 3), (X1 + 1, F + 5, 100, 3)):
        v.ruin(x, y, z, r, seed=x + z, rubble=0.3, floor_y=F)      # nur unten in der Aussenmauer, Wehrgang bleibt heil
    build = np.isin(v.a, [v.b(b) for b in ("stone_bricks", "cracked_stone_bricks")]) & (v.Y >= P - 32) & (v.Y != P)
    v.texture(build, STONE_GRAD, seed=21, scale=5, jitter=0.12, y0=P - 6, y1=P + 50)
    # Eisspitzen am Bergfuss (wie im Ice-Spikes-Biom)
    for k in range(14):
        a = rng.random() * 2 * math.pi; rr = 60 + rng.random() * 22
        x, z = int(90 + math.cos(a) * rr), int(90 + math.sin(a) * rr)
        if not (4 <= x < W - 4 and 4 <= z < L - 4) or e[x, z] < 1.2:
            continue
        base = hi[x, z]
        hh = int(rng.integers(8, 20))
        for i in range(hh):
            r = 1.8 * (1 - i / hh) + 0.2
            v.fill(v.cyl(x, z, r, base + i, base + i), "packed_ice")
    # Fackeln/Lichter im Hof
    for (x, z) in ((70, 131), (96, 131), (64, 94), (118, 120)):
        v.box(x, F, z, x, F + 2, z, "stone_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
        v.set(x, F + 3, z, "soul_lantern[hanging=false]")
    # Truhen: Halle (hinter den Tafeln), Gefangenenzelle, Bergfried
    v.allow.add("chest")
    CH = []
    for (x, y, z, f) in ((HX0 + 3, F, HZ0 + 3, "south"), (X0 + 3, F, 98, "east"), (114, F + 48, 102, "west"),
                         (HX0 + 3, F, HZ1 - 3, "north"), (HX1 - 3, F, HZ0 + 3, "south"), *keep_chests):
        if v.a[x, y - 1, z] > AIR and v.a[x, y, z] <= AIR and v.a[x, y + 1, z] <= AIR:
            v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
            CH.append([x, y, z, "artifactsmp:frost_scythe"])
    gold_check = (TX, F + 1, TZ)
    tour = [[PX, g, L - 1], [PX, g, Z1 + 44], [PX, P, Z1 + 4], [PX, F, Z1], [PX, F, Z1 - 5], [70, F, Z1 - 5],
            [TX + TR + 4, F, TZ - 4], [TX + TR - 1, F, TZ - 4], [TX + 5, F + 1, TZ]]
    return v, dict(META, gold=gold_check, loot=CH, tour=tour)
