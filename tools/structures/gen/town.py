"""Bausteine fuer verlassene Siedlungen (griechische Stadt beim Zeus-Heiligtum, Wuestendorf beim Observatorium):
begehbare Haeuser mit Einrichtung, Marktstaende, Brunnen, Baeume, Stadtmauer. Alle Gebaeude sind hohl, haben
Tueroeffnungen und - falls mehrstoeckig - Leitern; Flachdaecher sind per Leiter erreichbar."""
import math

import numpy as np

from lib import AIR, stair, slab

POT_LOOT = "minecraft:pots/trial_chambers/corridor"

STYLES = {
    "greek": dict(wall=[("white_terracotta", 5), ("calcite", 2), ("smooth_sandstone", 1)], base="cut_red_sandstone",
                  corner="quartz_pillar[axis=y]", floor=[("smooth_red_sandstone", 3), ("terracotta", 2), ("cut_red_sandstone", 1)],
                  roof="gable", tile="brick", upper="spruce_planks", lintel="smooth_quartz", wood="spruce"),
    "desert": dict(wall=[("sandstone", 3), ("smooth_sandstone", 3), ("cut_sandstone", 1)], base="cut_sandstone",
                   corner="smooth_sandstone", floor=[("smooth_sandstone", 3), ("cut_sandstone", 1)],
                   roof="flat", tile="smooth_sandstone", upper="smooth_sandstone", lintel="chiseled_sandstone", wood="jungle"),
}

OPP = {"north": "south", "south": "north", "east": "west", "west": "east"}


def _door_cells(x0, z0, x1, z1, door):
    mx, mz = (x0 + x1) // 2, (z0 + z1) // 2
    return {"north": ((mx, z0), (mx, z0 + 1)), "south": ((mx, z1), (mx, z1 - 1)),
            "west": ((x0, mz), (x0 + 1, mz)), "east": ((x1, mz), (x1 - 1, mz))}[door]


