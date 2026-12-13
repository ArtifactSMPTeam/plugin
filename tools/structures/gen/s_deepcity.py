"""Die Verschlungene Stadt (Shadow Blade): eine riesige, erweiterte Uralte Stadt tief unter der Erde (170x170, 48 hoch).
Vier eingestuerzte Tuerme ragen an der Oberflaeche aus dem Boden; ihre Wendeltreppen fuehren hinab in die Stadt.
Ueber dem Platz vor dem grossen Portal ist die Hoehlendecke eingebrochen: ein Lichtschacht bis zum Himmel faellt
genau auf den Goldblock."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab, underpin

CITY_Y = -58           # Welt-y der untersten Schicht
H_CITY = 48
STEP = 2 * math.pi / 16  # Wendeltreppe: Winkel pro Hoehenblock (absolut, damit Stadt + Schacht zusammenpassen)
TOWER_R = 6

META = dict(id="shadow_blade", name="Verschlungene Stadt", anchor="absolute", y=CITY_Y, blend=0,
            biomes=["dark_forest", "old_growth_spruce_taiga", "old_growth_pine_taiga", "taiga", "forest", "plains",
                    "birch_forest", "meadow", "savanna", "snowy_plains", "swamp", "flower_forest"],
            weapon="Shadow Blade", min_biome_score=0.5)

DEEP = [("deepslate_bricks", 5), ("cracked_deepslate_bricks", 2), ("deepslate_tiles", 2), ("cracked_deepslate_tiles", 1), ("polished_deepslate", 1)]


def spiral(v, cx, cz, r, l0, l1, y_abs0):
    """Wendeltreppe in einem Turm: Stufen haengen nur von der absoluten Hoehe ab."""
    for l in range(l0, l1):
        y = y_abs0 + l
        a = y * STEP
        for rr in (r - 2.0, r - 1.2):
            for da in (0, STEP * 0.5):
                v.set(cx + math.cos(a + da) * rr, l, cz + math.sin(a + da) * rr, "polished_deepslate")


def tower(v, cx, cz, l0, l1, r=TOWER_R):
    v.fill(v.cyl(cx, cz, r, l0, l1), DEEP)
    v.fill(v.cyl(cx, cz, r - 1.3, l0 + 1, l1), "air")
    spiral(v, cx, cz, r, l0 + 1, l1 + 1, CITY_Y)
    for l in range(l0 + 6, l1 - 2, 7):
        for k in range(4):
            a = k * math.pi / 2 + 0.4
            for dl in range(3):
                v.set(cx + math.cos(a) * (r - 0.4), l + dl, cz + math.sin(a) * (r - 0.4), "air")
                v.set(cx + math.cos(a) * (r - 1.0), l + dl, cz + math.sin(a) * (r - 1.0), "air")
        v.set(cx, l + 3, cz, "soul_lantern[hanging=true,waterlogged=false]") if False else None


def house(v, x0, z0, w, d, l0, rng, ruined=False):
    hgt = int(rng.integers(6, 10))
    v.box(x0, l0, z0, x0 + w - 1, l0 + hgt, z0 + d - 1, DEEP)
    v.box(x0 + 1, l0 + 1, z0 + 1, x0 + w - 2, l0 + hgt - 1, z0 + d - 2, "air")
    v.box(x0 + 1, l0, z0 + 1, x0 + w - 2, l0, z0 + d - 2, "dark_oak_planks")
    v.box(x0 + 1, l0 + 1, z0 + 1, x0 + w - 2, l0 + 1, z0 + d - 2, "gray_carpet")
    # Gewoelbedach
    for i in range(3):
        v.box(x0 + i, l0 + hgt + 1 + i, z0, x0 + w - 1 - i, l0 + hgt + 1 + i, z0 + d - 1, "deepslate_tiles" if i < 2 else "deepslate_tile_slab[type=bottom,waterlogged=false]")
    # Tuer + Fenster
    mx = x0 + w // 2
    v.box(mx - 1, l0 + 1, z0, mx + 1, l0 + 4, z0, "air")
    v.box(mx - 1, l0 + 1, z0 + d - 1, mx + 1, l0 + 4, z0 + d - 1, "air")
    for z in range(z0 + 2, z0 + d - 2, 3):
        v.box(x0, l0 + 3, z, x0, l0 + 4, z, "air"); v.box(x0 + w - 1, l0 + 3, z, x0 + w - 1, l0 + 4, z, "air")
    v.set(mx, l0 + hgt - 1, z0 + d // 2, "soul_lantern[hanging=true,waterlogged=false]")
    v.set(x0 + 1, l0 + 2, z0 + 1, "candle[candles=4,lit=true,waterlogged=false]")
    v.set(x0 + w - 2, l0 + 1, z0 + d - 2, "barrel[facing=up,open=false]")
    want_chest = rng.random() < 0.55      # Beutetruhe an der Rueckwand (nach dem Verfall setzen)
    v.set(x0 + w - 2, l0 + 2, z0 + d - 2, "candle[candles=2,lit=true,waterlogged=false]")
    if ruined:
        v.ruin(x0 + w / 2, l0 + hgt, z0 + d / 2, max(w, d) * 0.45, seed=int(x0 * 7 + z0), rubble=0.3, floor_y=l0)
    if want_chest and v.is_solid(x0 + 1, l0, z0 + d - 2):
        v.set(x0 + 1, l0 + 1, z0 + d - 2, "chest[facing=east,type=single,waterlogged=false]")


def build():
    W = L = 170; H = H_CITY
    v = Vol(W, H, L, seed=41)
    C = W // 2
    rng = np.random.default_rng(9)
    F = 6       # Boden-Schicht (Welt-y -52)
    xs = np.arange(W)[:, None]; zs = np.arange(L)[None, :]
    d = np.sqrt((xs - C) ** 2 + (zs - C) ** 2)
    n1 = v.noise2(18, 1, 3)
    R = 82
    ceil = F + (H - 4 - F) * np.sqrt(np.clip(1 - (d / R) ** 2.6, 0, 1)) + (n1 - 0.5) * 6
    cave = (d < R - 2) & (ceil > F + 4)
    ceil_i = np.clip(np.round(ceil), F, H - 3).astype(int)
    # Huelle (dicht, damit kein Wasser/Lava aus Hoehlen hineinlaeuft) + Hohlraum
    shell = (d < R + 4)
    v.fill(np.broadcast_to(shell[:, None, :], v.a.shape) & (v.Y <= np.where(cave, ceil_i + 3, H - 1)[:, None, :]), [("deepslate", 6), ("tuff", 1), ("cobbled_deepslate", 1)])
    v.fill(np.broadcast_to(cave[:, None, :], v.a.shape) & (v.Y > F) & (v.Y <= ceil_i[:, None, :]), "air")
    # Boden
    v.fill(np.broadcast_to(cave[:, None, :], v.a.shape) & (v.Y == F), [("deepslate_tiles", 4), ("cobbled_deepslate", 2), ("deepslate", 2)])
    # Strassen (Kreuz + Ring)
    for (x0, z0, x1, z1) in ((C - 3, 6, C + 3, L - 6), (6, C - 3, W - 6, C + 3)):
        v.fill(v.rect(x0, z0, x1, z1) & (v.Y == F) & np.broadcast_to(cave[:, None, :], v.a.shape), [("polished_deepslate", 3), ("deepslate_bricks", 1)])
    v.fill(v.cyl(C, C, 48, F, F, r_in=44) & np.broadcast_to(cave[:, None, :], v.a.shape), [("polished_deepslate", 3), ("deepslate_tiles", 1)])

    # ------------------------------------------------------------------ Grosses Portal (Norden): Waechterkopf-Silhouette, Seelenfeuer, Waechter-Statuen
    PZ = C - 18
    P = F + 3                                   # Oberkante der Portal-Plattform
    # Plattform mit umlaufenden Stufen
    for i in range(3):
        v.box(C - 26 + i, F + 1 + i, PZ - 9 + i, C + 26 - i, F + 1 + i, PZ + 9 - i, "polished_deepslate" if i == 2 else "deepslate_tiles")
        v.box(C - 26 + i, F + 1 + i, PZ + 9 - i, C + 26 - i, F + 1 + i, PZ + 9 - i, stair("deepslate_tile", "north"))
    v.box(C - 24, P, PZ - 7, C + 24, P, PZ + 7, [("polished_deepslate", 3), ("deepslate_tiles", 2), ("sculk", 1)])
    # breite Freitreppe nach Sueden
    for i in range(4):
        v.box(C - 9, F + 1 + i, PZ + 13 - i, C + 9, F + 1 + i, PZ + 13 - i, stair("deepslate_brick", "north"))
        v.box(C - 9, F + 1, PZ + 13 - i, C + 9, F + i, PZ + 13 - i, "deepslate_bricks")
    # Seelenfeuer-Becken links und rechts der Treppe
    for sx in (-14, 14):
        v.box(C + sx - 2, F + 1, PZ + 11, C + sx + 2, F + 2, PZ + 15, "polished_deepslate")
        v.box(C + sx - 1, F + 2, PZ + 12, C + sx + 1, F + 2, PZ + 14, "soul_soil")
        v.box(C + sx - 1, F + 3, PZ + 12, C + sx + 1, F + 3, PZ + 14, "soul_fire")
    # Portal: Silhouette eines Waechterkopfes (wie in der echten Uralten Stadt, aber groesser)
    def inside(x, y):
        ax = abs(x)
        return (ax <= 10 and 0 <= y <= 15) or (ax <= 7 and y <= 21) or (10 <= ax <= 14 and 13 <= y <= 18 - (ax - 10) // 2) or (ax <= 4 and y <= 23)
    for x in range(-18, 19):
        for y in range(0, 28):
            if inside(x, y):
                continue
            near = min((abs(dx) + abs(dy) for dx in range(-3, 4) for dy in range(-3, 4) if inside(x + dx, y + dy)), default=99)
            if near <= 1:
                for z in range(PZ - 1, PZ + 2):
                    v.set(C + x, P + 1 + y, z, "reinforced_deepslate")
            elif near <= 3:
                for z in range(PZ - 2, PZ + 3):
                    v.set(C + x, P + 1 + y, z, "deepslate_tiles" if (x + y) % 5 else "chiseled_deepslate")
            elif near <= 4 and y <= 20:
                v.set(C + x, P + 1 + y, PZ, "polished_deepslate")
    for x in range(-18, 19):
        for y in range(0, 28):
            if inside(x, y):
                for z in range(PZ - 2, PZ + 3):
                    v.set(C + x, P + 1 + y, z, "air")
    # Seelenfeuer-Vorhang am Boden des Portals + Laternen im Bogen
    for x in range(-10, 11):
        v.set(C + x, P, PZ, "soul_soil"); v.set(C + x, P + 1, PZ, "soul_fire")
        v.set(C + x, P, PZ - 1, "soul_soil"); v.set(C + x, P + 1, PZ - 1, "soul_fire")
    for x in range(-6, 7, 3):
        v.set(C + x, P + 22, PZ, "soul_lantern[hanging=true,waterlogged=false]")
    for x in (-9, 9):
        v.set(C + x, P + 15, PZ, "soul_lantern[hanging=true,waterlogged=false]")
    # Wand hinter dem Portal (dunkel, mit Sculk) - das Portal fuehrt "ins Nichts"
    v.box(C - 15, P, PZ - 7, C + 15, P + 26, PZ - 5, [("black_concrete", 3), ("sculk", 2), ("deepslate", 1)])
    # leuchtender Riss im Nichts hinter dem Portal
    for y in range(0, 23):
        off = int(round(math.sin(y * 0.9) * 1.6 + math.sin(y * 0.37) * 1.2))
        v.set(C + off, P + 1 + y, PZ - 5, "sea_lantern")
        v.set(C + off, P + 1 + y, PZ - 4, "light_blue_stained_glass")
        for side in (-1, 1):
            if y % 3 != 1:
                v.set(C + off + side, P + 1 + y, PZ - 5, "cyan_stained_glass")
    for k in range(10):
        a = rng.random() * 2 * math.pi; rr = 3 + rng.random() * 7
        v.set(C + math.cos(a) * rr, P + 9 + math.sin(a) * rr, PZ - 5, "sculk_catalyst")
    # Waechter-Statuen links und rechts (ca. 20 Bloecke hoch), leuchtender Brustkorb
    def warden(cx, cz):
        y0 = P + 1
        for lx in (-2, 2):                                                   # Beine
            v.box(cx + lx - 1, y0, cz - 1, cx + lx + 1, y0 + 5, cz + 1, "deepslate_tiles")
        v.box(cx - 4, y0 + 6, cz - 2, cx + 4, y0 + 13, cz + 2, [("cobbled_deepslate", 2), ("sculk", 2), ("deepslate", 1)])   # Rumpf
        for k, y in enumerate(range(y0 + 8, y0 + 13)):                       # Brustkorb leuchtet
            for x in range(cx - 2, cx + 3):
                v.set(x, y, cz + 2, "sea_lantern" if (x + k) % 2 == 0 else "sculk")
            v.set(cx - 3, y, cz + 2, "sculk"); v.set(cx + 3, y, cz + 2, "sculk")
        v.box(cx - 2, y0 + 8, cz + 1, cx + 2, y0 + 12, cz + 1, "sea_lantern")
        for ax in (-6, 6):                                                   # Arme haengen herab
            v.box(cx + ax - 1, y0 + 4, cz - 1, cx + ax + 1, y0 + 13, cz + 1, [("deepslate_tiles", 2), ("sculk", 1)])
            v.box(cx + ax - 1, y0 + 2, cz, cx + ax + 1, y0 + 3, cz + 1, "polished_deepslate")
        v.box(cx - 4, y0 + 14, cz - 2, cx + 4, y0 + 19, cz + 2, [("deepslate_tiles", 2), ("polished_deepslate", 1)])   # Kopf
        v.box(cx - 3, y0 + 15, cz + 2, cx + 3, y0 + 15, cz + 2, "black_concrete")           # Maul
        for sx2 in (-1, 1):                                                  # "Ohren"/Hoerner, leuchtende Spitzen
            for k in range(5):
                v.set(cx + sx2 * (5 + k), y0 + 18 + k // 2, cz, "deepslate_tiles")
            v.set(cx + sx2 * 10, y0 + 20, cz, "sculk_catalyst")
            v.set(cx + sx2 * 10, y0 + 21, cz, "soul_lantern[hanging=false,waterlogged=false]")
    warden(C - 21, PZ - 1)
    warden(C + 21, PZ - 1)
    # Sculk-Teppich und Kerzen auf der Plattform
    for k in range(40):
        x = C + int(rng.integers(-23, 24)); z = PZ + int(rng.integers(-6, 8))
        if v.a[x, P + 1, z] <= AIR and v.a[x, P, z] > AIR:
            v.set(x, P + 1, z, "candle[candles=%d,lit=true,waterlogged=false]" % int(rng.integers(1, 5)) if k % 3 else "sculk_sensor[sculk_sensor_phase=inactive,power=0,waterlogged=false]")
    PORTAL_CHESTS = [(C - 15, P + 1, PZ + 5, "south"), (C + 15, P + 1, PZ + 5, "south"), (C - 15, P + 1, PZ - 6, "north"), (C + 15, P + 1, PZ - 6, "north")]

    # ------------------------------------------------------------------ Platz mit Goldblock (unter dem Lichtschacht)
    GX, GZ = C, C + 14
    v.fill(v.cyl(GX, GZ, 15, F, F), [("polished_deepslate", 2), ("deepslate_tiles", 2)])
    v.fill(v.cyl(GX, GZ, 12.5, F, F, r_in=11.5), "sculk")
    v.fill(v.cyl(GX, GZ, 8.5, F, F, r_in=7.5), "polished_deepslate")
    v.fill(v.cyl(GX, GZ, 3.4, F + 1, F + 1), "deepslate_tiles")
    v.fill(v.cyl(GX, GZ, 2.3, F + 2, F + 2), "polished_deepslate")
    v.set(GX, F + 2, GZ, "gold_block")
    for k in range(8):
        a = k * math.pi / 4
        x, z = int(round(GX + math.cos(a) * 10)), int(round(GZ + math.sin(a) * 10))
        v.box(x, F + 1, z, x, F + 3, z, "polished_deepslate_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
        v.set(x, F + 4, z, "soul_lantern[hanging=false,waterlogged=false]")
        if k % 2:
            v.set(GX + math.cos(a) * 6, F + 1, GZ + math.sin(a) * 6, "sculk_catalyst")
    # Schacht-Oeffnung: alles ueber dem Platz frei bis zur Oberkante
    SH_R = 11
    v.fill(v.cyl(GX, GZ, SH_R + 2, F + 3, H - 1) & (v.a != v.b("gold_block")), "air")
    rubble_ring = v.cyl(GX, GZ, SH_R + 4, F + 1, F + 2, r_in=SH_R - 1)
    v.scatter(rubble_ring, "cobbled_deepslate", 0.25, seed=3)
    v.scatter(v.cyl(GX, GZ, SH_R + 4, F + 1, F + 3, r_in=SH_R - 2), "moss_block", 0.08, seed=4)

    # ------------------------------------------------------------------ Haeuser
    occupied = np.zeros((W, L), bool)
    occupied[C + 23:C + 38, C - 37:C - 22] = True      # Platz fuer die Eiskammer
    def blocked(x0, z0, w, dd):
        if x0 < 4 or z0 < 4 or x0 + w >= W - 4 or z0 + dd >= L - 4:
            return True
        if occupied[x0 - 2:x0 + w + 2, z0 - 2:z0 + dd + 2].any():
            return True
        if not cave[x0:x0 + w, z0:z0 + dd].all() or (ceil_i[x0:x0 + w, z0:z0 + dd] < F + 16).any():
            return True
        if abs(x0 + w / 2 - C) < 8 + w / 2 or abs(z0 + dd / 2 - C) < 8 + dd / 2:
            return True     # Strassen frei
        if math.hypot(x0 + w / 2 - GX, z0 + dd / 2 - GZ) < 22 or (abs(x0 + w / 2 - C) < 30 + w / 2 and abs(z0 + dd / 2 - PZ) < 17 + dd / 2):
            return True
        rr = math.hypot(x0 + w / 2 - C, z0 + dd / 2 - C)
        if 40 < rr < 52:
            return True
        return False
    placed = 0
    for i in range(900):
        w = int(rng.integers(7, 13)); dd = int(rng.integers(7, 12))
        x0 = int(rng.integers(6, W - 18)); z0 = int(rng.integers(6, L - 18))
        if blocked(x0, z0, w, dd):
            continue
        # Terrasse/Sockel
        lv = F + (2 if math.hypot(x0 - C, z0 - C) > 52 else 0)
        if lv > F:
            v.box(x0 - 1, F + 1, z0 - 1, x0 + w, lv, z0 + dd, DEEP)
        house(v, x0, z0, w, dd, lv, rng, ruined=rng.random() < 0.3)
        occupied[x0:x0 + w, z0:z0 + dd] = True
        placed += 1

    # ------------------------------------------------------------------ Ecktuerme (fuehren zur Oberflaeche)
    TOWERS = [(C - 54, C - 54), (C + 54, C - 54), (C - 54, C + 54), (C + 54, C + 54)]
    for (tx, tz) in TOWERS:
        v.fill(v.cyl(tx, tz, TOWER_R + 3, F + 1, H - 1) & (v.a == AIR), "air")
        tower(v, tx, tz, F, H - 1)
        v.box(tx - 1, F + 1, tz - TOWER_R, tx + 1, F + 4, tz + TOWER_R, "air")   # Durchgang
        v.fill(v.cyl(tx, tz, TOWER_R - 1.3, F + 1, F + 1), "air")
        spiral(v, tx, tz, TOWER_R, F + 1, H, CITY_Y)
        # Steg vom Turm zur Ringstrasse
    # Erhoehter Wehrgang auf Saeulen zwischen den Tuermen
    WL = F + 14
    for (a, b) in ((0, 1), (1, 3), (3, 2), (2, 0)):
        (x0, z0), (x1, z1) = TOWERS[a], TOWERS[b]
        n = int(max(abs(x1 - x0), abs(z1 - z0)))
        for i in range(n + 1):
            x = x0 + (x1 - x0) * i // n; z = z0 + (z1 - z0) * i // n
            if math.hypot(x - x0, z - z0) < TOWER_R or math.hypot(x - x1, z - z1) < TOWER_R:
                continue
            for w in (-1, 0, 1):
                xx = x + (w if x0 == x1 else 0); zz = z + (w if z0 == z1 else 0)
                if 0 <= xx < W and 0 <= zz < L and cave[xx, zz] and ceil_i[xx, zz] > WL + 3:
                    v.set(xx, WL, zz, "deepslate_tiles")
                    v.box(xx, WL + 1, zz, xx, WL + 3, zz, "air")
                    if w != 0:
                        v.set(xx, WL + 1, zz, "deepslate_tile_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]") if i % 2 == 0 else None
            if i % 9 == 0 and cave[x, z]:
                v.box(x, F + 1, z, x, WL - 1, z, "polished_deepslate")
                v.set(x, WL - 1, z + (1 if x0 == x1 else 0), "soul_lantern[hanging=true,waterlogged=false]") if False else None
        for (tx, tz) in (TOWERS[a], TOWERS[b]):
            for k in range(4):
                v.box(tx - 1, WL + 1, tz - 1, tx + 1, WL + 3, tz + 1, "air") if False else None
    for (tx, tz) in TOWERS:   # Tueren auf Wehrgang-Hoehe
        v.box(tx - TOWER_R, WL + 1, tz - 1, tx + TOWER_R, WL + 3, tz + 1, "air")
        v.box(tx - 1, WL + 1, tz - TOWER_R, tx + 1, WL + 3, tz + TOWER_R, "air")
        v.fill(v.cyl(tx, tz, TOWER_R - 1.3, WL + 1, WL + 3), "air")
        spiral(v, tx, tz, TOWER_R, WL, WL + 4, CITY_Y)

    # ------------------------------------------------------------------ Sculk, Licht, Atmosphaere
    floor_mask = np.broadcast_to(cave[:, None, :], v.a.shape) & (v.Y == F) & (v.noise3(7, 12) > 0.6)
    v.fill(floor_mask & (v.a > AIR), "sculk", only="solid")
    walls = (v.a > AIR) & (v.noise3(5, 13) > 0.72) & np.isin(v.a, [v.b(b[0]) for b in DEEP])
    v.a[walls] = v.b("sculk")
    v.scatter(np.broadcast_to(cave[:, None, :], v.a.shape) & (v.Y == F + 1), "sculk_sensor[sculk_sensor_phase=inactive,power=0,waterlogged=false]", 0.0016, seed=5)
    v.scatter(np.broadcast_to(cave[:, None, :], v.a.shape) & (v.Y == F + 1), "sculk_shrieker[can_summon=true,shrieking=false,waterlogged=false]", 0.0006, seed=6)
    v.scatter(np.broadcast_to(cave[:, None, :], v.a.shape) & (v.Y == F + 1), "soul_campfire[lit=true,signal_fire=false,waterlogged=false,facing=north]", 0.0012, seed=7)
    v.scatter(np.broadcast_to(cave[:, None, :], v.a.shape) & (v.Y == F + 1), "candle[candles=3,lit=true,waterlogged=false]", 0.003, seed=8)
    # Laternen an Strassen
    for i in range(8, L - 8, 8):
        for (x, z) in ((C - 4, i), (C + 4, i), (i, C - 4), (i, C + 4)):
            if 0 <= x < W and 0 <= z < L and cave[x, z] and v.a[x, F + 1, z] <= AIR:
                v.box(x, F + 1, z, x, F + 2, z, "polished_deepslate_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
                v.set(x, F + 3, z, "soul_lantern[hanging=false,waterlogged=false]")
    # Tropfstein-/Basaltsaeulen in der Hoehle
    for k in range(20):
        x, z = int(rng.integers(10, W - 10)), int(rng.integers(10, L - 10))
        if cave[x, z] and not occupied[max(0, x - 3):x + 3, max(0, z - 3):z + 3].any() and math.hypot(x - GX, z - GZ) > 20 and abs(x - C) > 6 and abs(z - C) > 6:
            v.fill(v.cyl(x, z, 1.6, F + 1, ceil_i[x, z]), [("deepslate", 3), ("cobbled_deepslate", 1), ("tuff", 1)])

    # ------------------------------------------------------------------ Beutetruhen an besonderen Orten
    for (x, y, z, f) in PORTAL_CHESTS:
        v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
    for (tx, tz) in TOWERS:            # in jedem Turm auf Wehrgang-Hoehe
        v.set(tx + 2, WL + 1, tz + 2, "chest[facing=west,type=single,waterlogged=false]")
    # Eiskammer (wie das "ice box" der echten Uralten Stadt): Packeis, Schnee, Kuehltruhe
    IX, IZ = C + 30, C - 30
    v.box(IX - 5, F, IZ - 5, IX + 5, F + 7, IZ + 5, DEEP)
    v.box(IX - 4, F + 1, IZ - 4, IX + 4, F + 6, IZ + 4, "air")
    v.box(IX - 4, F, IZ - 4, IX + 4, F, IZ + 4, "packed_ice")
    v.box(IX - 4, F + 1, IZ - 4, IX - 4, F + 3, IZ + 4, "packed_ice")
    v.box(IX - 4, F + 1, IZ + 4, IX + 4, F + 3, IZ + 4, "packed_ice")
    for (x, z) in ((IX - 2, IZ + 2), (IX + 2, IZ - 1), (IX, IZ + 3), (IX - 3, IZ - 2)):
        v.set(x, F + 1, z, "snow[layers=2]")
    v.set(IX - 3, F + 1, IZ + 3, "blue_ice"); v.set(IX + 3, F + 1, IZ + 3, "blue_ice")
    v.set(IX, F + 1, IZ + 3, "chest[facing=north,type=single,waterlogged=false]")
    ICEBOX = (IX, F + 1, IZ + 3)
    v.box(IX - 1, F + 1, IZ - 5, IX + 1, F + 4, IZ - 5, "air")
    v.set(IX, F + 5, IZ, "soul_lantern[hanging=true,waterlogged=false]")

    # ------------------------------------------------------------------ Turmspitze fuer die Oberflaeche (eigenes Teil)
    TW = 2 * (TOWER_R + 9) + 1; TH = 30; TG = 4
    t = Vol(TW, TH, TW, seed=42)
    tc = TW // 2
    t.fill(t.cyl(tc, tc, TOWER_R, 0, TH - 1), DEEP)
    t.fill(t.cyl(tc, tc, TOWER_R - 1.3, 0, TH - 1), "air")
    spiral(t, tc, tc, TOWER_R, 0, TH, 0)   # absolute Hoehe wird beim Platzieren gesetzt -> Java legt Stufen selbst
    t.a[t.a == t.b("polished_deepslate")] = AIR
    rr = np.random.default_rng(4)
    for ang in range(0, 360, 2):
        a = math.radians(ang)
        cut = int(TG + 5 + 13 * (0.5 + 0.5 * math.sin(a * 1.5 + 0.7)) + rr.integers(0, 3))
        for r2 in np.arange(TOWER_R - 1.6, TOWER_R + 0.6, 0.5):
            t.box(int(round(tc + math.cos(a) * r2)), cut, int(round(tc + math.sin(a) * r2)), int(round(tc + math.cos(a) * r2)), TH - 1, int(round(tc + math.sin(a) * r2)), "air")
    # Truemmer und Sculk am Fuss
    t.fill(t.cyl(tc, tc, TOWER_R + 8, TG - 1, TG - 1, r_in=TOWER_R + 0.5) & (t.noise3(3, 2) > 0.55), [("cobbled_deepslate", 2), ("sculk", 2), ("deepslate", 1), ("moss_block", 1)])
    for k in range(10):
        a = rr.random() * 2 * math.pi; d2 = TOWER_R + 2 + rr.random() * 6
        x, z = tc + math.cos(a) * d2, tc + math.sin(a) * d2
        for hh in range(int(rr.integers(1, 3))):
            t.set(x, TG + hh, z, ["cobbled_deepslate", "deepslate_bricks", "cracked_deepslate_bricks"][int(rr.integers(3))])
    t.set(tc + TOWER_R - 2, TG + 3, tc, "soul_lantern[hanging=false,waterlogged=false]") if False else None
    v_pieces = []
    for i, (tx, tz) in enumerate(TOWERS):
        v_pieces.append(dict(dx=tx - tc, dz=tz - tc, anchor="surface", ground=TG, blend=0,
                             shaft=dict(x=tc, z=tc, r=TOWER_R, to_y=CITY_Y + H - 1, step=STEP)))
    v.allow.add("chest")
    loot = []
    for i, p in enumerate(v.pal):
        if p.startswith("minecraft:chest["):
            for (x, y, z) in np.argwhere(v.a == i):
                tbl = "minecraft:chests/ancient_city_ice_box" if (x, y, z) == ICEBOX else "minecraft:chests/ancient_city"
                loot.append([int(x), int(y), int(z), tbl])
    meta = dict(META, gold=(GX, F + 2, GZ), loot=loot, sinkhole=dict(x=GX, z=GZ, r=SH_R, from_y=CITY_Y + H - 1),
                extra_pieces=[("shadow_blade_tower", t, p) for p in v_pieces])
    return v, meta
