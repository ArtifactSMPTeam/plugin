"""Frostfeste: verfallene Bergfestung auf einem verschneiten Berg (inspiriert vom Frosted Prison / Maledictus).
Ein Turm ist eingestuerzt; in seinem offenen Stumpf liegt der Goldblock fuer den Frostsense-Altar."""
import math

import numpy as np

from lib import Vol, AIR, stair, slab, underpin
from parts import tube, round_tower, square_tower, wall_seg, gable_roof, gothic_window, table, chairs_along, rubble_pile

META = dict(id="frost_scythe", name="Frostfeste", anchor="surface", ground=12, blend=8,
            biomes=["snowy_taiga:1.0", "snowy_plains:0.85", "ice_spikes:0.85", "snowy_slopes:0.8", "grove:0.8", "frozen_peaks:0.75",
                    "jagged_peaks:0.75", "snowy_beach:0.6", "frozen_river:0.5"], min_biome_score=0.5,
            weapon="Frostsense")

STONE_GRAD = ["cobbled_deepslate", "deepslate_bricks", "tuff_bricks", "cracked_stone_bricks", "stone_bricks",
              "stone_bricks", "polished_andesite"]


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
    # Hofpflaster
    court = (e <= 0.97)
    for x, z in zip(*np.nonzero(court & (hm <= P + 2))):
        v.a[x, P, z] = v.b(["stone_bricks", "cobblestone", "andesite", "snow_block", "snow_block", "cracked_stone_bricks", "gravel", "snow_block"][int(np.random.default_rng(x * 999 + z).integers(8))])

    # Wehrmauer (Rechteck im Plateau) mit Ecktuermen
    X0, X1, Z0, Z1 = 52, 128, 86, 140
    wall_seg(v, X0, Z1, X1, Z1, F, 12, wall="stone_bricks")
    wall_seg(v, X0, Z0, X0, Z1, F, 12, wall="stone_bricks")
    wall_seg(v, X1, Z0, X1, Z1, F, 12, wall="stone_bricks")
    wall_seg(v, X0, Z0, X1, Z0, F, 12, wall="stone_bricks")
    for (tx, tz) in ((X0, Z0), (X1, Z0), (X1, Z1)):
        round_tower(v, tx, tz, F, 24, 6, roof=None)
    # Torhaus (Sueden)
    for sx in (-7, 7):
        round_tower(v, PX + sx, Z1, F, 18, 4, roof=None, ladder=False)
    v.box(PX - 3, F, Z1 - 3, PX + 3, F + 7, Z1 + 3, "air")
    v.box(PX - 4, F + 8, Z1 - 3, PX + 4, F + 9, Z1 + 3, "stone_bricks")
    for k in range(-3, 4):
        v.set(PX + k, F + 7, Z1 - 3, "iron_bars"); v.set(PX + k, F + 7, Z1 + 3, "iron_bars")

    # Bergfried (intakter Hauptturm) im Nordosten, an den Fels gebaut
    square_tower(v, 102, 90, 15, F, 62, roof=None)

    # Grosse Halle
    HX0, HX1, HZ0, HZ1 = 60, 98, 96, 120
    v.box(HX0, F - 1, HZ0, HX1, F + 17, HZ1, "stone_bricks")
    v.box(HX0 + 2, F, HZ0 + 2, HX1 - 2, F + 17, HZ1 - 2, "air")
    v.box(HX0 + 2, F - 1, HZ0 + 2, HX1 - 2, F - 1, HZ1 - 2, "polished_andesite")
    for x in range(HX0 + 2, HX1 - 1):
        for z in range(HZ0 + 2, HZ1 - 1):
            if (x + z) % 2 == 0:
                v.set(x, F - 1, z, "polished_diorite")
    v.box(HX0 + 4, F - 1, (HZ0 + HZ1) // 2 - 1, HX1 - 4, F - 1, (HZ0 + HZ1) // 2 + 1, "blue_ice")   # Eisteppich
    # Strebepfeiler + Spitzbogenfenster
    for x in range(HX0 + 4, HX1 - 2, 6):
        for zz, sgn in ((HZ0, -1), (HZ1, 1)):
            v.box(x, F - 3, zz + sgn, x, F + 13, zz + sgn * 2, "stone_bricks")
            v.set(x, F + 14, zz + sgn, stair("stone_brick", "north" if sgn < 0 else "south"))
            gothic_window(v, x + 3, F + 4, zz, "x", w=2, h=8, depth=2, inward=-sgn)
    # Galerie (Holzempore) und Saeulen
    for x in range(HX0 + 6, HX1 - 4, 6):
        for z in (HZ0 + 6, HZ1 - 6):
            v.box(x, F, z, x, F + 16, z, "polished_deepslate")
            v.set(x, F + 10, z, "soul_lantern[hanging=false]") if False else None
            v.set(x, F + 11, z + (1 if z < (HZ0 + HZ1) // 2 else -1), "soul_lantern[hanging=true]")
    # Tafeln, Thron
    cz = (HZ0 + HZ1) // 2
    for row in (cz - 4, cz + 4):
        table(v, HX0 + 8, row - 1, HX1 - 10, row + 1, F, top="dark_oak_slab[type=top,waterlogged=false]", leg="dark_oak_fence[waterlogged=false]")
        chairs_along(v, HX0 + 8, HX1 - 10, row - 2, F, "south", "dark_oak")
        chairs_along(v, HX0 + 8, HX1 - 10, row + 2, F, "north", "dark_oak")
        for x in range(HX0 + 9, HX1 - 10, 5):
            v.set(x, F + 2, row, "candle[candles=3,lit=true,waterlogged=false]")
    v.box(HX1 - 6, F, cz - 3, HX1 - 3, F, cz + 3, "polished_blackstone")
    v.box(HX1 - 4, F + 1, cz - 2, HX1 - 3, F + 1, cz + 2, "polished_blackstone")
    v.set(HX1 - 4, F + 2, cz, stair("polished_blackstone", "east"))
    v.box(HX1 - 3, F + 2, cz - 1, HX1 - 3, F + 6, cz + 1, "polished_blackstone_bricks")
    v.set(HX1 - 3, F + 7, cz, "soul_lantern[hanging=false]")
    for z in (cz - 3, cz + 3):
        v.set(HX1 - 5, F + 1, z, "soul_campfire[lit=true,signal_fire=false,waterlogged=false,facing=north]")
    # Dach (teilweise eingestuerzt)
    # kein geschlossenes Dach mehr: nur noch der offene Dachstuhl (Sparren, Zugbalken, First) und Reste der
    # Eindeckung an den Traufen
    za, zb = HZ0 - 1, HZ1 + 1
    n = (zb - za) // 2
    rng_r = np.random.default_rng(5)
    for x in range(HX0 - 1, HX1 + 2):
        for i in range(n):
            keep_tile = i <= 2 and rng_r.random() < (0.85 if x < HX0 + 14 else 0.35)
            truss = (x - HX0) % 5 == 2 or x in (HX0, HX1)
            for zz, f in ((za + i, "south"), (zb - i, "north")):
                if truss:
                    v.set(x, F + 18 + i, zz, stair("dark_oak", f))
                elif keep_tile:
                    v.set(x, F + 18 + i, zz, stair("deepslate_tile", f))
        if (x - HX0) % 5 == 2:
            v.box(x, F + 18, HZ0 + 1, x, F + 18, HZ1 - 1, "stripped_dark_oak_log[axis=z]")      # Zugbalken
            v.box(x, F + 19, (HZ0 + HZ1) // 2, x, F + 17 + n, (HZ0 + HZ1) // 2, "dark_oak_fence")  # Haengesaeule
    v.box(HX0, F + 18 + n - 1, (HZ0 + HZ1) // 2, HX1, F + 18 + n - 1, (HZ0 + HZ1) // 2, "stripped_dark_oak_log[axis=x]")
    v.box(HX0 + 2, F + 18 + n - 1, (HZ0 + HZ1) // 2, HX0 + 10, F + 18 + n - 1, (HZ0 + HZ1) // 2, "air")   # First gebrochen
    # Eingang zur Halle
    v.box(78, F, HZ1 - 1, 80, F + 5, HZ1 + 1, "air")

    # Gefangenentrakt an der Westmauer (Zellen mit Gittern)
    for i, z in enumerate(range(92, 132, 6)):
        v.box(X0 + 2, F, z, X0 + 8, F + 5, z + 5, "stone_bricks")
        v.box(X0 + 3, F, z + 1, X0 + 7, F + 4, z + 4, "air")
        v.box(X0 + 8, F, z + 1, X0 + 8, F + 3, z + 4, "iron_bars")
        v.set(X0 + 4, F + 4, z + 2, "soul_lantern[hanging=true]") if i % 2 == 0 else v.set(X0 + 3, F, z + 1, "cobweb")
        v.set(X0 + 5, F, z + 3, "bone_block[axis=x]" if i % 3 == 0 else "cobweb")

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
    for (rx, rz, rr) in ((TX + 10, TZ - 6, 7), (TX - 4, TZ + 10, 6), (TX - 12, TZ + 14, 5), (TX + 2, TZ + 18, 5)):
        rubble_pile(v, rx, rz, rr, ["cobblestone", "cracked_stone_bricks", "stone_bricks", "andesite", "tuff_bricks"], seed=rx + rz, max_h=4)
    rubble_pile(v, TX + 8, TZ - 8, 6, ["cobblestone", "cracked_stone_bricks", "stone_bricks", "andesite", "snow_block"], seed=9)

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
    for (x, y, z, r) in ((X0, F + 8, 100, 4), (X0, F + 10, 126, 3), (100, F + 10, Z0, 4), (X1, F + 6, 108, 3)):
        v.ruin(x, y, z, r, seed=x + z, rubble=0.3, floor_y=F)
    build = np.isin(v.a, [v.b(b) for b in ("stone_bricks", "cracked_stone_bricks")]) & (v.Y >= P - 32)
    v.texture(build, STONE_GRAD, seed=21, scale=5, jitter=0.12, y0=P - 6, y1=P + 50)
    # Moos/Eis an den unteren Mauern
    low = np.isin(v.a, [v.b("cobbled_deepslate"), v.b("deepslate_bricks")]) & (v.noise3(4, 30) > 0.8)
    v.a[low] = v.b("packed_ice")
    # Eiszapfen (Packeis) unter den Kragen der Tuerme
    for (tx, tz) in ((X0, Z0), (X1, Z0), (X1, Z1)):
        for a in range(0, 360, 40):
            ar = math.radians(a)
            x, z = tx + math.cos(ar) * 7, tz + math.sin(ar) * 7
            ln = int(rng.integers(1, 4))
            for k in range(ln):
                v.set(x, F + 22 - k, z, "packed_ice")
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
    for (x, z) in ((70, 130), (96, 130), (70, 92), (112, 120)):
        v.box(x, F, z, x, F + 2, z, "stone_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
        v.set(x, F + 3, z, "soul_lantern[hanging=false]")
    # Truhen: Halle (hinter den Tafeln), Gefangenenzelle, Bergfried
    v.allow.add("chest")
    CH = []
    for (x, y, z, f) in ((HX0 + 3, F, HZ0 + 3, "south"), (X0 + 3, F, 93, "east"), (104, F + 1, 92, "south")):
        if v.a[x, y - 1, z] > AIR:
            v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
            CH.append([x, y, z, "artifactsmp:frost_scythe"])
    gold_check = (TX, F + 1, TZ)
    return v, dict(META, gold=gold_check, loot=CH)
