"""Versunkene Akropolis (Poseidons Dreizack) - nach dem Vorbild von Zoras Reich (Zelda: Breath of the Wild):
runde Tempelstadt im Meer mit zwei Etagen um einen offenen Platz (Goldblock im Brunnen, freier Himmel fuer den
Beacon-Strahl), grosser Treppe zum Thronsaal, Zora-Haeusern mit Kuppeln, einer Krone aus geschwungenen Flossen,
ueberdachter Bruecke, versunkenem Saeulenring, riesigem Dreizack und einem gesunkenen Schiff mit Schatzkammer.
Grundflaeche hoechstens 120 x 120 Bloecke."""
import math

import numpy as np
from scipy import ndimage

from lib import Vol, AIR, VOID, stair, slab
from parts import round_tower

S = 44   # Schicht der Wasseroberflaeche (Welt-y = Meeresspiegel - 1)
META = dict(id="poseidons_trident", name="Sunken Acropolis", anchor="sea", ground=S, blend=0, sea_level_layer=S + 1,
            biomes=["warm_ocean", "lukewarm_ocean", "deep_lukewarm_ocean", "ocean", "deep_ocean", "cold_ocean", "deep_cold_ocean"], min_biome_score=0.9,
            weapon="Poseidons Dreizack")

BASE = [("prismarine_bricks", 4), ("dark_prismarine", 2), ("prismarine", 3)]
MARBLE = [("calcite", 4), ("smooth_quartz", 2), ("polished_diorite", 1)]
WALLP = "prismarine_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]"
GLASS = "light_blue_stained_glass"
TREASURE_GOLD = "gold_block#treasure"          # kein Altar-Goldblock (Java erkennt die Markierung)
TREASURE_DIA = "diamond_block#treasure"

W = L = 120
H = 104
CX, CZ = 50, 58          # Mitte der Tempelstadt (Goldblock)
RI = 33                  # Inselradius
L1 = S + 3               # Laufhoehe Platz / untere Etage
L2 = S + 11              # Laufhoehe obere Etage (Boden auf L2 - 1)


def polar(a, r):
    return CX + math.cos(a) * r, CZ + math.sin(a) * r


def face_to_center(a):
    """Blickrichtung eines Blocks, der bei Winkel a steht und zur Mitte zeigen soll."""
    c, s = math.cos(a), math.sin(a)
    if abs(c) > abs(s):
        return "west" if c > 0 else "east"
    return "north" if s > 0 else "south"


def column(v, x, z, y0, y1, broken=False, seed=0):
    rng = np.random.default_rng(seed)
    v.box(x - 1, y0, z - 1, x + 1, y0, z + 1, "chiseled_quartz_block")
    v.box(x, y0 + 1, z, x, y1 - 1, z, "quartz_pillar[axis=y]")
    if broken:
        cut = int(y0 + 2 + rng.integers(0, max(1, y1 - y0 - 3)))
        v.box(x, cut, z, x, y1 + 2, z, "air")
        return cut
    v.box(x - 1, y1, z - 1, x + 1, y1, z + 1, "chiseled_quartz_block")
    return y1


def line6(v, p0, p1, spec):
    """Linie aus Bloecken, die immer ueber Flaechen verbunden sind (keine Treppchen nur ueber Kanten)."""
    p0, p1 = np.array(p0, float), np.array(p1, float)
    n = int(np.abs(p1 - p0).sum() * 2) + 2
    cur = None
    for t in np.linspace(0, 1, n):
        c = np.round(p0 + (p1 - p0) * t).astype(int)
        if cur is not None:
            while (np.abs(c - cur) > 0).sum() > 1:          # erst eine Achse angleichen
                ax = int(np.argmax(np.abs(c - cur)))
                cur[ax] += int(np.sign(c[ax] - cur[ax]))
                v.set(*cur, spec)
        cur = c.copy()
        v.set(*cur, spec)


def bezier(p, t):
    a, b, c, d = p
    u = 1 - t
    return a * u ** 3 + 3 * b * u * u * t + 3 * c * u * t * t + d * t ** 3


