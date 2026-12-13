"""Gewitterkammer (Donnerhammer): eine oberirdische Pruefungskammer aus Tuff und Kupfer (50x50).
Ecktuerme mit Blitzableitern, Gaenge mit Kammern, Galerie, und in der Mitte eine offene Arena mit Tesla-Saeulen.
Der Goldblock liegt auf dem Kupferpodest in der Arena unter freiem Himmel."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab

META = dict(id="thunder_hammer", name="Gewitterkammer", anchor="surface", ground=4, blend=10,
            biomes=["plains", "sunflower_plains", "meadow", "savanna", "windswept_hills", "forest", "taiga", "snowy_plains"],
            weapon="Donnerhammer")

TUFF = [("tuff_bricks", 6), ("polished_tuff", 2), ("tuff", 1), ("chiseled_tuff_bricks", 1)]
COPPER = ["waxed_cut_copper", "waxed_exposed_cut_copper", "waxed_weathered_cut_copper", "waxed_oxidized_cut_copper"]
BULB = "waxed_copper_bulb[lit=true,powered=false]"


def build():
    W = L = 50; H = 44; g = 4
    v = Vol(W, H, L, seed=61)
    C = 24.5
    rng = np.random.default_rng(6)
    F = g
    # Fundament + Bodenplatte
    v.box(0, 0, 0, W - 1, F - 1, L - 1, [("tuff", 3), ("cobbled_deepslate", 1)])
    v.box(1, F - 1, 1, W - 2, F - 1, L - 2, [("polished_tuff", 4), ("tuff_bricks", 2)])
    # Aussenmauer (abgeschraegte Ecken)
    WH = 13
    for x in range(1, W - 1):
        for z in range(1, L - 1):
            edge = x in (1, 2, W - 3, W - 2) or z in (1, 2, L - 3, L - 2)
            if edge:
                v.box(x, F, z, x, F + WH, z, TUFF)
    v.box(3, F, 3, W - 4, F + WH, L - 4, "air")
    # Gesimse aus Kupfer
    for y in (F + 5, F + WH):
        for x in range(0, W):
            for z in (0, L - 1):
                v.set(x, y, z, COPPER[min(3, (x + y) % 7 // 2)])
                v.set(z, y, x, COPPER[min(3, (x + y + 3) % 7 // 2)])
    # Zinnen
    for x in range(0, W, 2):
        for z in (0, L - 1):
            v.set(x, F + WH + 1, z, "tuff_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
            v.set(z, F + WH + 1, x, "tuff_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    # Fensterschlitze mit Kupfergittern
    for i in range(6, W - 6, 5):
        for (x, z) in ((i, 1), (i, L - 2), (1, i), (W - 2, i)):
            v.box(x, F + 7, z, x, F + 10, z, "waxed_copper_grate")
    # Eingang Sued
    v.box(21, F, L - 3, 28, F + 7, L - 1, "air")
    v.box(20, F + 8, L - 3, 29, F + 9, L - 1, "chiseled_tuff_bricks")
    for x in (20, 29):
        v.box(x, F, L - 1, x, F + 9, L - 1, "polished_tuff")
        v.set(x, F + 10, L - 1, "lightning_rod[facing=up,powered=false,waterlogged=false]")
    for k, x in enumerate(range(21, 29)):
        v.set(x, F + 7, L - 1, "waxed_copper_grate")

    # Ecktuerme
    for (tx, tz) in ((0, 0), (W - 8, 0), (0, L - 8), (W - 8, L - 8)):
        v.box(tx, F - 1, tz, tx + 7, F + 23, tz + 7, TUFF)
        v.box(tx + 2, F, tz + 2, tx + 5, F + 22, tz + 5, "air")
        for y in range(F + 6, F + 22, 6):
            v.box(tx + 2, y, tz + 2, tx + 5, y, tz + 5, "waxed_copper_grate")
            v.set(tx + 3, y - 1, tz + 3, BULB)
        for y in (F + 11, F + 17):
            for (x, z) in ((tx + 3, tz), (tx + 4, tz), (tx + 3, tz + 7), (tx + 4, tz + 7), (tx, tz + 3), (tx, tz + 4), (tx + 7, tz + 3), (tx + 7, tz + 4)):
                v.box(x, y, z, x, y + 2, z, "waxed_copper_grate")
        # Kupferdach (Pyramide) + Blitzableiter
        for i in range(5):
            v.box(tx - 1 + i, F + 24 + i, tz - 1 + i, tx + 8 - i, F + 24 + i, tz + 8 - i, COPPER[min(3, i)])
        v.box(tx + 3, F + 29, tz + 3, tx + 4, F + 29, tz + 4, "waxed_oxidized_copper")
        v.set(tx + 3, F + 30, tz + 3, "lightning_rod[facing=up,powered=false,waterlogged=false]")
        v.set(tx + 4, F + 30, tz + 4, "lightning_rod[facing=up,powered=false,waterlogged=false]")
        v.box(tx - 1, F + 23, tz - 1, tx + 8, F + 23, tz + 8, "chiseled_tuff")

    # Innenring: Gaenge mit Kammern
    A0, A1 = 13, 36           # Arena (offen)
    v.box(A0 - 1, F, A0 - 1, A1 + 1, F + 8, A1 + 1, TUFF)
    v.box(A0, F, A0, A1, F + 8, A1, "air")
    # Kammern zwischen Arena und Aussenmauer: Waende alle 8 Bloecke
    for i in (11, 19, 30, 38):
        v.box(3, F, i, A0 - 2, F + 8, i, TUFF)
        v.box(A1 + 2, F, i, W - 4, F + 8, i, TUFF)
        v.box(i, F, 3, i, F + 8, A0 - 2, TUFF)
        v.box(i, F, A1 + 2, i, F + 8, L - 4, TUFF)
        for (x, z) in ((7, i), (W - 8, i), (i, 7), (i, L - 8)):   # Durchgaenge
            v.box(x - 1, F, z, x + 1, F + 3, z, "air") if z == i else v.box(x, F, z - 1, x, F + 3, z + 1, "air")
    # Decke ueber den Gaengen + Galerie oben
    v.box(3, F + 8, 3, W - 4, F + 8, L - 4, "polished_tuff")
    v.box(A0, F + 8, A0, A1, F + 8, A1, "air")
    v.box(A0 - 1, F + 9, A0 - 1, A1 + 1, F + 9, A1 + 1, "air")
    for x in range(A0 - 1, A1 + 2):
        for z in (A0 - 1, A1 + 1):
            v.set(x, F + 9, z, "waxed_copper_grate" if x % 2 else "tuff_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
            v.set(z, F + 9, x, "waxed_copper_grate" if x % 2 else "tuff_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    # Muster im Gangboden + Lampen + Toepfe
    for x in range(3, W - 3):
        for z in range(3, L - 3):
            if not (A0 - 1 <= x <= A1 + 1 and A0 - 1 <= z <= A1 + 1):
                if (x + z) % 6 == 0:
                    v.set(x, F - 1, z, "chiseled_tuff")
    for (x, z) in ((7, 7), (W - 8, 7), (7, L - 8), (W - 8, L - 8), (7, 24), (W - 8, 24), (24, 7)):
        v.set(x, F + 7, z, BULB)
    for k in range(18):
        x, z = int(rng.integers(4, W - 4)), int(rng.integers(4, L - 4))
        if not (A0 - 2 <= x <= A1 + 2 and A0 - 2 <= z <= A1 + 2) and v.a[x, F, z] <= AIR:
            v.set(x, F, z, "decorated_pot[cracked=false,facing=north,waterlogged=false]")
    # Treppe zur Galerie (in der Suedwest-Kammer)
    for i in range(8):
        v.set(4 + i, F + i, L - 6, stair("tuff_brick", "east"))
        v.box(4 + i, F + 8, L - 6, 4 + i, F + 8, L - 6, "air")
    # Treppen von der Arena nach oben (Nord)
    # Arena: Boden-Muster, Tesla-Saeulen, Podest mit Goldblock
    for x in range(A0, A1 + 1):
        for z in range(A0, A1 + 1):
            d = math.hypot(x - C, z - C)
            v.set(x, F - 1, z, "waxed_oxidized_cut_copper" if 9.5 < d < 10.5 else ("chiseled_tuff_bricks" if (x + z) % 4 == 0 else "polished_tuff"))
    v.box(21, F, A1 + 1, 28, F + 5, A1 + 1, "air")     # Arena-Eingang Sued
    v.box(21, F, A1 + 2, 28, F + 5, L - 4, "air")
    for k in range(8):
        a = k * math.pi / 4 + math.pi / 8
        x, z = int(round(C + math.cos(a) * 9)), int(round(C + math.sin(a) * 9))
        v.box(x, F, z, x, F + 6, z, "waxed_oxidized_copper")
        v.set(x, F + 2, z, "waxed_copper_bulb[lit=true,powered=false]")
        v.set(x, F + 5, z, "waxed_copper_bulb[lit=true,powered=false]")
        v.box(x, F + 7, z, x, F + 7, z, "waxed_copper_grate")
        v.set(x, F + 8, z, "lightning_rod[facing=up,powered=false,waterlogged=false]")
    gx, gz = 24, 24
    v.box(gx - 3, F, gz - 3, gx + 3, F, gz + 3, "waxed_cut_copper")
    v.box(gx - 2, F + 1, gz - 2, gx + 2, F + 1, gz + 2, "chiseled_tuff_bricks")
    v.box(gx - 1, F + 1, gz - 1, gx + 1, F + 1, gz + 1, "waxed_copper_grate")
    v.set(gx, F + 1, gz, "gold_block")
    for (dx, dz) in ((-3, -3), (3, -3), (-3, 3), (3, 3)):
        v.set(gx + dx, F + 1, gz + dz, "lightning_rod[facing=up,powered=false,waterlogged=false]")
    # Verwitterung: etwas Moos/Risse aussen
    m = np.isin(v.a, [v.b("tuff_bricks")]) & (v.noise3(4, 3) > 0.72)
    v.a[m] = v.b("tuff")
    return v, dict(META, gold=(gx, F + 1, gz))
