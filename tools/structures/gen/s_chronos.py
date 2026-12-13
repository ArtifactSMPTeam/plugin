"""Observatorium der Zeit (Chronos Zepter): halb im Wuestensand versunkene Anlage mit riesiger Sonnenuhr,
Armillarsphaere (Ringe aus Kupfer) ueber dem Goldblock, eingestuerztem Uhrturm, Saeulenhalle und einer
zerbrochenen Sanduhr-Statue."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab, underpin
from parts import gothic_window

META = dict(id="chronos_zepter", name="Observatorium der Zeit", anchor="surface", ground=8, blend=12,
            biomes=["desert"], min_biome_score=0.6,
            weapon="Chronos Zepter")

SAND = [("sandstone", 4), ("cut_sandstone", 3), ("smooth_sandstone", 2), ("chiseled_sandstone", 1)]
RING = [("waxed_exposed_cut_copper", 3), ("waxed_weathered_cut_copper", 2), ("waxed_cut_copper", 1)]


def ring(v, cx, cy, cz, r, normal, spec):
    nrm = np.array(normal, float); nrm /= np.linalg.norm(nrm)
    a = np.cross(nrm, [0, 1, 0]) if abs(nrm[1]) < 0.9 else np.cross(nrm, [1, 0, 0])
    a /= np.linalg.norm(a); b = np.cross(nrm, a)
    for t in np.linspace(0, 2 * math.pi, int(2 * math.pi * r * 3)):
        p = np.array([cx, cy, cz]) + (a * math.cos(t) + b * math.sin(t)) * r
        v.set(*p, spec if isinstance(spec, str) else spec[int(t * 10) % len(spec)][0])


def build():
    W = L = 118; H = 72; g = 8
    v = Vol(W, H, L, seed=71)
    v.rod = "sandstone_wall"
    C = W // 2
    rng = np.random.default_rng(17)
    G = g
    xs = np.arange(W)[:, None]; zs = np.arange(L)[None, :]
    rr = np.sqrt((xs - C) ** 2 + (zs - C) ** 2)
    n = v.noise2(16, 5, 3)
    area = rr < 56 + (n - 0.5) * 10
    v.fill(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y < G), [("sandstone", 3), ("sand", 2)])
    v.fill(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y >= G), "air")

    # ------------------------------------------------------------------ Sonnenuhr-Plattform
    PR = 24
    for i in range(4):
        v.fill(v.cyl(C, C, PR + 3 - i, G - 1 + i, G - 1 + i), SAND if i < 3 else "smooth_sandstone")
    PY = G + 3                                      # Oberflaeche der Plattform
    v.fill(v.cyl(C, C, PR, PY, PY, r_in=PR - 1), "cut_sandstone")
    # Stundenlinien + 12 Obelisken
    for k in range(12):
        a = 2 * math.pi * k / 12
        for s in np.arange(6, PR - 1, 0.5):
            v.set(C + math.cos(a) * s, PY, C + math.sin(a) * s, "orange_terracotta" if k % 3 else "blue_terracotta")
        ox, oz = C + math.cos(a) * (PR + 1), C + math.sin(a) * (PR + 1)
        hh = 7 if k % 3 == 0 else 4
        v.box(int(ox), PY + 1, int(oz), int(ox), PY + hh, int(oz), "chiseled_sandstone" if k % 3 == 0 else "cut_sandstone")
        if k % 3 == 0:
            v.set(int(ox), PY + hh + 1, int(oz), "lightning_rod[facing=up,powered=false,waterlogged=false]")
    v.fill(v.cyl(C, C, 5.5, PY, PY), "smooth_sandstone")
    v.fill(v.cyl(C, C, 3.4, PY + 1, PY + 1), "chiseled_sandstone")
    v.fill(v.cyl(C, C, 2.3, PY + 2, PY + 2), "cut_sandstone")
    v.set(C, PY + 2, C, "gold_block")
    # Armillarsphaere: Aequatorring + zwei geneigte Ringe (gehen nie ueber den Goldblock)
    SY = PY + 9
    ring(v, C, SY, C, 9, (0, 1, 0), RING)
    ring(v, C, SY, C, 9, (0.8, 0.6, 0), RING)
    ring(v, C, SY, C, 9, (-0.8, 0.6, 0.2), RING)
    ring(v, C, SY, C, 10.5, (0, 0.7, 0.71), RING)
    for k in range(4):     # Stuetzen der Sphaere
        a = k * math.pi / 2 + math.pi / 4
        x, z = C + math.cos(a) * 9, C + math.sin(a) * 9
        v.line((x, PY + 1, z), (x, SY, z), 0.5, "waxed_weathered_cut_copper")
        v.set(x, PY + 1, z, "chiseled_sandstone")
    # Zeiger der Sonnenuhr: schlanker, schraeger Bronzestab nach Norden (kein massiver Block, nie ueber dem Goldblock)
    v.box(C - 1, PY + 1, C - 13, C + 1, PY + 1, C - 11, "chiseled_sandstone")
    v.line((C, PY + 2, C - 12), (C, PY + 15, C - 24), 0.5, "waxed_weathered_cut_copper")
    v.line((C, PY + 2, C - 24), (C, PY + 14, C - 24), 0.5, "smooth_sandstone")
    v.box(C - 1, PY + 1, C - 25, C + 1, PY + 1, C - 23, "chiseled_sandstone")
    v.set(C, PY + 16, C - 25, "waxed_copper_bulb[lit=true,powered=false]")
    # Treppen auf die Plattform (4 Seiten)
    for (dx, dz, f) in ((0, 1, "north"), (0, -1, "south"), (1, 0, "west"), (-1, 0, "east")):
        for i in range(4):
            for w in range(-3, 4):
                x = C + dx * (PR + 3 - i) + (w if dz else 0); z = C + dz * (PR + 3 - i) + (w if dx else 0)
                v.set(x, G - 1 + i, z, stair("sandstone", f))

    # ------------------------------------------------------------------ Eingestuerzter Uhrturm (Norden)
    TX0, TZ0, TS = C - 7, 6, 15
    TX0c, TZ0c = TX0, TZ0
    TH = 46
    v.box(TX0, G - 1, TZ0, TX0 + TS - 1, G + TH, TZ0 + TS - 1, SAND)
    v.box(TX0 + 2, G, TZ0 + 2, TX0 + TS - 3, G + TH, TZ0 + TS - 3, "air")
    for y in range(G + 8, G + TH, 9):
        v.box(TX0 - 1, y, TZ0 - 1, TX0 + TS, y, TZ0 + TS, "cut_sandstone")
        v.box(TX0 + 2, y, TZ0 + 2, TX0 + TS - 3, y, TZ0 + TS - 3, "air")          # Gesims nur aussen
        v.box(TX0 + 2, y - 1, TZ0 + 2, TX0 + TS - 3, y - 1, TZ0 + TS - 3, "smooth_sandstone")
        v.box(TX0 + 2, y - 1, TZ0 + 2, TX0 + 3, y - 1, TZ0 + 3, "air")
    for y in range(G, G + TH - 8):
        v.set(TX0 + 2, y, TZ0 + 2, "ladder[facing=south,waterlogged=false]")
    v.box(C - 2, G, TZ0 + TS - 1, C + 2, G + 5, TZ0 + TS - 1, "air")
    # Zifferblatt (Sueden) mit Zeigern
    FC, FY, FR = C, G + 30, 6
    fz = TZ0 + TS - 1
    for x in range(FC - FR - 1, FC + FR + 2):
        for y in range(FY - FR - 1, FY + FR + 2):
            d = math.hypot(x - FC, y - FY)
            if d <= FR + 1.3:
                v.set(x, y, fz + 1, "chiseled_sandstone" if d > FR + 0.2 else "smooth_quartz")
    for k in range(12):
        a = 2 * math.pi * k / 12
        v.set(FC + math.cos(a) * (FR - 0.6), FY + math.sin(a) * (FR - 0.6), fz + 2, "polished_blackstone_button[face=wall,facing=south,powered=false]")
    v.line((FC, FY, fz + 2), (FC + 3.5, FY + 2.5, fz + 2), 0.5, "polished_blackstone")
    v.line((FC, FY, fz + 2), (FC - 1, FY + 5, fz + 2), 0.5, "polished_blackstone")
    v.set(FC, FY, fz + 2, "waxed_cut_copper")
    # obere Haelfte eingestuerzt, Truemmer im Sand
    v.ruin(TX0 + 4, G + TH - 2, TZ0 + 4, 9, seed=3, rubble=0.0)
    v.ruin(TX0 + 12, G + TH - 6, TZ0 + 10, 6, seed=4, rubble=0.0)
    for k in range(60):
        x, z = int(TX0 - 6 + rng.integers(0, 30)), int(TZ0 + TS + rng.integers(0, 14))
        hgt = v.heights()[x, z] if k % 10 == 0 else None
        y = G
        while y < H - 1 and v.a[x, y, z] > AIR:
            y += 1
        if y < G + 3 and math.hypot(x - C, z - C) > PR + 4:
            v.set(x, y, z, ["cut_sandstone", "sandstone", "chiseled_sandstone", "smooth_sandstone"][int(rng.integers(4))])

    # ------------------------------------------------------------------ Tempel der Stunden (Osten): begehbare Halle, Dachterrasse
    TX0, TX1, TZ0, TZ1 = C + 30, C + 52, C - 11, C + 11
    v.box(TX0, G - 1, TZ0, TX1, G - 1, TZ1, "smooth_sandstone")
    v.box(TX0, G, TZ0, TX1, G + 9, TZ1, SAND)
    v.box(TX0 + 1, G, TZ0 + 1, TX1 - 1, G + 8, TZ1 - 1, "air")
    v.box(TX0 + 1, G - 1, TZ0 + 1, TX1 - 1, G - 1, TZ1 - 1, "cut_sandstone")
    for x in range(TX0 + 2, TX1 - 1):
        for z in range(TZ0 + 2, TZ1 - 1):
            if (x + z) % 4 == 0:
                v.set(x, G - 1, z, "chiseled_sandstone")
    v.box(TX0 + 2, G - 1, C - 1, TX1 - 2, G - 1, C + 1, "blue_terracotta")
    # Pfeilerreihen innen
    for x in range(TX0 + 4, TX1 - 2, 4):
        for z in (TZ0 + 4, TZ1 - 4):
            v.box(x, G, z, x, G + 8, z, "cut_sandstone")
            v.set(x, G, z, "chiseled_sandstone"); v.set(x, G + 8, z, "chiseled_sandstone")
    # Eingang (Westen, zur Sonnenuhr), Fenster
    v.box(TX0, G, C - 2, TX0, G + 5, C + 2, "air")
    v.box(TX0, G + 6, C - 2, TX0, G + 6, C + 2, "chiseled_sandstone")
    for z in range(TZ0 + 3, TZ1 - 2, 4):
        v.box(TX1, G + 3, z, TX1, G + 5, z, "air")
    for x in range(TX0 + 3, TX1 - 2, 4):
        v.box(x, G + 3, TZ0, x, G + 5, TZ0, "air"); v.box(x, G + 3, TZ1, x, G + 5, TZ1, "air")
    # 12 Stunden-Sockel mit Kerzen um einen Altar mit Sanduhr
    ax, az = TX1 - 6, C
    v.box(ax - 1, G, az - 1, ax + 1, G, az + 1, "chiseled_sandstone")
    v.set(ax, G + 1, az, "waxed_copper_bulb[lit=true,powered=false]")
    for k in range(12):
        a = 2 * math.pi * k / 12
        x, z = int(round(ax + math.cos(a) * 4.5)), int(round(az + math.sin(a) * 4.5))
        if TX0 + 1 < x < TX1 - 1 and TZ0 + 1 < z < TZ1 - 1:
            v.set(x, G, z, "cut_sandstone")
            v.set(x, G + 1, z, "candle[candles=%d,lit=true,waterlogged=false]" % (1 + k % 4))
    for z in range(TZ0 + 2, TZ1 - 1, 5):
        v.set(TX0 + 1, G + 6, z, "lantern[hanging=false,waterlogged=false]")
        v.set(TX0 + 1, G + 5, z, "chiseled_sandstone")
    # Dach mit Treppe (Nordostecke innen) und Zinnen
    v.box(TX0, G + 9, TZ0, TX1, G + 9, TZ1, "smooth_sandstone")
    for x in range(TX0, TX1 + 1, 2):
        v.set(x, G + 10, TZ0, "cut_sandstone"); v.set(x, G + 10, TZ1, "cut_sandstone")
    for z in range(TZ0, TZ1 + 1, 2):
        v.set(TX0, G + 10, z, "cut_sandstone"); v.set(TX1, G + 10, z, "cut_sandstone")
    for i in range(9):
        v.set(TX1 - 2 - i, G + i, TZ0 + 1, stair("sandstone", "west"))
        v.box(TX1 - 2 - i, G + i + 1, TZ0 + 1, TX1 - 2 - i, G + 9, TZ0 + 1, "air")
    v.box(TX1 - 10, G + 9, TZ0 + 1, TX1 - 2, G + 9, TZ0 + 1, "air")
    v.set(TX1 - 10, G + 9, TZ0 + 1, stair("sandstone", "west"))
    # teilweise eingestuerzt und versandet (Suedostecke)
    v.ruin(TX1 - 2, G + 9, TZ1 - 2, 4.5, seed=31, rubble=0.3, floor_y=G)
    TEMPLE_CHESTS = [(TX0 + 2, G, TZ0 + 2, "south"), (TX1 - 2, G, C + 3, "west")]
    # Statue: Waechter mit Sanduhr (zerbrochen) im Westen
    SX, SZ = C - 38, C + 2
    v.box(SX - 4, G - 1, SZ - 4, SX + 4, G + 1, SZ + 4, SAND)
    # Sanduhr aus Glas mit Sand
    for i in range(14):
        y = G + 2 + i
        r = 0.6 + abs(i - 6.5) * 0.55
        v.fill(v.cyl(SX, SZ, r, y, y, r_in=r - 1.0), "yellow_stained_glass")
        if i < 5:
            v.fill(v.cyl(SX, SZ, r - 1.0, y, y), "sand")
    v.box(SX - 4, G + 16, SZ - 4, SX + 4, G + 16, SZ + 4, "chiseled_sandstone")
    v.box(SX - 4, G + 2, SZ - 4, SX + 4, G + 2, SZ + 4, "chiseled_sandstone")
    for (dx, dz) in ((-4, -4), (4, -4), (-4, 4), (4, 4)):
        v.box(SX + dx, G + 3, SZ + dz, SX + dx, G + 15, SZ + dz, "cut_sandstone")
    v.ruin(SX + 4, G + 15, SZ - 3, 4, seed=9, rubble=0.4, floor_y=G)

    # ------------------------------------------------------------------ Duenen (verschuetten Teile der Anlage)
    dune = v.noise2(14, 8, 3)
    for x in range(W):
        for z in range(L):
            if not area[x, z]:
                continue
            dd = rr[x, z]
            hh = int(max(0, (dune[x, z] - 0.45) * 14) * np.clip((dd - PR - 6) / 10, 0, 1) * np.clip((55 - dd) / 8, 0, 1))
            y = G
            while hh > 0 and y < H - 1:
                if v.a[x, y, z] <= AIR:
                    v.a[x, y, z] = v.b("sand")
                hh -= 1; y += 1
    # Wuestendeko
    v.scatter(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y >= G) & (v.Y < G + 6), "dead_bush", 0.002, seed=4)
    v.fill(v.cyl(C, C, 6.5, PY + 3, H - 1), "air", only=None) if False else None
    v.allow.add("chest")
    loot = []
    for (x, y, z, f) in TEMPLE_CHESTS + [(TX0c + TS - 4, G + 8, TZ0c + TS - 4, "north")]:
        v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
        if v.a[x, y - 1, z] <= AIR:
            v.set(x, y - 1, z, "cut_sandstone")
        loot.append([x, y, z, "artifactsmp:chronos_zepter"])
    return v, dict(META, gold=(C, PY + 2, C), loot=loot)
