"""Die Verschlungene Stadt (Shadow Blade): eine riesige, erweiterte Uralte Stadt tief unter der Erde (190x190, 50 hoch),
nur im Tiefen Dunkel. Aufgebaut wie eine echte Uralte Stadt, aber groesser: alle Strassen (Wollteppiche, Torboegen,
Seelenlaternen) fuehren sternfoermig zum Platz in der Mitte, wo der Goldblock unter einem Lichtschacht liegt. Dahinter
das grosse Portal mit Waechter-Statuen. Dazwischen Kammern, Baracken, Lager aus Wolle, Wachtuerme, Obelisken,
Sculk-Ruinen, eine Eiskammer, ein Abgrund-Ring mit Bruecken und Ringstrassen. Vier eingestuerzte Tuerme ragen an der
Oberflaeche aus dem Boden; ihre Wendeltreppen fuehren hinab in die Stadt."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab, underpin

CITY_Y = -58           # Welt-y der untersten Schicht
H_CITY = 50
STEP = 2 * math.pi / 16  # Wendeltreppe: Winkel pro Hoehenblock (absolut, damit Stadt + Schacht zusammenpassen)
TOWER_R = 6

META = dict(id="shadow_blade", name="Engulfed City", no_light=True, anchor="absolute", y=CITY_Y, blend=0,
            biomes=["deep_dark"], biome_y=CITY_Y + 12, min_biome_score=0.6, avoid_vanilla="ancient_city", avoid_distance=260,
            weapon="Shadow Blade")

DEEP = [("deepslate_bricks", 5), ("cracked_deepslate_bricks", 2), ("deepslate_tiles", 2), ("cracked_deepslate_tiles", 1), ("polished_deepslate", 1)]
WALLPOST = "deepslate_tile_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]"
CHEST = "chest[facing=%s,type=single,waterlogged=false]"


def spiral(v, cx, cz, r, l0, l1, y_abs0):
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


# ---------------------------------------------------------------------- Module (wie die Bauteile einer echten Uralten Stadt)
def m_chamber(v, x0, z0, w, d, l0, rng):
    """Kammer mit Gewoelbedach, Truhe an der Rueckwand."""
    hgt = int(rng.integers(6, 10))
    v.box(x0, l0, z0, x0 + w - 1, l0 + hgt, z0 + d - 1, DEEP)
    v.box(x0 + 1, l0 + 1, z0 + 1, x0 + w - 2, l0 + hgt - 1, z0 + d - 2, "air")
    v.box(x0 + 1, l0, z0 + 1, x0 + w - 2, l0, z0 + d - 2, "dark_oak_planks")
    v.box(x0 + 1, l0 + 1, z0 + 1, x0 + w - 2, l0 + 1, z0 + d - 2, ["gray_carpet", "light_gray_carpet"][int(rng.integers(2))])
    for i in range(3):
        v.box(x0 + i, l0 + hgt + 1 + i, z0, x0 + w - 1 - i, l0 + hgt + 1 + i, z0 + d - 1,
              "deepslate_tiles" if i < 2 else "deepslate_tile_slab[type=bottom,waterlogged=false]")
    mx = x0 + w // 2
    v.box(mx - 1, l0 + 1, z0, mx + 1, l0 + 4, z0, "air")
    v.box(mx - 1, l0 + 1, z0 + d - 1, mx + 1, l0 + 4, z0 + d - 1, "air")
    for z in range(z0 + 2, z0 + d - 2, 3):
        v.box(x0, l0 + 3, z, x0, l0 + 4, z, "air"); v.box(x0 + w - 1, l0 + 3, z, x0 + w - 1, l0 + 4, z, "air")
    v.set(mx, l0 + hgt - 1, z0 + d // 2, "soul_lantern[hanging=true,waterlogged=false]")
    v.set(x0 + 1, l0 + 2, z0 + 1, "candle[candles=4,lit=true,waterlogged=false]")
    v.set(x0 + w - 2, l0 + 1, z0 + d - 2, "barrel[facing=up,open=false]")
    if rng.random() < 0.15:
        v.box(x0 + 1, l0 + 1, z0 + d // 2, x0 + 1, l0 + 2, z0 + d // 2, "cobweb")
    if rng.random() < 0.25:
        v.ruin(x0 + w / 2, l0 + hgt, z0 + d / 2, max(w, d) * 0.45, seed=int(x0 * 7 + z0), rubble=0.3, floor_y=l0)
    if v.is_solid(x0 + 1, l0, z0 + d - 2):
        v.set(x0 + 1, l0 + 1, z0 + d - 2, CHEST % "east")
    if rng.random() < 0.5 and v.is_solid(x0 + w - 2, l0, z0 + 1) and v.a[x0 + w - 2, l0 + 1, z0 + 1] <= AIR:
        v.set(x0 + w - 2, l0 + 1, z0 + 1, CHEST % "west")


def m_barracks(v, x0, z0, w, d, l0, rng):
    """Baracke: kleine Portal-Silhouette als Fassade, dahinter ein Raum mit Truhe (wie in der echten Stadt)."""
    w, d = 11, 9
    v.box(x0, l0, z0, x0 + w - 1, l0 + 8, z0 + d - 1, DEEP)
    v.box(x0 + 1, l0 + 1, z0 + 1, x0 + w - 2, l0 + 7, z0 + d - 2, "air")
    v.box(x0 + 1, l0, z0 + 1, x0 + w - 2, l0, z0 + d - 2, "deepslate_tiles")
    cx = x0 + w // 2
    for (dx, dy) in ((-3, 0), (-3, 1), (-3, 2), (-3, 3), (-3, 4), (3, 0), (3, 1), (3, 2), (3, 3), (3, 4), (-2, 5), (2, 5), (-1, 6), (0, 6), (1, 6), (-4, 4), (4, 4), (-5, 5), (5, 5)):
        v.set(cx + dx, l0 + 1 + dy, z0 + d - 1, "reinforced_deepslate")
    v.box(cx - 2, l0 + 1, z0 + d - 1, cx + 2, l0 + 5, z0 + d - 1, "air")
    v.box(x0, l0 + 9, z0, x0 + w - 1, l0 + 9, z0 + d - 1, "deepslate_tile_slab[type=bottom,waterlogged=false]")
    v.set(cx, l0 + 1, z0 + 1, CHEST % "south")
    v.set(x0 + w - 2, l0 + 1, z0 + 1, CHEST % "south")
    v.set(x0 + 1, l0 + 1, z0 + 1, "sculk_sensor[sculk_sensor_phase=inactive,power=0,waterlogged=false]")
    v.set(cx, l0 + 6, z0 + d // 2, "soul_lantern[hanging=true,waterlogged=false]")


def m_camp(v, x0, z0, w, d, l0, rng, face="south"):
    """Lager: Zelt aus blauer/tuerkiser Wolle, Eingang zur naechsten Strasse, Seelenlagerfeuer davor, zwei Truhen im Zelt."""
    w, d = 9, 9

    def P(u, t):            # lokale Koordinaten (u quer, t von hinten 0 nach vorne 8) -> Welt
        if face == "south":
            return x0 + u, z0 + t
        if face == "north":
            return x0 + 8 - u, z0 + 8 - t
        if face == "east":
            return x0 + t, z0 + 8 - u
        return x0 + 8 - t, z0 + u

    def S(u, y, t, b):
        x, z = P(u, t)
        v.set(x, y, z, b)
    side = {"south": ("east", "west"), "north": ("west", "east"), "east": ("north", "south"), "west": ("south", "north")}[face]
    v.box(x0, l0, z0, x0 + w - 1, l0, z0 + d - 1, "polished_deepslate")
    cols = ["blue_wool", "cyan_wool", "light_blue_wool"]
    for t in range(1, 8):                       # Zeltbahnen (A-Form), Firstlinie laeuft zum Eingang
        for i in range(5):
            S(i, l0 + 1 + i, t, cols[i % 3])
            S(8 - i, l0 + 1 + i, t, cols[i % 3])
    for i in range(4):                          # Rueckwand geschlossen
        for y in range(l0 + 1, l0 + 2 + i):
            S(i + 1, y, 1, "light_blue_wool"); S(7 - i, y, 1, "light_blue_wool")
    for u in (1, 2, 6, 7):                      # Eingangsplanen vorne seitlich zugeklappt
        for y in range(l0 + 1, l0 + 1 + min(u, 8 - u)):
            S(u, y, 7, "cyan_wool")
    for t in (0, 8):                            # Zeltstangen vorne und hinten, oben mit Laterne
        S(4, l0 + 1, t, "dark_oak_fence"); S(4, l0 + 2, t, "dark_oak_fence")
    S(4, l0 + 3, 8, "soul_lantern[hanging=false,waterlogged=false]")
    for t in range(2, 7):
        S(4, l0 + 1, t, "blue_carpet" if t % 2 else "cyan_carpet")
    S(2, l0 + 1, 3, "light_gray_carpet"); S(2, l0 + 1, 4, "light_gray_carpet")
    S(3, l0 + 1, 2, CHEST % face)
    S(5, l0 + 1, 2, CHEST % face)
    S(6, l0 + 1, 3, "barrel[facing=up,open=false]")
    S(6, l0 + 2, 3, "candle[candles=2,lit=true,waterlogged=false]")
    # vor dem Zelt: Seelenlagerfeuer mit zwei Baumstamm-Baenken
    x, z = P(2, 8)
    v.set(x, l0 + 1, z, "soul_campfire[facing=north,lit=true,signal_fire=false,waterlogged=false]")
    ax = "x" if face in ("south", "north") else "z"
    S(1, l0 + 1, 8, f"stripped_dark_oak_log[axis={'z' if ax == 'x' else 'x'}]")
    S(6, l0 + 1, 8, "barrel[facing=up,open=false]")


def m_watchtower(v, x0, z0, w, d, l0, rng):
    """Wachturm mit zwei Ebenen und Leiter, Truhen auf beiden Ebenen."""
    s = 7
    hh = 16
    v.box(x0, l0, z0, x0 + s - 1, l0 + hh, z0 + s - 1, DEEP)
    v.box(x0 + 1, l0 + 1, z0 + 1, x0 + s - 2, l0 + hh - 1, z0 + s - 2, "air")
    v.box(x0 + 1, l0 + 8, z0 + 1, x0 + s - 2, l0 + 8, z0 + s - 2, "dark_oak_planks")
    v.box(x0 + 3, l0 + 1, z0, x0 + 3, l0 + 3, z0, "air")
    for y in range(l0 + 1, l0 + hh):
        v.set(x0 + 1, y, z0 + s - 2, "ladder[facing=north,waterlogged=false]")
    v.box(x0 + 1, l0 + hh, z0 + 1, x0 + s - 2, l0 + hh, z0 + s - 2, "polished_deepslate")
    v.set(x0 + 1, l0 + hh, z0 + s - 2, "air")
    for (x, z) in ((x0, z0), (x0 + s - 1, z0), (x0, z0 + s - 1), (x0 + s - 1, z0 + s - 1)):
        v.box(x, l0 + hh + 1, z, x, l0 + hh + 2, z, WALLPOST)
        v.set(x, l0 + hh + 3, z, "soul_lantern[hanging=false,waterlogged=false]")
    for y in (l0 + 4, l0 + 12):
        v.box(x0 + 3, y, z0 + s - 1, x0 + 3, y + 1, z0 + s - 1, "air")
        v.box(x0 + s - 1, y, z0 + 3, x0 + s - 1, y + 1, z0 + 3, "air")
    v.set(x0 + s - 2, l0 + hh + 1, z0 + 1, CHEST % "west")
    v.set(x0 + s - 2, l0 + 9, z0 + 1, CHEST % "west")          # zweite Truhe auf der mittleren Ebene
    v.set(x0 + 3, l0 + 7, z0 + 3, "soul_lantern[hanging=true,waterlogged=false]")


def m_obelisk(v, x0, z0, w, d, l0, rng, ceil):
    """Grosse Saeule bis fast an die Hoehlendecke, mit Seelenlaternen und Schaedel."""
    top = min(l0 + 22, ceil - 2)
    v.box(x0, l0, z0, x0 + 4, l0 + 1, z0 + 4, "polished_deepslate")
    v.box(x0 + 1, l0 + 2, z0 + 1, x0 + 3, top, z0 + 3, DEEP)
    v.box(x0, top - 2, z0, x0 + 4, top - 1, z0 + 4, "chiseled_deepslate")
    for (x, z) in ((x0 + 2, z0 - 1), (x0 + 2, z0 + 5), (x0 - 1, z0 + 2), (x0 + 5, z0 + 2)):
        v.set(x, l0 + 1, z, "soul_lantern[hanging=false,waterlogged=false]")
        v.set(x, top - 3, z, "soul_lantern[hanging=true,waterlogged=false]")
    cx_, cz_ = [(x0, z0), (x0 + 4, z0), (x0, z0 + 4), (x0 + 4, z0 + 4)][int(rng.integers(4))]
    v.set(cx_, l0 + 2, cz_, "skeleton_skull[powered=false,rotation=%d]" % int(rng.integers(16)))    # auf der Sockelecke
    if rng.random() < 0.4:
        v.set(x0 + 4 if cx_ == x0 else x0, l0 + 2, z0 + 2, CHEST % ("west" if cx_ == x0 else "east"))


def m_ruin(v, x0, z0, w, d, l0, rng):
    """Sculk-ueberwucherte Ruine: Mauerreste, Katalysator, Kreischer, manchmal eine Truhe im Schutt."""
    for k in range(4):
        x = x0 + int(rng.integers(0, w - 3)); z = z0 + int(rng.integers(0, d - 3))
        if rng.random() < 0.5:
            v.box(x, l0, z, x + int(rng.integers(3, 7)), l0 + int(rng.integers(2, 6)), z, DEEP)
        else:
            v.box(x, l0, z, x, l0 + int(rng.integers(2, 6)), z + int(rng.integers(3, 7)), DEEP)
    v.fill(v.rect(x0, z0, x0 + w - 1, z0 + d - 1) & (v.Y == l0 - 1) & (v.noise3(3, int(x0 + z0)) > 0.45), "sculk", only="solid")
    v.set(x0 + w // 2, l0, z0 + d // 2, "sculk_catalyst")
    v.set(x0 + 1, l0, z0 + d - 2, "sculk_shrieker[can_summon=true,shrieking=false,waterlogged=false]")
    if rng.random() < 0.5:
        v.set(x0 + w - 2, l0, z0 + 1, CHEST % "north")


def m_icebox(v, x0, z0, w, d, l0, rng):
    """Eiskammer wie in der echten Stadt: Packeis, Schnee, Kuehltruhe mit eigener Beutetabelle."""
    w, d = 11, 11
    v.box(x0, l0, z0, x0 + w - 1, l0 + 7, z0 + d - 1, DEEP)
    v.box(x0 + 1, l0 + 1, z0 + 1, x0 + w - 2, l0 + 6, z0 + d - 2, "air")
    v.box(x0 + 1, l0, z0 + 1, x0 + w - 2, l0, z0 + d - 2, "packed_ice")
    v.box(x0 + 1, l0 + 1, z0 + 1, x0 + 1, l0 + 3, z0 + d - 2, "packed_ice")
    v.box(x0 + 1, l0 + 1, z0 + d - 2, x0 + w - 2, l0 + 3, z0 + d - 2, "packed_ice")
    for (x, z) in ((x0 + 3, z0 + 7), (x0 + 7, z0 + 4), (x0 + 6, z0 + 7), (x0 + 2, z0 + 3)):
        v.set(x, l0 + 1, z, "snow[layers=2]")
    v.set(x0 + 2, l0 + 1, z0 + 8, "blue_ice"); v.set(x0 + 8, l0 + 1, z0 + 8, "blue_ice")
    v.set(x0 + 5, l0 + 1, z0 + 8, CHEST % "north")
    v.box(x0 + 4, l0 + 1, z0, x0 + 6, l0 + 4, z0, "air")
    v.set(x0 + 5, l0 + 5, z0 + 5, "soul_lantern[hanging=true,waterlogged=false]")
    return (x0 + 5, l0 + 1, z0 + 8)


def m_statue(v, x0, z0, w, d, l0, rng):
    """Platz mit einer kleinen Waechter-Statue."""
    v.box(x0, l0, z0, x0 + 6, l0, z0 + 6, "polished_deepslate")
    cx, cz = x0 + 3, z0 + 3
    v.box(cx - 1, l0 + 1, cz, cx - 1, l0 + 3, cz, "deepslate_tiles"); v.box(cx + 1, l0 + 1, cz, cx + 1, l0 + 3, cz, "deepslate_tiles")
    v.box(cx - 2, l0 + 4, cz - 1, cx + 2, l0 + 7, cz + 1, [("sculk", 2), ("cobbled_deepslate", 1)])
    v.set(cx, l0 + 6, cz + 2, "sea_lantern"); v.set(cx - 1, l0 + 5, cz + 2, "sculk"); v.set(cx + 1, l0 + 5, cz + 2, "sculk")
    v.box(cx - 2, l0 + 8, cz - 1, cx + 2, l0 + 10, cz + 1, "deepslate_tiles")
    v.box(cx - 3, l0 + 9, cz, cx - 3, l0 + 10, cz, "deepslate_tiles"); v.box(cx + 3, l0 + 9, cz, cx + 3, l0 + 10, cz, "deepslate_tiles")
    v.set(cx - 3, l0 + 11, cz, "sculk_catalyst"); v.set(cx + 3, l0 + 11, cz, "sculk_catalyst")
    for (x, z) in ((x0, z0), (x0 + 6, z0), (x0, z0 + 6), (x0 + 6, z0 + 6)):
        v.box(x, l0 + 1, z, x, l0 + 2, z, WALLPOST)
        v.set(x, l0 + 3, z, "soul_lantern[hanging=false,waterlogged=false]")
    if rng.random() < 0.6:
        v.set(cx, l0 + 1, cz + 3, CHEST % "south")


def build():
    W = L = 190; H = H_CITY
    v = Vol(W, H, L, seed=41)
    v.rod = "deepslate_tile_wall"
    C = W // 2
    rng = np.random.default_rng(9)
    F = 6       # Boden-Schicht (Welt-y -52)
    xs = np.arange(W)[:, None]; zs = np.arange(L)[None, :]
    d = np.sqrt((xs - C) ** 2 + (zs - C) ** 2)
    n1 = v.noise2(18, 1, 3)
    R = 92
    ceil = F + (H - 4 - F) * np.sqrt(np.clip(1 - (d / R) ** 2.6, 0, 1)) + (n1 - 0.5) * 6
    cave = (d < R - 2) & (ceil > F + 4)
    ceil_i = np.clip(np.round(ceil), F, H - 3).astype(int)
    CAVE3 = np.broadcast_to(cave[:, None, :], v.a.shape)
    shell = (d < R + 4)
    v.fill(np.broadcast_to(shell[:, None, :], v.a.shape) & (v.Y <= np.where(cave, ceil_i + 3, H - 1)[:, None, :]), [("deepslate", 6), ("tuff", 1), ("cobbled_deepslate", 1)])
    v.fill(CAVE3 & (v.Y > F) & (v.Y <= ceil_i[:, None, :]), "air")
    v.fill(CAVE3 & (v.Y == F), [("deepslate_tiles", 4), ("cobbled_deepslate", 2), ("deepslate", 2)])

    occupied = np.zeros((W, L), bool)
    road = np.zeros((W, L), bool)

    # ------------------------------------------------------------------ Strassen: sternfoermig zur Mitte + zwei Ringe
    AVENUES = [0, 40, 90, 140, 180, 215, 325]            # Grad (0 = Osten, 90 = Sueden); im Norden steht das Portal
    for a in AVENUES:
        ar = math.radians(a)
        for s in np.arange(14, R - 4, 0.5):
            for w in np.arange(-3.5, 3.6, 0.5):
                x = int(round(C + math.cos(ar) * s - math.sin(ar) * w)); z = int(round(C + math.sin(ar) * s + math.cos(ar) * w))
                if 0 <= x < W and 0 <= z < L and cave[x, z]:
                    road[x, z] = True
                    if abs(w) <= 1.0:
                        v.a[x, F, z] = v.b("blue_wool" if int(s) % 9 else "cyan_wool")
                    elif abs(w) <= 2.5:
                        v.a[x, F, z] = v.b("polished_deepslate")
                    else:
                        v.a[x, F, z] = v.b("deepslate_tiles")
        for s in (30, 50, 74):            # Torboegen ueber den Strassen
            px, pz = C + math.cos(ar) * s, C + math.sin(ar) * s
            nx, nz = -math.sin(ar), math.cos(ar)
            if not cave[int(px), int(pz)] or ceil_i[int(px), int(pz)] < F + 14:
                continue
            for side in (-1, 1):
                bx, bz = px + nx * 5 * side, pz + nz * 5 * side
                v.box(int(round(bx)), F + 1, int(round(bz)), int(round(bx)), F + 9, int(round(bz)), "deepslate_bricks")
                v.set(bx, F + 10, bz, "chiseled_deepslate")
            v.line((px - nx * 5, F + 10, pz - nz * 5), (px + nx * 5, F + 10, pz + nz * 5), 0.5, "deepslate_tiles")
            v.line((px - nx * 4, F + 11, pz - nz * 4), (px + nx * 4, F + 11, pz + nz * 4), 0.5, "reinforced_deepslate")
            v.set(px, F + 9, pz, "soul_lantern[hanging=true,waterlogged=false]")
        for s in range(20, R - 6, 8):     # Laternenpfosten
            for side in (-1, 1):
                x = int(round(C + math.cos(ar) * s - math.sin(ar) * 4.5 * side)); z = int(round(C + math.sin(ar) * s + math.cos(ar) * 4.5 * side))
                if 0 <= x < W and 0 <= z < L and cave[x, z] and not (54 < s < 63):
                    v.box(x, F + 1, z, x, F + 2, z, WALLPOST)
                    v.set(x, F + 3, z, "soul_lantern[hanging=false,waterlogged=false]")
                    road[x, z] = True
    for r0 in (40,):
        ring = (np.abs(d - r0) <= 2.5) & cave
        road |= ring
        for x, z in zip(*np.nonzero(ring)):
            v.a[x, F, z] = v.b("light_blue_wool" if abs(d[x, z] - r0) < 0.8 else "polished_deepslate")

    # ------------------------------------------------------------------ Abgrund-Ring zwischen den Ringstrassen, Bruecken an den Strassen
    chasm = (d > 56) & (d < 61) & cave & ~road
    cn = v.noise2(5, 31, 2)
    for x, z in zip(*np.nonzero(chasm)):
        v.a[x, 1:F + 1, z] = AIR
        r_ = cn[x, z]
        v.a[x, 0, z] = v.b("soul_soil" if r_ > 0.62 else ("sculk_catalyst" if 0.40 < r_ < 0.405 else "sculk"))
        if r_ > 0.72:
            v.a[x, 1, z] = v.b("soul_fire")
        elif r_ < 0.18:
            v.a[x, 1, z] = v.b("sculk_vein[down=true,east=false,north=false,south=false,up=false,west=false,waterlogged=false]")
    # Grabenwaende sauber ausgemauert (statt zerklueftetem Fels), oben eine Kante aus poliertem Tiefenschiefer
    nz3 = v.noise3(4, 33)
    for x, z in zip(*np.nonzero((d > 54) & (d < 63) & cave & ~chasm)):
        nb = [(x + dx, z + dz) for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)) if 0 <= x + dx < W and 0 <= z + dz < L]
        if not any(chasm[a_, b_] for a_, b_ in nb):
            continue
        for y in range(1, F):
            v.a[x, y, z] = v.b(["deepslate_bricks", "deepslate_bricks", "cracked_deepslate_bricks", "deepslate_tiles"][(x * 3 + y * 5 + z) % 4]) \
                if nz3[x, y, z] < 0.7 else v.b("sculk")
        if not road[x, z]:
            v.a[x, F, z] = v.b("polished_deepslate")
            v.a[x, F + 1, z] = v.b(WALLPOST) if v.a[x, F + 1, z] <= AIR else v.a[x, F + 1, z]
    edge = (d > 55) & (d < 62) & cave & road
    for x, z in zip(*np.nonzero(edge)):
        if any(chasm[min(W - 1, max(0, x + dx)), min(L - 1, max(0, z + dz))] for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1))):
            if v.a[x, F + 1, z] <= AIR:
                v.set(x, F + 1, z, WALLPOST)
    occupied |= (d > 55) & (d < 62)

    # ------------------------------------------------------------------ Platz in der Mitte (Goldblock unter dem Lichtschacht)
    GX, GZ = C, C
    plaza = d <= 16
    road |= plaza
    occupied |= d <= 20
    for x, z in zip(*np.nonzero(plaza & cave)):
        dd = d[x, z]
        v.a[x, F, z] = v.b("sculk" if 12 < dd < 13.2 else ("polished_deepslate" if dd < 8.5 or dd > 14 else "deepslate_tiles"))
    v.fill(v.cyl(GX, GZ, 8.6, F, F, r_in=7.4), "cyan_wool")
    v.fill(v.cyl(GX, GZ, 3.4, F + 1, F + 1), "deepslate_tiles")
    v.fill(v.cyl(GX, GZ, 2.3, F + 2, F + 2), "polished_deepslate")
    v.set(GX, F + 2, GZ, "gold_block")
    for k in range(8):
        a = k * math.pi / 4 + math.pi / 8
        x, z = int(round(GX + math.cos(a) * 11)), int(round(GZ + math.sin(a) * 11))
        v.box(x - 1, F + 1, z - 1, x + 1, F + 1, z + 1, "polished_deepslate")
        v.box(x, F + 2, z, x, F + 6, z, "deepslate_bricks")
        v.set(x, F + 7, z, "chiseled_deepslate")
        v.set(x, F + 8, z, "soul_lantern[hanging=false,waterlogged=false]")
        if k % 2:
            v.set(GX + math.cos(a + 0.4) * 6, F + 1, GZ + math.sin(a + 0.4) * 6, "sculk_catalyst")
    SH_R = 11
    v.fill(v.cyl(GX, GZ, SH_R + 2, F + 3, H - 1) & (v.a != v.b("gold_block")), "air")

    # ------------------------------------------------------------------ Grosses Portal (Norden): Waechterkopf-Silhouette, Seelenfeuer, Waechter-Statuen
    PZ = C - 31
    P = F + 3
    for i in range(3):
        v.box(C - 26 + i, F + 1 + i, PZ - 9 + i, C + 26 - i, F + 1 + i, PZ + 9 - i, "polished_deepslate" if i == 2 else "deepslate_tiles")
        v.box(C - 26 + i, F + 1 + i, PZ + 9 - i, C + 26 - i, F + 1 + i, PZ + 9 - i, stair("deepslate_tile", "north"))
    v.box(C - 24, P, PZ - 7, C + 24, P, PZ + 7, [("polished_deepslate", 3), ("deepslate_tiles", 2), ("sculk", 1)])
    for i in range(4):
        v.box(C - 9, F + 1 + i, PZ + 13 - i, C + 9, F + 1 + i, PZ + 13 - i, stair("deepslate_brick", "north"))
        v.box(C - 9, F + 1, PZ + 13 - i, C + 9, F + i, PZ + 13 - i, "deepslate_bricks")
    for sx in (-14, 14):
        v.box(C + sx - 2, F + 1, PZ + 11, C + sx + 2, F + 2, PZ + 15, "polished_deepslate")
        v.box(C + sx - 1, F + 2, PZ + 12, C + sx + 1, F + 2, PZ + 14, "soul_soil")
        v.box(C + sx - 1, F + 3, PZ + 12, C + sx + 1, F + 3, PZ + 14, "soul_fire")

    def inside(x, y):
        # hohes, nach oben gestuft schmaler werdendes Tor (wie ein uraltes Stadttor), flacher Sturz
        return 0 <= y <= 21 and abs(x) <= 10 - max(0, y - 8) // 4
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
                for z in range(PZ - 1, PZ + 2):
                    v.set(C + x, P + 1 + y, z, "polished_deepslate")
    for x in range(-18, 19):
        for y in range(0, 28):
            if inside(x, y):
                for z in range(PZ - 2, PZ + 3):
                    v.set(C + x, P + 1 + y, z, "air")
    for x in range(-10, 11):
        for z in (PZ, PZ - 1):
            v.set(C + x, P, z, "soul_soil"); v.set(C + x, P + 1, z, "soul_fire")
    for x in range(-6, 7, 3):
        v.set(C + x, P + 22, PZ, "soul_lantern[hanging=true,waterlogged=false]")
    # Hoerner an den oberen Ecken (schraeg nach aussen/oben) und Schlussstein
    for sgn in (-1, 1):
        for k in range(8):
            for z in range(PZ - 1, PZ + 2):
                v.set(C + sgn * (11 + k), P + 24 + k * 0.8, z, "reinforced_deepslate")
                v.set(C + sgn * (11 + k), P + 23 + k * 0.8, z, "deepslate_tiles")
        v.set(C + sgn * 19, P + 31, PZ, "sculk_catalyst")
    v.box(C - 2, P + 23, PZ - 1, C + 2, P + 26, PZ + 1, "chiseled_deepslate")
    v.box(C - 1, P + 24, PZ + 2, C + 1, P + 25, PZ + 2, "sea_lantern")
    v.box(C - 15, P, PZ - 7, C + 15, P + 26, PZ - 3, [("black_concrete", 3), ("sculk", 2), ("deepslate", 1)])
    v.box(C - 14, P + 1, PZ - 3, C + 14, P + 25, PZ - 3, "air")
    for x in range(-18, 19):           # Rueckwand schliesst direkt an den Rahmen an (keine Luecke)
        for y in range(0, 28):
            if inside(x, y):
                v.set(C + x, P + 1 + y, PZ - 3, ["black_concrete", "sculk", "black_concrete"][(x * 3 + y) % 3])
    for y in range(0, 23):
        off = int(round(math.sin(y * 0.9) * 1.6 + math.sin(y * 0.37) * 1.2))
        v.set(C + off, P + 1 + y, PZ - 3, "sea_lantern")
        v.set(C + off, P + 1 + y, PZ - 2, "light_blue_stained_glass") if v.a[C + off, P + 1 + y, PZ - 2] <= AIR else None
        for side in (-1, 1):
            if y % 3 != 1:
                v.set(C + off + side, P + 1 + y, PZ - 3, "cyan_stained_glass")
    for k in range(10):
        a = rng.random() * 2 * math.pi; rr = 3 + rng.random() * 7
        v.set(C + math.cos(a) * rr, P + 9 + math.sin(a) * rr, PZ - 3, "sculk_catalyst")

    def warden(cx, cz):
        y0 = P + 1
        for lx in (-2, 2):
            v.box(cx + lx - 1, y0, cz - 1, cx + lx + 1, y0 + 5, cz + 1, "deepslate_tiles")
        v.box(cx - 4, y0 + 6, cz - 2, cx + 4, y0 + 13, cz + 2, [("cobbled_deepslate", 2), ("sculk", 2), ("deepslate", 1)])
        for k, y in enumerate(range(y0 + 8, y0 + 13)):
            for x in range(cx - 2, cx + 3):
                v.set(x, y, cz + 2, "sea_lantern" if (x + k) % 2 == 0 else "sculk")
            v.set(cx - 3, y, cz + 2, "sculk"); v.set(cx + 3, y, cz + 2, "sculk")
        v.box(cx - 2, y0 + 8, cz + 1, cx + 2, y0 + 12, cz + 1, "sea_lantern")
        for sgn in (-1, 1):
            ax = sgn * 6
            v.box(cx + ax - 1, y0 + 4, cz - 1, cx + ax + 1, y0 + 13, cz + 1, [("deepslate_tiles", 2), ("sculk", 1)])
            v.box(cx + ax - 1, y0 + 2, cz, cx + ax + 1, y0 + 3, cz + 1, "polished_deepslate")
            v.box(cx + sgn * 4, y0 + 11, cz - 1, cx + sgn * 5, y0 + 13, cz + 1, "deepslate_tiles")   # Schulter
        v.box(cx - 4, y0 + 14, cz - 2, cx + 4, y0 + 19, cz + 2, [("deepslate_tiles", 2), ("polished_deepslate", 1)])
        v.box(cx - 3, y0 + 15, cz + 2, cx + 3, y0 + 15, cz + 2, "black_concrete")
        for sx2 in (-1, 1):
            for k in range(5):
                v.set(cx + sx2 * (5 + k), y0 + 18 + k // 2, cz, "deepslate_tiles")
                v.set(cx + sx2 * (5 + k), y0 + 17 + k // 2, cz, "deepslate_tiles")
            v.set(cx + sx2 * 10, y0 + 20, cz, "sculk_catalyst")
            v.set(cx + sx2 * 10, y0 + 21, cz, "soul_lantern[hanging=false,waterlogged=false]")
    warden(C - 21, PZ - 1)
    warden(C + 21, PZ - 1)
    for k in range(40):
        x = C + int(rng.integers(-23, 24)); z = PZ + int(rng.integers(-6, 8))
        if v.a[x, P + 1, z] <= AIR and v.a[x, P, z] > AIR:
            v.set(x, P + 1, z, "candle[candles=%d,lit=true,waterlogged=false]" % int(rng.integers(1, 5)) if k % 3 else "sculk_sensor[sculk_sensor_phase=inactive,power=0,waterlogged=false]")
    for (x, z, f) in ((C - 15, PZ + 5, "south"), (C + 15, PZ + 5, "south"), (C - 11, PZ + 3, "south"), (C + 11, PZ + 3, "south")):
        v.set(x, P + 1, z, CHEST % f)
    occupied[C - 30:C + 31, PZ - 12:PZ + 18] = True

    # ------------------------------------------------------------------ Ecktuerme (fuehren zur Oberflaeche)
    TOWERS = [(C - 58, C - 58), (C + 58, C - 58), (C - 58, C + 58), (C + 58, C + 58)]
    for (tx, tz) in TOWERS:
        v.fill(v.cyl(tx, tz, TOWER_R + 3, F + 1, H - 1) & (v.a == AIR), "air")
        tower(v, tx, tz, F, H - 1)
        v.box(tx - 1, F + 1, tz - TOWER_R, tx + 1, F + 4, tz + TOWER_R, "air")
        v.box(tx - TOWER_R, F + 1, tz - 1, tx + TOWER_R, F + 4, tz + 1, "air")
        v.fill(v.cyl(tx, tz, TOWER_R - 1.3, F + 1, F + 1), "air")
        spiral(v, tx, tz, TOWER_R, F + 1, H, CITY_Y)
        v.set(tx + 2, F + 1, tz + 2, CHEST % "west")
        occupied[tx - TOWER_R - 4:tx + TOWER_R + 5, tz - TOWER_R - 4:tz + TOWER_R + 5] = True
        dx, dz = int(np.sign(C - tx)), int(np.sign(C - tz))
        for k in range(0, 20):           # Weg vom Turm Richtung Mitte bis zur Ringstrasse
            for w in (-1, 0, 1):
                x, z = tx + dx * (TOWER_R + k) + w, tz + dz * (TOWER_R + k)
                if 0 <= x < W and 0 <= z < L and cave[x, z] and not chasm[x, z]:
                    v.a[x, F, z] = v.b("polished_deepslate"); road[x, z] = True

    # ------------------------------------------------------------------ Bezirke fuellen (Module auf freien Flaechen)
    NEED = {"chamber": 15, "barracks": 13, "camp": 9, "watchtower": 22, "obelisk": 12, "ruin": 9, "icebox": 11, "statue": 15}

    def free(x0, z0, w, dd, kind, margin=1):
        if x0 - margin < 2 or z0 - margin < 2 or x0 + w + margin >= W - 2 or z0 + dd + margin >= L - 2:
            return False
        if occupied[x0 - margin:x0 + w + margin, z0 - margin:z0 + dd + margin].any():
            return False
        if road[x0:x0 + w, z0:z0 + dd].any():
            return False
        if not cave[x0 - 1:x0 + w + 1, z0 - 1:z0 + dd + 1].all() or (ceil_i[x0:x0 + w, z0:z0 + dd] < F + NEED[kind]).any():
            return False
        return True
    ICEBOX = None
    kinds = [("chamber", 10), ("barracks", 4), ("camp", 4), ("watchtower", 2), ("obelisk", 1), ("ruin", 4), ("statue", 2)]
    kw = np.array([k[1] for k in kinds], float); kw /= kw.sum()
    sizes = {"barracks": (11, 9), "camp": (9, 9), "watchtower": (7, 7), "obelisk": (5, 5), "icebox": (11, 11), "statue": (7, 7)}
    placed = {}
    CAP = {"obelisk": 10, "statue": 8, "watchtower": 8, "icebox": 1}
    cands = [(gx + int(rng.integers(0, 3)), gz + int(rng.integers(0, 3))) for _ in range(3) for gx in range(4, W - 8, 3) for gz in range(4, L - 8, 3)]
    rng.shuffle(cands)
    for attempt, (x0, z0) in enumerate(cands):
        for _try in range(3):
            kind = "icebox" if ICEBOX is None and attempt > 50 else kinds[int(rng.choice(len(kinds), p=kw))][0]
            if kind == "chamber":
                w, dd = int(rng.integers(7, 13)), int(rng.integers(7, 12))
            elif kind == "ruin":
                w, dd = int(rng.integers(7, 12)), int(rng.integers(7, 12))
            else:
                w, dd = sizes[kind]
            if placed.get(kind, 0) >= CAP.get(kind, 999):
                continue
            if free(x0, z0, w, dd, kind):
                break
        else:
            continue
        dist = math.hypot(x0 + w / 2 - C, z0 + dd / 2 - C)
        lv = F + (2 if dist > 63 else 0)         # aeussere Terrasse etwas hoeher, mit Stufen
        if lv > F:
            v.box(x0 - 1, F + 1, z0 - 1, x0 + w, lv, z0 + dd, DEEP)
            for (sx, sz, f) in ((x0 + w // 2, z0 - 2, "south"), (x0 + w // 2, z0 + dd + 1, "north"), (x0 - 2, z0 + dd // 2, "east"), (x0 + w + 1, z0 + dd // 2, "west")):
                if 0 <= sx < W and 0 <= sz < L and v.a[sx, F + 1, sz] <= AIR:
                    v.set(sx, F + 1, sz, stair("deepslate_brick", f))
        if kind == "chamber":
            m_chamber(v, x0, z0, w, dd, lv, rng)
        elif kind == "barracks":
            m_barracks(v, x0, z0, w, dd, lv, rng)
        elif kind == "camp":
            best, face = 99, "south"
            for (fc, dx_, dz_) in (("south", 0, 1), ("north", 0, -1), ("east", 1, 0), ("west", -1, 0)):
                for k_ in range(1, 18):
                    xx, zz = x0 + w // 2 + dx_ * (w // 2 + k_), z0 + dd // 2 + dz_ * (dd // 2 + k_)
                    if 0 <= xx < W and 0 <= zz < L and road[xx, zz]:
                        if k_ < best:
                            best, face = k_, fc
                        break
            m_camp(v, x0, z0, w, dd, lv, rng, face)
        elif kind == "watchtower":
            m_watchtower(v, x0, z0, w, dd, lv, rng)
        elif kind == "obelisk":
            m_obelisk(v, x0, z0, w, dd, lv, rng, int(ceil_i[x0:x0 + w, z0:z0 + dd].min()))
        elif kind == "ruin":
            m_ruin(v, x0, z0, w, dd, lv + 1, rng)
        elif kind == "icebox":
            ICEBOX = m_icebox(v, x0, z0, w, dd, lv, rng)
        else:
            m_statue(v, x0, z0, w, dd, lv, rng)
        placed[kind] = placed.get(kind, 0) + 1
        occupied[x0:x0 + w, z0:z0 + dd] = True

    # ------------------------------------------------------------------ Atmosphaere: Sculk, Sensoren, Kreischer, Kerzen, Tropfsaeulen
    ROAD3 = np.broadcast_to(road[:, None, :], v.a.shape)
    v.fill(CAVE3 & (v.Y == F) & (v.noise3(7, 12) > 0.47) & (v.a > AIR) & ~ROAD3, "sculk", only="solid")
    v.fill(CAVE3 & (v.Y == F) & (v.noise3(6, 14) > 0.66) & (v.a > AIR) & ROAD3, "sculk", only="solid")      # Sculk frisst sich auch in die Strassen
    walls = (v.a > AIR) & (v.noise3(5, 13) > 0.66) & np.isin(v.a, [v.b(b[0]) for b in DEEP])
    v.a[walls] = v.b("sculk")
    free_floor = CAVE3 & (v.Y == F + 1) & ~ROAD3
    v.scatter(free_floor, "sculk_sensor[sculk_sensor_phase=inactive,power=0,waterlogged=false]", 0.0045, seed=5)
    v.scatter(free_floor, "sculk_shrieker[can_summon=true,shrieking=false,waterlogged=false]", 0.0024, seed=6)
    v.scatter(free_floor, "sculk_vein[down=true,east=false,north=false,south=false,up=false,west=false,waterlogged=false]", 0.02, seed=11)
    v.scatter(free_floor, "soul_campfire[lit=true,signal_fire=false,waterlogged=false,facing=north]", 0.0008, seed=7)
    v.scatter(free_floor, "candle[candles=3,lit=true,waterlogged=false]", 0.003, seed=8)
    for k in range(26):
        x, z = int(rng.integers(10, W - 10)), int(rng.integers(10, L - 10))
        if cave[x, z] and not occupied[max(0, x - 3):x + 3, max(0, z - 3):z + 3].any() and not road[max(0, x - 3):x + 3, max(0, z - 3):z + 3].any():
            v.fill(v.cyl(x, z, 1.6, F + 1, ceil_i[x, z] + 1), [("deepslate", 3), ("cobbled_deepslate", 1), ("tuff", 1)])
            occupied[x - 2:x + 3, z - 2:z + 3] = True

    # ------------------------------------------------------------------ Turmspitze fuer die Oberflaeche (eigenes Teil)
    TW = 2 * (TOWER_R + 9) + 1; TH = 30; TG = 4
    t = Vol(TW, TH, TW, seed=42)
    t.fill_slits = False
    tc = TW // 2
    t.fill(t.cyl(tc, tc, TOWER_R, 0, TH - 1), DEEP)
    t.fill(t.cyl(tc, tc, TOWER_R - 1.3, 0, TH - 1), "air")
    rr = np.random.default_rng(4)
    for angd in range(0, 360, 2):
        a = math.radians(angd)
        cut = int(TG + 5 + 13 * (0.5 + 0.5 * math.sin(a * 1.5 + 0.7)) + rr.integers(0, 3))
        for r2 in np.arange(TOWER_R - 1.6, TOWER_R + 0.6, 0.5):
            t.box(int(round(tc + math.cos(a) * r2)), cut, int(round(tc + math.sin(a) * r2)), int(round(tc + math.cos(a) * r2)), TH - 1, int(round(tc + math.sin(a) * r2)), "air")
    t.fill(t.cyl(tc, tc, TOWER_R + 8, TG - 1, TG - 1, r_in=TOWER_R + 0.5) & (t.noise3(3, 2) > 0.55), [("cobbled_deepslate", 2), ("sculk", 2), ("deepslate", 1), ("moss_block", 1)])
    for k in range(10):
        a = rr.random() * 2 * math.pi; d2 = TOWER_R + 2 + rr.random() * 6
        x, z = tc + math.cos(a) * d2, tc + math.sin(a) * d2
        for hh in range(int(rr.integers(1, 3))):
            t.set(x, TG - 1 + hh + 1, z, ["cobbled_deepslate", "deepslate_bricks", "cracked_deepslate_bricks"][int(rr.integers(3))])
    v_pieces = []
    for (tx, tz) in TOWERS:
        v_pieces.append(dict(dx=tx - tc, dz=tz - tc, anchor="surface", ground=TG, blend=0,
                             shaft=dict(x=tc, z=tc, r=TOWER_R, to_y=CITY_Y + H - 1, step=STEP)))
    v.allow.add("chest")
    loot = []
    for i, p in enumerate(v.pal):
        if p.startswith("minecraft:chest["):
            for (x, y, z) in np.argwhere(v.a == i):
                loot.append([int(x), int(y), int(z), "artifactsmp:shadow_blade"])
    print("  Module:", placed, "Truhen:", len(loot))
    a40 = math.radians(40)
    tour = [[C + 58, F + 1, C + 58], [C + 58, F + 1, C + 50]] + [[int(round(C + math.cos(a40) * s_)), F + 1, int(round(C + math.sin(a40) * s_))] for s_ in range(74, 14, -6)] \
        + [[int(round(GX + math.cos(a40) * 6)), F + 2, int(round(GZ + math.sin(a40) * 6))]]
    meta = dict(META, gold=(GX, F + 2, GZ), loot=loot, tour=tour, tour_shaft=3, sinkhole=dict(x=GX, z=GZ, r=SH_R, from_y=CITY_Y + H - 1,
                                  # Riesenturm in der Mitte (oben offen), von Sculk bis zur Spitze ueberwuchert; Umgebung leicht infiziert
                                  tower_r=9.5, tower_r_top=8.0, tower_base_y=CITY_Y + F + 1, tower_above=26,
                                  tower_doors=[a for a in AVENUES] + [270], infect=20),
                extra_pieces=[("shadow_blade_tower", t, p) for p in v_pieces])
    return v, meta
