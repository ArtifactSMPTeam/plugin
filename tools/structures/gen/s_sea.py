"""Versunkene Akropolis (Poseidons Dreizack): Tempelinsel im Meer mit Rundtempel (offenes Kuppelauge ueber dem
Goldblock), Saeulenring im Wasser, Leuchttuermen, Dammwegen und einem riesigen Dreizack, der aus dem Meer ragt.
Inspiriert von der Acropolis (Scylla) aus Cataclysm."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab, underpin
from parts import round_tower

S = 44   # Schicht der Wasseroberflaeche (Welt-y = Meeresspiegel - 1)
META = dict(id="poseidons_trident", name="Sunken Acropolis", anchor="sea", ground=S, blend=0, sea_level_layer=S + 1,
            biomes=["warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean", "ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean"], min_biome_score=0.9,
            weapon="Poseidons Dreizack")

BASE = [("prismarine_bricks", 4), ("dark_prismarine", 2), ("prismarine", 3)]
MARBLE = [("calcite", 4), ("smooth_quartz", 2), ("polished_diorite", 1)]


def column(v, x, z, y0, y1, broken=False, seed=0):
    rng = np.random.default_rng(seed)
    v.box(x - 1, y0, z - 1, x + 1, y0, z + 1, "chiseled_quartz_block")
    v.box(x, y0 + 1, z, x, y1 - 1, z, "quartz_pillar[axis=y]")
    for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        v.box(x + dx, y0 + 1, z + dz, x + dx, y1 - 1, z + dz, "quartz_pillar[axis=y]") if (x + z) % 1 == 0 and False else None
    if broken:
        cut = int(y0 + 2 + rng.integers(0, max(1, y1 - y0 - 3)))
        v.box(x, cut, z, x, y1 + 2, z, "air")
        return cut
    v.box(x - 1, y1, z - 1, x + 1, y1, z + 1, "chiseled_quartz_block")
    return y1


def build():
    W = L = 160; H = 104
    v = Vol(W, H, L, seed=31)
    v.rod = "prismarine_wall"
    C = W // 2
    rng = np.random.default_rng(3)
    # ------------------------------------------------------------------ Tempelinsel
    v.fill(v.cyl(C, C, 27, 0, S + 1), BASE)
    v.fill(v.cyl(C, C, 28, S - 3, S + 1, r_in=26.5), "dark_prismarine")
    v.fill(v.cyl(C, C, 20, S + 2, S + 4), MARBLE)
    v.fill(v.cyl(C, C, 26, S + 2, S + 2, r_in=20.5), "prismarine_brick_slab[type=bottom,waterlogged=false]")
    v.fill(v.cyl(C, C, 26.4, S + 1, S + 1, r_in=25.5), "dark_prismarine")
    # Treppen ins Wasser (4 Seiten) und zur oberen Terrasse
    for (dx, dz, f) in ((0, 1, "north"), (0, -1, "south"), (1, 0, "west"), (-1, 0, "east")):
        for i in range(3):
            for w in range(-3, 4):
                x = C + dx * (20 + i) + (w if dz else 0); z = C + dz * (20 + i) + (w if dx else 0)
                v.set(x, S + 4 - i, z, stair("quartz", f))
                v.box(x, S + 2, z, x, S + 3 - i, z, "smooth_quartz")
    # Boden-Mosaik
    v.fill(v.cyl(C, C, 15, S + 4, S + 4), [("smooth_quartz", 5), ("calcite", 3)])
    for r in (5, 9, 13):
        v.fill(v.cyl(C, C, r + 0.5, S + 4, S + 4, r_in=r - 0.5), "light_blue_glazed_terracotta[facing=north]" if r == 9 else "prismarine_bricks")
    # ------------------------------------------------------------------ Rundtempel (Tholos) mit offener Kuppel
    TOPC = S + 21
    for k in range(16):
        a = 2 * math.pi * k / 16
        x, z = int(round(C + math.cos(a) * 15)), int(round(C + math.sin(a) * 15))
        column(v, x, z, S + 5, TOPC, broken=(k in (3, 4, 11)), seed=k)
    # Gebaelk (teilweise eingestuerzt)
    v.fill(v.cyl(C, C, 16.6, TOPC, TOPC + 1, r_in=13.4), "smooth_quartz")
    v.fill(v.cyl(C, C, 16.9, TOPC + 2, TOPC + 2, r_in=13.2), "prismarine_bricks")
    v.fill(v.cyl(C, C, 16.9, TOPC + 3, TOPC + 3, r_in=14.5), "dark_prismarine")
    # Kuppel mit grossem Auge: geschlossene, gleichmaessige Schale (keine Loecher, nicht massiv), Rippen aus
    # dunklem Prismarin, oben ein sauberes rundes Auge ueber dem Goldblock
    DH = 10.0
    X, Y, Z = v.X, v.Y, v.Z
    dd = np.sqrt((X - C) ** 2 + (Z - C) ** 2 + ((Y - (TOPC + 3)) * (16.0 / DH)) ** 2)
    shell = (Y >= TOPC + 3) & (dd <= 16.4) & (dd >= 14.2)
    shell &= np.sqrt((X - C) ** 2 + (Z - C) ** 2) > 6.3
    ang = np.arctan2(Z - C, X - C)
    rib = (np.abs(((ang / (2 * math.pi) * 16) % 1.0) - 0.5) > 0.42)
    v.fill(shell & ~rib, [("prismarine_bricks", 4), ("prismarine", 1)])
    v.fill(shell & rib, "dark_prismarine")
    ring = (Y >= TOPC + 3) & (np.sqrt((X - C) ** 2 + (Z - C) ** 2) <= 7.4) & (np.sqrt((X - C) ** 2 + (Z - C) ** 2) > 6.3) & (dd <= 16.4) & (dd >= 13.6)
    v.fill(ring, "dark_prismarine")
    v.fill(v.cyl(C, C, 6.3, TOPC + 3, H - 1), "air")
    # Altarpodest mit Goldblock
    v.fill(v.cyl(C, C, 3.4, S + 5, S + 5), "dark_prismarine")
    v.fill(v.cyl(C, C, 2.3, S + 6, S + 6), "prismarine_bricks")
    v.set(C, S + 6, C, "gold_block")
    for k in range(4):
        a = k * math.pi / 2 + math.pi / 4
        x, z = int(round(C + math.cos(a) * 5)), int(round(C + math.sin(a) * 5))
        v.box(x, S + 5, z, x, S + 6, z, "prismarine_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
        v.set(x, S + 7, z, "sea_lantern")
    # Becken mit Wasser auf der Terrasse
    for k in range(4):
        a = k * math.pi / 2
        x, z = int(C + math.cos(a) * 18), int(C + math.sin(a) * 18)
    # ------------------------------------------------------------------ Saeulenring im Meer
    NCOL = 28
    broken_l = [rng.random() < 0.45 for _ in range(NCOL)]
    tops = [S + 10 + (k % 3) * 4 for k in range(NCOL)]
    cpos = []
    for k in range(NCOL):
        a = 2 * math.pi * k / NCOL
        x, z = int(round(C + math.cos(a) * 50)), int(round(C + math.sin(a) * 50))
        cpos.append((x, z))
        v.box(x - 1, 0, z - 1, x + 1, S - 2, z + 1, BASE)
        column(v, x, z, S - 1, tops[k], broken=broken_l[k], seed=100 + k)
    for k in range(0, NCOL, 2):          # Architrav nur auf zwei stehenden Saeulen gleicher Hoehe -> nie ins Nichts
        k2 = (k + 1) % NCOL
        if broken_l[k] or broken_l[k2]:
            continue
        (x, z), (x2, z2) = cpos[k], cpos[k2]
        ty = max(tops[k], tops[k2])
        for kk, (cx_, cz_) in ((k, cpos[k]), (k2, cpos[k2])):
            v.box(cx_, tops[kk] + 1, cz_, cx_, ty, cz_, "quartz_pillar[axis=y]")
        v.line((x, ty + 1, z), (x2, ty + 1, z2), 0.5, "smooth_quartz")
    # ------------------------------------------------------------------ Dammwege + Leuchttuerme
    for k, (dx, dz) in enumerate(((1, 0), (0, 1), (-1, 0), (0, -1))):
        for i in range(25, 63):
            for w in range(-2, 3):
                x = C + dx * i + (w if dz else 0); z = C + dz * i + (w if dx else 0)
                v.box(x, 0, z, x, S, z, BASE if abs(w) < 2 else "dark_prismarine")
                v.set(x, S + 1, z, "smooth_quartz" if abs(w) < 2 else "prismarine_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
            if i % 6 == 0:   # Boegen unter dem Damm
                x = C + dx * i; z = C + dz * i
                for w in range(-1, 2):
                    xx = x + (w if dz else 0); zz = z + (w if dx else 0)
                    v.box(xx - (dx != 0) * 0, S - 9, zz, xx, S - 3, zz, "air") if False else None
        tx, tz = C + dx * 66, C + dz * 66
        v.fill(v.cyl(tx, tz, 7, 0, S + 1), BASE)
        if k in (1, 3):
            round_tower(v, tx, tz, S + 2, 26, 5, wall="prismarine_bricks", trim="dark_prismarine", roof="dark_prismarine",
                        roof_h=8, light="sea_lantern", floor_block="smooth_quartz", tip="lightning_rod", batter=False)
            v.box(tx - 1, S + 22, tz - 1, tx + 1, S + 23, tz + 1, "sea_lantern")
        else:
            round_tower(v, tx, tz, S + 2, 20, 5, wall="prismarine_bricks", trim="dark_prismarine", roof=None, crown=False,
                        light="sea_lantern", floor_block="smooth_quartz", batter=False)
            v.ruin(tx, S + 20, tz, 7, seed=k, rubble=0.25)
        v.box(tx - 1, S + 2, tz - 5, tx + 1, S + 5, tz + 5, "air") if dx else v.box(tx - 5, S + 2, tz - 1, tx + 5, S + 5, tz + 1, "air")
        v.fill(v.cyl(tx, tz, 3, S + 2, S + 2), "smooth_quartz")
    # ------------------------------------------------------------------ Arkadenring (halb versunken)
    RA = 39
    v.fill(v.cyl(C, C, RA + 1.2, 0, S + 9, r_in=RA - 1.2), BASE)
    v.fill(v.cyl(C, C, RA + 1.6, S + 9, S + 10, r_in=RA - 1.6), "smooth_quartz")
    v.fill(v.cyl(C, C, RA + 1.6, S + 11, S + 11, r_in=RA + 0.4), "prismarine_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    v.fill(v.cyl(C, C, RA - 0.4, S + 11, S + 11, r_in=RA - 1.6), "prismarine_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    for k in range(36):     # Boegen
        a0 = 2 * math.pi * (k + 0.5) / 36
        for t in np.linspace(-0.055, 0.055, 9):
            a = a0 + t
            hgt = S + 6 - int(abs(t) / 0.055 * 3) ** 2 // 3
            for rr in np.arange(RA - 1.5, RA + 1.6, 0.5):
                x, z = int(round(C + math.cos(a) * rr)), int(round(C + math.sin(a) * rr))
                v.box(x, S - 6, z, x, hgt, z, "air")
    for (a, r) in ((0.9, 7), (2.6, 5), (4.4, 8), (5.6, 4)):
        v.ruin(C + math.cos(a) * RA, S + 8, C + math.sin(a) * RA, r, seed=int(a * 10), rubble=0.0)
    # Durchgaenge im Arkadenring fuer die vier Dammwege (Torbogen bleibt oben stehen)
    for (dx, dz) in ((1, 0), (0, 1), (-1, 0), (0, -1)):
        for i in range(RA - 3, RA + 4):
            for w in range(-2, 3):
                x = C + dx * i + (w if dz else 0); z = C + dz * i + (w if dx else 0)
                v.box(x, S + 2, z, x, S + 7, z, "air")
                v.set(x, S + 1, z, "smooth_quartz" if abs(w) < 2 else "prismarine_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
                v.box(x, 0, z, x, S, z, BASE if abs(w) < 2 else "dark_prismarine")
    # Treppen vom Damm (Ost/West) auf den Ringweg
    for dx in (1, -1):
        x = C + dx * (RA - 4)
        v.set(x, S + 1, C + 2, "smooth_quartz")                       # Gelaender oeffnen
        for i in range(9):
            z = C + 3 + i
            y = S + 2 + i
            v.box(x, 0, z, x, y - 1, z, BASE)
            v.set(x, y, z, stair("prismarine_brick", "south"))
            v.box(x, y + 1, z, x, y + 4, z, "air")
        xr = C + dx * RA
        for z in (C + 12, C + 13):
            for xx in range(min(x, xr), max(x, xr) + 1):
                if v.a[xx, S + 10, z] <= AIR:
                    v.box(xx, 0, z, xx, S + 10, z, BASE)
                v.set(xx, S + 10, z, "smooth_quartz")
                v.box(xx, S + 11, z, xx, S + 13, z, "air")
    # Leuchtsteine buendig im Ringweg (kein Block mitten im Weg)
    for k in range(0, 36, 3):
        a = 2 * math.pi * k / 36
        x, z = C + math.cos(a) * RA, C + math.sin(a) * RA
        if v.get(x, S + 10, z) and v.get(x, S + 10, z).endswith("smooth_quartz"):
            v.set(x, S + 10, z, "sea_lantern")
    # ------------------------------------------------------------------ Riesiger Dreizack, der schraeg aus dem Meer ragt
    bx, bz = C + 40, C - 38
    tilt = np.array([0.18, 1.0, -0.12]); tilt /= np.linalg.norm(tilt)
    base = np.array([bx, 0.0, bz])
    shaft_len = S + 34
    v.line(base, base + tilt * shaft_len, 1.6, [("dark_prismarine", 1), ("prismarine_bricks", 1)])
    head = base + tilt * shaft_len
    side = np.array([1.0, -0.18, 0.0]); side -= tilt * side.dot(tilt); side /= np.linalg.norm(side)
    v.line(head - side * 7, head + side * 7, 1.2, [("prismarine_bricks", 1)])
    for s in (-7, 0, 7):
        p = head + side * s
        ln = 16 if s == 0 else 12
        v.line(p, p + tilt * ln, 1.0, [("prismarine", 1), ("prismarine_bricks", 1)])
        tip = p + tilt * ln
        v.line(tip, tip + tilt * 3, 0.5, "sea_lantern")
        v.set(*(tip + tilt * 4), "lightning_rod")
        # Widerhaken
        v.line(tip - tilt * 2, tip - tilt * 5 + side * (2 if s >= 0 else -2), 0.5, "prismarine_bricks")
    v.line(head - tilt * 3, head + tilt * 1, 2.2, "dark_prismarine")
    # ------------------------------------------------------------------ Versunkene Truemmer auf dem Grund (Korallen, Seegurken)
    for k in range(40):
        a = rng.random() * 2 * math.pi; rr = 30 + rng.random() * 45
        x, z = int(C + math.cos(a) * rr), int(C + math.sin(a) * rr)
        if not (3 <= x < W - 3 and 3 <= z < L - 3):
            continue
        hh = int(rng.integers(2, 7))
        if v.a[x, 3, z] > AIR:
            continue
        kind = rng.integers(3)
        if kind == 0:     # umgestuerzte Saeulentrommel
            v.box(x, 0, z, x + int(rng.integers(3, 7)), 0, z, "quartz_pillar[axis=x]")
        elif kind == 1:
            v.box(x, 0, z, x, hh, z, "quartz_pillar[axis=y]")
            v.set(x, hh + 1, z, "sea_pickle[pickles=3,waterlogged=true]")
        else:
            for dx in range(-1, 2):
                for dz in range(-1, 2):
                    v.box(x + dx, 0, z + dz, x + dx, int(rng.integers(0, 3)), z + dz,
                          ["tube_coral_block", "brain_coral_block", "fire_coral_block", "horn_coral_block", "bubble_coral_block"][int(rng.integers(5))])
    # Seelaternen im Wasser rund um die Insel
    for k in range(12):
        a = 2 * math.pi * k / 12
        v.set(C + math.cos(a) * 27, S - 4, C + math.sin(a) * 27, "sea_lantern")
    # Moos/Algen-Optik: unten dunkler
    m = np.isin(v.a, [v.b("prismarine_bricks"), v.b("prismarine")]) & (v.Y < S - 2) & (v.noise3(4, 9) > 0.62)
    v.a[m] = v.b("dark_prismarine")
    v.allow.add("chest")
    loot = []
    for (x, y, z, f) in ((C, S + 5, C - 9, "south"), (C + 1, S + 3, C + 66 + 2, "north"), (C + 1, S + 3, C - 66 - 2, "south")):
        v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
        if v.a[x, y - 1, z] <= AIR:
            v.set(x, y - 1, z, "smooth_quartz")
        loot.append([x, y, z, "artifactsmp:poseidons_trident"])
    tour = [[C + 64, S + 2, C], [C + 27, S + 2, C], [C + 22, S + 3, C], [C + 15, S + 6, C], [C + 5, S + 6, C]]
    return v, dict(META, gold=(C, S + 6, C), loot=loot, tour=tour)
