"""Heiligtum des Zeus (Donnerhammer): antiker griechischer Tempel in der Mesa, ohne Berg, flach im Gelaende.
Dreistufiger Unterbau, Saeulenumgang aus Marmorsaeulen, bemalter Fries (Triglyphen/Metopen), Ziegeldach mit
Giebelfeldern und Blitz-Relief, Cella mit thronender Zeus-Statue. Davor - wie in der Antike - der Brandopferaltar
unter freiem Himmel mit dem Goldblock. Daneben ein riesiger Blitz, der in den Boden eingeschlagen ist,
eine Saeulenhalle (Stoa), umgestuerzte Saeulen und ein Adler auf einer Saeule."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab

META = dict(id="thunder_hammer", name="Heiligtum des Zeus", anchor="surface", ground=4, blend=12,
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


def build():
    W = L = 50; H = 52; g = 4
    v = Vol(W, H, L, seed=63)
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
    # Thron + sitzende Statue (ca. 11 hoch)
    sx, sz = 25, CZ0 + 3
    v.box(sx - 3, F, sz - 2, sx + 3, F + 1, sz + 2, "polished_blackstone_bricks")
    v.box(sx - 3, F + 2, sz - 2, sx + 3, F + 8, sz - 2, "polished_blackstone")
    v.box(sx - 3, F + 2, sz - 1, sx - 3, F + 4, sz + 1, "polished_blackstone")
    v.box(sx + 3, F + 2, sz - 1, sx + 3, F + 4, sz + 1, "polished_blackstone")
    v.box(sx - 2, F + 2, sz - 1, sx + 2, F + 3, sz + 1, "smooth_quartz")
    v.box(sx - 2, F + 2, sz + 2, sx - 1, F + 3, sz + 2, "smooth_quartz")
    v.box(sx + 1, F + 2, sz + 2, sx + 2, F + 3, sz + 2, "smooth_quartz")
    v.box(sx - 2, F + 4, sz - 1, sx + 2, F + 8, sz, "smooth_quartz")
    v.box(sx - 1, F + 4, sz + 1, sx + 1, F + 6, sz + 1, "white_wool")
    v.box(sx - 1, F + 9, sz - 1, sx + 1, F + 10, sz + 1, "smooth_quartz")
    v.box(sx - 1, F + 8, sz + 1, sx + 1, F + 8, sz + 1, "white_wool")
    v.set(sx, F + 7, sz + 1, "white_wool")
    v.box(sx - 1, F + 11, sz - 1, sx + 1, F + 11, sz + 1, "white_wool")
    v.set(sx - 1, F + 10, sz + 1, "black_concrete"); v.set(sx + 1, F + 10, sz + 1, "black_concrete")
    v.box(sx + 3, F + 7, sz - 1, sx + 4, F + 8, sz - 1, "smooth_quartz")
    v.box(sx + 4, F + 9, sz - 1, sx + 4, F + 10, sz - 1, "smooth_quartz")
    bolt(v, [(sx + 4, F + 8, sz), (sx + 5, F + 11, sz), (sx + 4, F + 11, sz), (sx + 5, F + 14, sz)], 0.5)
    v.box(sx - 4, F + 5, sz, sx - 3, F + 5, sz + 1, "smooth_quartz")
    v.box(sx - 4, F + 2, sz + 2, sx - 4, F + 10, sz + 2, "polished_blackstone_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
    v.set(sx - 4, F + 11, sz + 2, "ochre_froglight[axis=y]")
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
    v.set(ax, G + 3, az, "gold_block")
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
    v.box(ex - 2, G + 9, ez, ex + 2, G + 9, ez, "polished_blackstone")
    v.box(ex - 1, G + 8, ez, ex + 1, G + 10, ez, "polished_blackstone")
    v.set(ex, G + 11, ez, "polished_blackstone"); v.set(ex, G + 11, ez + 1, "yellow_concrete")
    v.scatter((v.Y == G) & (v.X > 2) & (v.X < W - 3) & (v.Z > 2) & (v.Z < L - 3), "dead_bush", 0.012, seed=9)
    return v, dict(META, gold=(ax, G + 3, az))
