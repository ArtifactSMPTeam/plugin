"""Heiligtum des Zeus (Donnerhammer): antiker griechischer Tempel in der Mesa, ohne Berg, flach im Gelaende.
Dreistufiger Unterbau, Saeulenumgang aus Marmorsaeulen, bemalter Fries (Triglyphen/Metopen), Ziegeldach mit
Giebelfeldern und Blitz-Relief, Cella mit thronender Zeus-Statue. Davor - wie in der Antike - der Brandopferaltar
unter freiem Himmel mit dem Goldblock. Daneben ein riesiger Blitz, der in den Boden eingeschlagen ist,
eine Saeulenhalle (Stoa), umgestuerzte Saeulen und ein Adler auf einer Saeule."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab
from town import house, stall, olive, fountain, well, town_wall, POT_LOOT

META = dict(id="thunder_hammer", name="Sanctuary of Zeus", anchor="surface", ground=4, blend=14,
            biomes=["badlands", "eroded_badlands", "wooded_badlands"], min_biome_score=0.5,
            weapon="Donnerhammer")

PAVE = [("cut_red_sandstone", 4), ("smooth_red_sandstone", 3), ("red_sandstone", 2), ("orange_terracotta", 1), ("terracotta", 1)]
BOLT = [("yellow_concrete", 3), ("ochre_froglight[axis=y]", 2)]


def column(v, x, z, y0, h, broken_at=None):
    v.set(x, y0, z, "chiseled_quartz_block")
    top = y0 + h - 1
    for y in range(y0 + 1, top):
        if broken_at is not None and y >= broken_at:
            return
        v.set(x, y, z, "quartz_pillar[axis=y]")
    if broken_at is None:
        v.set(x, top, z, "chiseled_quartz_block")


def bolt(v, pts, r=1.0):
    for a, b in zip(pts, pts[1:]):
        v.line(a, b, r, BOLT)


def sanctuary():
    W = L = 50; H = 52; g = 4
    v = Vol(W, H, L, seed=63)
    v.rod = "diorite_wall"
    rng = np.random.default_rng(12)
    G = g
    pw = np.array([w for _, w in PAVE], float); pw /= pw.sum()
    # ------------------------------------------------------------------ Gelaende: flacher Tempelbezirk
    v.box(0, 0, 0, W - 1, G - 2, L - 1, [("terracotta", 3), ("red_sandstone", 2), ("orange_terracotta", 1)])
    v.box(0, G - 1, 0, W - 1, G - 1, L - 1, [("red_sand", 5), ("coarse_dirt", 1), ("terracotta", 1)])
    v.box(0, G, 0, W - 1, H - 1, L - 1, "air")
    for x in range(3, W - 3):
        for z in range(3, L - 3):
            if rng.random() < 0.82:
                v.set(x, G - 1, z, PAVE[int(rng.choice(len(PAVE), p=pw))][0])
    # niedrige, verfallene Bezirksmauer (Temenos)
    for x in range(2, W - 2):
        for z in (2, L - 3):
            hh = int(rng.integers(0, 4))
            if hh and abs(x - 25) > 3:
                v.box(x, G, z, x, G + hh - 1, z, [("cut_red_sandstone", 3), ("red_sandstone", 1)])
    for z in range(2, L - 2):
        for x in (2, W - 3):
            hh = int(rng.integers(0, 4))
            if hh:
                v.box(x, G, z, x, G + hh - 1, z, [("cut_red_sandstone", 3), ("red_sandstone", 1)])

    # ------------------------------------------------------------------ Tempel: Unterbau (Krepis), 3 Stufen
    X0, X1, Z0, Z1 = 15, 35, 5, 31
    for i in range(3):
        v.box(X0 - 2 + i, G + i, Z0 - 2 + i, X1 + 2 - i, G + i, Z1 + 2 - i, "smooth_quartz")
        v.box(X0 - 2 + i, G + i, Z0 - 2 + i, X1 + 2 - i, G + i, Z0 - 2 + i, stair("quartz", "south"))
        v.box(X0 - 2 + i, G + i, Z1 + 2 - i, X1 + 2 - i, G + i, Z1 + 2 - i, stair("quartz", "north"))
        v.box(X0 - 2 + i, G + i, Z0 - 1 + i, X0 - 2 + i, G + i, Z1 + 1 - i, stair("quartz", "east"))
        v.box(X1 + 2 - i, G + i, Z0 - 1 + i, X1 + 2 - i, G + i, Z1 + 1 - i, stair("quartz", "west"))
    F = G + 3
    v.box(X0, F - 1, Z0, X1, F - 1, Z1, "smooth_quartz")
    # ------------------------------------------------------------------ Saeulenumgang (Peristasis) 7 x 9
    CH = 13
    xs = list(range(16, 35, 3)); zs = list(range(6, 31, 3))
    cols = [(x, zs[0]) for x in xs] + [(x, zs[-1]) for x in xs] + [(xs[0], z) for z in zs[1:-1]] + [(xs[-1], z) for z in zs[1:-1]]
    broken = {(34, 9): F + 6, (34, 12): F + 3, (31, 6): F + 8}
    for (x, z) in cols:
        column(v, x, z, F, CH, broken.get((x, z)))
    # ------------------------------------------------------------------ Gebaelk: Architrav, Fries (Triglyphen + Metopen), Gesims
    E = F + CH
    v.box(X0, E, Z0, X1, E, Z1, "smooth_quartz")
    v.box(X0 + 3, E, Z0 + 3, X1 - 3, E, Z1 - 3, "air")
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            if x in (X0, X1) or z in (Z0, Z1):
                v.set(x, E + 1, z, "cyan_terracotta" if (x + z) % 3 == 0 else "white_terracotta")
            elif x in (X0 + 1, X1 - 1) or z in (Z0 + 1, Z1 - 1):
                v.set(x, E + 1, z, "smooth_quartz")
    v.box(X0 - 1, E + 2, Z0 - 1, X1 + 1, E + 2, Z1 + 1, "smooth_quartz")
    for x in range(X0 - 1, X1 + 2):
        if x % 2:
            v.set(x, E + 2, Z0 - 1, "red_terracotta"); v.set(x, E + 2, Z1 + 1, "red_terracotta")
    # ------------------------------------------------------------------ Satteldach (Ziegel), First in Laengsrichtung, Giebelfelder
    R0 = E + 3
    half = (X1 - X0) // 2 + 1
    ridge = R0
    for i in range(half + 1):
        y = R0 + i // 2
        xa, xb = X0 - 1 + i, X1 + 1 - i
        if xa > xb:
            break
        ridge = y
        if xa == xb:
            v.box(xa, y, Z0 - 1, xa, y, Z1 + 1, "bricks")
            break
        if i % 2 == 0:
            v.box(xa, y, Z0 - 1, xa, y, Z1 + 1, stair("brick", "east"))
            v.box(xb, y, Z0 - 1, xb, y, Z1 + 1, stair("brick", "west"))
        else:
            v.box(xa, y, Z0 - 1, xa, y, Z1 + 1, "brick_slab[type=top,waterlogged=false]")
            v.box(xb, y, Z0 - 1, xb, y, Z1 + 1, "brick_slab[type=top,waterlogged=false]")
        if xa + 1 <= xb - 1:
            v.box(xa + 1, y, Z0, xb - 1, y, Z0, "smooth_quartz")
            v.box(xa + 1, y, Z1, xb - 1, y, Z1, "smooth_quartz")
    # Blitz-Relief in beiden Giebelfeldern + Akroterien
    cx = 25
    bolt(v, [(cx - 4, R0, Z1 + 1), (cx + 1, R0 + 2, Z1 + 1), (cx - 1, R0 + 2, Z1 + 1), (cx + 4, R0 + 5, Z1 + 1)], 0.5)
    bolt(v, [(cx + 4, R0, Z0 - 1), (cx - 1, R0 + 2, Z0 - 1), (cx + 1, R0 + 2, Z0 - 1), (cx - 4, R0 + 5, Z0 - 1)], 0.5)
    for (x, z) in ((X0 - 1, Z0 - 1), (X1 + 1, Z0 - 1), (X0 - 1, Z1 + 1), (X1 + 1, Z1 + 1)):
        v.set(x, R0, z, "chiseled_quartz_block")
        v.set(x, R0 + 1, z, "lightning_rod[facing=up,powered=false,waterlogged=false]")
    for z in (Z0 - 1, Z1 + 1):
        v.set(cx, ridge + 1, z, "chiseled_quartz_block")
        v.set(cx, ridge + 2, z, "lightning_rod[facing=up,powered=false,waterlogged=false]")
    # Dach teilweise eingestuerzt (hinten rechts)
    v.ruin(32, R0 + 2, 10, 5.5, seed=7, rubble=0.0)
    # ------------------------------------------------------------------ Cella mit Zeus-Statue
    CX0, CX1, CZ0, CZ1 = 20, 30, 9, 27
    v.box(CX0, F, CZ0, CX1, E - 1, CZ1, "quartz_bricks")
    v.box(CX0 + 1, F, CZ0 + 1, CX1 - 1, E - 1, CZ1 - 1, "air")
    v.box(23, F, CZ1, 27, F + 8, CZ1, "air")
    v.box(22, F + 9, CZ1, 28, F + 9, CZ1, "chiseled_quartz_block")
    for x in range(CX0 + 1, CX1):
        for z in range(CZ0 + 1, CZ1):
            v.set(x, F - 1, z, "polished_diorite" if (x + z) % 2 else ("cyan_terracotta" if (x - z) % 4 == 0 else "smooth_quartz"))
    for z in range(CZ0 + 6, CZ1):
        v.set(25, F, z, "red_carpet")
    for z in range(CZ0 + 6, CZ1 - 1, 4):
        for x in (22, 28):
            v.set(x, F, z, "chiseled_quartz_block")
            v.set(x, F + 1, z, "campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    for z in range(CZ0 + 2, CZ1 - 1, 3):
        for x in (CX0 + 1, CX1 - 1):
            v.set(x, F + 7, z, "chiseled_quartz_block")
            v.set(x, F + 8, z, "lantern[hanging=false,waterlogged=false]")

    # ------------------------------------------------------------------ Brandopferaltar vor dem Tempel (Goldblock, freier Himmel)
    ax, az = 25, 42
    v.box(ax - 4, G, az - 3, ax + 4, G, az + 3, "smooth_quartz")
    v.box(ax - 3, G + 1, az - 2, ax + 3, G + 1, az + 2, "chiseled_quartz_block")
    v.box(ax - 2, G + 2, az - 1, ax + 2, G + 2, az + 1, "quartz_bricks")
    v.box(ax - 4, G, az - 2, ax - 4, G, az + 2, stair("quartz", "east")); v.box(ax + 4, G, az - 2, ax + 4, G, az + 2, stair("quartz", "west"))
    v.box(ax - 3, G, az - 3, ax + 3, G, az - 3, stair("quartz", "south")); v.box(ax - 3, G, az + 3, ax + 3, G, az + 3, stair("quartz", "north"))
    for (dx, dz) in ((-2, -1), (2, -1), (-2, 1), (2, 1)):
        v.set(ax + dx, G + 2, az + dz, "cyan_terracotta")
    v.set(ax, G + 2, az, "gold_block")          # buendig in der Altarplatte
    # Dreifuesse (Bronze) mit Feuer
    for dx in (-7, 7):
        x = ax + dx
        for (ox, oz) in ((-1, -1), (1, -1), (0, 1)):
            v.box(x + ox, G, az + oz, x + ox, G + 1, az + oz, "waxed_exposed_cut_copper")
        v.set(x, G + 2, az, "waxed_exposed_copper")
        v.set(x, G + 3, az, "campfire[facing=north,lit=true,signal_fire=true,waterlogged=false]")
    # Prozessionsweg Altar -> Tempel
    for z in range(Z1 + 3, az - 3):
        for x in range(23, 28):
            v.set(x, G - 1, z, "smooth_quartz" if x in (23, 27) else "polished_diorite")
    for i in range(3):
        v.box(23, G + i, Z1 + 2 - i, 27, G + i, Z1 + 2 - i, stair("quartz", "north"))

    # ------------------------------------------------------------------ Eingeschlagener Riesenblitz (Westen) mit Krater
    kx, kz = 9, 37
    v.fill(v.cyl(kx, kz, 5.5, G - 1, G - 1), [("blackstone", 3), ("basalt[axis=y]", 2), ("magma_block", 1)])
    v.fill(v.cyl(kx, kz, 3.2, G - 1, G - 1), "magma_block")
    bolt(v, [(kx, G - 1, kz), (kx + 2, G + 7, kz - 1), (kx - 2, G + 9, kz - 1), (kx + 1, G + 19, kz - 3), (kx - 3, G + 21, kz - 3), (kx, G + 33, kz - 6)], 1.1)

    # ------------------------------------------------------------------ Stoa (Saeulenhalle) im Osten
    SX0, SX1, SZ0, SZ1 = 40, 46, 8, 34
    v.box(SX0, G, SZ0, SX1, G, SZ1, "smooth_red_sandstone")
    v.box(SX1, G + 1, SZ0, SX1, G + 7, SZ1, "cut_red_sandstone")
    for z in range(SZ0, SZ1 + 1, 3):
        column(v, SX0, z, G + 1, 7, (G + 1 + int(rng.integers(2, 6))) if z in (17, 26) else None)
    v.box(SX0, G + 8, SZ0, SX1, G + 8, SZ1, "smooth_red_sandstone")
    for z in range(SZ0, SZ1 + 1):
        v.set(SX0 - 1, G + 8, z, stair("smooth_red_sandstone", "east"))
    v.box(SX0 - 1, G + 8, 15, SX1, G + 8, 20, "air")
    for z in range(SZ0 + 2, SZ1, 6):
        v.set(SX1 - 1, G + 1, z, "chiseled_red_sandstone")
        v.set(SX1 - 1, G + 2, z, "decorated_pot[cracked=false,facing=west,waterlogged=false]")
    # ------------------------------------------------------------------ Umgestuerzte Saeulentrommeln, Adler auf Saeule
    for (x, z, ln) in ((5, 12, 6), (10, 24, 4), (37, 40, 4)):
        v.box(x, G, z, x + ln, G, z, "quartz_pillar[axis=x]")
    for (x, z) in ((7, 18), (11, 8)):
        v.box(x, G, z, x, G + int(rng.integers(2, 5)), z, "quartz_pillar[axis=y]")
    ex, ez = 16, 45
    v.box(ex, G, ez, ex, G + 6, ez, "quartz_pillar[axis=y]")
    v.set(ex, G + 7, ez, "chiseled_quartz_block")
    # Adler des Zeus mit ausgebreiteten, erhobenen Schwingen (Blick nach Sueden zum Altar)
    v.box(ex, G + 8, ez, ex, G + 10, ez, "polished_blackstone")
    v.set(ex, G + 8, ez - 1, stair("polished_blackstone", "south", "top"))         # Schwanz
    v.set(ex, G + 11, ez, "polished_blackstone"); v.set(ex, G + 11, ez + 1, "yellow_terracotta")   # Kopf + Schnabel
    v.set(ex, G + 12, ez, "white_concrete")
    for s in (-1, 1):
        for d in range(1, 5):
            y = G + 9 + (d + 1) // 2
            v.set(ex + s * d, y, ez, "blackstone" if d < 4 else "polished_blackstone_slab[type=bottom,waterlogged=false]")
            if d <= 3:
                v.set(ex + s * d, y - 1, ez, "polished_blackstone_slab[type=top,waterlogged=false]")
    # ------------------------------------------------------------------ Verfall: Jahrhunderte spaeter
    RUBBLE = ["smooth_quartz", "quartz_bricks", "calcite", "diorite", "chiseled_quartz_block", "brick_slab[type=bottom,waterlogged=false]", "bricks"]
    # grosse Dachluecken, eingestuerzter Giebel hinten, Loch in der Cella-Wand
    v.ruin(19, R0 + 3, Z1 - 6, 7.5, seed=21, rubble=0.35, rubble_spec=RUBBLE, floor_y=F)
    v.ruin(26, R0 + 5, 22, 5.0, seed=22, rubble=0.3, rubble_spec=RUBBLE, floor_y=F)
    v.ruin(X1 - 1, R0 + 1, Z0 + 1, 6, seed=23, rubble=0.3, rubble_spec=RUBBLE, floor_y=F)
    v.ruin(X0 + 2, R0 + 3, Z0 + 4, 4, seed=24, rubble=0.3, rubble_spec=RUBBLE, floor_y=F)
    v.ruin(CX0, F + 6, 19, 4.5, seed=25, rubble=0.4, rubble_spec=RUBBLE, floor_y=F)
    v.ruin(CX1, F + 9, 23, 3.5, seed=26, rubble=0.4, rubble_spec=RUBBLE, floor_y=F)
    # weitere Saeulen umgestuerzt: Stumpf bleibt, Trommeln liegen daneben im Sand
    for (x, z, cut, dx, dz, ln) in ((16, 15, F + 3, -1, 0, 7), (16, 21, F + 5, -1, 0, 6), (19, 30, F + 2, 0, 1, 6), (34, 24, F + 4, 1, 0, 5), (28, 6, F + 7, 0, -1, 4)):
        v.box(x, cut, z, x, E - 1, z, "air")
        axis = "x" if dx else "z"
        for k in range(ln):
            px, pz = x + dx * (3 + k), z + dz * (3 + k)
            if k in (2, 4) or not (0 <= px < W and 0 <= pz < L):
                continue      # in Stuecke zerbrochen
            y = G
            while y < H - 1 and v.a[px, y, pz] > AIR:
                y += 1
            # nur auf freiem Boden ablegen, nie in Waende/Saeulen/Stoa hinein
            if y <= F + 1 and v.a[px, y, pz] <= AIR and v.a[px, y + 1, pz] <= AIR and not (SX0 - 1 <= px <= SX1 and SZ0 <= pz <= SZ1):
                v.set(px, y, pz, f"quartz_pillar[axis={axis}]")
    # Ecke des Gebaelks ueber den gestuerzten Saeulen abgebrochen
    v.ruin(X0, E + 1, 18, 4, seed=27, rubble=0.4, rubble_spec=RUBBLE, floor_y=G)
    # fehlende Stufen im Unterbau
    for k in range(26):
        x, z = int(rng.integers(X0 - 2, X1 + 3)), int(rng.integers(Z0 - 2, Z1 + 3))
        for y in (G, G + 1, G + 2):
            if "stairs" in v.pal[v.a[x, y, z]] and rng.random() < 0.6:
                v.a[x, y, z] = AIR if y > G else v.b("red_sand")
    # Verwitterung: Marmor wird fleckig, Ziegel werden zu Terrakotta
    n1 = v.noise3(4, 31); n2 = v.noise3(3, 32)
    marble = np.isin(v.a, [v.b("smooth_quartz"), v.b("quartz_bricks")])
    v.a[marble & (n1 > 0.62)] = v.b("calcite")
    v.a[marble & (n2 > 0.72)] = v.b("diorite")
    v.a[np.isin(v.a, [v.b("smooth_quartz")]) & (n2 < 0.2)] = v.b("polished_diorite")
    v.a[(v.a == v.b("bricks")) & (n1 > 0.6)] = v.b("terracotta")
    # Sandverwehungen im Tempel und auf den Stufen, Spinnweben, vertrocknete Bueschel
    for k in range(260):
        x, z = int(rng.integers(X0 - 3, X1 + 4)), int(rng.integers(Z0 - 3, Z1 + 4))
        y = H - 2
        while y > 0 and v.a[x, y, z] <= AIR:
            y -= 1
        if y < F + 2 and v.a[x, y, z] > AIR and "stairs" not in v.pal[v.a[x, y, z]] and "slab" not in v.pal[v.a[x, y, z]] \
                and "carpet" not in v.pal[v.a[x, y, z]] and "campfire" not in v.pal[v.a[x, y, z]]:
            v.set(x, y + 1, z, "red_sand")
            if rng.random() < 0.3 and v.a[x, y + 2, z] <= AIR:
                v.set(x, y + 2, z, "red_sand")
    # Thron + sitzende Zeus-Statue nach dem Vorbild von Olympia (Marmor, Blick nach Sueden): Gewand ueber Schoss und
    # linker Schulter, nackter Oberkoerper, Vollbart, goldener Lorbeerkranz, erhobener Blitz, Zepter mit Goldspitze.
    # Alles bleibt unter der Cella-Decke (E + 2).
    sx, sz = 25, CZ0 + 3
    v.box(sx - 4, F, sz - 2, sx + 4, E + 1, sz + 4, "air")      # Statue zuletzt: kein Verwitterungs-Fleck, kein Schutt
    SK = "smooth_quartz"            # Haut / Marmor
    RB = "calcite"                  # Gewand
    FD = "polished_diorite"         # Faltenwurf
    HR = "white_wool"               # Haar, Bart
    GD = "yellow_concrete"        # Goldfarbe (Goldbloecke sind dem Altar vorbehalten)
    TOPSLAB = "polished_blackstone_slab[type=bottom,waterlogged=false]"
    # Sockel mit Stufe
    v.box(sx - 4, F, sz - 2, sx + 4, F + 1, sz + 4, "polished_blackstone_bricks")
    v.box(sx - 4, F, sz + 4, sx + 4, F, sz + 4, stair("polished_blackstone_brick", "south"))
    v.box(sx - 4, F + 1, sz + 4, sx + 4, F + 1, sz + 4, "polished_blackstone_brick_slab[type=bottom,waterlogged=false]")
    for xx in (sx - 4, sx + 4):
        v.set(xx, F + 1, sz + 3, "chiseled_polished_blackstone")
    # Thron: hohe Rueckenlehne mit Gold-Bekroenung, Armlehnen mit Goldknauf
    v.box(sx - 3, F + 2, sz - 2, sx + 3, F + 11, sz - 2, "polished_blackstone")
    v.box(sx - 3, F + 12, sz - 2, sx + 3, F + 12, sz - 2, "chiseled_polished_blackstone")
    for xx in (sx - 3, sx, sx + 3):
        v.set(xx, F + 13, sz - 2, GD)
    for xx in (sx - 3, sx + 3):
        v.box(xx, F + 2, sz - 1, xx, F + 3, sz + 2, "polished_blackstone")
        v.set(xx, F + 4, sz - 1, TOPSLAB); v.set(xx, F + 4, sz, TOPSLAB); v.set(xx, F + 4, sz + 1, TOPSLAB)
        v.set(xx, F + 4, sz + 2, GD)
    # Fussbank und Fuesse
    v.box(sx - 2, F + 2, sz + 3, sx + 2, F + 2, sz + 3, TOPSLAB)
    for xx in (sx - 1, sx + 1):
        v.set(xx, F + 2, sz + 2, "quartz_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]")
    # Gewand: faellt vom Schoss bis auf die Fussbank, Falten
    v.box(sx - 2, F + 2, sz + 1, sx + 2, F + 3, sz + 1, RB)
    for xx in (sx - 2, sx, sx + 2):
        v.set(xx, F + 2, sz + 1, FD)
    v.box(sx - 2, F + 4, sz - 1, sx + 2, F + 4, sz + 1, RB)          # Schoss
    for xx in (sx - 2, sx + 2):
        v.set(xx, F + 4, sz + 2, "quartz_stairs[facing=north,half=top,shape=straight,waterlogged=false]")   # Knie
    v.set(sx, F + 4, sz + 2, "calcite")
    # Oberkoerper (nackt), Schaerpe ueber die linke Schulter
    v.box(sx - 2, F + 5, sz - 1, sx + 2, F + 8, sz, SK)
    v.box(sx - 1, F + 6, sz + 1, sx + 1, F + 7, sz + 1, SK)           # Brust
    for (xx, yy, zz) in ((sx + 2, F + 5, sz), (sx + 1, F + 6, sz + 1), (sx, F + 7, sz + 1), (sx - 1, F + 8, sz), (sx - 2, F + 8, sz)):
        v.set(xx, yy, zz, RB)
    v.box(sx - 3, F + 8, sz - 1, sx + 3, F + 9, sz, SK)               # Schultern
    v.box(sx - 3, F + 7, sz - 1, sx - 3, F + 9, sz, RB)               # Gewand auf der linken Schulter
    # Kopf mit Vollbart, Haar und goldenem Lorbeerkranz
    v.box(sx - 1, F + 10, sz - 1, sx + 1, F + 12, sz + 1, SK)
    v.box(sx - 1, F + 10, sz - 1, sx + 1, F + 12, sz - 1, HR)         # Hinterkopf
    v.box(sx - 1, F + 13, sz - 1, sx + 1, F + 13, sz + 1, HR)         # Haar
    v.set(sx - 1, F + 12, sz + 1, "quartz_stairs[facing=south,half=top,shape=straight,waterlogged=false]")   # Brauen
    v.set(sx + 1, F + 12, sz + 1, "quartz_stairs[facing=south,half=top,shape=straight,waterlogged=false]")
    v.set(sx, F + 11, sz + 2, "smooth_quartz_slab[type=top,waterlogged=false]")                              # Nase
    v.box(sx - 1, F + 9, sz + 1, sx + 1, F + 10, sz + 1, HR)          # Bart
    v.box(sx - 1, F + 9, sz + 2, sx + 1, F + 9, sz + 2, HR)
    v.set(sx, F + 8, sz + 1, HR)
    for (xx, zz) in ((sx - 2, sz - 1), (sx - 2, sz), (sx - 2, sz + 1), (sx + 2, sz - 1), (sx + 2, sz), (sx + 2, sz + 1)):
        v.set(xx, F + 12, zz, GD)                                       # goldener Kranz
    v.set(sx - 1, F + 13, sz + 2, GD); v.set(sx + 1, F + 13, sz + 2, GD)
    # rechter Arm erhoben, in der Faust der goldene Blitz (Zickzack nach oben und unten)
    v.box(sx + 3, F + 9, sz, sx + 3, F + 11, sz, SK)
    v.set(sx + 3, F + 12, sz + 1, SK)
    for k, (xx, yy, zz) in enumerate(((sx + 3, F + 13, sz + 1), (sx + 4, F + 13, sz + 1), (sx + 4, F + 14, sz + 1),
                                      (sx + 3, F + 11, sz + 1), (sx + 4, F + 11, sz + 1), (sx + 4, F + 10, sz + 1))):
        v.set(xx, yy, zz, "ochre_froglight[axis=y]" if k in (0, 3) else "yellow_concrete")
    # linker Arm auf der Lehne, Hand am Zepter
    v.box(sx - 3, F + 5, sz, sx - 3, F + 6, sz, SK)
    v.box(sx - 3, F + 5, sz + 1, sx - 3, F + 5, sz + 2, SK)
    v.box(sx - 4, F + 2, sz + 2, sx - 4, F + 13, sz + 2, "polished_blackstone_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    v.set(sx - 4, F + 14, sz + 2, GD)
    for (x, y, z) in ((CX0 + 1, E - 1, CZ0 + 1), (CX1 - 1, E - 1, CZ0 + 1), (CX0 + 1, E - 2, CZ1 - 1), (CX1 - 1, E - 3, CZ1 - 1), (17, E - 1, 7), (33, E - 1, 29)):
        if v.a[x, y, z] <= AIR:
            v.set(x, y, z, "cobweb")
    v.scatter((v.Y >= G) & (v.Y <= F + 1) & (v.X > 2) & (v.X < W - 3) & (v.Z > 2) & (v.Z < L - 3), "dead_bush", 0.012, seed=9)
    # Truhen: Cella (2, neben der Statue) und Stoa
    v.allow.add("chest")
    CH = []
    for (x, y, z, f) in ((CX0 + 1, F, CZ0 + 1, "east"), (CX1 - 1, F, CZ0 + 1, "west"), (SX1 - 1, G + 1, SZ0 + 4, "west")):
        v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
        if v.a[x, y - 1, z] <= AIR:
            v.set(x, y - 1, z, "smooth_quartz")
        CH.append([x, y, z, "artifactsmp:thunder_hammer"])
    for z in range(SZ0 + 2, SZ1, 6):                    # Toepfe der Stoa mit Beute wie in den Trial Chambers
        CH.append([SX1 - 1, G + 2, z, POT_LOOT])
    assert v.get(ax, G + 2, az).endswith("gold_block")
    return v, (ax, G + 2, az), CH


# ====================================================================== die verlassene Stadt um das Heiligtum
def build():
    sv, (gx0, gy, gz0), sloot = sanctuary()
    W = L = 104; H = 52; G = 4
    v = Vol(W, H, L, seed=64)
    v.rod = "diorite_wall"
    v.allow.add("chest")
    rng = np.random.default_rng(99)
    pw = np.array([w for _, w in PAVE], float); pw /= pw.sum()
    # Gelaende wie im Heiligtum
    v.box(0, 0, 0, W - 1, G - 2, L - 1, [("terracotta", 3), ("red_sandstone", 2), ("orange_terracotta", 1)])
    v.box(0, G - 1, 0, W - 1, G - 1, L - 1, [("red_sand", 5), ("coarse_dirt", 1), ("terracotta", 1)])
    v.box(0, G, 0, W - 1, H - 1, L - 1, "air")
    # Heiligtum oben in der Mitte einsetzen
    OX, OZ = 27, 2
    lut = np.array([v.b(p) if i > 1 else i for i, p in enumerate(sv.pal)], np.uint16)
    sub = lut[sv.a]
    keep = sv.a != VOID
    region = v.a[OX:OX + sv.W, :sv.H, OZ:OZ + sv.L]
    region[keep] = sub[keep]
    loot = [[x + OX, y, z + OZ, t] for (x, y, z, t) in sloot]
    gold = (gx0 + OX, gy, gz0 + OZ)
    occ = np.zeros((W, L), bool)
    occ[OX:OX + sv.W, OZ:OZ + sv.L] = True

    def pave(x0, z0, x1, z1, spec=None):
        for x in range(max(0, x0), min(W, x1 + 1)):
            for z in range(max(0, z0), min(L, z1 + 1)):
                if rng.random() < 0.9:
                    v.set(x, G - 1, z, spec or PAVE[int(rng.choice(len(PAVE), p=pw))][0])

    # ------------------------------------------------------------------ Strassen: Hauptstrasse Sued-Tor -> Heiligtum, Querstrasse
    MX = OX + 25
    pave(MX - 3, OZ + 48, MX + 3, L - 2, "polished_diorite")
    pave(MX - 3, OZ + 48, MX - 3, L - 2, "smooth_quartz"); pave(MX + 3, OZ + 48, MX + 3, L - 2, "smooth_quartz")
    pave(2, 63, W - 3, 66)                                   # Querstrasse
    pave(2, 6, 6, 63); pave(W - 7, 6, W - 3, 63)             # Seitengassen
    # ------------------------------------------------------------------ Agora (Marktplatz) suedlich des Heiligtums
    AX0, AX1, AZ0, AZ1 = MX - 15, MX + 15, 70, 92
    pave(AX0, AZ0, AX1, AZ1)
    fountain(v, MX, (AZ0 + AZ1) // 2, G)
    cols = ["red", "blue", "cyan", "orange", "yellow", "lime"]
    k = 0
    for x in range(AX0 + 2, AX1 - 2, 6):
        if abs(x + 1 - MX) <= 4:
            continue
        stall(v, x, AZ0 + 1, G, cols[k % 6], "spruce", rng, loot, pots=1, face="south"); k += 1
        stall(v, x, AZ1 - 3, G, cols[(k + 2) % 6], "spruce", rng, loot, pots=1 if k % 2 else 0, face="north"); k += 1
    for (x, z) in ((AX0 + 1, (AZ0 + AZ1) // 2), (AX1 - 1, (AZ0 + AZ1) // 2)):
        column(v, x, z, G, 7); v.set(x, G + 7, z, "lantern[hanging=false,waterlogged=false]")
    for z in range(AZ0 + 6, AZ1 - 5, 4):                     # Baenke
        for x in (MX - 8, MX + 8):
            v.set(x, G, z, stair("smooth_quartz", "east" if x < MX else "west"))
    occ[AX0:AX1 + 1, AZ0:AZ1 + 1] = True
    occ[MX - 3:MX + 4, OZ + 48:L] = True
    occ[:, 63:67] = True
    # Hauptstrasse durchgehend (ohne Loecher) vom Suedtor quer ueber die Agora bis zur Tempeltreppe
    road_z0 = OZ + 44
    while road_z0 < L and v.a[MX, G, road_z0] > AIR:      # bis direkt an die Stufen des Heiligtums
        road_z0 += 1
    for z in range(road_z0, L - 1):
        for x in range(MX - 3, MX + 4):
            if abs(x - MX) <= 2 and abs(z - (AZ0 + AZ1) // 2) <= 3:
                continue                                    # Brunnen in der Mitte bleibt
            v.set(x, G - 1, z, "smooth_quartz" if abs(x - MX) == 3 else "polished_diorite")
    occ[MX - 3:MX + 4, road_z0:L] = True
    # ------------------------------------------------------------------ Theater (Nordosten): Halbrund, Sitzreihen steigen nach Norden an
    TX, TZ = W - 14, 34
    for i in range(7):
        r0, r1 = 5 + i * 1.3, 6.3 + i * 1.3
        for x in range(TX - 13, TX + 14):
            for z in range(TZ - 13, TZ + 1):
                d = math.hypot(x - TX, z - TZ)
                if r0 <= d < r1 and 0 <= x < W:
                    v.box(x, G, z, x, G + i, z, "cut_red_sandstone" if i % 2 else "smooth_red_sandstone")
                    back = "north" if abs(x - TX) <= abs(z - TZ) else ("west" if x < TX else "east")
                    v.set(x, G + i + 1, z, stair("smooth_red_sandstone", back))
    for i in range(8):                                        # Aufgang (Mittelgang)
        v.box(TX, G, TZ - 5 - i, TX, G + i, TZ - 5 - i, "smooth_red_sandstone")
        v.set(TX, G + i + 1, TZ - 5 - i, stair("smooth_red_sandstone", "north"))
        v.box(TX, G + i + 2, TZ - 5 - i, TX, G + 12, TZ - 5 - i, "air")
    v.box(TX - 6, G - 1, TZ, TX + 6, G - 1, TZ + 4, "polished_diorite")              # Orchestra/Buehne
    v.box(TX - 6, G, TZ + 5, TX + 6, G + 4, TZ + 5, "white_terracotta")               # Buehnenwand (Skene)
    for x in range(TX - 5, TX + 6, 2):
        v.box(x, G, TZ + 4, x, G + 4, TZ + 4, "quartz_pillar[axis=y]")
    v.box(TX - 1, G, TZ + 5, TX + 1, G + 2, TZ + 5, "air")
    v.ruin(TX + 10, G + 6, TZ - 8, 4, seed=5, rubble=0.3, floor_y=G)
    occ[TX - 14:TX + 14, TZ - 14:TZ + 6] = True
    # ------------------------------------------------------------------ Haeuser (begehbar, eingerichtet, teils verfallen)
    plots = [
        # x0, z0, w, d, Tuer, Stockwerke, Art, Truhe, Toepfe
        (2, 8, 9, 9, "east", 2, "home", True, 1), (2, 20, 9, 8, "east", 1, "pottery", False, 0), (2, 31, 10, 9, "east", 1, "home", False, 2),
        (2, 43, 9, 8, "east", 2, "home", False, 1), (14, 8, 9, 10, "west", 1, "smith", False, 1), (14, 22, 9, 9, "west", 1, "home", False, 1),
        (14, 35, 10, 9, "west", 2, "scholar", True, 1), (14, 49, 10, 9, "south", 1, "home", False, 2),
        (2, 69, 10, 9, "east", 1, "home", False, 1), (2, 81, 9, 9, "east", 2, "home", False, 1), (14, 70, 9, 8, "north", 1, "granary", False, 2),
        (14, 82, 9, 10, "north", 1, "home", True, 1), (2, 93, 12, 8, "north", 1, "pottery", False, 0),
        (W - 26, 69, 10, 9, "north", 1, "home", False, 1), (W - 13, 69, 10, 9, "west", 2, "home", False, 1),
        (W - 26, 81, 9, 10, "north", 1, "smith", False, 1), (W - 13, 82, 10, 9, "west", 1, "home", False, 2),
        (W - 26, 94, 11, 8, "north", 1, "granary", False, 1), (W - 13, 94, 10, 8, "west", 1, "home", False, 1),
        (W - 12, 47, 9, 10, "west", 1, "home", False, 1), (W - 25, 49, 10, 9, "south", 2, "home", False, 1),
    ]
    for i, (x0, z0, w, d, door, fl, kind, chest, pots) in enumerate(plots):
        if occ[x0:x0 + w, z0:z0 + d].any():
            continue
        house(v, x0, z0, w, d, G, "greek", door, rng, floors=fl, chest_pool="thunder_hammer" if chest else None, loot=loot,
              pots=pots + (2 if kind == "pottery" else 0), ruin=(i % 3 == 1), kind=kind)
        occ[x0 - 1:x0 + w + 1, z0 - 1:z0 + d + 1] = True
    # Brunnen, Oelbaeume, Statuen-Sockel
    well(v, 25, 75, G, block="cut_red_sandstone")
    occ[22:29, 72:79] = True
    for k in range(40):
        x, z = int(rng.integers(3, W - 3)), int(rng.integers(3, L - 3))
        if not occ[x - 2:x + 3, z - 2:z + 3].any():
            olive(v, x, z, G, rng)
            occ[x - 2:x + 3, z - 2:z + 3] = True
    for (x, z) in ((MX - 5, 60), (MX + 5, 60)):
        v.box(x - 1, G, z - 1, x + 1, G, z + 1, "smooth_quartz")
        column(v, x, z, G + 1, 5, broken_at=G + 3 if x > MX else None)
    # ------------------------------------------------------------------ Stadtmauer mit Suedtor (verfallen)
    town_wall(v, [(0, 0), (W - 1, 0), (W - 1, L - 1), (0, L - 1), (0, 0)], G, 5,
              [("cut_red_sandstone", 3), ("red_sandstone", 2), ("smooth_red_sandstone", 1)], rng, gaps=[(MX, L - 1, 3), (0, 64, 2), (W - 1, 64, 2)])
    for sx_ in (MX - 4, MX + 4):
        v.box(sx_ - 1, G, L - 2, sx_ + 1, G + 7, L - 1, "cut_red_sandstone")
        v.box(sx_ - 1, G + 8, L - 2, sx_ + 1, G + 8, L - 1, "chiseled_red_sandstone")
    # Verfall: Sand auf den Strassen, tote Bueschel, Spinnweben in den Haeusern
    for k in range(500):
        x, z = int(rng.integers(1, W - 1)), int(rng.integers(1, L - 1))
        if occ[x, z] and abs(x - MX) > 3 and not (OX <= x < OX + sv.W and OZ <= z < OZ + sv.L) and v.a[x, G, z] <= AIR and v.a[x, G - 1, z] > AIR \
                and "water" not in v.pal[v.a[x, G - 1, z]] and rng.random() < 0.3:
            v.set(x, G, z, "red_sand") if rng.random() < 0.15 else None
    v.scatter((v.Y == G) & ((v.X < OX) | (v.X >= OX + sv.W) | (v.Z >= OZ + sv.L)), "dead_bush", 0.006, seed=12)
    # Schlitzfueller nur im alten Heiligtum, nie in den Gassen/Haeusern der Stadt
    v.keep_open = np.zeros(v.a.shape, bool)
    v.keep_open[:, G:, :] = True
    v.keep_open[OX:OX + sv.W, :, OZ:OZ + sv.L] = False
    assert v.get(*gold).endswith("gold_block")
    fz = (AZ0 + AZ1) // 2
    tour = [[MX, G, L - 1], [MX, G, fz + 7], [MX + 5, G, fz + 4], [MX + 5, G, fz - 4], [MX, G, fz - 7], [MX, G, OZ + 50],
            [MX, G, gold[2] + 5]]
    return v, dict(META, gold=gold, loot=loot, tour=tour)
