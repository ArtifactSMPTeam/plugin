"""Kirschbluetenschrein (Blood Moon Katana): japanischer Tempelbezirk im Kirschbluetenwald.
Torii-Weg, fuenfstoeckige Pagode, Koi-Teich mit roter Bruecke, Steinlaternen, Glocken-Pavillon, Mauer mit Toren.
Der Goldblock liegt auf dem Altarpodest im offenen Innenhof vor der Pagode."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab, underpin

META = dict(id="blood_moon_katana", name="Cherry Blossom Shrine", anchor="surface", ground=6, blend=14,
            biomes=["cherry_grove"], min_biome_score=0.4,
            weapon="Blood Moon Katana")

LEAF = "cherry_leaves[distance=1,persistent=true,waterlogged=false]"
RED = "red_concrete"
ROOF = "deepslate_tile"
PLASTER = "white_terracotta"


def wood_path(v, p0, p1, block):
    """Holz von p0 nach p1, jeder Block teilt eine FLAECHE mit dem vorigen (keine Diagonal-Spruenge, die im Spiel
    wie abgerissene Staemme aussehen). Gibt den letzten Block zurueck."""
    p0 = np.array(p0, float); p1 = np.array(p1, float)
    n = max(1, int(np.abs(p1 - p0).max() * 4))
    cur = [int(round(c)) for c in p0]

    def free(c):                        # nur in Luft/Blaetter/Holz wachsen, nie in Mauern, Daecher, Wege ...
        if not (0 <= c[0] < v.W and 0 <= c[1] < v.H and 0 <= c[2] < v.L):
            return False
        i = v.a[c[0], c[1], c[2]]
        return i <= AIR or "cherry_" in v.pal[i]

    if not free(cur):
        return tuple(cur)
    v.set(*cur, block)
    for i in range(1, n + 1):
        q = [int(round(c)) for c in p0 + (p1 - p0) * i / n]
        for ax in (1, 0, 2):            # erst hoch, dann seitlich: jede Achse einzeln
            while cur[ax] != q[ax]:
                nxt = list(cur)
                nxt[ax] += 1 if q[ax] > cur[ax] else -1
                if not free(nxt):
                    return tuple(cur)   # Ast endet vor dem Hindernis
                cur = nxt
                v.set(*cur, block)
    return tuple(cur)


def orphan_wood_to_leaves(v):
    """Kirschholz, das nicht ueber Holz mit einem Stamm auf Erde verbunden ist (abgeschnitten von Bambus o. ae.),
    wird zu Blaettern - im Spiel sieht man sonst schwebende Stammstuecke."""
    from scipy import ndimage
    wood = np.isin(v.a, [i for i, p in enumerate(v.pal) if "cherry_log" in p or "cherry_wood" in p])
    lab, n = ndimage.label(wood)
    soil = np.isin(v.a, [i for i, p in enumerate(v.pal) if any(k in p for k in ("grass_block", "dirt", "podzol", "moss_block"))])
    below = np.zeros_like(soil); below[:, 1:, :] = soil[:, :-1, :]
    rooted = set(np.unique(lab[wood & below]).tolist())
    orphan = wood & ~np.isin(lab, list(rooted))
    if orphan.any():
        v.fill(orphan, LEAF)
    print(f"  Kirschbaeume: {n} Holzgruppen, {int(orphan.sum())} lose Holzbloecke zu Blaettern")


def cherry_tree(v, x, z, y, rng, size=1.0):
    h = int((6 + rng.integers(0, 4)) * size)
    lean = rng.random() * 2 * math.pi
    lx, lz = math.cos(lean), math.sin(lean)
    v.set(x, y - 1, z, "rooted_dirt")                      # Wurzel unter dem Stamm (kein Fliegen bei Gelaende-Kanten)
    tx, ty, tz = wood_path(v, (x, y, z), (x + lx * h * 0.25, y + h - 1, z + lz * h * 0.25), "cherry_log[axis=y]")
    ty += 1
    for b in range(3):          # Aeste, direkt aus der Stammspitze
        a = lean + (b - 1) * 1.9 + rng.random() * 0.5
        ln = (3 + rng.random() * 3) * size
        ex, ey, ez = tx + math.cos(a) * ln, ty + 1 + rng.random() * 2, tz + math.sin(a) * ln
        ex, ey, ez = wood_path(v, (tx, ty - 1, tz), (ex, ey, ez), "cherry_wood[axis=y]")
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
    """Fuenfstoeckige Pagode. Jedes Stockwerk ist ein einziger hoher Raum (keine Zwischenboeden/Kriechraeume),
    symmetrische Fenster zwischen den roten Pfeilern, Mittelpfeiler mit Leiter durch alle Stockwerke,
    eingerichtete Raeume mit Laternen."""
    s = base
    ybase = y
    tiers_info = []
    for t in range(tiers):
        hh = 6 if t == 0 else 5
        rows = 3 if t == 0 else 2
        half = s // 2
        x0, z0, x1, z1 = cx - half, cz - half, cx + half, cz + half
        top = y + hh + rows - 1 + (1 if t == tiers - 1 else 0)   # Decke = Boden des naechsten Stockwerks / Dachschicht
        v.box(x0, y, z0, x1, y + hh - 1, z1, PLASTER)
        v.box(x0 + 1, y, z0 + 1, x1 - 1, top - 1, z1 - 1, "air")
        # Boden: Tatami-Muster
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                edge = x in (x0, x1) or z in (z0, z1)
                v.set(x, y - 1, z, "dark_oak_planks" if edge else ("bamboo_mosaic" if ((x - cx) // 2 + (z - cz) // 2) % 2 == 0 else "bamboo_planks"))
        for (px, pz) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1), (cx, z0), (cx, z1), (x0, cz), (x1, cz)):
            v.box(px, y, pz, px, y + hh - 1, pz, RED)
        v.box(x0, y + hh - 1, z0, x1, y + hh - 1, z1, "dark_oak_planks")
        v.box(x0 + 1, y + hh - 1, z0 + 1, x1 - 1, y + hh - 1, z1 - 1, "air")
        # symmetrische Fenster: mittig zwischen Mittelpfeiler und Eckpfeiler
        if half % 2 == 0:
            offs = [half // 2] if half < 6 else [half // 2 - 1, half // 2, half // 2 + 1]
        else:
            offs = [half // 2, half // 2 + 1]
        wy0, wy1 = y + 2, y + (4 if t == 0 else 3)
        for sgn in (-1, 1):
            for o in offs:
                for (wx, wz) in ((cx + sgn * o, z0), (cx + sgn * o, z1), (x0, cz + sgn * o), (x1, cz + sgn * o)):
                    if not (t == 0 and wz == z1 and abs(wx - cx) <= 1):
                        v.box(wx, wy0, wz, wx, wy1, wz, "white_stained_glass")
        if t == 0:
            v.box(cx - 1, y, z1, cx + 1, y + 3, z1, "air")
            v.box(cx - 1, y + 4, z1, cx + 1, y + 4, z1, "dark_oak_planks")
        if t > 0:      # Umgang (Balkon)
            v.box(x0 - 1, y - 1, z0 - 1, x1 + 1, y - 1, z1 + 1, "dark_oak_planks")
        square_roof(v, x0, z0, x1, z1, y + hh, rows=rows)
        # vier symmetrische Haengelaternen pro Stockwerk
        d = max(2, half - 2)
        for (lx, lz) in ((cx - d, cz - d), (cx + d, cz - d), (cx - d, cz + d), (cx + d, cz + d)):
            v.set(lx, top - 1, lz, "lantern[hanging=true,waterlogged=false]")
        tiers_info.append((t, x0, z0, x1, z1, y, top))
        y += hh + rows
        s -= 2
    y_roof = y - 1 + 1        # oberste volle Dachschicht liegt bei y (letztes square_roof: y + rows)
    # Mittelpfeiler (Shinbashira) durch alle Stockwerke, Leiter an seiner Suedseite -> jedes Stockwerk erreichbar
    last_top = tiers_info[-1][6]
    v.box(cx, ybase - 1, cz, cx, last_top - 1, cz, "stripped_dark_oak_log[axis=y]")
    v.box(cx, ybase, cz + 1, cx, tiers_info[-1][5] + 1, cz + 1, "ladder[facing=south,waterlogged=false]")
    # Einrichtung je Stockwerk (spiegelsymmetrisch zur Nord-Sued-Achse)
    for (t, x0, z0, x1, z1, yb, top) in tiers_info:
        if t == 0:      # Schreinhalle: Altar an der Nordwand, Laeufer von der Tuer, Kerzen
            v.box(cx - 2, yb, z0 + 1, cx + 2, yb, z0 + 1, "polished_blackstone_bricks")
            v.box(cx - 1, yb + 1, z0 + 1, cx + 1, yb + 1, z0 + 1, "red_wool")
            for dx in (-2, 2):
                v.set(cx + dx, yb + 1, z0 + 1, "candle[candles=3,lit=true,waterlogged=false]")
            for z in range(cz + 2, z1):
                v.set(cx, yb, z, "red_carpet")
            for dx in (-1, 1):
                v.set(cx + dx, yb, z0 + 2, "decorated_pot[cracked=false,facing=south,waterlogged=false]")
            CHESTS.append((x0 + 1, yb, z0 + 1, "south"))
            CHESTS.append((x1 - 1, yb, z0 + 1, "south"))
        elif t == 1:    # Bibliothek
            for x in (x0 + 1, x1 - 1):
                for z in list(range(z0 + 1, z0 + 3)) + list(range(z1 - 2, z1)):
                    v.box(x, yb, z, x, yb + 2, z, "bookshelf")
            v.set(cx - 2, yb, z0 + 1, "lectern[facing=south,has_book=false,powered=false]")
            v.set(cx + 2, yb, z0 + 1, "lectern[facing=south,has_book=false,powered=false]")
        elif t == 2:    # Teezimmer: niedriger Tisch, Sitzkissen
            for dx in (-3, 3):
                v.set(cx + dx, yb, cz, "spruce_slab[type=bottom,waterlogged=false]")
                v.set(cx + dx, yb, cz - 1, "red_carpet"); v.set(cx + dx, yb, cz + 1, "red_carpet")
                v.set(cx + dx, yb + 1, cz, "flower_pot")
        elif t == 3:    # Ruheraum
            for dx in (-2, 2):
                v.set(cx + dx, yb, z0 + 1, "potted_cherry_sapling")
                v.set(cx + dx, yb, z1 - 1, "candle[candles=2,lit=true,waterlogged=false]")
            CHESTS.append((cx, yb, z0 + 1, "south"))
        else:           # Schatzkammer ganz oben
            CHESTS.append((cx + 1, yb, cz - 1, "west"))
            v.set(cx - 1, yb, cz - 1, "chest[facing=east,type=single,waterlogged=false]") if False else None
    # Sorin (Spitze) auf der geschlossenen obersten Dachschicht
    v.box(cx, y + 1, cz, cx, y + 6, cz, "polished_blackstone_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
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
        v.box(a0, G - 1, b0, a1, G + 3, b1, [(PLASTER, 6), ("calcite", 1)])
        v.box(a0, G - 1, b0, a1, G - 1, b1, [("stone_bricks", 4), ("mossy_stone_bricks", 2), ("cracked_stone_bricks", 1)])
        v.box(a0, G, b0, a1, G, b1, [("cobblestone", 3), ("mossy_cobblestone", 2), ("stone", 1)])
        v.box(a0, G + 4, b0, a1, G + 4, b1, ROOF + "s")
        if b0 == b1:
            v.box(a0, G + 4, b0 - 1, a1, G + 4, b0 - 1, stair(ROOF, "south"))
            v.box(a0, G + 4, b0 + 1, a1, G + 4, b0 + 1, stair(ROOF, "north"))
        else:
            v.box(a0 - 1, G + 4, b0, a0 - 1, G + 4, b1, stair(ROOF, "east"))
            v.box(a0 + 1, G + 4, b0, a0 + 1, G + 4, b1, stair(ROOF, "west"))
        for i in range(0, max(a1 - a0, b1 - b0) + 1, 8):
            v.box(a0 + (i if b0 == b1 else 0), G, b0 + (i if a0 == a1 else 0), a0 + (i if b0 == b1 else 0), G + 3, b0 + (i if a0 == a1 else 0), "dark_oak_log[axis=y]")
            # Laterne oben auf jedem Mauerpfeiler (steht auf dem Mauerfirst)
            v.set(a0 + (i if b0 == b1 else 0), G + 5, b0 + (i if a0 == a1 else 0), "lantern[hanging=false,waterlogged=false]")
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

    PZ = Z0 + 14
    PATH = [("stone_bricks", 4), ("mossy_stone_bricks", 3), ("cracked_stone_bricks", 2), ("cobblestone", 2), ("andesite", 1), ("tuff_bricks", 1)]
    pw = np.array([w for _, w in PATH], float); pw /= pw.sum()

    def path(x0, z0, x1, z1, edge=True):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                if 0 <= x < W and 0 <= z < L:
                    v.set(x, G - 1, z, PATH[int(rng.choice(len(PATH), p=pw))][0])
        if edge:      # Kiesrand
            for x in range(min(x0, x1) - 1, max(x0, x1) + 2):
                for z in range(min(z0, z1) - 1, max(z0, z1) + 2):
                    if 0 <= x < W and 0 <= z < L and "grass" in v.pal[v.a[x, G - 1, z]]:
                        v.set(x, G - 1, z, "gravel" if (x + z) % 3 else "coarse_dirt")
    # Torii-Weg vom Suedtor bis zur Treppe der Pagode (durchgehend)
    path(C - 2, Z1 + 12, C + 2, PZ + 12)
    for k, z in enumerate((Z1 + 9, Z1 - 8, Z1 - 16, Z1 - 24)):
        torii(v, C, z, G, w=9 if k else 11, h=9 if k else 11)
    for z in (Z1 - 4, Z1 - 12, Z1 - 20, Z1 - 28):      # Laternen zwischen den Torii, genau gespiegelt
        stone_lantern(v, C - 4, z, G); stone_lantern(v, C + 4, z, G)

    # Innenhof mit Altarpodest + Goldblock
    AZ = C + 2
    v.box(C - 8, G - 1, AZ - 6, C + 8, G - 1, AZ + 6, "smooth_stone")
    v.box(C - 7, G, AZ - 5, C + 7, G, AZ + 5, "stone_brick_slab[type=bottom,waterlogged=false]")
    v.box(C - 3, G, AZ - 3, C + 3, G, AZ + 3, "polished_andesite")
    v.box(C - 2, G + 1, AZ - 2, C + 2, G + 1, AZ + 2, RED)
    v.box(C - 1, G + 1, AZ - 1, C + 1, G + 1, AZ + 1, "polished_blackstone")
    v.set(C, G + 1, AZ, "gold_block")
    for (dx, dz) in ((-6, -4), (6, -4), (-6, 4), (6, 4)):
        stone_lantern(v, C + dx, AZ + dz, G)
    # Glocken-/Weihrauchbecken
    for dx in (-4, 4):
        v.set(C + dx, G, AZ + 7, "stone_bricks")
        v.set(C + dx, G + 1, AZ + 7, "campfire[lit=true,signal_fire=false,waterlogged=false,facing=north]")

    # Pagode im Norden
    v.box(C - 11, G - 1, PZ - 11, C + 11, G - 1, PZ + 11, [("stone_bricks", 4), ("mossy_stone_bricks", 1), ("cracked_stone_bricks", 1)])
    v.box(C - 10, G, PZ - 10, C + 10, G, PZ + 10, [("stone_bricks", 5), ("mossy_stone_bricks", 1), ("chiseled_stone_bricks", 1)])
    v.box(C - 10, G, PZ + 10, C + 10, G, PZ + 10, stair("stone_brick", "north"))          # umlaufende Kante als Stufe vorne
    v.box(C - 2, G, PZ + 11, C + 2, G, PZ + 11, stair("stone_brick", "north"))            # eine Stufe hoch, 5 breit
    for dx in (-9, 9):
        stone_lantern(v, C + dx, PZ + 9, G + 1)
    pagoda(v, C, PZ, G + 1, tiers=5, base=15)

    # Koi-Teich im Westen mit roter Bogenbruecke: tiefer in der Mitte, Seegras, Seerosen, Tropfblatt, Steine, Schilf
    TX, TZ = C - 22, C + 4
    q = np.sqrt(((xs - TX) / 13.0) ** 2 + ((zs - TZ) / 9.0) ** 2) + (n - 0.5) * 0.3
    pond = q < 1
    edge = (np.sqrt(((xs - TX) / 14.5) ** 2 + ((zs - TZ) / 10.5) ** 2) + (n - 0.5) * 0.3) < 1
    for x, z in zip(*np.nonzero(edge & ~pond)):
        v.a[x, G - 1, z] = v.b(["mossy_cobblestone", "stone", "andesite", "moss_block", "mossy_cobblestone"][int(rng.integers(5))])
    depth_of = np.zeros((W, L), int)
    for x, z in zip(*np.nonzero(pond)):
        depth = 1 + int(round((1 - q[x, z]) * 4))          # 1 am Rand .. 5 in der Mitte
        depth_of[x, z] = depth
        v.a[x, G - 1 - depth:G, z] = v.b("water")
        v.a[x, G - 2 - depth, z] = v.b(["clay", "mud", "gravel", "sand"][int(rng.integers(4))])
        bot = G - 1 - depth
        r = rng.random()
        if depth >= 3 and r < 0.30:
            v.a[x, bot, z] = v.b("seagrass")
        elif depth >= 4 and r < 0.42:
            v.a[x, bot, z] = v.b("tall_seagrass[half=lower]"); v.a[x, bot + 1, z] = v.b("tall_seagrass[half=upper]")
        elif depth >= 2 and r < 0.45:
            v.a[x, bot, z] = v.b("sea_pickle[pickles=%d,waterlogged=true]" % int(rng.integers(1, 3))) if rng.random() < 0.08 else v.a[x, bot, z]
        if rng.random() < 0.12 and depth <= 3:
            v.a[x, G, z] = v.b("lily_pad")
    # Felsen und Tropfblaetter im Wasser - immer vom Teichgrund aus gebaut (nichts schwebt), Schilf (Zuckerrohr) am Ufer
    for (dx, dz) in ((-8, -3), (7, 4), (-3, 6), (9, -4)):
        x, z = TX + dx, TZ + dz
        if pond[x, z] and pond[x + 1, z]:
            v.box(x, G - 1 - depth_of[x, z], z, x, G, z, ["mossy_cobblestone", "stone"][int(rng.integers(2))])
            v.box(x + 1, G - 1 - depth_of[x + 1, z], z, x + 1, G - 2, z, "mossy_cobblestone")
            v.set(x + 1, G - 1, z, "moss_block")
            v.set(x + 1, G, z, "moss_carpet")
    for k in range(9):
        a_ = rng.random() * 2 * math.pi
        x, z = int(TX + math.cos(a_) * 7), int(TZ + math.sin(a_) * 4.5)
        if pond[x, z] and v.a[x, G, z] <= AIR:
            bot = G - 1 - depth_of[x, z]
            v.set(x, bot - 1, z, "clay")
            v.box(x, bot, z, x, G - 1, z, "big_dripleaf_stem[facing=north,waterlogged=true]")
            v.set(x, G, z, "big_dripleaf[facing=north,tilt=none,waterlogged=false]")
    for x, z in zip(*np.nonzero(edge & ~pond)):
        nb = any(pond[x + dx, z + dz] for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)) if 0 <= x + dx < W and 0 <= z + dz < L)
        if nb and rng.random() < 0.18:
            v.set(x, G - 1, z, "grass_block[snowy=false]")
            for i in range(int(rng.integers(2, 4))):
                v.set(x, G + i, z, "sugar_cane[age=0]")
        elif rng.random() < 0.1:
            v.set(x, G, z, ["fern", "azalea", "short_grass"][int(rng.integers(3))])
    for (dx, dz) in ((0, -11), (0, 11)):            # Steinlaternen an den Brueckenkoepfen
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
    # Wohnhaus/Teehaus im Suedosten: symmetrisches Fachwerk, Tuer mittig, eingerichtet
    HX0, HZ0 = C + 14, C + 20
    HW, HD = 15, 11                     # x: 0..14 (Mitte 7), z: 0..10 (Mitte 5)
    HX1, HZ1 = HX0 + HW - 1, HZ0 + HD - 1
    hm = HX0 + 7
    v.box(HX0 - 1, G - 1, HZ0 - 1, HX1 + 1, G - 1, HZ1 + 1, [("stone_bricks", 3), ("mossy_stone_bricks", 1)])   # Sockel
    v.box(HX0, G, HZ0, HX1, G + 4, HZ1, PLASTER)
    v.box(HX0 + 1, G, HZ0 + 1, HX1 - 1, G + 4, HZ1 - 1, "air")
    for x in range(HX0 + 1, HX1):
        for z in range(HZ0 + 1, HZ1):
            v.set(x, G - 1, z, "bamboo_mosaic" if ((x - hm) // 2 + (z - HZ0) // 2) % 2 == 0 else "bamboo_planks")
    for dx in (0, 3, 5, 9, 11, 14):          # Pfosten symmetrisch zur Mitte (7)
        for zz in (HZ0, HZ1):
            v.box(HX0 + dx, G, zz, HX0 + dx, G + 4, zz, "dark_oak_log[axis=y]")
    for dz in (0, 5, 10):
        for xx in (HX0, HX1):
            v.box(xx, G, HZ0 + dz, xx, G + 4, HZ0 + dz, "dark_oak_log[axis=y]")
    v.box(HX0, G + 4, HZ0, HX1, G + 4, HZ0, "dark_oak_log[axis=x]"); v.box(HX0, G + 4, HZ1, HX1, G + 4, HZ1, "dark_oak_log[axis=x]")
    v.box(HX0, G + 4, HZ0, HX0, G + 4, HZ1, "dark_oak_log[axis=z]"); v.box(HX1, G + 4, HZ0, HX1, G + 4, HZ1, "dark_oak_log[axis=z]")
    v.box(hm - 1, G, HZ0, hm + 1, G + 2, HZ0, "air")                     # Tuer (Nord, mittig)
    v.box(hm - 1, G, HZ0 - 1, hm + 1, G - 1, HZ0 - 1, stair("stone_brick", "south")) if False else None
    for dx in (1, 2, 12, 13):                                           # Fenster, gespiegelt
        for zz in (HZ0, HZ1):
            v.box(HX0 + dx, G + 2, zz, HX0 + dx, G + 3, zz, "white_stained_glass")
    for dz in (2, 3, 7, 8):
        for xx in (HX0, HX1):
            v.box(xx, G + 2, HZ0 + dz, xx, G + 3, HZ0 + dz, "white_stained_glass")
    square_roof(v, HX0, HZ0, HX1, HZ1, G + 5, rows=2)
    # Einrichtung: Mitteltisch mit Sitzkissen, Schlafmatten, Schraenke - spiegelsymmetrisch
    v.box(hm - 1, G, HZ0 + 4, hm + 1, G, HZ0 + 6, "red_carpet")
    v.set(hm, G, HZ0 + 5, "spruce_slab[type=bottom,waterlogged=false]")
    v.set(hm, G + 1, HZ0 + 5, "flower_pot") if False else None
    for dx in (-5, 5):
        v.box(hm + dx - 1, G, HZ1 - 3, hm + dx + 1, G, HZ1 - 1, "white_carpet")          # Futon
        v.set(hm + dx, G, HZ0 + 1, "barrel[facing=up,open=false]")
    for (lx, lz) in ((hm - 4, HZ0 + 3), (hm + 4, HZ0 + 3), (hm - 4, HZ1 - 3), (hm + 4, HZ1 - 3)):
        v.set(lx, G + 4, lz, "lantern[hanging=true,waterlogged=false]")
    CHESTS.append((hm - 6, G, HZ0 + 1, "south"))
    v.set(hm + 6, G, HZ0 + 1, "decorated_pot[cracked=false,facing=south,waterlogged=false]")
    # Wege: Hof -> Bruecke (Westen), Hof -> Glockenpavillon (Osten), Glockenweg -> Teehaus
    path(C - 21, C - 9, C - 3, C - 7)
    path(C + 9, C + 5, C + 19, C + 7)
    path(hm - 1, C + 8, hm + 1, HZ0 - 1)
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
                if v.a[x, G + i, z] > AIR:
                    break
                v.set(x, G + i, z, "bamboo[age=1,leaves=%s,stage=0]" % ("large" if i > hh - 3 else "none"))
    # Trittsteine/Blueten im Hof
    v.scatter(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y == G), "pink_petals[facing=north,flower_amount=2]", 0.05, seed=3)
    orphan_wood_to_leaves(v)
    v.allow.add("chest")
    loot = []
    for (x, y, z, f) in CHESTS:
        v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
        loot.append([x, y, z, "artifactsmp:blood_moon_katana"])
    tour = [[C, G, Z1 + 14], [C, G, AZ + 12], [C, G + 1, AZ + 5]]
    return v, dict(META, gold=(C, G + 1, AZ), loot=loot, tour=tour)