def house(v, x0, z0, w, d, G, style, door, rng, floors=1, chest_pool=None, loot=None, pots=0, ruin=False, kind="home"):
    """Begehbares Haus. door: Seite der Tuer (north/south/east/west). Gibt nichts zurueck; Truhen/Toepfe kommen in loot."""
    st = STYLES[style]
    x1, z1 = x0 + w - 1, z0 + d - 1
    FH = 5
    top = G + FH * floors - 1
    loot = loot if loot is not None else []
    v.box(x0, G - 1, z0, x1, G - 1, z1, st["floor"])
    v.box(x0, G, z0, x1, top, z1, st["wall"])
    v.box(x0 + 1, G, z0 + 1, x1 - 1, top, z1 - 1, "air")
    v.box(x0, G, z0, x1, G, z1, st["base"]); v.box(x0 + 1, G, z0 + 1, x1 - 1, G, z1 - 1, "air")
    for (cx, cz) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
        v.box(cx, G, cz, cx, top, cz, st["corner"])
    # Zwischendecken + Leiter (Nordwestecke innen)
    lx, lz = x0 + 1, z0 + 1
    for k in range(1, floors):
        yf = G + FH * k - 1
        v.box(x0 + 1, yf, z0 + 1, x1 - 1, yf, z1 - 1, st["upper"])
        v.box(x0, yf, z0, x1, yf, z1, st["base"]) if False else None
    ladder_top = G + FH * (floors - 1) - 1 if floors > 1 else G - 1
    if st["roof"] == "flat":
        ladder_top = top + 1
    for y in range(G, ladder_top + 1):
        v.set(lx, y, lz, "ladder[facing=east,waterlogged=false]")
    # Tuer + Fenster
    (dxo, dzo), (dxi, dzi) = _door_cells(x0, z0, x1, z1, door)
    for k in range(floors):
        yb = G + FH * k
        if k == 0:
            v.box(dxo, yb, dzo, dxo, yb + 1, dzo, "air")
            v.set(dxo, yb + 2, dzo, st["lintel"])
        for x in range(x0 + 2, x1 - 1, 3):
            for z in (z0, z1):
                if not (k == 0 and (x, z) == (dxo, dzo)):
                    v.set(x, yb + 2, z, "air")
        for z in range(z0 + 2, z1 - 1, 3):
            for x in (x0, x1):
                if not (k == 0 and (x, z) == (dxo, dzo)):
                    v.set(x, yb + 2, z, "air")
    # Dach
    if st["roof"] == "gable":
        along_x = w >= d
        R0 = top + 1
        if along_x:
            za, zb = z0 - 1, z1 + 1
            i = 0
            while za + i <= zb - i:
                y = R0 + i // 2
                if za + i == zb - i:
                    v.box(x0 - 1, y, za + i, x1 + 1, y, za + i, slab(st["tile"], "bottom")); break
                if i % 2 == 0:
                    v.box(x0 - 1, y, za + i, x1 + 1, y, za + i, stair(st["tile"], "south"))
                    v.box(x0 - 1, y, zb - i, x1 + 1, y, zb - i, stair(st["tile"], "north"))
                else:
                    v.box(x0 - 1, y, za + i, x1 + 1, y, za + i, slab(st["tile"], "top"))
                    v.box(x0 - 1, y, zb - i, x1 + 1, y, zb - i, slab(st["tile"], "top"))
                if za + i + 1 <= zb - i - 1 and i > 0:
                    v.box(x0, y, za + i + 1, x0, y, zb - i - 1, st["wall"])
                    v.box(x1, y, za + i + 1, x1, y, zb - i - 1, st["wall"])
                i += 1
        else:
            xa, xb = x0 - 1, x1 + 1
            i = 0
            while xa + i <= xb - i:
                y = R0 + i // 2
                if xa + i == xb - i:
                    v.box(xa + i, y, z0 - 1, xa + i, y, z1 + 1, slab(st["tile"], "bottom")); break
                if i % 2 == 0:
                    v.box(xa + i, y, z0 - 1, xa + i, y, z1 + 1, stair(st["tile"], "east"))
                    v.box(xb - i, y, z0 - 1, xb - i, y, z1 + 1, stair(st["tile"], "west"))
                else:
                    v.box(xa + i, y, z0 - 1, xa + i, y, z1 + 1, slab(st["tile"], "top"))
                    v.box(xb - i, y, z0 - 1, xb - i, y, z1 + 1, slab(st["tile"], "top"))
                if xa + i + 1 <= xb - i - 1 and i > 0:
                    v.box(xa + i + 1, y, z0, xb - i - 1, y, z0, st["wall"])
                    v.box(xa + i + 1, y, z1, xb - i - 1, y, z1, st["wall"])
                i += 1
    else:
        v.box(x0, top + 1, z0, x1, top + 1, z1, st["tile"])
        v.set(lx, top + 1, lz, "ladder[facing=east,waterlogged=false]")
        for x in range(x0, x1 + 1):
            for z in (z0, z1):
                if (x + z) % 2 == 0:
                    v.set(x, top + 2, z, "cut_sandstone")
        for z in range(z0, z1 + 1):
            for x in (x0, x1):
                if (x + z) % 2 == 0:
                    v.set(x, top + 2, z, "cut_sandstone")
        # Sonnensegel auf dem Dach
        if rng.random() < 0.5 and w >= 7 and d >= 7:
            col = ["orange", "red", "white", "yellow"][int(rng.integers(4))]
            ax0, az0 = x1 - 4, z1 - 4
            for (px, pz) in ((ax0, az0), (x1 - 1, az0), (ax0, z1 - 1), (x1 - 1, z1 - 1)):
                v.box(px, top + 2, pz, px, top + 3, pz, f"{st['wood']}_fence")
            v.box(ax0, top + 4, az0, x1 - 1, top + 4, z1 - 1, f"{col}_wool")
    # Verfall
    if ruin:
        v.ruin(x1 - 1, top + 1, z1 - 1, 2.5 + rng.random() * 1.5, seed=int(x0 * 31 + z0), rubble=0.3, floor_y=G)
    # Einrichtung (nur auf freien Zellen mit Boden darunter, Tuer- und Leiterbereich frei)
    blocked = {(dxi, dzi), (lx, lz), (lx + 1, lz), (lx, lz + 1)}
    for (bx, bz) in list(blocked):
        blocked.add((bx, bz))
    ring = []
    for x in range(x0 + 1, x1):
        for z in range(z0 + 1, z1):
            if (x in (x0 + 1, x1 - 1) or z in (z0 + 1, z1 - 1)) and (x, z) not in blocked:
                if abs(x - dxi) + abs(z - dzi) <= 1:
                    continue
                ring.append((x, z))
    order = [ring[i] for i in rng.permutation(len(ring))]

    def face(x, z):
        if x == x0 + 1: return "east"
        if x == x1 - 1: return "west"
        if z == z0 + 1: return "south"
        return "north"

    def free(x, y, z):
        return v.a[x, y, z] <= AIR and v.a[x, y - 1, z] > AIR and v.a[x, y + 1, z] <= AIR

    wd = st["wood"]
    home = [f"barrel[facing=up,open=false]", "crafting_table", f"{wd}_slab[type=top,waterlogged=false]", "cauldron",
            "flower_pot", f"smoker[facing=%s,lit=false]", "composter[level=0]", f"loom[facing=%s]", "bookshelf", "cobweb"]
    work = {"pottery": ["decorated_pot", "decorated_pot", "furnace[facing=%s,lit=false]", "clay", "decorated_pot", "barrel[facing=up,open=false]", "decorated_pot"],
            "smith": ["anvil[facing=%s]", "blast_furnace[facing=%s,lit=false]", "smithing_table", "grindstone[face=floor,facing=%s]", "barrel[facing=up,open=false]"],
            "scholar": ["lectern[facing=%s,has_book=false,powered=false]", "cartography_table", "bookshelf", "bookshelf", "chiseled_bookshelf[facing=%s,slot_0_occupied=false,slot_1_occupied=false,slot_2_occupied=false,slot_3_occupied=false,slot_4_occupied=false,slot_5_occupied=false]", "fletching_table"],
            "granary": ["hay_block[axis=y]", "hay_block[axis=y]", "barrel[facing=up,open=false]", "composter[level=0]", "hay_block[axis=y]"],
            "home": []}[kind]
    for k in range(floors):
        yb = G + FH * k
        cells = [c for c in order]
        rng.shuffle(cells)
        placed = 0
        # Bett an der Wand gegenueber der Tuer (nur Wohnhaeuser)
        if kind == "home" and (k == floors - 1):
            for (x, z) in cells:
                if x == x1 - 1 and z0 + 1 <= z < z1 - 1 and free(x, yb, z) and free(x, yb, z + 1) and (x, z + 1) not in blocked:
                    col = ["red", "white", "blue", "brown", "cyan"][int(rng.integers(5))]
                    v.set(x, yb, z, f"{col}_bed[facing=north,occupied=false,part=head]")
                    v.set(x, yb, z + 1, f"{col}_bed[facing=north,occupied=false,part=foot]")
                    break
        items = list(work) + list(rng.choice(home, size=min(4, len(home)), replace=False))
        if chest_pool and k == 0:
            items = ["CHEST"] + items
        items += ["POT"] * pots if k == 0 else []
        for it in items:
            spot = None
            for (x, z) in cells:
                if free(x, yb, z):
                    spot = (x, z); break
            if spot is None:
                break
            x, z = spot
            cells.remove(spot)
            f = face(x, z)
            if it == "CHEST":
                v.set(x, yb, z, f"chest[facing={f},type=single,waterlogged=false]")
                loot.append([x, yb, z, "artifactsmp:" + chest_pool])
            elif it in ("POT", "decorated_pot"):
                v.set(x, yb, z, f"decorated_pot[cracked=false,facing={f},waterlogged=false]")
                loot.append([x, yb, z, POT_LOOT])
            elif it == "cobweb":
                if v.a[x, yb + 3, z] <= AIR:
                    v.set(x, yb + 3, z, "cobweb")
            else:
                v.set(x, yb, z, it % f if "%s" in it else it)
                if it.startswith(f"{wd}_slab") and rng.random() < 0.6:
                    v.set(x, yb + 1, z, "lantern[hanging=false,waterlogged=false]") if False else None
            placed += 1
        # Licht
        for (x, z) in cells[:1]:
            if v.a[x, yb + 3, z] <= AIR and v.a[x, yb + 4, z] > AIR:
                v.set(x, yb + 3, z, "lantern[hanging=true,waterlogged=false]")
    return loot


