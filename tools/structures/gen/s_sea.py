"""Versunkene Akropolis (Poseidons Dreizack) - nach dem Vorbild von Zoras Reich (Zelda: Breath of the Wild):
runde Tempelstadt im Meer mit zwei Etagen um einen offenen Platz (Goldblock eben im Boden, freier Himmel fuer den
Beacon-Strahl). Vier Tore mit Wegen zur Mitte und vier ueberdachten Bruecken nach aussen, Doppeltreppe zur oberen
Etage mit Thron-Apsis (Muschel-Halbkuppel), Zora-Haeuser mit Kuppeln, eine Krone aus geschwungenen Flossen,
versunkener Saeulenring und ein riesiger Dreizack. Grundflaeche 120 x 120 Bloecke."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab
from parts import round_tower

S = 44   # Schicht der Wasseroberflaeche (Welt-y = Meeresspiegel - 1)
META = dict(id="poseidons_trident", name="Sunken Acropolis", anchor="sea", ground=S, blend=0, sea_level_layer=S + 1,
            biomes=["warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean", "ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean"], min_biome_score=0.9,
            weapon="Poseidons Dreizack")

BASE = [("prismarine_bricks", 4), ("dark_prismarine", 2), ("prismarine", 3)]
WALLP = "prismarine_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]"
GLASS = "light_blue_stained_glass"

W = L = 120
H = 104
CX, CZ = 60, 60          # Mitte der Tempelstadt (Goldblock)
RI = 33                  # Inselradius
AXES = (0.0, math.pi / 2, math.pi, -math.pi / 2)     # Ost, Sued, West, Nord


def polar(a, r):
    return CX + math.cos(a) * r, CZ + math.sin(a) * r


def face_to_center(a):
    """Blickrichtung eines Blocks, der bei Winkel a steht und zur Mitte zeigen soll."""
    c, s = math.cos(a), math.sin(a)
    if abs(c) > abs(s):
        return "west" if c > 0 else "east"
    return "north" if s > 0 else "south"


def face_dir(dx, dz):
    if abs(dx) > abs(dz):
        return "east" if dx > 0 else "west"
    return "south" if dz > 0 else "north"


def line6(v, p0, p1, spec):
    """Linie aus Bloecken, die immer ueber Flaechen verbunden sind (keine Treppchen nur ueber Kanten)."""
    p0, p1 = np.array(p0, float), np.array(p1, float)
    n = int(np.abs(p1 - p0).sum() * 2) + 2
    cur = None
    for t in np.linspace(0, 1, n):
        c = np.round(p0 + (p1 - p0) * t).astype(int)
        if cur is not None:
            while (np.abs(c - cur) > 0).sum() > 1:
                ax = int(np.argmax(np.abs(c - cur)))
                cur[ax] += int(np.sign(c[ax] - cur[ax]))
                v.set(*cur, spec)
        cur = c.copy()
        v.set(*cur, spec)


def bezier(p, t):
    a, b, c, d = p
    u = 1 - t
    return a * u ** 3 + 3 * b * u * u * t + 3 * c * u * t * t + d * t ** 3


def column(v, x, z, y0, y1, broken=False, seed=0):
    rng = np.random.default_rng(seed)
    v.box(x - 1, y0, z - 1, x + 1, y0, z + 1, "chiseled_quartz_block")
    v.box(x, y0 + 1, z, x, y1 - 1, z, "quartz_pillar[axis=y]")
    if broken:
        cut = int(y0 + 2 + rng.integers(0, max(1, y1 - y0 - 3)))
        v.box(x, cut, z, x, y1 + 2, z, "air")
        return cut
    v.box(x - 1, y1, z - 1, x + 1, y1, z + 1, "chiseled_quartz_block")
    v.set(x, y1 + 1, z, "sea_lantern")
    return y1


def build():
    v = Vol(W, H, L, seed=31)
    v.rod = "prismarine_wall"
    chests = []
    R = np.sqrt((v.X - CX) ** 2.0 + (v.Z - CZ) ** 2.0)          # (W,1,L)
    A = np.arctan2(v.Z - CZ + 0.0, v.X - CX + 0.0)

    def ring(r0, r1, y0, y1):
        return (R > r0) & (R <= r1) & (v.Y >= y0) & (v.Y <= y1)

    def near_angle(a, half_w, r0, r1):
        """Maske: Zellen nahe am Strahl mit Winkel a (halbe Breite in Bloecken)."""
        da = np.angle(np.exp(1j * (A - a)))
        return (np.abs(np.sin(da)) * R <= half_w) & (np.cos(da) > 0) & (R >= r0) & (R <= r1)

    def yr(y0, y1):
        return (v.Y >= y0) & (v.Y <= y1)

    # ------------------------------------------------------------------ Insel + Unterwasser-Strebepfeiler
    v.fill(v.cyl(CX, CZ, RI, 0, S + 1), BASE)
    v.fill(v.cyl(CX, CZ, RI + 0.6, S - 5, S + 1, r_in=RI - 0.7), "dark_prismarine")
    for k in range(24):
        a = 2 * math.pi * k / 24 + math.pi / 24
        x, z = polar(a, RI + 1.4)
        x, z = int(round(x)), int(round(z))
        v.box(x - 1, 0, z - 1, x + 1, S - 1, z + 1, "dark_prismarine")
        sx, sz = polar(a, RI + 2.6)
        v.set(sx, S - 7, sz, "sea_lantern")
    v.fill(v.cyl(CX, CZ, RI + 3, S + 2, H - 1), "air")
    # Promenade aussen (Laufhoehe S+2) mit Gelaender und Lichtband
    v.fill(v.cyl(CX, CZ, RI, S + 1, S + 1, r_in=26.9), [("smooth_quartz", 3), ("calcite", 2)])
    v.fill(v.cyl(CX, CZ, RI, S + 1, S + 1, r_in=RI - 1.1), "dark_prismarine")
    v.fill(v.cyl(CX, CZ, 30.4, S + 1, S + 1, r_in=29.6), "prismarine_bricks")
    for k in range(32):
        x, z = polar(2 * math.pi * k / 32 + 0.05, 30.0)
        v.set(x, S + 1, z, "sea_lantern")
    v.fill(v.cyl(CX, CZ, RI + 0.35, S + 2, S + 2, r_in=RI - 0.65), WALLP)

    # ------------------------------------------------------------------ Platz (untere Etage, offen zum Himmel)
    v.fill(v.cyl(CX, CZ, 26.9, S + 2, S + 2), [("smooth_quartz", 5), ("calcite", 3)])
    v.fill(v.cyl(CX, CZ, 6.5, S + 2, S + 2, r_in=5.5), "dark_prismarine")
    v.fill(v.cyl(CX, CZ, 15.6, S + 2, S + 2, r_in=14.5), "prismarine_bricks")
    v.fill(v.cyl(CX, CZ, 9.6, S + 2, S + 2, r_in=8.6), "light_blue_glazed_terracotta[facing=north]")
    # Wasserkanal mit Leuchtsteinen am Grund
    v.fill(ring(10.4, 12.6, S + 1, S + 1), "prismarine")
    v.fill(ring(10.4, 12.6, S + 2, S + 2), "water")
    for k in range(12):
        x, z = polar(2 * math.pi * k / 12 + 0.13, 11.5)
        v.set(x, S + 1, z, "sea_lantern")
    # vier Wege von den Toren zur Mitte (ueber den Kanal), mit Leuchtsteinen im Boden
    for a in AXES:
        v.fill(near_angle(a, 2.5, 4.5, 27.5) & (v.Y == S + 2), "prismarine_bricks")
        v.fill(near_angle(a, 1.5, 4.5, 27.5) & (v.Y == S + 2), "smooth_quartz")
        for rr in range(7, 27, 4):
            x, z = polar(a, rr)
            v.set(x, S + 2, z, "sea_lantern")
    # Altar eben im Boden: Ring aus dunklem Prismarin, Goldblock auf einem Quarzsockel (1 hoch)
    v.fill(v.cyl(CX, CZ, 4.4, S + 2, S + 2), "dark_prismarine")
    v.fill(v.cyl(CX, CZ, 3.3, S + 2, S + 2), "prismarine_bricks")
    v.fill(v.cyl(CX, CZ, 1.6, S + 3, S + 3), "chiseled_quartz_block")
    v.set(CX, S + 4, CZ, "gold_block")
    for k in range(4):
        a = k * math.pi / 2 + math.pi / 4
        x, z = polar(a, 7.4)
        v.set(x, S + 2, z, "prismarine_bricks")
        v.box(int(round(x)), S + 3, int(round(z)), int(round(x)), S + 4, int(round(z)), WALLP)
        v.set(x, S + 5, z, "sea_lantern")

    # ------------------------------------------------------------------ Ringgebaeude (untere Etage)
    v.fill(ring(16.4, 25.9, S + 2, S + 2), "polished_diorite")
    v.fill(ring(25.9, 27.4, S + 2, S + 9), "prismarine_bricks")
    v.fill(ring(25.9, 27.4, S + 3, S + 3), "dark_prismarine")
    v.fill(ring(25.9, 27.4, S + 9, S + 9), "dark_prismarine")
    v.fill(ring(26.9, 27.6, S + 8, S + 8), "light_blue_glazed_terracotta[facing=north]")
    for k in range(16):                              # Pilaster an der Aussenwand
        v.fill(near_angle(k * math.pi / 8 + math.pi / 16, 0.6, 26.4, 27.8) & yr(S + 3, S + 9), "dark_prismarine")
    for k in range(8):                               # Fenster
        for off in (-0.16, 0.16):
            v.fill(near_angle(k * math.pi / 4 + off, 0.9, 25.6, 27.6) & yr(S + 5, S + 7), GLASS)
    # Innenwand der Raeume (r 19.5..20.5) mit Tueren, Trennwaende
    v.fill(ring(19.5, 20.5, S + 3, S + 9), [("prismarine_bricks", 3), ("prismarine", 1)])
    for k in range(8):
        a = k * math.pi / 4 + math.pi / 8
        v.fill(near_angle(a, 0.55, 20.0, 26.0) & yr(S + 3, S + 9), "prismarine_bricks")
    for k in range(8):
        v.fill(near_angle(k * math.pi / 4, 1.0, 18.5, 21.5) & yr(S + 3, S + 5), "air")
    # Saeulengang (r 17) mit Boegen
    for k in range(24):
        a = 2 * math.pi * k / 24
        x, z = polar(a, 17.0)
        x, z = int(round(x)), int(round(z))
        v.set(x, S + 3, z, "chiseled_quartz_block")
        v.box(x, S + 4, z, x, S + 8, z, "quartz_pillar[axis=y]")
    v.fill(ring(16.4, 17.6, S + 9, S + 9), "smooth_quartz")
    v.fill(ring(16.4, 17.6, S + 8, S + 8) & (np.abs(((A / (2 * math.pi) * 24) % 1.0) - 0.5) > 0.3), "smooth_quartz")
    # Decke = Boden der oberen Etage
    v.fill(ring(15.4, 28.0, S + 10, S + 10), [("smooth_quartz", 3), ("prismarine_bricks", 1)])
    v.fill(ring(15.4, 16.4, S + 10, S + 10), "dark_prismarine")
    v.fill(ring(21.6, 22.4, S + 10, S + 10), "prismarine_bricks")
    for k in range(16):
        x, z = polar(2 * math.pi * k / 16 + 0.2, 18.4)
        v.set(x, S + 9, z, "lantern[hanging=true,waterlogged=false]")
    for k in range(8):
        x, z = polar(k * math.pi / 4 + math.pi / 8 + 0.2, 23.2)
        v.set(x, S + 10, z, "sea_lantern")

    # ------------------------------------------------------------------ Vier Tore durch den Ring (Wege zur Mitte)
    for a in AXES:
        v.fill(near_angle(a, 2.5, 15.5, 28.6) & yr(S + 3, S + 7), "air")
        v.fill(near_angle(a, 2.5, 17.6, 25.9) & (v.Y == S + 2), "prismarine_bricks")
        v.fill(near_angle(a, 1.5, 17.6, 28.6) & (v.Y == S + 2), "smooth_quartz")
        c, s = round(math.cos(a)), round(math.sin(a))
        px, pz = -s, c                                # quer zum Tor
        for rr in (26, 27, 28):                       # Torrahmen + Bogen
            for side in (-3, 3):
                x, z = CX + c * rr + px * side, CZ + s * rr + pz * side
                v.box(x, S + 3, z, x, S + 7, z, "quartz_pillar[axis=y]")
            for w in range(-2, 3):
                x, z = CX + c * rr + px * w, CZ + s * rr + pz * w
                v.set(x, S + 8, z, "chiseled_quartz_block")
            for w in (-2, 2):
                x, z = CX + c * rr + px * w, CZ + s * rr + pz * w
                v.set(x, S + 7, z, stair("quartz", face_dir(px * w, pz * w), half="top"))
        for w in range(-2, 3):                        # Stufe vom Promenaden-Niveau aufs Tor
            x, z = CX + c * 28 + px * w, CZ + s * 28 + pz * w
            v.set(x, S + 2, z, stair("quartz", face_dir(-c, -s)))
        # Krone ueber dem Tor (auf dem Gelaender der oberen Etage)
        for side in (-3, 3):
            x, z = CX + c * 27 + px * side, CZ + s * 27 + pz * side
            v.box(x, S + 11, z, x, S + 13, z, "prismarine_bricks")
        for (w, h) in ((-3, 14), (-2, 14), (-1, 15), (0, 15), (1, 15), (2, 14), (3, 14)):
            x, z = CX + c * 27 + px * w, CZ + s * 27 + pz * w
            v.set(x, S + h, z, "chiseled_quartz_block")
        v.set(CX + c * 27, S + 16, CZ + s * 27, "sea_lantern")
        v.set(CX + c * 27, S + 17, CZ + s * 27, "dark_prismarine")
        # Torhalle: Sitzbaenke an den Seiten
        for rr in (21, 23):
            for side in (-2, 2):
                x, z = CX + c * rr + px * side, CZ + s * rr + pz * side
                v.set(x, S + 3, z, stair("prismarine_brick", face_dir(px * side, pz * side)))
    # Einrichtung der vier Raeume zwischen den Toren (je eine Beutetruhe)
    for j, k in enumerate((1, 3, 5, 7)):
        a = k * math.pi / 4
        f = face_to_center(a)
        x, z = polar(a + 0.12, 24.7)
        chests.append((int(round(x)), S + 3, int(round(z)), f))
        for off in (-0.14, -0.06):
            x2, z2 = polar(a + off, 24.9)
            v.set(x2, S + 3, z2, "barrel[facing=up,open=false]")
        x2, z2 = polar(a - 0.06, 24.9)
        v.set(x2, S + 4, z2, "barrel[facing=up,open=false]")
        if j == 0:          # Bibliothek
            for off in (-0.3, -0.22, 0.24, 0.3):
                xb, zb = polar(a + off, 25.0)
                v.box(int(round(xb)), S + 3, int(round(zb)), int(round(xb)), S + 4, int(round(zb)), "bookshelf")
            xl, zl = polar(a, 22.6)
            v.set(xl, S + 3, zl, f"lectern[facing={f},has_book=false,powered=false]")
        elif j == 1:        # Werkstatt
            for off, b in ((-0.3, "smithing_table"), (0.25, "anvil[facing=north]"), (0.32, "grindstone[face=floor,facing=north]")):
                xb, zb = polar(a + off, 24.6)
                v.set(xb, S + 3, zb, b)
        elif j == 2:        # Schrein mit Aquisitor
            xb, zb = polar(a - 0.28, 23.5)
            v.set(xb, S + 3, zb, "prismarine_bricks")
            v.set(xb, S + 4, zb, "conduit[waterlogged=false]")
            xb, zb = polar(a + 0.3, 23.5)
            v.set(xb, S + 3, zb, "sea_lantern")
        else:               # Kueche
            for off, b in ((-0.3, "smoker[facing=north,lit=false]"), (0.28, "cauldron"), (0.34, "crafting_table")):
                xb, zb = polar(a + off, 24.6)
                v.set(xb, S + 3, zb, b)
        if j != 0:
            x4, z4 = polar(a, 22.6)
            v.set(x4, S + 3, z4, "light_blue_carpet")

    # ------------------------------------------------------------------ Doppeltreppe (Nord) zur oberen Etage, Weg zum Nordtor dazwischen
    for i in range(8):
        z = CZ - 8 - i
        y = S + 3 + i
        for sgn in (-1, 1):
            for dx in (4, 5, 6, 7):
                x = CX + sgn * dx
                v.box(x, S + 2, z, x, y - 1, z, "smooth_quartz")
                v.set(x, y, z, stair("quartz", "north"))
                v.box(x, y + 1, z, x, y + 5, z, "air")
            for dx in (3, 8):
                x = CX + sgn * dx
                v.box(x, S + 2, z, x, y, z, "smooth_quartz")
                v.set(x, y + 1, z, WALLP)
                if dx == 3 and i % 3 == 1 and y - 2 > S + 2:
                    v.set(x, y - 2, z, "sea_lantern")
    v.box(CX - 8, S + 10, CZ - 17, CX + 8, S + 10, CZ - 16, "smooth_quartz")        # Absatz (Bruecke ueber dem Weg)
    v.box(CX - 8, S + 11, CZ - 17, CX + 8, S + 16, CZ - 16, "air")
    v.box(CX - 2, S + 11, CZ - 16, CX + 2, S + 11, CZ - 16, WALLP)                  # Gelaender ueber dem Weg
    v.box(CX - 2, S + 3, CZ - 17, CX + 2, S + 9, CZ - 8, "air")                      # Durchgang unter dem Absatz
    v.box(CX - 2, S + 2, CZ - 17, CX + 2, S + 2, CZ - 8, "smooth_quartz")
    v.set(CX, S + 9, CZ - 16, "lantern[hanging=true,waterlogged=false]")

    # ------------------------------------------------------------------ Obere Etage
    land = (np.abs(v.X - CX) <= 8) & (v.Z < CZ - 10)
    v.fill(ring(15.4, 16.4, S + 11, S + 11) & ~land, WALLP)
    v.fill(ring(27.0, 28.0, S + 11, S + 11), WALLP)
    for k in range(16):                              # Lichtsaeulen am inneren Gelaender
        a = 2 * math.pi * k / 16 + math.pi / 16
        x, z = polar(a, 16.0)
        x, z = int(round(x)), int(round(z))
        if abs(x - CX) <= 9 and z < CZ:
            continue
        v.box(x, S + 11, z, x, S + 12, z, WALLP)
        v.set(x, S + 13, z, "sea_lantern")
        v.set(x, S + 14, z, slab("dark_prismarine"))
    # Wasserbecken im Osten/Westen/Sueden (ueber den Toren)
    for a in (0.0, math.pi, math.pi / 2):
        x, z = polar(a, 22.0)
        x, z = int(round(x)), int(round(z))
        v.box(x - 3, S + 11, z - 3, x + 3, S + 11, z + 3, slab("prismarine_brick"))
        v.box(x - 2, S + 11, z - 2, x + 2, S + 11, z + 2, "air")
        v.box(x - 2, S + 9, z - 2, x + 2, S + 9, z + 2, "prismarine_bricks")
        v.box(x - 2, S + 10, z - 2, x + 2, S + 10, z + 2, "water")
        v.set(x, S + 9, z, "sea_lantern")
        v.set(x, S + 10, z, "sea_pickle[pickles=4,waterlogged=true]")
    # vier Zora-Haeuser mit Kuppeln (Diagonalen); Tuer zur Mitte
    for k, a in enumerate((math.pi / 4, 3 * math.pi / 4, 5 * math.pi / 4, 7 * math.pi / 4)):
        hx, hz = polar(a, 22.0)
        hx, hz = int(round(hx)), int(round(hz))
        v.fill(v.cyl(hx, hz, 4.2, S + 11, S + 15, r_in=3.2), "calcite")
        v.fill(v.cyl(hx, hz, 4.2, S + 11, S + 11, r_in=3.2), "prismarine_bricks")
        v.fill(v.cyl(hx, hz, 4.2, S + 13, S + 13, r_in=3.2) & (((v.X - hx) % 3 == 0) | ((v.Z - hz) % 3 == 0)), GLASS)
        v.fill(v.cyl(hx, hz, 3.2, S + 11, S + 15), "air")
        d = np.sqrt((v.X - hx) ** 2.0 + ((v.Y - (S + 15)) * 1.1) ** 2 + (v.Z - hz) ** 2.0)
        dome = (v.Y >= S + 16) & (d <= 4.6) & (d >= 3.4)
        ang = np.arctan2(v.Z - hz + 0.0, v.X - hx + 0.0)
        rib = np.abs(((ang / (2 * math.pi) * 8) % 1.0) - 0.5) > 0.38
        v.fill(dome & ~rib, "prismarine_bricks")
        v.fill(dome & rib, "dark_prismarine")
        v.fill((v.Y >= S + 16) & (d < 3.4), "air")
        top = S + 15 + int(4.6 / 1.1)
        v.set(hx, top + 1, hz, "dark_prismarine")
        v.set(hx, top + 2, hz, "sea_lantern")
        v.set(hx, top + 3, hz, "end_rod[facing=up]")
        v.set(hx, top - 1, hz, "lantern[hanging=true,waterlogged=false]")
        dx, dz = CX - hx, CZ - hz
        ln = math.hypot(dx, dz)
        for s_ in (3.4, 3.9, 4.3):
            v.box(int(round(hx + dx / ln * s_)), S + 11, int(round(hz + dz / ln * s_)),
                  int(round(hx + dx / ln * s_)), S + 12, int(round(hz + dz / ln * s_)), "air")
        v.box(hx - 1, S + 11, hz - 1, hx + 1, S + 11, hz + 1, "light_blue_carpet")
        bx, bz = hx - int(round(dx / ln * 2.4)), hz - int(round(dz / ln * 2.4))
        if k == 2:
            chests.append((bx, S + 11, bz, face_to_center(a)))
        else:
            v.set(bx, S + 11, bz, "barrel[facing=up,open=false]")

    # ------------------------------------------------------------------ Thron-Apsis (Nord): Muschel-Halbkuppel
    TX, TZ = CX, CZ - 19              # Mitte der Vorderkante
    RA = 9.3
    FY = S + 11                       # Laufhoehe oben
    v.fill((((v.X - TX) ** 2.0 + (v.Z - TZ) ** 2.0) <= (RA + 0.4) ** 2) & (v.Z <= TZ) & (v.Y == FY - 1), "smooth_quartz")
    dsh = np.sqrt((v.X - TX) ** 2.0 + ((v.Y - FY) / 1.35) ** 2 + (v.Z - TZ) ** 2.0)
    shell = (dsh <= RA) & (dsh >= RA - 1.3) & (v.Z <= TZ) & (v.Y >= FY)
    az = np.arctan2(-(v.Z - TZ) + 0.0, v.X - TX + 0.0)          # 0..pi von Ost ueber Nord nach West
    ribm = np.abs(((az / math.pi * 10) % 1.0) - 0.5) > 0.36
    v.fill((dsh < RA - 1.3) & (v.Z <= TZ) & (v.Y >= FY), "air")
    v.fill(shell & ~ribm, [("prismarine_bricks", 3), ("prismarine", 1)])
    v.fill(shell & ribm, "dark_prismarine")
    v.fill(shell & (v.Z == TZ), "chiseled_quartz_block")          # Bogen vorne
    for k in range(1, 10):                                         # Leuchtsteine in den Rippen
        a = math.pi * k / 10
        for hh in (0.35, 0.7):
            rr = (RA - 0.6) * math.cos(hh * math.pi / 2)
            y = FY + (RA - 0.6) * math.sin(hh * math.pi / 2) * 1.35
            v.set(TX + math.cos(a) * rr, y, TZ - math.sin(a) * rr, "sea_lantern")
    # Rueckenflosse auf der Kuppel
    crest = [np.array(p, float) for p in ((TX, FY + 12, TZ - 2), (TX, FY + 15, TZ - 4), (TX, FY + 16, TZ - 7), (TX, FY + 13, TZ - 9))]
    for t in np.linspace(0, 1, 60):
        p = bezier(crest, t)
        x, y, z = int(round(p[0])), int(round(p[1])), int(round(p[2]))
        col = v.a[x, :, z]
        sh = [yy for yy in range(FY, y) if col[yy] > AIR]
        y0 = (max(sh) + 1) if sh else y
        v.box(x, y0, z, x, y, z, "dark_prismarine")
        v.set(x, y, z, "prismarine")
    v.set(*bezier(crest, 0.0), "sea_lantern")
    # Saeulen vorne an der Apsis
    for side in (-1, 1):
        x = TX + side * 9
        v.box(x, FY, TZ, x, FY + 3, TZ, "quartz_pillar[axis=y]")
        v.set(x, FY + 4, TZ, "sea_lantern")
    # Podest in zwei Stufen, Thron mit Faecherlehne, Flossen-Fackeln, Becken links/rechts
    DX, DZ = TX, TZ - 5
    for (rr, y) in ((5.6, FY), (3.6, FY + 1)):
        m = (((v.X - DX) ** 2.0 + (v.Z - DZ) ** 2.0) <= rr ** 2) & (v.Y == y) & (v.Z <= TZ)
        v.fill(m, "prismarine_bricks" if y == FY else "dark_prismarine")
        for x in range(DX - 6, DX + 7):
            for z in range(DZ - 6, DZ + 7):
                d = math.hypot(x - DX, z - DZ)
                if rr - 1.0 < d <= rr and DZ - 1 <= z <= TZ:
                    v.set(x, y, z, stair("quartz", face_dir(DX - x, DZ - z)))
    v.box(TX - 1, FY, TZ + 1, TX + 1, FY, TZ + 3, "light_blue_carpet")
    v.set(TX, FY + 2, DZ - 1, stair("quartz", "north"))           # Sitz (Blick nach Sueden)
    for side in (-1, 1):
        v.set(TX + side, FY + 2, DZ - 1, "smooth_quartz")
        v.set(TX + side, FY + 3, DZ - 1, slab("smooth_quartz"))
    for x in range(TX - 4, TX + 5):                                 # Faecherlehne
        for y in range(FY + 2, FY + 9):
            d = math.hypot(x - TX, (y - (FY + 2)) * 0.9)
            if d <= 4.4:
                inner = "sea_lantern" if (x == TX and y == FY + 5) else "dark_prismarine"
                v.set(x, y, DZ - 2, "chiseled_quartz_block" if d > 3.5 else inner)
    for side in (-1, 1):
        x = TX + side * 4
        v.box(x, FY + 1, DZ, x, FY + 3, DZ, WALLP)
        v.set(x, FY + 4, DZ, "sea_lantern")
        bx_, bz_ = TX + side * 6, TZ - 2
        for x2 in range(bx_ - 2, bx_ + 3):
            for z2 in range(bz_ - 2, bz_ + 3):
                d = math.hypot(x2 - bx_, z2 - bz_)
                if d <= 1.6:
                    v.set(x2, FY, z2, "water")
                    v.set(x2, FY - 1, z2, "prismarine_bricks")
                elif d <= 2.6:
                    v.set(x2, FY, z2, "prismarine_bricks")
        v.set(bx_, FY - 1, bz_, "sea_lantern")
        v.set(bx_, FY, bz_, "sea_pickle[pickles=3,waterlogged=true]")
    chests.append((TX + 2, FY + 2, DZ - 1, "south"))
    v.set(TX - 2, FY + 2, DZ - 1, "barrel[facing=up,open=false]")

    # ------------------------------------------------------------------ Krone aus geschwungenen Flossen
    for k in range(16):                # zwischen Toren (0/90/180/270 Grad) und Zora-Haeusern (45/135/...)
        a = 2 * math.pi * k / 16 + math.pi / 16
        deg = math.degrees(a) % 360
        if 240 <= deg <= 300:          # Thron-Apsis
            continue
        broken = k == 7
        c, s = math.cos(a), math.sin(a)
        pts = [np.array((CX + c * r, y, CZ + s * r)) for (r, y) in ((27.6, S + 11), (31.0, S + 24), (28.0, S + 36), (20.0, S + 41))]
        tmax = 0.55 if broken else 1.0
        for t in np.linspace(0, tmax, int(90 * tmax) + 2):
            p = bezier(pts, t)
            wdt = 4.0 * (1 - t) ** 1.2 + 0.6
            for u in np.arange(0, wdt + 0.01, 0.5):
                q = p - np.array((c, 0, s)) * u
                b = "dark_prismarine" if u < 0.6 else ("prismarine_bricks" if u < wdt - 0.6 else "prismarine")
                v.set(q[0], q[1], q[2], b)
        if not broken:
            v.set(*bezier(pts, 1.0), "sea_lantern")
            v.set(*bezier(pts, 0.25), "sea_lantern")
    v.fill(v.cyl(CX, CZ, 20.6, S + 41, S + 41, r_in=19.4), "dark_prismarine")
    for k in range(0, 24, 2):
        x, z = polar(2 * math.pi * k / 24, 20.0)
        v.set(x, S + 41, z, "sea_lantern")

    # ------------------------------------------------------------------ Vier ueberdachte Bruecken mit Tortuermen
    for bi, a in enumerate(AXES):
        c, s = round(math.cos(a)), round(math.sin(a))
        px, pz = -s, c
        for rr in range(RI - 1, 50):
            for w in range(-3, 4):
                x, z = CX + c * rr + px * w, CZ + s * rr + pz * w
                v.box(x, S - 1, z, x, S, z, BASE)
                v.set(x, S + 1, z, "dark_prismarine" if abs(w) == 3 else ("prismarine_bricks" if abs(w) == 2 else "smooth_quartz"))
                v.box(x, S + 2, z, x, S + 6, z, "air")
                if abs(w) == 3:
                    v.set(x, S + 2, z, WALLP)
                    v.set(x, S + 6, z, "smooth_quartz")
                v.set(x, S + 7, z, "prismarine_bricks")
                if (rr - RI) % 6 == 2:
                    v.box(x, 0, z, x, S - 2, z, BASE)
            if (rr - RI) % 4 == 0:
                for w in (-3, 3):
                    x, z = CX + c * rr + px * w, CZ + s * rr + pz * w
                    v.box(x, S + 2, z, x, S + 6, z, "quartz_pillar[axis=y]")
                v.set(CX + c * rr, S + 6, CZ + s * rr, "lantern[hanging=true,waterlogged=false]")
            for w in (-4, 4):
                x, z = CX + c * rr + px * w, CZ + s * rr + pz * w
                v.set(x, S + 7, z, stair("dark_prismarine", face_dir(-px * w, -pz * w)))
            for w in (-1, 0, 1):
                x, z = CX + c * rr + px * w, CZ + s * rr + pz * w
                v.set(x, S + 8, z, slab("dark_prismarine"))
        tx, tz = CX + c * 55, CZ + s * 55
        v.fill(v.cyl(tx, tz, 5.6, 0, S + 1), BASE)
        round_tower(v, tx, tz, S + 2, 13, 5, wall="prismarine_bricks", trim="dark_prismarine", roof="dark_prismarine",
                    roof_h=7, light="sea_lantern", floor_block="smooth_quartz", tip="lightning_rod", batter=False)
        for rr in range(48, 61):                       # Durchgang durch den Turm
            for w in (-1, 0, 1):
                x, z = CX + c * rr + px * w, CZ + s * rr + pz * w
                v.box(x, S + 2, z, x, S + 5, z, "air")
                v.set(x, S + 1, z, "smooth_quartz")
        if bi in (0, 2):                               # Truhe im Ost- und Westturm
            chests.append((tx + px * 2, S + 2, tz + pz * 2, face_dir(-px, -pz)))

    # ------------------------------------------------------------------ versunkener Saeulenring im Meer
    rng = np.random.default_rng(3)
    NCOL = 32
    for k in range(NCOL):
        a = 2 * math.pi * k / NCOL + math.pi / NCOL
        x, z = polar(a, 43.0)
        x, z = int(round(x)), int(round(z))
        deg = math.degrees(a) % 90
        if deg < 10 or deg > 80 or math.hypot(x - 17, z - 20) < 13:
            continue
        v.box(x - 1, 0, z - 1, x + 1, S - 2, z + 1, BASE)
        column(v, x, z, S - 1, S + 12, broken=rng.random() < 0.4, seed=100 + k)

    # ------------------------------------------------------------------ Riesiger Dreizack (Nordwesten)
    bx, bz = 15, 18
    tilt = np.array([0.1, 1.0, 0.12]); tilt /= np.linalg.norm(tilt)
    base = np.array([bx, 0.0, bz])
    shaft_len = S + 30
    v.line(base, base + tilt * shaft_len, 1.6, [("dark_prismarine", 1), ("prismarine_bricks", 1)])
    head = base + tilt * shaft_len
    side = np.array([1.0, 0.0, -0.6]); side -= tilt * side.dot(tilt); side /= np.linalg.norm(side)
    v.line(head - side * 7, head + side * 7, 1.2, [("prismarine_bricks", 1)])
    for sgn in (-7, 0, 7):
        p = head + side * sgn
        ln = 16 if sgn == 0 else 12
        v.line(p, p + tilt * ln, 1.0, [("prismarine", 1), ("prismarine_bricks", 1)])
        tip = p + tilt * ln
        v.line(tip, tip + tilt * 3, 0.5, "sea_lantern")
        line6(v, tip - tilt * 2, tip - tilt * 5 + side * (2 if sgn >= 0 else -2), "prismarine_bricks")
    v.line(head - tilt * 3, head + tilt * 1, 2.2, "dark_prismarine")
    # Korallen und Seegurken am Grund
    for k in range(48):
        a = rng.random() * 2 * math.pi
        rr = RI + 4 + rng.random() * 18
        x, z = polar(a, rr)
        x, z = int(x), int(z)
        if not (3 <= x < W - 3 and 3 <= z < L - 3) or v.a[x, 2, z] > AIR:
            continue
        kind = rng.integers(3)
        if kind == 0:
            v.box(x, 0, z, x + int(rng.integers(3, 6)), 0, z, "quartz_pillar[axis=x]")
        elif kind == 1:
            hh = int(rng.integers(2, 6))
            v.box(x, 0, z, x, hh, z, "quartz_pillar[axis=y]")
            v.set(x, hh + 1, z, "sea_pickle[pickles=3,waterlogged=true]")
        else:
            for dx in range(-1, 2):
                for dz in range(-1, 2):
                    v.box(x + dx, 0, z + dz, x + dx, int(rng.integers(0, 3)), z + dz,
                          ["tube_coral_block", "brain_coral_block", "fire_coral_block", "horn_coral_block", "bubble_coral_block"][int(rng.integers(5))])
    m = np.isin(v.a, [v.b("prismarine_bricks"), v.b("prismarine")]) & (v.Y < S - 2) & (v.noise3(4, 9) > 0.62)
    v.a[m] = v.b("dark_prismarine")

    v.allow.add("chest")
    loot = []
    for (x, y, z, f) in chests:
        v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
        if v.a[x, y - 1, z] <= AIR:
            v.set(x, y - 1, z, "smooth_quartz")
        loot.append([int(x), int(y), int(z), "artifactsmp:poseidons_trident"])
    tour = [[CX, S + 2, 118], [CX, S + 2, 96], [CX, S + 3, CZ + 27], [CX, S + 3, CZ + 15], [CX, S + 3, CZ + 6]]
    return v, dict(META, gold=(CX, S + 4, CZ), loot=loot, tour=tour)
