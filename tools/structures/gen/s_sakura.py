"""Kirschbluetenschrein (Blood Moon Katana): japanischer Tempelbezirk im Kirschbluetenwald.
Torii-Weg, fuenfstoeckige Pagode, Koi-Teich mit roter Bruecke, Steinlaternen, Glocken-Pavillon, Mauer mit Toren.
Der Goldblock liegt auf dem Altarpodest im offenen Innenhof vor der Pagode."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab, underpin

META = dict(id="blood_moon_katana", name="Kirschbluetenschrein", anchor="surface", ground=6, blend=14,
            biomes=["cherry_grove"], min_biome_score=0.4,
            weapon="Blood Moon Katana")

LEAF = "cherry_leaves[distance=1,persistent=true,waterlogged=false]"
RED = "red_concrete"
ROOF = "deepslate_tile"
PLASTER = "white_terracotta"


def cherry_tree(v, x, z, y, rng, size=1.0):
    h = int((6 + rng.integers(0, 4)) * size)
    lean = rng.random() * 2 * math.pi
    lx, lz = math.cos(lean), math.sin(lean)
    for i in range(h):
        v.set(x + lx * i * 0.25, y + i, z + lz * i * 0.25, "cherry_log[axis=y]")
    tx, ty, tz = x + lx * h * 0.25, y + h, z + lz * h * 0.25
    for b in range(3):          # Aeste
        a = lean + (b - 1) * 1.9 + rng.random() * 0.5
        ln = (3 + rng.random() * 3) * size
        ex, ey, ez = tx + math.cos(a) * ln, ty + 1 + rng.random() * 2, tz + math.sin(a) * ln
        v.line((tx, ty - 1, tz), (ex, ey, ez), 0.5, "cherry_wood[axis=y]")
        r = (3.0 + rng.random() * 1.5) * size
        m = v.sphere(ex, ey + 1, ez, r, 0.6) & (v.a <= AIR)
        m &= np.random.default_rng(int(ex * 31 + ez)).random(v.a.shape) < 0.93
        v.fill(m, LEAF)
    v.fill(v.sphere(tx, ty + 2, tz, 3.5 * size, 0.6) & (v.a <= AIR), LEAF)
    # Bluetenteppich darunter
    for k in range(int(30 * size)):
        a = rng.random() * 2 * math.pi; d = rng.random() * 6 * size
        px, pz = int(x + math.cos(a) * d), int(z + math.sin(a) * d)
        if 0 <= px < v.W and 0 <= pz < v.L and v.a[px, y, pz] <= AIR and v.a[px, y - 1, pz] > AIR and "grass" in v.pal[v.a[px, y - 1, pz]]:
            v.a[px, y, pz] = v.b(f"pink_petals[facing={['north', 'east', 'south', 'west'][k % 4]},flower_amount={1 + k % 4}]")


def torii(v, cx, z, y, w=9, h=9, axis="x"):
    """Torii quer zur Laufrichtung (Laufrichtung = z wenn axis == 'x')."""
    for s in (-w // 2, w // 2):
        v.box(cx + s, y, z, cx + s, y + h, z, RED)
        v.set(cx + s, y, z, "polished_blackstone")
    v.box(cx - w // 2 - 1, y + h - 2, z, cx + w // 2 + 1, y + h - 2, z, RED)     # Nuki
    v.box(cx - w // 2 - 2, y + h + 1, z, cx + w // 2 + 2, y + h + 1, z, RED)     # Shimaki
    v.box(cx - w // 2 - 3, y + h + 2, z, cx + w // 2 + 3, y + h + 2, z, "polished_blackstone")  # Kasagi
    v.set(cx - w // 2 - 3, y + h + 3, z, "polished_blackstone_slab[type=bottom,waterlogged=false]")
    v.set(cx + w // 2 + 3, y + h + 3, z, "polished_blackstone_slab[type=bottom,waterlogged=false]")
    v.set(cx, y + h, z, RED); v.set(cx, y + h - 1, z, RED)


def stone_lantern(v, x, z, y):
    v.set(x, y, z, "stone_bricks")
    v.box(x, y + 1, z, x, y + 2, z, "andesite_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    v.set(x, y + 3, z, "lantern[hanging=false,waterlogged=false]")
    v.set(x, y + 4, z, "stone_brick_slab[type=bottom,waterlogged=false]")


def square_roof(v, x0, z0, x1, z1, y, rows=2, block=ROOF, frieze="dark_oak_planks"):
    """Pagodendach: umlaufende Treppenreihen nach innen ansteigend, Ecken hochgezogen.
    Unter dem Dach wird der Wandkranz geschlossen (sonst sieht man durch eine Luecke ins Innere)."""
    for yy in range(y, y + rows):
        v.box(x0, yy, z0, x1, yy, z0, frieze); v.box(x0, yy, z1, x1, yy, z1, frieze)
        v.box(x0, yy, z0, x0, yy, z1, frieze); v.box(x1, yy, z0, x1, yy, z1, frieze)
    for r in range(rows):
        a0, b0, a1, b1 = x0 - (rows - r), z0 - (rows - r), x1 + (rows - r), z1 + (rows - r)
        yy = y + r
        v.box(a0, yy, b0, a1, yy, b0, stair(block, "south"))
        v.box(a0, yy, b1, a1, yy, b1, stair(block, "north"))
        v.box(a0, yy, b0, a0, yy, b1, stair(block, "east"))
        v.box(a1, yy, b0, a1, yy, b1, stair(block, "west"))
        for (cx, cz) in ((a0, b0), (a1, b0), (a0, b1), (a1, b1)):
            v.set(cx, yy, cz, block + "s")
            if r == 0:
                v.set(cx, yy + 1, cz, slab(block, "bottom"))
    v.box(x0, y + rows, z0, x1, y + rows, z1, block + "s")


CHESTS = []


def pagoda(v, cx, cz, y, tiers=5, base=15):
    s = base
    ybase = y
    for t in range(tiers):
        hh = 6 if t == 0 else 5
        x0, z0, x1, z1 = cx - s // 2, cz - s // 2, cx + s // 2, cz + s // 2
        v.box(x0, y, z0, x1, y + hh - 1, z1, PLASTER)
        v.box(x0 + 1, y, z0 + 1, x1 - 1, y + hh - 1, z1 - 1, "air")
        v.box(x0, y - 1, z0, x1, y - 1, z1, "spruce_planks")
        for (px, pz) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1), (cx, z0), (cx, z1), (x0, cz), (x1, cz)):
            v.box(px, y, pz, px, y + hh - 1, pz, RED)
        v.box(x0, y + hh - 1, z0, x1, y + hh - 1, z1, "dark_oak_planks")
        v.box(x0 + 1, y + hh - 1, z0 + 1, x1 - 1, y + hh - 1, z1 - 1, "spruce_planks")
        # Fenster (Holzgitter) + Tuer im Sueden
        for (wx, wz) in ((cx - 3, z0), (cx + 3, z0), (cx - 3, z1), (cx + 3, z1)):
            if x0 < wx < x1:
                v.box(wx, y + 2, wz, wx, y + 3, wz, "white_stained_glass")
        for (wx, wz) in ((x0, cz - 3), (x0, cz + 3), (x1, cz - 3), (x1, cz + 3)):
            if z0 < wz < z1:
                v.box(wx, y + 2, wz, wx, y + 3, wz, "white_stained_glass")
        if t == 0:
            v.box(cx - 1, y, z1, cx + 1, y + 3, z1, "air")
        # Umgang (Balkon) ab dem 2. Stock
        if t > 0:
            v.box(x0 - 1, y - 1, z0 - 1, x1 + 1, y - 1, z1 + 1, "dark_oak_planks")
        square_roof(v, x0, z0, x1, z1, y + hh, rows=3 if t == 0 else 2)
        v.set(cx + 2, y + hh - 2, cz - 2, "lantern[hanging=true,waterlogged=false]")
        if t == 0:
            CHESTS.append((x0 + 1, y, z0 + 1, "south"))
        if t == tiers - 1:
            CHESTS.append((cx + 1, y, cz - 1, "west"))
        y += hh + (3 if t == 0 else 2)
        s -= 2
    # Mittelpfeiler (Shinbashira) durch alle Stockwerke, Leiter an seiner Suedseite -> jedes Stockwerk erreichbar
    v.box(cx, ybase - 1, cz, cx, y - 2, cz, "stripped_dark_oak_log[axis=y]")
    v.box(cx, ybase, cz + 1, cx, y - 3, cz + 1, "ladder[facing=south,waterlogged=false]")
    # Sorin (Spitze)
    v.box(cx, y, cz, cx, y + 6, cz, "polished_blackstone_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    for k in (2, 4):
        v.set(cx, y + k, cz, "polished_blackstone_bricks")
    v.set(cx, y + 7, cz, "lightning_rod")
    return y


def build():
    W = L = 116; H = 70; g = 6
    v = Vol(W, H, L, seed=51)
    v.rod = "polished_blackstone_wall"
    C = W // 2
    rng = np.random.default_rng(13)
    G = g        # Bodenschicht (Gras)
    # Boden: rundlicher Bezirk, Fundament darunter
    xs = np.arange(W)[:, None]; zs = np.arange(L)[None, :]
    rr = np.sqrt((xs - C) ** 2 + (zs - C) ** 2)
    n = v.noise2(10, 2, 2)
    area = rr < 54 + (n - 0.5) * 8
    v.fill(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y < G), "dirt")
    v.fill(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y == G - 1), [("grass_block[snowy=false]", 8), ("moss_block", 1), ("coarse_dirt", 1)])
    v.fill(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y >= G), "air")

    # Mauer (weisser Putz, Ziegeldach) als Rechteck 84x84 mit Toren N/S/O/W
    X0, X1, Z0, Z1 = C - 40, C + 40, C - 40, C + 40
    for (a0, b0, a1, b1) in ((X0, Z0, X1, Z0), (X0, Z1, X1, Z1), (X0, Z0, X0, Z1), (X1, Z0, X1, Z1)):
        v.box(a0, G - 1, b0, a1, G + 3, b1, PLASTER)
        v.box(a0, G - 1, b0, a1, G - 1, b1, "stone_bricks")
        v.box(a0, G, b0, a1, G, b1, "cobblestone")
        v.box(a0, G + 4, b0, a1, G + 4, b1, ROOF + "s")
        if b0 == b1:
            v.box(a0, G + 4, b0 - 1, a1, G + 4, b0 - 1, stair(ROOF, "south"))
            v.box(a0, G + 4, b0 + 1, a1, G + 4, b0 + 1, stair(ROOF, "north"))
        else:
            v.box(a0 - 1, G + 4, b0, a0 - 1, G + 4, b1, stair(ROOF, "east"))
            v.box(a0 + 1, G + 4, b0, a0 + 1, G + 4, b1, stair(ROOF, "west"))
        for i in range(0, max(a1 - a0, b1 - b0) + 1, 8):
            v.box(a0 + (i if b0 == b1 else 0), G, b0 + (i if a0 == a1 else 0), a0 + (i if b0 == b1 else 0), G + 3, b0 + (i if a0 == a1 else 0), "dark_oak_log[axis=y]")
    # Tore
    for (gx, gz, ax) in ((C, Z1, "x"), (C, Z0, "x"), (X0, C, "z"), (X1, C, "z")):
        if ax == "x":
            v.box(gx - 3, G, gz - 1, gx + 3, G + 5, gz + 1, "air")
        else:
            v.box(gx - 1, G, gz - 3, gx + 1, G + 5, gz + 3, "air")
    # Haupt-Torhaus (Sued) mit zwei Etagen Dach
    v.box(C - 5, G, Z1 - 2, C + 5, G + 6, Z1 + 2, "dark_oak_planks")
    v.box(C - 3, G, Z1 - 2, C + 3, G + 5, Z1 + 2, "air")
    for (px, pz) in ((C - 5, Z1 - 2), (C + 5, Z1 - 2), (C - 5, Z1 + 2), (C + 5, Z1 + 2)):
        v.box(px, G, pz, px, G + 6, pz, RED)
    square_roof(v, C - 5, Z1 - 2, C + 5, Z1 + 2, G + 7, rows=2)

    # Torii-Weg vom Suedtor nach Norden
    for z in range(Z1 + 12, Z0 + 30, -1):
        for x in range(C - 2, C + 3):
            v.set(x, G - 1, z, ["stone_bricks", "mossy_stone_bricks", "cobblestone", "andesite"][int(rng.integers(4))] if abs(x - C) < 2 else "gravel")
    for k, z in enumerate((Z1 + 9, Z1 - 8, Z1 - 15, Z1 - 22)):
        torii(v, C, z, G, w=9 if k else 11, h=9 if k else 11)
    for z in range(Z1 - 4, Z1 - 30, -6):
        stone_lantern(v, C - 5, z, G); stone_lantern(v, C + 5, z, G)

    # Innenhof mit Altarpodest + Goldblock
    AZ = C + 2
    v.box(C - 8, G - 1, AZ - 6, C + 8, G - 1, AZ + 6, "smooth_stone")
    v.box(C - 7, G, AZ - 5, C + 7, G, AZ + 5, "stone_brick_slab[type=bottom,waterlogged=false]")
    v.box(C - 3, G, AZ - 3, C + 3, G, AZ + 3, "polished_andesite")
    v.box(C - 2, G + 1, AZ - 2, C + 2, G + 1, AZ + 2, RED)
    v.box(C - 1, G + 1, AZ - 1, C + 1, G + 1, AZ + 1, "polished_blackstone")
    v.set(C, G + 1, AZ, "gold_block")
    for (dx, dz) in ((-6, -4), (6, -4), (-6, 4), (6, 4)):
        stone_lantern(v, C + dx, AZ + dz, G + 1)
    # Glocken-/Weihrauchbecken
    v.set(C, G + 1, AZ + 7, "campfire[lit=true,signal_fire=false,waterlogged=false,facing=north]")
    v.box(C - 1, G, AZ + 7, C - 1, G, AZ + 7, "stone_bricks")

    # Pagode im Norden
    PZ = Z0 + 14
    v.box(C - 10, G - 1, PZ - 10, C + 10, G, PZ + 10, "stone_bricks")
    v.box(C - 11, G - 1, PZ - 11, C + 11, G - 1, PZ + 11, "stone_bricks")
    for i in range(3):
        v.box(C - 2, G - 1 + i, PZ + 12 - i, C + 2, G - 1 + i, PZ + 12 - i, stair("stone_brick", "north"))
    pagoda(v, C, PZ, G + 1, tiers=5, base=15)

    # Koi-Teich im Westen mit roter Bogenbruecke
    TX, TZ = C - 22, C + 4
    pond = (np.sqrt(((xs - TX) / 13.0) ** 2 + ((zs - TZ) / 9.0) ** 2) + (n - 0.5) * 0.3) < 1
    edge = (np.sqrt(((xs - TX) / 14.5) ** 2 + ((zs - TZ) / 10.5) ** 2) + (n - 0.5) * 0.3) < 1
    for x, z in zip(*np.nonzero(edge & ~pond)):
        v.a[x, G - 1, z] = v.b(["mossy_cobblestone", "stone", "andesite", "moss_block"][int(rng.integers(4))])
    for x, z in zip(*np.nonzero(pond)):
        v.a[x, G - 4:G - 1, z] = v.b("water")
        v.a[x, G - 5, z] = v.b("clay") if rng.random() < 0.5 else v.b("mud")
        v.a[x, G - 1, z] = v.b("water")
        if rng.random() < 0.06:
            v.a[x, G, z] = v.b("lily_pad")
    for x in range(TX - 3, TX + 4):    # Bruecke (Nord-Sued)
        pass
    for i, z in enumerate(range(TZ - 11, TZ + 12)):
        arc = int(round(3 * math.sin(math.pi * i / 22)))
        for x in range(TX - 1, TX + 2):
            v.set(x, G - 1 + arc, z, "mangrove_planks")
            v.box(x, G + arc, z, x, G + arc + 3, z, "air")
        v.set(TX - 2, G + arc, z, "mangrove_fence[waterlogged=false]")
        v.set(TX + 2, G + arc, z, "mangrove_fence[waterlogged=false]")
        v.set(TX - 2, G - 1 + arc, z, RED); v.set(TX + 2, G - 1 + arc, z, RED)
    # Glockenpavillon im Osten
    BX, BZ = C + 24, C + 6
    v.box(BX - 4, G - 1, BZ - 4, BX + 4, G - 1, BZ + 4, "stone_bricks")
    for (px, pz) in ((BX - 3, BZ - 3), (BX + 3, BZ - 3), (BX - 3, BZ + 3), (BX + 3, BZ + 3)):
        v.box(px, G, pz, px, G + 5, pz, RED)
    square_roof(v, BX - 3, BZ - 3, BX + 3, BZ + 3, G + 6, rows=2)
    v.box(BX, G + 4, BZ, BX, G + 5, BZ, "spruce_fence[waterlogged=false]")
    v.set(BX, G + 3, BZ, "bell[attachment=ceiling,facing=north,powered=false]")
    # Wohnhaus/Teehaus im Suedosten
    HX0, HZ0 = C + 14, C + 20
    v.box(HX0, G, HZ0, HX0 + 14, G + 4, HZ0 + 10, PLASTER)
    v.box(HX0 + 1, G, HZ0 + 1, HX0 + 13, G + 4, HZ0 + 9, "air")
    v.box(HX0 + 1, G - 1, HZ0 + 1, HX0 + 13, G - 1, HZ0 + 9, "bamboo_planks")
    for x in range(HX0, HX0 + 15, 3):
        v.box(x, G, HZ0, x, G + 4, HZ0, "dark_oak_log[axis=y]"); v.box(x, G, HZ0 + 10, x, G + 4, HZ0 + 10, "dark_oak_log[axis=y]")
    v.box(HX0 + 6, G, HZ0, HX0 + 8, G + 2, HZ0, "air")
    square_roof(v, HX0, HZ0, HX0 + 14, HZ0 + 10, G + 5, rows=2)
    v.box(HX0 + 4, G, HZ0 + 4, HX0 + 10, G, HZ0 + 6, "red_carpet")
    v.box(HX0 + 6, G, HZ0 + 5, HX0 + 8, G, HZ0 + 5, "spruce_slab[type=bottom,waterlogged=false]")
    v.set(HX0 + 7, G + 1, HZ0 + 5, "flower_pot")
    v.set(HX0 + 7, G + 3, HZ0 + 5, "lantern[hanging=true,waterlogged=false]")
    # Kirschbaeume (innen wenige, aussen ein ganzer Hain)
    hgt_ok = lambda x, z: v.a[x, G, z] <= AIR and v.a[x, G - 1, z] > AIR and "grass" in v.pal[v.a[x, G - 1, z]]
    trees = 0
    for k in range(400):
        a = rng.random() * 2 * math.pi
        d = 44 + rng.random() * 12 if k % 3 else 14 + rng.random() * 22
        x, z = int(C + math.cos(a) * d), int(C + math.sin(a) * d)
        if not (8 <= x < W - 8 and 8 <= z < L - 8) or not hgt_ok(x, z):
            continue
        if X0 - 1 <= x <= X1 + 1 and Z0 - 1 <= z <= Z1 + 1:
            if abs(x - C) < 14 or math.hypot(x - TX, z - TZ) < 17 or (abs(x - C) < 14 and z < PZ + 14) or math.hypot(x - BX, z - BZ) < 8 \
                    or (HX0 - 3 < x < HX0 + 18 and HZ0 - 3 < z < HZ0 + 14) or math.hypot(x - C, z - PZ) < 20:
                continue
        if abs(x - X0) < 4 or abs(x - X1) < 4 or abs(z - Z0) < 4 or abs(z - Z1) < 4:
            continue
        cherry_tree(v, x, z, G, rng, size=1.0 + rng.random() * 0.4)
        trees += 1
        if trees > 34:
            break
    # Bambushain am Nordwesten
    for k in range(60):
        x, z = int(C - 34 + rng.integers(0, 10)), int(C - 34 + rng.integers(0, 12))
        if hgt_ok(x, z):
            hh = int(rng.integers(5, 12))
            for i in range(hh):
                v.set(x, G + i, z, "bamboo[age=1,leaves=%s,stage=0]" % ("large" if i > hh - 3 else "none"))
    # Trittsteine/Blueten im Hof
    v.scatter(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y == G), "pink_petals[facing=north,flower_amount=2]", 0.05, seed=3)
    CHESTS.append((HX0 + 2, G, HZ0 + 2, "south"))
    v.allow.add("chest")
    loot = []
    for (x, y, z, f) in CHESTS:
        v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
        loot.append([x, y, z, "artifactsmp:blood_moon_katana"])
    return v, dict(META, gold=(C, G + 1, AZ), loot=loot)