def stall(v, x0, z0, G, color, wood, rng, loot=None, pots=1, face="south"):
    """Marktstand 3x3: Pfosten, gestreifte Markise mit Volant, Theke mit Ware, Kisten/Faesser, Laterne, Banner."""
    front = z0 + 2 if face != "north" else z0
    back = z0 if face != "north" else z0 + 2
    out = 1 if face != "north" else -1           # Richtung zur Kundschaft
    for (px, pz) in ((x0, z0), (x0 + 2, z0), (x0, z0 + 2), (x0 + 2, z0 + 2)):
        v.box(px, G, pz, px, G + 2, pz, f"{wood}_fence")
    # Markise: Laengsstreifen, vorne ein herabhaengender Volant
    for x in range(x0 - 1, x0 + 4):
        stripe = f"{color}_wool" if (x - x0) % 2 == 0 else "white_wool"
        for z in range(z0 - 1, z0 + 4):
            v.set(x, G + 3, z, stripe)
        v.set(x, G + 2, front + out, stripe)
    # Theke vorne mit Auslage
    v.set(x0 + 1, G, front, f"{wood}_slab[type=top,waterlogged=false]")
    show = ["potted_red_tulip", "potted_cornflower", "potted_azure_bluet", "candle[candles=3,lit=true,waterlogged=false]",
            "cake[bites=0]", "potted_fern", "sea_pickle[pickles=3,waterlogged=false]"]
    v.set(x0 + 1, G + 1, front, show[int(rng.integers(len(show)))])
    # Ware an den Seiten (gestapelt) und hinten
    goods = ["barrel[facing=up,open=true]", "hay_block[axis=y]", "melon", "pumpkin", "composter[level=8]", "barrel[facing=up,open=false]"]
    tops = ["carved_pumpkin[facing=%s]" % ("south" if out > 0 else "north"), "hay_block[axis=x]", "potted_oxeye_daisy", "lantern[hanging=false,waterlogged=false]"]
    for x in (x0, x0 + 2):
        v.set(x, G, z0 + 1, goods[int(rng.integers(len(goods)))])
        if rng.random() < 0.55:
            v.set(x, G + 1, z0 + 1, tops[int(rng.integers(len(tops)))])
    v.set(x0 + 1, G, back, f"barrel[facing={'south' if out > 0 else 'north'},open=false]")
    v.set(x0 + 1, G + 1, back, ["decorated_pot[cracked=false,facing=south,waterlogged=false]", "potted_red_mushroom", "flower_pot", "candle[candles=2,lit=true,waterlogged=false]"][int(rng.integers(4))])
    v.set(x0 + 1, G + 2, z0 + 1, "lantern[hanging=true,waterlogged=false]")
    if loot is not None and pots:
        v.set(x0 + 1, G, z0 + 1, f"decorated_pot[cracked=false,facing={face},waterlogged=false]")
        loot.append([x0 + 1, G, z0 + 1, POT_LOOT])
    else:
        v.set(x0 + 1, G, z0 + 1, f"{color}_carpet")
    # davor/daneben: Kisten, Heuballen, ein Banner - wirkt belebt
    for x in (x0 - 1, x0 + 3):
        if rng.random() < 0.45 and v.a[x, G, back] <= AIR and v.a[x, G - 1, back] > AIR:
            v.set(x, G, back, ["hay_block[axis=y]", "barrel[facing=up,open=false]", "composter[level=4]"][int(rng.integers(3))])
    if rng.random() < 0.5:
        bx = x0 - 1 if rng.random() < 0.5 else x0 + 3
        if v.a[bx, G, front] <= AIR and v.a[bx, G + 1, front] <= AIR and v.a[bx, G - 1, front] > AIR:
            v.set(bx, G, front, f"{color}_banner[rotation={0 if out > 0 else 8}]")


