"""Gewitterkammer (Donnerhammer), Neubau: achteckige Pruefungskammer aus Tuff und Kupfer (50x50).
Erhoehter Sockel mit Freitreppen, Aussenmauer mit Strebepfeilern und Spitzbogenfenstern, ueberdachter Umgang
mit Arkaden, vier Spulentuerme mit Kupferringen, die mit Blitzableiter-Kabeln verbunden sind, und in der Mitte
eine offene Arena mit sechs Tesla-Saeulen. Der Goldblock liegt auf dem Kupferpodest unter freiem Himmel.
Kupfer altert von unten (oxidiert, gruen) nach oben (frisch, orange)."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab

META = dict(id="thunder_hammer", name="Gewitterkammer", anchor="surface", ground=4, blend=10,
            biomes=["plains", "sunflower_plains", "meadow", "savanna", "windswept_hills", "forest", "taiga", "snowy_plains"],
            weapon="Donnerhammer")

TUFF = [("tuff_bricks", 7), ("polished_tuff", 2), ("tuff", 1)]
CU_AGE = ["waxed_oxidized", "waxed_weathered", "waxed_exposed", "waxed"]
BULB = "waxed_copper_bulb[lit=true,powered=false]"
ROD = "lightning_rod[facing=up,powered=false,waterlogged=false]"


def cu(kind, y, y0=4, y1=36):
    """Kupferblock mit Alterung nach Hoehe. kind: 'cut_copper' | 'copper_grate' | 'copper_block' ..."""
    t = min(3, max(0, int((y - y0) / max(1, (y1 - y0)) * 4)))
    pre = CU_AGE[t]
    if kind == "copper_block":
        return {"waxed_oxidized": "waxed_oxidized_copper", "waxed_weathered": "waxed_weathered_copper",
                "waxed_exposed": "waxed_exposed_copper", "waxed": "waxed_copper_block"}[pre]
    return pre + "_" + kind


def rod_line(v, p0, p1):
    """Kabel aus liegenden Blitzableitern zwischen zwei Punkten (leicht durchhaengend)."""
    p0, p1 = np.array(p0, float), np.array(p1, float)
    n = int(np.linalg.norm(p1 - p0) * 1.5) + 1
    d = p1 - p0
    face = ("east" if abs(d[0]) >= abs(d[2]) else "south")
    for t in np.linspace(0, 1, n):
        p = p0 + d * t
        p[1] -= math.sin(math.pi * t) * 2.2
        x, y, z = (int(round(c)) for c in p)
        if v.a[x, y, z] <= AIR:
            v.set(x, y, z, f"lightning_rod[facing={face},powered=false,waterlogged=false]")


def build():
    W = L = 50; H = 50; g = 4
    v = Vol(W, H, L, seed=62)
    C = 24.5
    rng = np.random.default_rng(6)
    X = v.X - C; Z = v.Z - C
    OCT = np.maximum(np.maximum(np.abs(X), np.abs(Z)), (np.abs(X) + np.abs(Z)) * 0.7071)
    R2 = np.sqrt(X ** 2 + Z ** 2)
    F = g + 2                       # Laufebene oben auf dem Sockel

    # ------------------------------------------------------------------ Sockel + Freitreppen
    v.fill((OCT <= 24) & (v.Y < g), [("tuff", 3), ("cobbled_deepslate", 1)])
    v.fill((OCT <= 23.6) & (v.Y >= g - 1) & (v.Y < F), TUFF)
    v.fill((OCT <= 23.6) & (OCT > 22.6) & (v.Y == F - 1), "chiseled_tuff")
    for (dx, dz, f) in ((0, 1, "north"), (0, -1, "south"), (1, 0, "west"), (-1, 0, "east")):
        for i in range(3):
            for w in range(-4, 5):
                x = int(C + 0.5 + dx * (21 + i) + (w if dz else 0) - (0.5 if dx < 0 else 0)); z = int(C + 0.5 + dz * (21 + i) + (w if dx else 0) - (0.5 if dz < 0 else 0))
                v.set(x, F - 1 - i, z, stair("polished_tuff", f))
                v.box(x, g - 1, z, x, F - 2 - i, z, "tuff_bricks")
                for k in range(F - i, F + 4):
                    if v.a[x, k, z] > AIR:
                        v.a[x, k, z] = AIR
    # Bodenmuster oben
    floor = (OCT <= 22.6) & (v.Y == F - 1)
    v.fill(floor, "polished_tuff")
    v.fill(floor & ((np.abs(X) + np.abs(Z)).astype(int) % 6 == 0), "chiseled_tuff_bricks")

    # ------------------------------------------------------------------ Aussenmauer (Achteck) mit Strebepfeilern
    WALL_T = F + 11
    wall = (OCT <= 21) & (OCT > 19.2) & (v.Y >= F) & (v.Y <= WALL_T)
    v.fill(wall, TUFF)
    # Kupferbaender
    for yy in (F + 4, F + 10):
        v.fill((OCT <= 21.4) & (OCT > 19.2) & (v.Y == yy), cu("cut_copper", yy))
    # Zinnen
    cren = (OCT <= 21.4) & (OCT > 20.2) & (v.Y == WALL_T + 1) & (((v.X + v.Z) % 3) != 0)
    v.fill(cren, "tuff_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    # Strebepfeiler an Ecken und Seitenmitten (aussen)
    for k in range(16):
        a = 2 * math.pi * k / 16 + math.pi / 16 * 0
        ang = math.pi / 8 * k
        ex, ez = math.cos(ang), math.sin(ang)
        # Punkt auf dem Achteck
        s = 21 / max(abs(ex), abs(ez), (abs(ex) + abs(ez)) * 0.7071)
        bx, bz = C + ex * s, C + ez * s
        if k % 2 == 1:
            continue
        for d in range(1, 3):
            hh = WALL_T - 2 - d * 3
            v.box(int(round(bx + ex * d)), F, int(round(bz + ez * d)), int(round(bx + ex * d)), hh, int(round(bz + ez * d)), "tuff_bricks")
            v.set(bx + ex * d, hh + 1, bz + ez * d, "tuff_brick_slab[type=bottom,waterlogged=false]")
    # Spitzbogenfenster mit Kupfergittern (zwischen den Pfeilern)
    for k in range(8):
        ang = math.pi / 8 * (2 * k + 1)
        ex, ez = math.cos(ang), math.sin(ang)
        s = 20.1 / max(abs(ex), abs(ez), (abs(ex) + abs(ez)) * 0.7071)
        for dy in range(2, 8):
            wdt = 1.5 if dy < 6 else (0.8 if dy == 6 else 0.2)
            for o in np.arange(-wdt, wdt + 0.01, 0.5):
                tx, tz = -ez, ex
                for dd in (-1.0, -0.4, 0.4, 1.0):
                    x, z = C + ex * (s + dd) + tx * o, C + ez * (s + dd) + tz * o
                    v.set(x, F + dy, z, "air")
            for o in np.arange(-wdt, wdt + 0.01, 0.5):
                x, z = C + ex * (s + 0.9) + (-ez) * o, C + ez * (s + 0.9) + ex * o
                v.set(x, F + dy, z, cu("copper_grate", F + dy))

    # ------------------------------------------------------------------ Umgang (ueberdacht) mit Arkaden zur Arena
    ROOF = F + 7
    v.fill((OCT <= 19.2) & (OCT > 12.6) & (v.Y == ROOF), "polished_tuff")
    v.fill((OCT <= 19.2) & (OCT > 12.6) & (v.Y == ROOF) & ((np.abs(X) + np.abs(Z)).astype(int) % 5 == 0), cu("copper_grate", ROOF))
    v.fill((OCT <= 13.4) & (OCT > 12.6) & (v.Y == ROOF + 1), "tuff_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    v.fill((OCT <= 13.4) & (OCT > 12.6) & (v.Y == ROOF), "chiseled_tuff_bricks")
    # Arkadenpfeiler + Boegen
    ring = (OCT <= 13.4) & (OCT > 12.6)
    ang = np.arctan2(Z, X)
    seg = ((ang + math.pi) / (2 * math.pi) * 24) % 1.0          # 24 Felder
    pier = ring & ((seg < 0.22) | (seg > 0.78))
    v.fill(pier & (v.Y >= F) & (v.Y < ROOF), "polished_tuff")
    arch = ring & (v.Y >= F + 4) & (v.Y < ROOF) & (np.abs(seg - 0.5) > (0.28 - (v.Y - F - 4) * 0.09))
    v.fill(arch, "tuff_bricks")
    # Gang-Einrichtung: Lampen unter dem Dach, Nischen, Toepfe
    for k in range(16):
        a = 2 * math.pi * (k + 0.5) / 16
        x, z = C + math.cos(a) * 16.5, C + math.sin(a) * 16.5
        v.set(x, ROOF - 1, z, BULB)
    for k in range(12):
        a = 2 * math.pi * (k + 0.25) / 12
        x, z = C + math.cos(a) * 18.3, C + math.sin(a) * 18.3
        if v.a[int(x), F, int(z)] <= AIR:
            v.set(x, F, z, "decorated_pot[cracked=false,facing=north,waterlogged=false]" if k % 3 else "waxed_copper_grate")
    # Treppe vom Umgang aufs Dach (Nordwest)
    for i in range(7):
        a = math.radians(200 + i * 5.5)
        x, z = C + math.cos(a) * 17.5, C + math.sin(a) * 17.5
        v.set(x, F + i, z, "polished_tuff")
        v.set(C + math.cos(a) * 16.6, F + i, C + math.sin(a) * 16.6, "polished_tuff")
        for k in range(1, 4):
            v.set(x, F + i + k, z, "air"); v.set(C + math.cos(a) * 16.6, F + i + k, C + math.sin(a) * 16.6, "air")

    # ------------------------------------------------------------------ Haupttor (Sued)
    gz = int(C + 20.5)
    for z in range(gz - 2, gz + 2):
        for x in range(int(C) - 2, int(C) + 4):
            for y in range(F, F + 7):
                v.set(x, y, z, "air")
        for x in range(int(C) - 1, int(C) + 3):
            v.set(x, F + 7, z, "air")
    for side in (-1, 1):
        px = int(C) + (4 if side > 0 else -3)
        v.box(px - 1 if side < 0 else px, F, gz - 2, px + 1 if side > 0 else px, WALL_T + 3, gz + 2, "chiseled_tuff_bricks")
        v.set(px, WALL_T + 4, gz, ROD)
        for y in (F + 3, F + 7, F + 11):
            v.set(px + side, y, gz + 2, BULB)
    v.box(int(C) - 2, F + 8, gz + 2, int(C) + 3, F + 8, gz + 2, cu("cut_copper", F + 8))
    v.box(int(C) - 1, F + 9, gz + 2, int(C) + 2, F + 9, gz + 2, "chiseled_tuff")

    # ------------------------------------------------------------------ Vier Spulentuerme (diagonal)
    tops = []
    for k in range(4):
        a = math.pi / 4 + k * math.pi / 2
        tx, tz = C + math.cos(a) * 19.2, C + math.sin(a) * 19.2
        TT = F + 30
        v.fill(v.cyl(tx, tz, 3.3, F - 1, TT - 6), TUFF)
        v.fill(v.cyl(tx, tz, 1.9, F, TT - 6), "air")
        for y in range(F + 3, TT - 6, 4):                 # Spulenringe
            v.fill(v.cyl(tx, tz, 3.8, y, y, r_in=2.9), cu("cut_copper", y))
        for y in range(F + 5, TT - 6, 6):
            v.set(tx, y, tz, BULB)
        v.fill(v.cyl(tx, tz, 2.6, TT - 6, TT - 5), cu("copper_block", TT - 4))
        v.fill(v.cyl(tx, tz, 1.8, TT - 4, TT - 1), cu("copper_grate", TT))
        v.fill(v.cyl(tx, tz, 1.2, TT, TT + 1), "waxed_copper_block")
        v.set(tx, TT + 2, tz, ROD); v.set(tx, TT + 3, tz, ROD)
        for (dx, dz) in ((2, 0), (-2, 0), (0, 2), (0, -2)):
            v.set(tx + dx, TT, tz + dz, ROD)
        tops.append((tx, TT, tz))
    for k in range(4):     # Kabel zwischen benachbarten Tuermen (nie ueber der Mitte)
        a, b = tops[k], tops[(k + 1) % 4]
        rod_line(v, (a[0], a[1] - 1, a[2]), (b[0], b[1] - 1, b[2]))

    # ------------------------------------------------------------------ Arena mit Tesla-Saeulen und Goldblock
    arena = (OCT <= 12.6) & (v.Y == F - 1)
    v.fill(arena, "polished_tuff")
    v.fill(arena & (R2 > 9.4) & (R2 < 10.6), cu("cut_copper", F - 1))
    v.fill(arena & (R2 > 5.4) & (R2 < 6.4), "chiseled_tuff_bricks")
    for k in range(8):
        a = k * math.pi / 4
        for s in np.arange(6.5, 9.4, 0.5):
            v.set(C + math.cos(a) * s, F - 1, C + math.sin(a) * s, "tuff_bricks")
    tesla = []
    for k in range(6):
        a = 2 * math.pi * k / 6 + math.pi / 6
        x, z = C + math.cos(a) * 10, C + math.sin(a) * 10
        xi, zi = int(round(x)), int(round(z))
        v.box(xi - 1, F, zi - 1, xi + 1, F, zi + 1, "chiseled_tuff")
        v.box(xi, F + 1, zi, xi, F + 8, zi, "waxed_oxidized_copper")
        for y in (F + 2, F + 5):
            v.box(xi - 1, y, zi - 1, xi + 1, y, zi + 1, "waxed_weathered_cut_copper")
            v.set(xi, y, zi, BULB)
        v.box(xi - 1, F + 8, zi - 1, xi + 1, F + 8, zi + 1, "waxed_exposed_copper_grate")
        v.set(xi, F + 9, zi, "waxed_copper_block")
        v.set(xi, F + 10, zi, ROD)
        tesla.append((xi, F + 9, zi))
    for k in range(6):
        a, b = tesla[k], tesla[(k + 1) % 6]
        rod_line(v, (a[0], a[1], a[2]), (b[0], b[1], b[2]))
    gx, gz2 = 24, 24
    v.box(gx - 3, F, gz2 - 3, gx + 3, F, gz2 + 3, "polished_tuff")
    v.box(gx - 2, F + 1, gz2 - 2, gx + 2, F + 1, gz2 + 2, "chiseled_tuff_bricks")
    v.box(gx - 1, F + 2, gz2 - 1, gx + 1, F + 2, gz2 + 1, "waxed_copper_grate")
    for (dx, dz, f) in ((0, 3, "north"), (0, -3, "south"), (3, 0, "west"), (-3, 0, "east")):
        v.set(gx + dx, F, gz2 + dz, stair("polished_tuff", f))
    v.set(gx, F + 2, gz2, "gold_block")
    for (dx, dz) in ((-2, -2), (2, -2), (-2, 2), (2, 2)):
        v.set(gx + dx, F + 2, gz2 + dz, ROD)
    # Verwitterung
    m = (v.a == v.b("tuff_bricks")) & (v.noise3(4, 3) > 0.74)
    v.a[m] = v.b("tuff")
    m = (v.a == v.b("tuff_bricks")) & (v.noise3(3, 8) > 0.8)
    v.a[m] = v.b("cracked_tuff_bricks") if False else v.b("polished_tuff")
    return v, dict(META, gold=(gx, F + 2, gz2))