# ====================================================================== Tempelstadt
def city(v, chests):
    R = np.sqrt((v.X - CX) ** 2.0 + (v.Z - CZ) ** 2.0)          # (W,1,L)
    A = np.arctan2(v.Z - CZ + 0.0, v.X - CX + 0.0)

    def ring(r0, r1, y0, y1):
        return (R > r0) & (R <= r1) & (v.Y >= y0) & (v.Y <= y1)

    def near_angle(a, half_w, r0, r1):
        """Maske: Zellen nahe am Strahl mit Winkel a (halbe Breite in Bloecken)."""
        da = np.angle(np.exp(1j * (A - a)))
        return (np.abs(np.sin(da)) * R <= half_w) & (np.cos(da) > 0) & (R >= r0) & (R <= r1)

    # ------------------------------------------------------------------ Insel + Unterwasser-Strebepfeiler
    v.fill(v.cyl(CX, CZ, RI, 0, S + 1), BASE)
    v.fill(v.cyl(CX, CZ, RI + 0.6, S - 5, S + 1, r_in=RI - 0.7), "dark_prismarine")
    for k in range(24):
        a = 2 * math.pi * k / 24
        x, z = polar(a, RI + 1.4)
        x, z = int(round(x)), int(round(z))
        v.box(x - 1, 0, z - 1, x + 1, S - 1, z + 1, "dark_prismarine")
        sx, sz = polar(a, RI + 2.6)
        v.set(sx, S - 7, sz, "sea_lantern")
    # alles ueber der Insel freiraeumen (z. B. Eisberge, Inseln im Meer)
    v.fill(v.cyl(CX, CZ, RI + 3, S + 2, H - 1), "air")
    # Promenade (aussen, Laufhoehe S+2) mit Gelaender
    v.fill(v.cyl(CX, CZ, RI, S + 1, S + 1, r_in=26.9), [("smooth_quartz", 3), ("calcite", 2)])
    v.fill(v.cyl(CX, CZ, RI, S + 1, S + 1, r_in=RI - 1.1), "dark_prismarine")
    v.fill(v.cyl(CX, CZ, 30.4, S + 1, S + 1, r_in=29.6), "prismarine_bricks")
    v.fill(v.cyl(CX, CZ, RI + 0.35, S + 2, S + 2, r_in=RI - 0.65), WALLP)
    # Treppen ins Wasser (Ost, West, Nord); im Sueden die Bruecke
    for a in (0.0, math.pi, -math.pi / 2):
        dx, dz = round(math.cos(a)), round(math.sin(a))
        f = {(1, 0): "west", (-1, 0): "east", (0, -1): "south"}[(dx, dz)]
        for i in range(4):
            for w in range(-2, 3):
                x = CX + dx * (RI - 1 + i) + (w if dz else 0)
                z = CZ + dz * (RI - 1 + i) + (w if dx else 0)
                v.box(x, S - 3, z, x, S - i, z, "prismarine_bricks")
                v.set(x, S + 1 - i, z, stair("quartz", f))
                v.box(x, S + 2 - i, z, x, S + 5, z, "air")

    # ------------------------------------------------------------------ Platz (untere Etage, offen zum Himmel)
    v.fill(v.cyl(CX, CZ, 26.9, S + 2, S + 2), [("smooth_quartz", 5), ("calcite", 3)])
    v.fill(v.cyl(CX, CZ, 6.5, S + 2, S + 2, r_in=5.5), "dark_prismarine")
    v.fill(v.cyl(CX, CZ, 15.6, S + 2, S + 2, r_in=14.5), "prismarine_bricks")
    v.fill(v.cyl(CX, CZ, 9.6, S + 2, S + 2, r_in=8.6), "light_blue_glazed_terracotta[facing=north]")
    # Wasserkanal im Ring (mit Leuchtsteinen am Grund), Uebergaenge im Osten/Westen/Sueden, im Norden die Treppe
    chan = ring(10.4, 12.6, S + 2, S + 2)
    v.fill(ring(10.4, 12.6, S + 1, S + 1), "prismarine")
    v.fill(chan, "water")
    for k in range(12):
        x, z = polar(2 * math.pi * k / 12 + 0.13, 11.5)
        v.set(x, S + 1, z, "sea_lantern")
    for a in (0.0, math.pi, math.pi / 2):
        m = near_angle(a, 1.5, 9.5, 13.5) & (v.Y == S + 2)
        v.fill(m, "smooth_quartz")
    v.fill(near_angle(-math.pi / 2, 4.6, 9.5, 13.5) & (v.Y == S + 2), "smooth_quartz")
    # Altar-Brunnen in der Mitte: Podest mit Goldblock, vier Flossen-Saeulen, Wasserring
    v.fill(v.cyl(CX, CZ, 4.4, S + 3, S + 3), "dark_prismarine")
    v.fill(v.cyl(CX, CZ, 3.3, S + 4, S + 4), "prismarine_bricks")
    v.fill(v.cyl(CX, CZ, 1.6, S + 5, S + 5), "chiseled_quartz_block")
    v.set(CX, S + 6, CZ, "gold_block")
    for k in range(4):
        a = k * math.pi / 2 + math.pi / 4
        x, z = polar(a, 7.4)
        v.set(x, S + 3, z, "prismarine_bricks")
        v.box(int(round(x)), S + 4, int(round(z)), int(round(x)), S + 5, int(round(z)), WALLP)
        v.set(x, S + 6, z, "sea_lantern")

    # ------------------------------------------------------------------ Ringgebaeude (untere Etage)
    v.fill(ring(16.4, 25.9, S + 2, S + 2), "polished_diorite")
    v.fill(ring(25.9, 27.4, S + 2, S + 9), "prismarine_bricks")
    v.fill(ring(25.9, 27.4, S + 3, S + 3), "dark_prismarine")
    v.fill(ring(25.9, 27.4, S + 9, S + 9), "dark_prismarine")
    # Fenster
    for k in range(8):
        for off in (-0.16, 0.16):
            v.fill(near_angle(k * math.pi / 4 + off, 0.9, 25.6, 27.6) & (v.Y >= S + 5) & (v.Y <= S + 7), GLASS)
    # Innenwand der Raeume (r 19.5..20.5) mit Tueren, Trennwaende zwischen den Raeumen
    v.fill(ring(19.5, 20.5, S + 3, S + 9), [("prismarine_bricks", 3), ("prismarine", 1)])
    for k in range(8):
        a = k * math.pi / 4 + math.pi / 8
        v.fill(near_angle(a, 0.55, 20.0, 26.0) & (v.Y >= S + 3) & (v.Y <= S + 9), "prismarine_bricks")
    for k in range(8):
        a = k * math.pi / 4
        v.fill(near_angle(a, 1.0, 18.5, 21.5) & (v.Y >= S + 3) & (v.Y <= S + 5), "air")
    # Saeulengang (r 17) mit Gebaelk
    for k in range(24):
        a = 2 * math.pi * k / 24
        x, z = polar(a, 17.0)
        x, z = int(round(x)), int(round(z))
        v.set(x, S + 3, z, "chiseled_quartz_block")
        v.box(x, S + 4, z, x, S + 8, z, "quartz_pillar[axis=y]")
    v.fill(ring(16.4, 17.6, S + 9, S + 9), "smooth_quartz")
    # Decke = Boden der oberen Etage
    v.fill(ring(15.4, 28.0, S + 10, S + 10), [("smooth_quartz", 3), ("prismarine_bricks", 1)])
    v.fill(ring(15.4, 16.4, S + 10, S + 10), "dark_prismarine")
    v.fill(ring(21.6, 22.4, S + 10, S + 10), "prismarine_bricks")
    # Haengelaternen im Saeulengang, Leuchtsteine in den Raumdecken
    for k in range(16):
        x, z = polar(2 * math.pi * k / 16 + 0.2, 18.4)
        v.set(x, S + 9, z, "lantern[hanging=true,waterlogged=false]")
    for k in range(8):
        x, z = polar(k * math.pi / 4, 23.2)
        v.set(x, S + 10, z, "sea_lantern")
    # Haupttor im Sueden (vom Bruecken-Ende durch den Ring auf den Platz)
    v.box(CX - 2, S + 3, CZ + 16, CX + 2, S + 7, CZ + 28, "air")
    v.box(CX - 3, S + 8, CZ + 26, CX + 3, S + 8, CZ + 28, "chiseled_quartz_block")
    for x in (CX - 3, CX + 3):
        v.box(x, S + 3, CZ + 26, x, S + 7, CZ + 28, "quartz_pillar[axis=y]")
    for x in range(CX - 2, CX + 3):
        v.set(x, S + 2, CZ + 28, stair("quartz", "north"))
    # Einrichtung der Raeume
    for k in range(8):
        a = k * math.pi / 4
        f = face_to_center(a)
        if k == 2:                    # Torhalle
            continue
        if k == 0:                    # Bibliothek
            for off in (-0.3, -0.22, 0.22, 0.3):
                x, z = polar(a + off, 25.0)
                v.box(int(round(x)), S + 3, int(round(z)), int(round(x)), S + 4, int(round(z)), "bookshelf")
            x, z = polar(a, 24.0)
            v.set(x, S + 3, z, f"lectern[facing={f},has_book=false,powered=false]")
        elif k == 4:                  # Werkstatt
            for off, b in ((-0.25, "smithing_table"), (0.0, "anvil[facing=north]"), (0.25, "grindstone[face=floor,facing=north]")):
                x, z = polar(a + off, 24.6)
                v.set(x, S + 3, z, b)
        elif k == 6:                  # kleiner Schrein mit Aquisitor (Conduit) - liegt hinter der grossen Treppe
            x, z = polar(a, 23.5)
            v.set(x, S + 3, z, "prismarine_bricks")
            v.set(x, S + 4, z, "conduit[waterlogged=false]")
            for off in (-0.2, 0.2):
                x2, z2 = polar(a + off, 23.5)
                v.set(x2, S + 3, z2, "sea_lantern")
        else:                         # Wohn-/Lagerraeume mit Beutetruhe
            x, z = polar(a + 0.12, 24.7)
            chests.append((int(round(x)), S + 3, int(round(z)), f))
            for off in (-0.14, -0.06):
                x2, z2 = polar(a + off, 24.9)
                v.set(x2, S + 3, z2, "barrel[facing=up,open=false]")
            x2, z2 = polar(a - 0.06, 24.9)
            v.set(x2, S + 4, z2, "barrel[facing=up,open=false]")
            x3, z3 = polar(a + 0.25, 24.3)
            v.set(x3, S + 3, z3, ["crafting_table", "smoker[facing=north,lit=false]", "loom[facing=north]", "cartography_table"][k // 2 % 4])
            x4, z4 = polar(a, 22.6)
            v.set(x4, S + 3, z4, "light_blue_carpet")

    # ------------------------------------------------------------------ Grosse Treppe (Nord) zur oberen Etage
    for i in range(8):
        z = CZ - 8 - i
        y = S + 3 + i
        for x in range(CX - 3, CX + 4):
            v.box(x, S + 2, z, x, y - 1, z, "smooth_quartz")
            v.set(x, y, z, stair("quartz", "north"))
            v.box(x, y + 1, z, x, y + 5, z, "air")
        for x in (CX - 4, CX + 4):
            v.box(x, S + 2, z, x, y, z, "smooth_quartz")
            v.set(x, y + 1, z, WALLP)
    v.box(CX - 4, S + 10, CZ - 17, CX + 4, S + 10, CZ - 16, "smooth_quartz")       # Absatz oben
    v.box(CX - 4, S + 11, CZ - 17, CX + 4, S + 16, CZ - 16, "air")

    # ------------------------------------------------------------------ Obere Etage
    land = (np.abs(v.X - CX) <= 4) & (v.Z < CZ)
    v.fill(ring(15.4, 16.4, S + 11, S + 11) & ~land, WALLP)
    v.fill(ring(27.0, 28.0, S + 11, S + 11), WALLP)
    # Lichtsaeulen am inneren Gelaender (Zora-Laternen)
    for k in range(16):
        a = 2 * math.pi * k / 16 + math.pi / 16
        x, z = polar(a, 16.0)
        x, z = int(round(x)), int(round(z))
        if abs(x - CX) <= 5 and z < CZ:
            continue
        v.box(x, S + 11, z, x, S + 12, z, WALLP)
        v.set(x, S + 13, z, "sea_lantern")
        v.set(x, S + 14, z, slab("dark_prismarine"))
    # Wasserbecken im Osten/Westen
    for a in (0.0, math.pi):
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
        for s in (3.4, 3.9, 4.3):
            v.box(int(round(hx + dx / ln * s)), S + 11, int(round(hz + dz / ln * s)),
                  int(round(hx + dx / ln * s)), S + 12, int(round(hz + dz / ln * s)), "air")
        v.box(hx - 1, S + 11, hz - 1, hx + 1, S + 11, hz + 1, "light_blue_carpet")
        bx, bz = hx - int(round(dx / ln * 2.4)), hz - int(round(dz / ln * 2.4))
        if k == 2:
            chests.append((bx, S + 11, bz, face_to_center(a)))
        else:
            v.set(bx, S + 11, bz, "barrel[facing=up,open=false]")
    # Thronsaal (Nord)
    X0, X1, Z0, Z1 = CX - 8, CX + 8, CZ - 26, CZ - 18
    v.box(X0, S + 10, Z0, X1, S + 10, Z1, "smooth_quartz")
    v.box(X0, S + 11, Z0, X1, S + 19, Z0, "prismarine_bricks")
    for x in (X0, X1):
        v.box(x, S + 11, Z0, x, S + 19, Z1, "prismarine_bricks")
        for z in range(Z0 + 2, Z1, 3):
            v.box(x, S + 13, z, x, S + 17, z, GLASS)
    for x in range(X0, X1 + 1, 4):
        v.box(x, S + 11, Z0, x, S + 19, Z0, "dark_prismarine")
    v.box(X0 + 1, S + 11, Z0 + 1, X1 - 1, S + 19, Z1, "air")
    for x in (CX - 7, CX - 3, CX + 3, CX + 7):
        v.box(x, S + 11, Z1, x, S + 19, Z1, "quartz_pillar[axis=y]")
    v.box(X0, S + 20, Z1, X1, S + 20, Z1, "chiseled_quartz_block")
    # Gewoelbe (2 Bloecke dick, Seitenwaende bis unter das Dach)
    yr_of = {}
    for x in range(X0 - 1, X1 + 2):
        dxn = (x - CX) / 9.0
        yr = S + 20 + int(round(5 * math.sqrt(max(0.0, 1 - dxn * dxn))))
        yr_of[x] = yr
        if x in (X0, X1):
            v.box(x, S + 20, Z0, x, yr, Z1, "prismarine_bricks")
        v.box(x, S + 20, Z0, x, yr - 2, Z0, "prismarine_bricks")
        v.box(x, S + 21, Z1, x, yr - 2, Z1, "prismarine_bricks")
        for z in range(Z0 - 1, Z1 + 2):
            b = "dark_prismarine" if z in (Z0 - 1, Z1 + 1) or (x - CX) % 4 == 0 else "prismarine_bricks"
            v.set(x, yr, z, b)
            if x not in (X0 - 1, X1 + 1):
                v.set(x, yr - 1, z, "prismarine_bricks")
    v.box(CX - 1, S + 22, Z1, CX + 1, S + 23, Z1, GLASS)
    # Flossen-Kamm auf dem Dach
    crest = [np.array(p, float) for p in ((CX, S + 25, Z1 + 1), (CX, S + 31, Z1 - 1), (CX, S + 34, Z0 + 3), (CX, S + 31, Z0 - 2))]
    prev = None
    for t in np.linspace(0, 1, 24):
        p = bezier(crest, t)
        if prev is not None:
            if t < 0.6:
                v.line(prev, p, 0.9, "dark_prismarine")
            line6(v, prev, p, "dark_prismarine")
        prev = p
    v.set(*crest[0], "sea_lantern")
    # Innen: Laeufer, Podest, Thron, Wappen (Fisch) an der Rueckwand, Truhe
    v.box(CX - 1, S + 11, Z0 + 4, CX + 1, S + 11, Z1, "light_blue_carpet")
    v.box(CX - 4, S + 11, Z0 + 1, CX + 4, S + 11, Z0 + 2, "prismarine_bricks")
    for x in range(CX - 4, CX + 5):
        v.set(x, S + 11, Z0 + 3, stair("prismarine_brick", "north"))
    v.set(CX, S + 12, Z0 + 1, stair("quartz", "north"))
    for x in (CX - 1, CX + 1):
        v.set(x, S + 12, Z0 + 1, "smooth_quartz")
        v.set(x, S + 13, Z0 + 1, slab("smooth_quartz"))
    v.box(CX - 1, S + 12, Z0, CX + 1, S + 15, Z0, "chiseled_quartz_block")       # Thronlehne in der Rueckwand
    for (dx, dy) in ((0, 0), (-1, 0), (1, 0), (0, 1), (0, -1), (-2, 0), (2, 1), (2, -1), (3, 2), (3, -2)):
        v.set(CX + dx, S + 17 + dy, Z0, "dark_prismarine")
    v.set(CX - 1, S + 17, Z0, "sea_lantern")
    chests.append((CX + 3, S + 12, Z0 + 1, "south"))
    v.set(CX - 3, S + 12, Z0 + 1, "barrel[facing=up,open=false]")
    for x in (CX - 4, CX + 4):
        v.set(x, S + 19, Z0 + 4, "lantern[hanging=true,waterlogged=false]")
        v.box(x, S + 20, Z0 + 4, x, yr_of[x] - 2, Z0 + 4, "iron_chain[axis=y,waterlogged=false]")

    # ------------------------------------------------------------------ Krone aus geschwungenen Flossen
    tips = []
    for k in range(12):
        a = 2 * math.pi * k / 12 + math.pi / 12
        deg = math.degrees(a) % 360
        if 240 <= deg <= 300:          # Thronsaal
            continue
        broken = k == 6
        c, s = math.cos(a), math.sin(a)
        pts = [np.array((CX + c * r, y, CZ + s * r)) for (r, y) in ((27.6, S + 11), (31.0, S + 24), (28.0, S + 36), (20.0, S + 41))]
        # flache Klinge: an jeder Stelle ein Querschnitt nach innen (breit unten, spitz oben)
        tmax = 0.55 if broken else 1.0
        for t in np.linspace(0, tmax, int(90 * tmax) + 2):
            p = bezier(pts, t)
            wdt = 4.0 * (1 - t) ** 1.2 + 0.6
            for u in np.arange(0, wdt + 0.01, 0.5):
                q = p - np.array((c, 0, s)) * u
                b = "dark_prismarine" if u < 0.6 else ("prismarine_bricks" if u < wdt - 0.6 else "prismarine")
                v.set(q[0], q[1], q[2], b)
        if not broken:
            tips.append(bezier(pts, 1.0))
            v.set(*bezier(pts, 1.0), "sea_lantern")
            v.set(*bezier(pts, 0.25), "sea_lantern")
    # Ring, der die Flossen-Spitzen verbindet (ueber dem Platz bleibt alles offen)
    v.fill(v.cyl(CX, CZ, 20.6, S + 41, S + 41, r_in=19.4), "dark_prismarine")
    for k in range(0, 24, 2):
        x, z = polar(2 * math.pi * k / 24, 20.0)
        v.set(x, S + 41, z, "sea_lantern")

    # ------------------------------------------------------------------ Ueberdachte Bruecke (Sued) + Torturm
    BZ0, BZ1 = CZ + RI - 1, 110
    for z in range(BZ0, BZ1 + 1):
        v.box(CX - 3, S - 1, z, CX + 3, S, z, BASE)
        v.box(CX - 2, S + 1, z, CX + 2, S + 1, z, "smooth_quartz")
        for x in (CX - 3, CX + 3):
            v.set(x, S + 1, z, "dark_prismarine")
            v.set(x, S + 2, z, WALLP)
        v.box(CX - 2, S + 2, z, CX + 2, S + 6, z, "air")
        if (z - BZ0) % 6 == 3:
            v.box(CX - 3, 0, z, CX + 3, S - 2, z + 1, BASE)
        if (z - BZ0) % 4 == 0:
            for x in (CX - 3, CX + 3):
                v.box(x, S + 2, z, x, S + 6, z, "quartz_pillar[axis=y]")
            v.set(CX, S + 6, z, "lantern[hanging=true,waterlogged=false]")
        v.box(CX - 3, S + 7, z, CX + 3, S + 7, z, "prismarine_bricks")
        v.set(CX - 4, S + 7, z, stair("dark_prismarine", "east"))
        v.set(CX + 4, S + 7, z, stair("dark_prismarine", "west"))
        v.box(CX - 1, S + 8, z, CX + 1, S + 8, z, slab("dark_prismarine"))
    v.box(CX - 3, S + 6, BZ0, CX + 3, S + 6, BZ1, "smooth_quartz")
    v.box(CX - 2, S + 6, BZ0, CX + 2, S + 6, BZ1, "air")
    for z in range(BZ0, BZ1 + 1, 4):
        v.set(CX, S + 6, z, "lantern[hanging=true,waterlogged=false]")
    TZ = 114
    v.fill(v.cyl(CX, TZ, 5.6, 0, S + 1), BASE)
    round_tower(v, CX, TZ, S + 2, 13, 5, wall="prismarine_bricks", trim="dark_prismarine", roof="dark_prismarine",
                roof_h=7, light="sea_lantern", floor_block="smooth_quartz", tip="lightning_rod", batter=False)
    v.box(CX - 1, S + 2, TZ - 6, CX + 1, S + 5, TZ + 6, "air")
    v.box(CX - 1, S + 1, TZ - 6, CX + 1, S + 1, TZ + 4, "smooth_quartz")

    # ------------------------------------------------------------------ versunkener Saeulenring im Meer
    rng = np.random.default_rng(3)
    NCOL = 30
    cpos = []
    for k in range(NCOL):
        a = 2 * math.pi * k / NCOL
        x, z = polar(a, 43.0)
        x, z = int(round(x)), int(round(z))
        deg = math.degrees(a) % 360
        skip = (deg >= 318 or deg <= 34) or (80 <= deg <= 100) or math.hypot(x - 17, z - 20) < 13
        cpos.append(None if skip else (x, z))
    tops = [S + 9 + (k % 3) * 4 for k in range(NCOL)]
    broken_l = [rng.random() < 0.45 for _ in range(NCOL)]
    for k, p in enumerate(cpos):
        if p is None:
            continue
        x, z = p
        v.box(x - 1, 0, z - 1, x + 1, S - 2, z + 1, BASE)
        column(v, x, z, S - 1, tops[k], broken=broken_l[k], seed=100 + k)
    for k in range(0, NCOL, 2):
        k2 = (k + 1) % NCOL
        if cpos[k] is None or cpos[k2] is None or broken_l[k] or broken_l[k2]:
            continue
        (x, z), (x2, z2) = cpos[k], cpos[k2]
        ty = max(tops[k], tops[k2])
        for kk, (cx_, cz_) in ((k, cpos[k]), (k2, cpos[k2])):
            v.box(cx_, tops[kk] + 1, cz_, cx_, ty, cz_, "quartz_pillar[axis=y]")
        v.line((x, ty + 1, z), (x2, ty + 1, z2), 0.5, "smooth_quartz")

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
    # Korallen und Seegurken am Grund rund um die Insel
    for k in range(36):
        a = rng.random() * 2 * math.pi
        rr = RI + 4 + rng.random() * 14
        x, z = polar(a, rr)
        x, z = int(x), int(z)
        if not (3 <= x < 92 and 3 <= z < L - 3) or v.a[x, 2, z] > AIR:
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
    # unten dunkler (Algen-Optik)
    m = np.isin(v.a, [v.b("prismarine_bricks"), v.b("prismarine")]) & (v.Y < S - 2) & (v.noise3(4, 9) > 0.62)
    v.a[m] = v.b("dark_prismarine")


# ====================================================================== Gesunkenes Schiff (Osten)
SX = 102            # Mittellinie
SZ0, SZ1 = 32, 80   # Bug (Norden) .. Heck (Sueden)
KB = S - 18         # Kiel (unterste Rumpfschicht)
DK = KB + 10        # Hauptdeck


def ship_hw(z):
    """halbe Rumpfbreite auf Deckhoehe"""
    t = (z - SZ0) / (SZ1 - SZ0)
    if t < 0.34:
        return 0.8 + 6.2 * math.sin(t / 0.34 * math.pi / 2) ** 0.75
    if t > 0.84:
        return 7.0 - (t - 0.84) / 0.16 * 1.8
    return 7.0


def ship(v, chests):
    rng = np.random.default_rng(77)
    PL, PL2 = "dark_oak_planks", "spruce_planks"
    W_, L_ = v.W, v.L
    # ------------------------------------------------------------------ Sandhuegel unter und um den Rumpf
    for z in range(SZ0 - 14, SZ1 + 15):
        for x in range(SX - 14, W_):
            zc = min(max(z, SZ0), SZ1)
            hw = ship_hw(zc) * 0.7
            dout = max(0.0, abs(x - SX) - hw) + max(0, SZ0 - z, z - SZ1)
            top = int(round(KB + 1 - dout * 1.1 + (rng.random() - 0.5)))
            edge = min(x, W_ - 1 - x, z, L_ - 1 - z)
            top = min(top, int(edge * 1.8))
            if top < 0:
                continue
            v.box(x, 0, z, x, top, z, "sand")
            v.box(x, 0, z, x, max(0, top - 3), z, "sandstone")
    # ------------------------------------------------------------------ Rumpf (Schale aus Planken, innen Wasser)
    hull = np.zeros(v.a.shape, bool)
    fore_top = {}
    for z in range(SZ0, SZ1 + 1):
        t = (z - SZ0) / (SZ1 - SZ0)
        top = DK + (2 if t < 0.2 else 0)
        fore_top[z] = top
        hw = ship_hw(z)
        for y in range(KB, top + 1):
            h = min(1.0, (y - KB) / (DK - KB))
            ww = hw * (0.28 + 0.72 * h ** 0.5)
            x0, x1 = int(math.ceil(SX - ww - 0.3)), int(math.floor(SX + ww + 0.3))
            hull[x0:x1 + 1, y, z] = True
    inner = ndimage.binary_erosion(hull, structure=np.ones((3, 3, 3), bool))
    inner[:, :KB + 1, :] = False
    shell = hull & ~inner
    # oben offen (Deck kommt separat)
    for z in range(SZ0, SZ1 + 1):
        shell[:, fore_top[z], z] &= ~inner[:, fore_top[z] - 1, z]
    v.a[shell] = v.b(PL)
    v.a[inner] = AIR
    # Bordwand oben: Scheuerleiste, unten etwas Bewuchs
    for z in range(SZ0, SZ1 + 1):
        for x in range(SX - 8, SX + 9):
            for y in (fore_top[z] - 1, fore_top[z]):
                if shell[x, y, z]:
                    v.a[x, y, z] = v.b("stripped_dark_oak_log[axis=z]")
            for y in range(KB, KB + 3):
                if shell[x, y, z] and rng.random() < 0.12:
                    v.a[x, y, z] = v.b(["brain_coral_block", "tube_coral_block", "horn_coral_block"][int(rng.integers(3))])
    # Kiel
    v.box(SX, KB - 1, SZ0 + 2, SX, KB - 1, SZ1 - 1, "stripped_dark_oak_log[axis=z]")
    # Spanten innen (sieht man durch das Leck)
    for z in range(SZ0 + 4, SZ1 - 2, 4):
        for x in range(SX - 8, SX + 9):
            for y in range(KB + 1, DK):
                if inner[x, y, z] and not inner[x - 1, y, z] or inner[x, y, z] and not inner[x + 1, y, z]:
                    v.a[x, y, z] = v.b("stripped_spruce_log[axis=y]")
    # Laderaum-Boden und Sand im Kielraum
    for z in range(SZ0 + 1, SZ1):
        for x in range(SX - 8, SX + 9):
            if inner[x, KB + 3, z]:
                v.a[x, KB + 3, z] = v.b(PL2)
            for y in (KB + 1, KB + 2):
                if inner[x, y, z]:
                    v.a[x, y, z] = v.b("sand")
    # Hauptdeck mit Loechern, Ladeluke; erhoehtes Vordeck
    for z in range(SZ0 + 1, SZ1):
        top = fore_top[z]
        for x in range(SX - 8, SX + 9):
            if inner[x, top - 1, z] or inner[x, min(top, DK) - 1, z]:
                if rng.random() < 0.06:
                    continue
                v.a[x, top, z] = v.b(PL2)
    v.box(SX - 1, DK, SZ0 + 28, SX + 1, DK, SZ0 + 31, "air")                     # Ladeluke
    # Reling
    for z in range(SZ0, SZ1 + 1):
        top = fore_top[z]
        for x in range(SX - 8, SX + 9):
            if shell[x, top, z] and v.a[x, top, z] != AIR and rng.random() < 0.85:
                v.set(x, top + 1, z, "dark_oak_fence[waterlogged=false]")
    # Leck backbord (Westseite) mittschiffs
    cz_, cy_ = SZ0 + 22, KB + 5
    for z in range(cz_ - 7, cz_ + 8):
        for y in range(KB + 1, DK + 1):
            for x in range(SX - 8, SX - 2):
                if not shell[x, y, z]:
                    continue
                d = ((z - cz_) / 6.5) ** 2 + ((y - cy_) / 3.8) ** 2
                if d + (rng.random() - 0.5) * 0.5 < 1.0:
                    v.a[x, y, z] = AIR
    for k in range(30):                                                    # Planken auf dem Grund
        x = SX - 9 - int(rng.integers(0, 5))
        z = cz_ + int(rng.integers(-8, 9))
        y = KB + 6
        while y > 0 and v.a[x, y - 1, z] <= AIR:
            y -= 1
        if 0 < y < S - 2:
            v.set(x, y, z, rng.choice(["dark_oak_slab[type=bottom,waterlogged=true]", "spruce_slab[type=bottom,waterlogged=true]", "dark_oak_planks"]))
    # ------------------------------------------------------------------ Achterkastell mit Kapitaenskajuete
    CZ0 = SZ1 - 9
    for z in range(CZ0, SZ1 + 1):
        hw = ship_hw(z)
        for x in range(SX - 8, SX + 9):
            if abs(x - SX) > hw + 0.3:
                continue
            edge = abs(x - SX) > hw - 0.9 or z in (CZ0, SZ1)
            for y in range(DK + 1, DK + 6):
                v.set(x, y, z, PL if edge else "air")
            v.set(x, DK + 6, z, PL2)
            if edge:
                v.set(x, DK + 7, z, "dark_oak_fence[waterlogged=false]")
    for z in range(CZ0 + 2, SZ1 - 1, 3):                                       # Fenster seitlich
        for sx in (-1, 1):
            x = int(round(SX + sx * ship_hw(z)))
            for y in (DK + 3, DK + 4):
                v.set(x, y, z, "glass" if rng.random() < 0.6 else "air")
    for x in range(SX - 4, SX + 5, 2):                                       # Heckfenster
        v.box(x, DK + 2, SZ1, x, DK + 4, SZ1, "glass" if x != SX else "air")
    v.box(SX, DK + 1, CZ0, SX, DK + 2, CZ0, "air")                             # Tuer zum Deck
    v.box(SX - 1, DK + 4, CZ0, SX + 1, DK + 5, CZ0, PL)
    # Einrichtung: Tisch, Fass, Laterne, Kapitaenstruhe
    v.set(SX - 2, DK + 1, SZ1 - 4, "spruce_fence[waterlogged=false]")
    v.set(SX - 2, DK + 2, SZ1 - 4, slab("spruce"))
    v.set(SX - 2, DK + 1, SZ1 - 2, "barrel[facing=up,open=false]")
    v.set(SX, DK + 5, SZ1 - 3, "lantern[hanging=true,waterlogged=false]")
    chests.append((SX + 3, DK + 1, SZ1 - 2, "west"))
    # ------------------------------------------------------------------ Schatzkammer im Laderaum unter dem Kastell
    TZ0, TZ1 = SZ1 - 8, SZ1 - 2
    for z in range(TZ0 - 1, TZ1 + 1):
        for x in range(SX - 5, SX + 6):
            for y in range(KB + 4, DK):
                if not inner[x, y, z]:
                    continue
                wall = z == TZ0 - 1 or abs(x - SX) == 5
                v.a[x, y, z] = v.b(PL2) if wall else AIR
    v.box(SX, KB + 4, TZ0 - 1, SX, KB + 5, TZ0 - 1, "air")                     # Durchgang vom Laderaum
    hoard = []
    for x in range(SX - 2, SX + 2):
        for z in range(TZ0 + 1, TZ0 + 4):
            for y in (KB + 4, KB + 5):
                hoard.append((x, y, z))
    rng.shuffle(hoard)
    upper = [p for p in hoard if p[1] == KB + 5]
    dia = set(map(tuple, upper[:6]))
    for p in hoard:
        v.set(*p, TREASURE_DIA if tuple(p) in dia else TREASURE_GOLD)
    chests.append((SX + 3, KB + 4, TZ0 + 2, "west"))
    v.set(SX, DK - 1, TZ0 + 2, "lantern[hanging=true,waterlogged=false]")
    v.set(SX - 4, KB + 4, TZ1 - 1, "barrel[facing=up,open=false]")
    v.set(SX - 4, KB + 4, TZ0, "barrel[facing=up,open=false]")
    # Laderaum vorn: Faesser, Schutt
    for k in range(14):
        z = SZ0 + 8 + int(rng.integers(0, 28))
        x = SX + int(rng.integers(-4, 5))
        if inner[x, KB + 4, z] and v.a[x, KB + 4, z] == AIR:
            v.set(x, KB + 4, z, "barrel[facing=up,open=false]")
            if rng.random() < 0.4 and inner[x, KB + 5, z]:
                v.set(x, KB + 5, z, "barrel[facing=up,open=false]")
    # ------------------------------------------------------------------ Masten, Rahen, zerrissene Segel
    MAST = "stripped_spruce_log[axis=y]"
    YARD = "stripped_spruce_log[axis=x]"

    def sail(z, y_top, y_bot, half):
        cells = set()
        for y in range(y_bot, y_top + 1):
            for x in range(SX - half, SX + half + 1):
                if y == y_top or rng.random() < 0.8 - 0.08 * (y_top - y):
                    cells.add((x, y))
        # nur Stuecke, die (ueber Flaechen) an der Rah haengen - keine losen Fetzen
        keep, todo = set(), [c for c in cells if c[1] == y_top]
        while todo:
            c = todo.pop()
            if c in keep:
                continue
            keep.add(c)
            for d in ((1, 0), (-1, 0), (0, -1), (0, 1)):
                n = (c[0] + d[0], c[1] + d[1])
                if n in cells and n not in keep:
                    todo.append(n)
        for (x, y) in keep:
            v.set(x, y, z + 1, "white_wool" if rng.random() < 0.8 else "light_gray_wool")

    # Fockmast (abgebrochen, liegt schraeg im Sand)
    fz = SZ0 + 11
    v.box(SX, KB + 1, fz, SX, DK + 9, fz, MAST)
    line6(v, (SX - 1, DK + 9, fz), (SX - 13, KB + 2, fz - 6), "stripped_spruce_wood[axis=y]")
    # Grossmast (steht, ragt aus dem Wasser) mit Ausguck
    mz = SZ0 + 25
    v.box(SX, KB + 1, mz, SX, DK + 25, mz, MAST)
    for (yy, half) in ((DK + 8, 6), (DK + 16, 4)):
        v.box(SX - half, yy, mz, SX + half, yy, mz, YARD)
        sail(mz, yy, yy - 5 if half == 6 else yy - 4, half - 1)
    v.box(SX - 1, DK + 20, mz - 1, SX + 1, DK + 20, mz + 1, slab("spruce"))
    for (dx, dz) in ((-1, -1), (0, -1), (1, -1), (-1, 1), (0, 1), (1, 1), (-1, 0), (1, 0)):
        v.set(SX + dx, DK + 21, mz + dz, "spruce_fence[waterlogged=false]")
    v.set(SX, DK + 20, mz, MAST)
    # Besanmast durch das Kastell
    bz_ = SZ1 - 5
    v.box(SX, DK + 1, bz_, SX, DK + 17, bz_, MAST)
    v.box(SX - 3, DK + 13, bz_, SX + 3, DK + 13, bz_, YARD)
    sail(bz_, DK + 13, DK + 9, 2)
    # Bugspriet
    line6(v, (SX, fore_top[SZ0 + 1] + 1, SZ0 + 1), (SX, fore_top[SZ0 + 1] + 6, SZ0 - 6), "stripped_spruce_wood[axis=z]")
    # Seegras/Seegurken rundherum
    for k in range(40):
        x = SX + int(rng.integers(-13, 14))
        z = int(rng.integers(SZ0 - 6, SZ1 + 7))
        if not (0 <= x < W_ and 0 <= z < L_):
            continue
        y = S - 2
        while y > 0 and v.a[x, y - 1, z] <= AIR:
            y -= 1
        if y <= 0 or v.a[x, y, z] > AIR or y >= S - 3:
            continue
        below = v.pal[v.a[x, y - 1, z]]
        if "sand" in below:
            v.set(x, y, z, "sea_pickle[pickles=2,waterlogged=true]" if rng.random() < 0.3 else "seagrass")


def build():
    v = Vol(W, H, L, seed=31)
    v.rod = "prismarine_wall"
    chests = []
    city(v, chests)
    ship(v, chests)
    v.allow.add("chest")
    v.allow.add("diamond_block#treasure")
    loot = []
    for (x, y, z, f) in chests:
        v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
        if v.a[x, y - 1, z] <= AIR:
            v.set(x, y - 1, z, "smooth_quartz")
        loot.append([int(x), int(y), int(z), "artifactsmp:poseidons_trident"])
    tour = [[CX, S + 2, 117], [CX, S + 2, 100], [CX, S + 3, CZ + 27], [CX, S + 3, CZ + 15], [CX, S + 3, CZ + 6]]
    return v, dict(META, gold=(CX, S + 6, CZ), loot=loot, tour=tour)