def olive(v, x, z, G, rng, leaves="azalea_leaves", log="oak_log"):
    h = int(rng.integers(3, 5))
    v.box(x, G, z, x, G + h - 1, z, f"{log}[axis=y]")
    # Krone leicht versetzt, aber der Ast haengt immer mit einer ganzen Seite am Stamm (nie nur ueber Eck)
    bx, bz = x, z
    k = int(rng.integers(0, 5))
    if k < 4:
        dx, dz = ((1, 0), (-1, 0), (0, 1), (0, -1))[k]
        v.set(x + dx, G + h - 1, z + dz, f"{log}[axis={'x' if dx else 'z'}]")
        bx, bz = x + dx, z + dz
    v.set(bx, G + h, bz, f"{log}[axis=y]")
    lv = f"{leaves}[distance=1,persistent=true,waterlogged=false]"
    for dx in range(-2, 3):
        for dz in range(-2, 3):
            for dy in range(0, 3):
                if abs(dx) + abs(dz) + dy <= 3 and rng.random() < 0.85:
                    xx, yy, zz = bx + dx, G + h - 1 + dy, bz + dz
                    if v.a[xx, yy, zz] <= AIR:
                        v.set(xx, yy, zz, lv)


def palm(v, x, z, G, rng):
    h = int(rng.integers(6, 9))
    lean = (rng.random() - 0.5) * 0.4
    px = int(round(x))
    for i in range(h):
        nx = int(round(x + lean * i))
        if nx != px:                                 # Versatz: Block darunter auch setzen, damit der Stamm durchgehend ist
            v.set(nx, G + i - 1, z, "stripped_jungle_log[axis=y]")
        v.set(nx, G + i, z, "stripped_jungle_log[axis=y]")
        px = nx
    tx, ty = px, G + h
    lv = "jungle_leaves[distance=1,persistent=true,waterlogged=false]"
    v.set(tx, ty, z, lv)
    for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        for s in range(1, 4):
            v.set(tx + dx * s, ty - (1 if s == 3 else 0), z + dz * s, lv)
    for (dx, dz) in ((1, 1), (-1, 1), (1, -1), (-1, -1)):
        v.set(tx + dx, ty, z + dz, lv)


