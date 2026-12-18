"""Drachenvulkan: ein Vulkan mit Lavasee im Krater, einer Insel mit Drachenschrein (Goldblock),
einem riesigen Drachenskelett am Hang und einem Pfad, der sich zum Kraterrand hinaufwindet."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab, underpin
from parts import round_tower, rubble_pile

META = dict(id="dragons_crossbow", name="Dragon Volcano", anchor="surface", ground=10, blend=12,
            biomes=["mushroom_fields"], min_biome_score=0.2,
            weapon="Dragons Crossbow")


def build():
    W = L = 176; H = 136; g = 10
    v = Vol(W, H, L, seed=21)
    C = W // 2
    xs = np.arange(W)[:, None]; zs = np.arange(L)[None, :]
    n1 = v.noise2(22, 3, 4); n2 = v.noise2(7, 4, 2)
    ang = np.arctan2(zs - C, xs - C)
    d = np.sqrt((xs - C) ** 2 + (zs - C) ** 2) * (1 + (n1 - 0.5) * 0.25)
    TOP = g + 102; LAKE = g + 84; RCRATER = 21
    cone = g + (TOP - g) * np.clip(1 - (d - RCRATER) / 66.0, 0, 1) ** 1.7
    # Erosionsrinnen
    cone -= (np.abs(np.sin(ang * 7 + n1 * 5)) ** 6) * 6 * np.clip((d - RCRATER) / 64, 0, 1)
    cone += (n2 - 0.5) * 4
    # Kraterinnenwand
    inner = np.clip((RCRATER - d) / RCRATER, 0, 1)
    h = np.where(d < RCRATER, TOP - (TOP - (LAKE - 2)) * np.clip(inner * 5.5, 0, 1), cone)
    foot = h > g + 2.5
    hi = np.round(h).astype(int)
    v.fill((v.Y <= hi[:, None, :]) & foot[:, None, :], "basalt[axis=y]")
    # Gesteinsschichten: unten Tuff/Stein, oben Basalt/Schwarzstein, Magma-Adern
    nn = v.noise3(8, 7)
    rock = v.a == v.b("basalt[axis=y]")
    t = np.clip((v.Y - g) / (TOP - g) + (nn - 0.5) * 0.5, 0, 0.999)
    seq = np.array([v.b(b) for b in ["tuff", "stone", "tuff", "smooth_basalt", "basalt[axis=y]", "blackstone", "basalt[axis=y]", "blackstone"]], np.uint16)
    v.a[rock] = np.broadcast_to(seq[(t * len(seq)).astype(int)], v.a.shape)[rock]
    v.a[rock & (v.noise3(5, 8) > 0.8)] = v.b("magma_block")
    # Oberflaeche: Asche/Schlacke
    for x in range(W):
        for z in range(L):
            if not foot[x, z]:
                continue
            y = hi[x, z]
            r = n2[x, z]
            if y > TOP - 6 and d[x, z] >= RCRATER:
                v.a[x, y, z] = v.b("blackstone" if r > 0.5 else "basalt[axis=y]")
            elif r > 0.72:
                v.a[x, y, z] = v.b("coarse_dirt") if y < g + 25 else v.b("smooth_basalt")
            elif r < 0.22:
                v.a[x, y, z] = v.b("gravel") if y < g + 40 else v.b("tuff")
    # Lavasee im Krater
    v.fill(v.cyl(C, C, RCRATER + 6, LAKE - 1, LAKE - 1) & (v.a <= AIR), "magma_block")
    v.fill(v.cyl(C, C, RCRATER + 6, LAKE, LAKE) & (v.a <= AIR) & np.broadcast_to((d < RCRATER + 2)[:, None, :], v.a.shape), "lava")
    v.fill(v.cyl(C, C, RCRATER + 6, LAKE - 3, LAKE - 2) & (v.a <= AIR), "magma_block")
    # Lavastroeme (Magma, damit nichts ausfliesst) an den Flanken
    rng = np.random.default_rng(5)
    for k in range(6):
        a0 = k * math.pi / 3 + rng.random() * 0.5
        for s in np.arange(RCRATER + 1, 84, 0.5):
            a = a0 + math.sin(s * 0.08 + k) * 0.25
            x, z = C + math.cos(a) * s, C + math.sin(a) * s
            xi, zi = int(x), int(z)
            if not (1 <= xi < W - 1 and 1 <= zi < L - 1) or not foot[xi, zi]:
                break
            if abs(xi - C) <= 6 and zi > C:          # nicht ueber Treppenbruecke/Tor
                continue
            wdt = 1.6 - s / 120
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    if dx * dx + dz * dz <= wdt * wdt:
                        y = hi[xi + dx, zi + dz]
                        v.set(xi + dx, y, zi + dz, "magma_block")
                        if dx == 0 and dz == 0 and s < 40 and k % 2 == 0:
                            v.set(xi, y - 1, zi, "magma_block")
    # Rauchsaeulen: Lagerfeuer unter Heuballen gehen nicht -> Lagerfeuer in Gesteinsnischen am Kraterrand
    for k in range(10):
        a = k * 2 * math.pi / 10 + 0.2
        x, z = int(C + math.cos(a) * (RCRATER + 3)), int(C + math.sin(a) * (RCRATER + 3))
        y = v.heights()[x, z]
        v.set(x, y, z, "campfire[lit=true,signal_fire=true,waterlogged=false,facing=north]")
        v.set(x, y - 1, z, "hay_block[axis=y]") if False else None

    # ------------------------------------------------------------------ Insel mit Drachenschrein
    IR = 9
    v.fill(v.cyl(C, C, IR + 2, LAKE - 3, LAKE), "basalt[axis=y]")
    v.fill(v.cyl(C, C, IR, LAKE + 1, LAKE + 1), "polished_blackstone_bricks")
    v.fill(v.cyl(C, C, IR - 1, LAKE + 1, LAKE + 1), [("polished_blackstone", 3), ("gilded_blackstone", 1)] if False else "polished_blackstone")
    v.fill(v.cyl(C, C, IR, LAKE + 1, LAKE + 1, r_in=IR - 1.2), "polished_blackstone_bricks")
    v.fill(v.cyl(C, C, 3.3, LAKE + 2, LAKE + 2), "chiseled_polished_blackstone")
    v.fill(v.cyl(C, C, 2.2, LAKE + 2, LAKE + 2), "red_nether_bricks")
    v.set(C, LAKE + 2, C, "gold_block")
    # acht Saeulen (Obelisken) mit Feuerschalen
    for k in range(8):
        a = k * math.pi / 4 + math.pi / 8
        x, z = int(round(C + math.cos(a) * (IR - 1))), int(round(C + math.sin(a) * (IR - 1)))
        hh = 6 + (k % 2) * 3
        v.box(x, LAKE + 2, z, x, LAKE + 1 + hh, z, "polished_blackstone_bricks")
        v.set(x, LAKE + 2 + hh, z, "chiseled_polished_blackstone")
        v.set(x, LAKE + 3 + hh, z, "campfire[lit=true,signal_fire=false,waterlogged=false,facing=north]")
        if k % 2 == 0:
            v.set(x, LAKE + 1 + hh, z, "cracked_polished_blackstone_bricks")
    # Natuerliches Gelaende (Huegel/Baeume), das in den Vulkan hineinragen wuerde, wird entfernt
    for x in range(W):
        for z in range(L):
            if foot[x, z]:
                col = v.a[x, hi[x, z] + 1:, z]
                col[col == VOID] = AIR

    # Tor aussen am Kraterrand (Sueden) -> ausgemauerter Tunnel durch den Rand -> Aussichtsplattform ueber dem
    # Lavasee -> Treppe hinab -> Landeplatz an der Insel
    gz = C + RCRATER + 5
    gy = int(hi[C - 3:C + 4, gz].max()) + 1           # Laufhoehe am Tor
    BR = "polished_blackstone_bricks"
    RAIL = "blackstone_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]"
    # Vorplatz vor dem Tor
    v.box(C - 5, gy - 3, gz + 1, C + 5, gy - 2, gz + 5, "blackstone")
    v.box(C - 5, gy - 1, gz + 1, C + 5, gy - 1, gz + 5, BR)
    v.box(C - 5, gy, gz + 1, C + 5, gy + 6, gz + 5, "air")
    # Torpfeiler + Sturz
    for sx in (-4, 4):
        v.box(C + sx - 1, gy - 3, gz - 1, C + sx + 1, gy + 9, gz + 1, BR)
        v.set(C + sx, gy + 10, gz, "campfire[lit=true,signal_fire=false,waterlogged=false,facing=north]")
    v.box(C - 3, gy + 7, gz - 1, C + 3, gy + 8, gz + 1, BR)
    v.box(C - 3, gy, gz - 1, C + 3, gy + 6, gz + 1, "air")
    v.box(C - 3, gy - 1, gz - 1, C + 3, gy - 1, gz + 1, BR)
    # Innenkante des Kraters auf Torhoehe finden
    zin = gz - 2
    while zin > C + IR + 6 and v.a[C, gy + 2, zin] > AIR:
        zin -= 1
    zin = min(zin, C + RCRATER - 1)
    # Tunnel (Boden, Waende, Decke ausgemauert, Laternen)
    for z in range(zin, gz - 1):
        v.box(C - 4, gy - 2, z, C + 4, gy - 1, z, BR)
        v.box(C - 4, gy, z, C - 4, gy + 5, z, BR); v.box(C + 4, gy, z, C + 4, gy + 5, z, BR)
        v.box(C - 4, gy + 6, z, C + 4, gy + 6, z, BR)
        v.box(C - 3, gy, z, C + 3, gy + 5, z, "air")
        if (gz - z) % 3 == 0:
            v.set(C - 3, gy + 5, z, "lantern[hanging=true,waterlogged=false]")
            v.set(C + 3, gy + 5, z, "lantern[hanging=true,waterlogged=false]")
    # innerer Torbogen
    v.box(C - 5, gy - 2, zin - 1, C + 5, gy + 7, zin - 1, BR)
    v.box(C - 3, gy, zin - 1, C + 3, gy + 5, zin - 1, "air")
    v.box(C - 3, gy - 1, zin - 1, C + 3, gy - 1, zin - 1, BR)
    # Aussichtsplattform, Treppe, Landeplatz
    rise = (gy - 1) - (LAKE + 1)
    zs_ = C + IR + 2 + rise                 # hier beginnt die Treppe
    zp1 = zin - 2
    zp0 = min(zs_, zp1 - 3)
    v.box(C - 6, gy - 1, zp0, C + 6, gy - 1, zp1, BR)
    v.box(C - 6, gy - 2, zp0, C + 6, gy - 2, zp1, "blackstone")
    v.box(C - 6, gy, zp0, C + 6, gy + 6, zp1, "air")
    for (px, pz) in ((C - 6, zp0), (C + 6, zp0), (C - 6, zp1), (C + 6, zp1)):
        v.box(px, LAKE - 3, pz, px, gy - 2, pz, BR)
        v.set(px, gy, pz, BR); v.set(px, gy + 1, pz, "lantern[hanging=false,waterlogged=false]")
    for z in range(zp0, zp1 + 1):
        for x in (C - 6, C + 6):
            if v.a[x, gy, z] <= AIR:
                v.set(x, gy, z, RAIL)
    for x in range(C - 6, C + 7):
        if abs(x - C) > 2 and v.a[x, gy, zp0] <= AIR:
            v.set(x, gy, zp0, RAIL)
    y = gy - 1
    z = zp0 - 1
    while y > LAKE + 1:
        y -= 1
        for x in range(C - 2, C + 3):
            edge = abs(x - C) == 2
            v.box(x, y - 1, z, x, y, z, "blackstone" if edge else BR)
            if edge:
                v.set(x, y + 1, z, RAIL)
            else:
                v.set(x, y + 1, z, stair("polished_blackstone_brick", "south"))
            v.box(x, y + 2 if edge else y + 2, z, x, y + 6, z, "air")
        if (z - C) % 3 == 0:
            v.box(C - 2, LAKE - 3, z, C + 2, y - 2, z, BR)
        z -= 1
    for zz in range(C + IR - 1, z + 1):         # Landeplatz an der Insel
        v.box(C - 3, LAKE - 3, zz, C + 3, LAKE + 1, zz, BR)
        v.box(C - 3, LAKE + 2, zz, C + 3, LAKE + 6, zz, "air")
    GATE = (C, gy, gz)
    # rund um Tor, Tunnel und Treppe keine Magma-Adern im Fels
    sub = v.a[C - 7:C + 8, LAKE - 2:gy + 12, C + IR:gz + 6]
    sub[sub == v.b("magma_block")] = v.b("blackstone")

    # ------------------------------------------------------------------ Pfad, der sich um den Vulkan nach oben windet
    hgt = v.heights()
    # Der Weg endet genau vor dem Tor (Sueden, Winkel pi/2) und beginnt unten am Fuss mit einem Eingangsplatz
    turns = 1.6
    steps = 1400
    R0, REND = 76.0, float(gz - C + 3)
    aa0 = math.pi / 2 - 2 * math.pi * turns
    ex, ez = math.cos(aa0), math.sin(aa0)
    sx0, sz0 = int(round(C + ex * 70)), int(round(C + ez * 70))
    y0 = max(g + 2, int(hgt[sx0, sz0]) + 1)
    hn0 = min(0.999, max(0.0, (y0 - 1 - g) / (TOP - g)))
    rr0 = min(R0, max(REND, RCRATER + 66.0 * (1 - hn0 ** (1 / 1.7)) - 2.0))
    # Startpunkt: Rampe vom Wegbeginn sanft (halbe Bloecke) hinab bis auf Bodenhoehe, dort ein Platz mit zwei
    # Obelisken und Signalrauch - weicher Uebergang ins normale Gelaende
    path_air0 = set()
    ramp_pts = []
    hcur = float(y0)
    r = rr0
    while hcur > g + 1:
        r += 1.0; hcur -= 0.5
        fl = int(math.floor(hcur))
        ramp_pts.append([C + ex * r, fl, C + ez * r])
        half = (hcur - fl) >= 0.5
        for w in np.arange(-2, 2.01, 0.5):
            xi, zi = int(round(C + ex * r - ez * w)), int(round(C + ez * r + ex * w))
            if not (0 <= xi < W and 0 <= zi < L):
                continue
            v.box(xi, max(0, fl - 2), zi, xi, fl - 1, zi, "blackstone")            # nur 2 dick, keine Saeule ins Wasser
            if abs(w) >= 1.9 and int(r) % 4 == 0:
                v.box(xi, max(0, fl - 12), zi, xi, fl - 3, zi, "polished_blackstone_bricks")   # Stuetzpfeiler (Steg)
            v.set(xi, fl - 1, zi, "polished_blackstone_bricks" if abs(w) >= 1.9 else "blackstone")
            v.box(xi, fl, zi, xi, fl + 5, zi, "air")
            if half and abs(w) < 1.9:
                v.set(xi, fl, zi, "blackstone_slab[type=bottom,waterlogged=false]")
            for yy in range(fl, fl + 6):
                path_air0.add((xi, yy, zi))
    yb = int(math.floor(hcur))
    rp = r + 5
    for u in np.arange(-4.5, 4.51, 0.5):
        for w in np.arange(-4.5, 4.51, 0.5):
            xi, zi = int(round(C + ex * (rp + u) - ez * w)), int(round(C + ez * (rp + u) + ex * w))
            if 0 <= xi < W and 0 <= zi < L:
                v.set(xi, yb - 2, zi, "blackstone")
                ring = max(abs(u), abs(w)) > 3.6
                if abs(u) >= 4 and abs(w) >= 4:
                    v.box(xi, max(0, yb - 12), zi, xi, yb - 3, zi, "polished_blackstone_bricks")
                v.set(xi, yb - 1, zi, "polished_blackstone_bricks" if ring else ("blackstone" if (int(u) + int(w)) % 2 else "polished_blackstone"))
                v.box(xi, yb, zi, xi, yb + 7, zi, "air")
    for sgn in (-1, 1):
        px, pz = int(round(C + ex * rp - ez * 4 * sgn)), int(round(C + ez * rp + ex * 4 * sgn))
        v.box(px, yb - 1, pz, px, yb + 6, pz, "polished_blackstone_bricks")
        v.set(px, yb + 7, pz, "chiseled_polished_blackstone")
        v.set(px, yb + 8, pz, "campfire[lit=true,signal_fire=true,waterlogged=false,facing=north]")
    px, pz = int(round(C + ex * (rp + 3))), int(round(C + ez * (rp + 3)))
    v.set(px, yb, pz, "lantern[hanging=false,waterlogged=false]")
    prev = None
    path_air = set(path_air0); lamp_pts = []
    spiral_pts = []
    cut_pts = []
    for i in range(steps + 1):
        t = i / steps
        aa = math.pi / 2 + 2 * math.pi * turns * (t - 1)
        y = y0 + t * (gy - y0)
        # Radius so waehlen, dass der Weg auf/in der Flanke liegt (Kegel umgekehrt), nicht in der Luft
        hn = min(0.999, max(0.0, (y - 1 - g) / (TOP - g)))
        dcone = RCRATER + 66.0 * (1 - hn ** (1 / 1.7))
        rr = min(R0, max(REND, dcone + 0.5))      # auf der Flanke, nicht hineingegraben (sonst riesige Felswand)
        x, z = C + math.cos(aa) * rr, C + math.sin(aa) * rr
        if i % 10 == 0:
            spiral_pts.append([x, int(round(y)), z])
        for w in np.arange(-2, 2.01, 0.5):
            px = x + math.cos(aa) * w; pz = z + math.sin(aa) * w
            xi, zi = int(round(px)), int(round(pz))
            if not (0 <= xi < W and 0 <= zi < L):
                continue
            yi = int(round(y))
            v.set(xi, yi - 1, zi, "blackstone" if abs(w) < 1.6 else "polished_blackstone_bricks")
            for yy in range(yi, yi + 6):
                if 0 <= yy < H and v.a[xi, yy, zi] != AIR:
                    v.a[xi, yy, zi] = AIR
            if abs(w) >= 1.9 and i % 3 == 0:
                if v.a[xi, yi, zi] <= AIR:
                    v.set(xi, yi, zi, "blackstone_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
        for w in np.arange(-2, 2.01, 0.5):
            xi, zi = int(round(x + math.cos(aa) * w)), int(round(z + math.sin(aa) * w))
            for yy in range(int(round(y)), int(round(y)) + 4):
                path_air.add((xi, yy, zi))
        if i % 50 == 0 and 0 < i < steps:
            lamp_pts.append((x + math.cos(aa) * 2, int(round(y)), z + math.sin(aa) * 2))
        if i < steps * 0.95:
            cut_pts.append((x, z, int(round(y)), aa))
    # Keine Ueberhaenge ueber dem Pfad: ueber dem Weg ist freier Himmel, bergseitig nur eine kurze, steile
    # Boeschung (2:1), die nach wenigen Bloecken auf den natuerlichen Hang trifft - keine Felswand
    tunnel = lambda xi, zi: abs(xi - C) <= 7 and C + IR - 2 <= zi <= gz + 7
    for (x, z, yi, aa) in cut_pts:
        ca, sa = math.cos(aa), math.sin(aa)
        for w in np.arange(-7, 2.01, 0.5):
            xi, zi = int(round(x + ca * w)), int(round(z + sa * w))
            if not (0 <= xi < W and 0 <= zi < L) or tunnel(xi, zi):
                continue
            lim = yi + 6 if w >= -2 else yi + 6 + int((-2 - w) * 2.0)
            col = v.a[xi, lim:, zi]
            col[col > AIR] = AIR
    # Laternen erst nach dem ganzen Pfad setzen: jede steht auf einem eigenen Pfosten auf festem Boden
    for (lx, ly, lz) in lamp_pts:
        xi, zi = int(round(lx)), int(round(lz))
        if not (0 <= xi < W and 0 <= zi < L) or v.a[xi, ly - 1, zi] <= AIR:
            continue
        v.set(xi, ly, zi, "blackstone_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
        v.set(xi, ly + 1, zi, "lantern[hanging=false,waterlogged=false]")
        path_air.discard((xi, ly, zi)); path_air.discard((xi, ly + 1, zi))
    path_region = np.zeros((W, L), bool)
    rr2 = np.sqrt((np.arange(W)[:, None] - C) ** 2 + (np.arange(L)[None, :] - C) ** 2)
    path_region[(rr2 > 22) & (rr2 < 88)] = True
    underpin(v, g, "blackstone", region=path_region, max_depth=6)      # nur kurze Stuetzen unter dem Pfad

    # ------------------------------------------------------------------ Drachenskelett am Osthang
    hgt = v.heights()
    pts = []
    for i in range(70):
        t = i / 69
        aa = -0.6 + t * 1.7
        rr = 46 + 16 * math.sin(t * math.pi)
        x, z = C + math.cos(aa) * rr, C + math.sin(aa) * rr
        pts.append((x, z))
    for i, (x, z) in enumerate(pts):
        xi, zi = int(x), int(z)
        base = hgt[xi, zi] + 1 if 0 <= xi < W and 0 <= zi < L else g
        thick = 1.6 if 8 < i < 50 else 1.0
        v.line((x, base, z), (x, base + 1, z), thick * 0.7, "bone_block[axis=y]")
        if 10 < i < 46 and i % 4 == 0:      # Rippen
            if i + 1 < len(pts):
                tx, tz = pts[i + 1][0] - x, pts[i + 1][1] - z
                nx, nz = -tz, tx; ln = math.hypot(nx, nz); nx /= ln; nz /= ln
                for side in (-1, 1):
                    for s in range(0, 13):
                        u = s / 12
                        rx = x + nx * side * 7 * math.sin(u * math.pi * 0.85)
                        rz = z + nz * side * 7 * math.sin(u * math.pi * 0.85)
                        ry = base + 1 + 9 * math.sin(u * math.pi * 0.6) - u * 3
                        v.set(rx, ry, rz, "bone_block[axis=y]")
    # Fluegelknochen
    for side, (ax, az) in ((-1, pts[24]), (1, pts[28])):
        bb = hgt[int(ax), int(az)] + 2
        for fing in range(4):
            v.line((ax, bb, az), (ax + side * (10 + fing * 3), bb + 14 - fing * 3, az + fing * 4 - 6), 0.5, "bone_block[axis=y]")
    # Schwanz-Ende
    tx, tz = pts[0]
    rubble_pile(v, tx, tz, 4, ["bone_block[axis=y]", "basalt[axis=y]", "blackstone"], seed=3, max_h=2)
    # Pfad freihalten: keine Knochen auf Weg und Treppen
    bone = v.b("bone_block[axis=y]")
    for (x, y, z) in path_air:
        if 0 <= x < W and 0 <= y < H and 0 <= z < L and v.a[x, y, z] == bone:
            v.a[x, y, z] = AIR
    # Beutetruhen: zwei auf der Schrein-Insel, eine auf der Aussichtsplattform, eine am Startplatz
    CH = "chest[facing=%s,type=single,waterlogged=false]"
    chests = [(C - 5, LAKE + 2, C - 2, "east"), (C + 5, LAKE + 2, C - 2, "west"), (C + 5, gy, zp1 - 1, "west"),
              (int(round(C + ex * (rp - 3) - ez * 3)), yb, int(round(C + ez * (rp - 3) + ex * 3)), "north")]
    v.allow.add("chest")
    loot = []
    for (x, y, z, f) in chests:
        if v.a[x, y - 1, z] > AIR:
            v.set(x, y, z, CH % f)
            v.box(x, y + 1, z, x, y + 2, z, "air")
            loot.append([int(x), int(y), int(z), "artifactsmp:dragons_crossbow"])
    tour = [[C + ex * rp, yb, C + ez * rp]] + ramp_pts[::-1] + spiral_pts + [
        [C, gy, gz + 4], [C, gy, gz], [C, gy, zin], [C, gy, zp0 + 1], [C, LAKE + 2, C + IR + 1], [C, LAKE + 3, C + 5]]
    return v, dict(META, gold=(C, LAKE + 2, C), loot=loot, tour=[[round(a, 1), int(b), round(c, 1)] for a, b, c in tour])