def fountain(v, cx, cz, G, rim="smooth_quartz", center="quartz_pillar[axis=y]"):
    v.box(cx - 3, G - 2, cz - 3, cx + 3, G - 2, cz + 3, rim)
    v.box(cx - 3, G - 1, cz - 3, cx + 3, G, cz + 3, rim)
    v.box(cx - 2, G - 1, cz - 2, cx + 2, G, cz + 2, "water[level=0]")
    v.box(cx, G - 1, cz, cx, G + 3, cz, center)
    v.set(cx, G + 4, cz, "chiseled_quartz_block" if "quartz" in center else "chiseled_sandstone")
    for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        v.set(cx + dx, G + 3, cz + dz, stair(rim if "quartz" not in rim else "quartz", {(1, 0): "west", (-1, 0): "east", (0, 1): "north", (0, -1): "south"}[(dx, dz)], "top"))


def well(v, cx, cz, G, block="cut_sandstone", depth=7):
    depth = max(2, min(depth, G - 1))           # nie unter die Unterkante des Bauplans (sonst fehlt das Wasser)
    v.box(cx - 2, G - depth - 1, cz - 2, cx + 2, G, cz + 2, block)
    v.box(cx - 1, G - depth, cz - 1, cx + 1, G, cz + 1, "air")
    v.box(cx - 1, G - depth, cz - 1, cx + 1, G - 1, cz + 1, "water[level=0]")
    for (px, pz) in ((cx - 2, cz - 2), (cx + 2, cz - 2), (cx - 2, cz + 2), (cx + 2, cz + 2)):
        v.box(px, G + 1, pz, px, G + 3, pz, "jungle_fence" if "sand" in block else "spruce_fence")
    v.box(cx - 2, G + 4, cz - 2, cx + 2, G + 4, cz + 2, slab("smooth_sandstone" if "sand" in block else "spruce", "bottom"))
    v.set(cx, G + 3, cz, "iron_chain[axis=y,waterlogged=false]")
    v.set(cx, G + 2, cz, "lantern[hanging=true,waterlogged=false]")


def town_wall(v, pts, G, h, spec, rng, gaps=(), crenel="cut_red_sandstone"):
    """Mauer entlang Polygon pts (Liste (x,z)), mit Toren (gaps: Liste (x,z,r)) und verfallenen Abschnitten."""
    for (a, b) in zip(pts, pts[1:]):
        n = int(max(abs(b[0] - a[0]), abs(b[1] - a[1])))
        for i in range(n + 1):
            x = int(round(a[0] + (b[0] - a[0]) * i / max(1, n)))
            z = int(round(a[1] + (b[1] - a[1]) * i / max(1, n)))
            if any(abs(x - gx) <= gr and abs(z - gz) <= gr for (gx, gz, gr) in gaps):
                continue
            decay = 0.5 + 0.5 * math.sin(x * 0.21 + z * 0.17)
            hh = int(round(h * (0.35 + 0.65 * decay))) if rng.random() > 0.08 else 0
            if hh <= 0:
                continue
            v.box(x, G, z, x, G + hh - 1, z, spec)
            if hh >= h - 1 and (x + z) % 2 == 0:
                v.set(x, G + hh, z, crenel)
