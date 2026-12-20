"""Der Gespaltene Berg (Bergspalter): ein Felsmassiv, das von einer riesigen Axt in zwei Haelften gespalten wurde.
In der Schlucht liegt eine Zwergenschmiede: Fassaden und Hallen in den Felswaenden, Steinbruecken, Lavarinnen,
Ambosse und Hochoefen. Der Goldblock liegt auf dem Schmiedeplatz am Grund der Schlucht unter freiem Himmel."""
import math

import numpy as np

from lib import Vol, AIR, VOID, stair, slab, underpin

META = dict(id="bergspalter", name="Split Mountain", anchor="surface", ground=10, blend=12,
            biomes=["taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga"], min_biome_score=0.5,
            weapon="Bergspalter")

DWARF = [("deepslate_bricks", 4), ("polished_deepslate", 2), ("deepslate_tiles", 2), ("cracked_deepslate_bricks", 1)]


def build():
    W = L = 156; H = 116; g = 10
    v = Vol(W, H, L, seed=81)
    C = W // 2
    rng = np.random.default_rng(23)
    xs = np.arange(W)[:, None]; zs = np.arange(L)[None, :]
    n1 = v.noise2(24, 1, 4); n2 = v.noise2(8, 2, 2)
    d = np.sqrt(((xs - C) / 1.15) ** 2 + (zs - C) ** 2) + (n1 - 0.5) * 22
    hm = g + 92 * np.clip(1 - d / 74, 0, 1) ** 1.25 + (n2 - 0.5) * 6
    # zwei Gipfel links/rechts der Spalte
    hm += 14 * np.exp(-(((xs - C + 18) ** 2 + (zs - C + 20) ** 2) / 300.0)) + 12 * np.exp(-(((xs - C - 22) ** 2 + (zs - C - 22 + 40) ** 2) / 300.0))
    # weicher Uebergang: am Rand des Fussabdrucks laeuft der Berg flach auf Bodenhoehe aus (keine Klippe zum Gelaende)
    rim = np.clip((74 - d) / 18.0, 0, 1)
    rim = rim * rim * (3 - 2 * rim)
    hm = g + (hm - g) * rim
    foot = hm > g + 0.5
    hi = np.round(hm).astype(int)
    v.fill((v.Y <= hi[:, None, :]) & foot[:, None, :], "stone")
    nn = v.noise3(9, 4)
    rock = v.a == v.b("stone")
    seq = np.array([v.b(b) for b in ["deepslate", "stone", "andesite", "stone", "granite", "stone", "tuff", "stone", "andesite", "diorite"]], np.uint16)
    li = ((v.Y + nn * 12) / 6).astype(int) % len(seq)
    v.a[rock] = np.broadcast_to(seq[li], v.a.shape)[rock]
    # Oberflaeche: Gras unten, Geroell, Schnee oben
    gx, gz = np.gradient(hm); slope = np.hypot(gx, gz)
    for x in range(W):
        for z in range(L):
            if not foot[x, z]:
                continue
            y = hi[x, z]
            if y > g + 78:
                v.a[x, y, z] = v.b("snow_block")
            elif (slope[x, z] < 1.0 and y < g + 45) or y < g + 10:          # flacher Fuss: Wiese wie das Gelaende
                v.a[x, y, z] = v.b("grass_block[snowy=false]")
                if y - 1 >= 0:
                    v.a[x, y - 1, z] = v.b("dirt")
            elif n2[x, z] > 0.7:
                v.a[x, y, z] = v.b("gravel")
            elif n2[x, z] < 0.25:
                v.a[x, y, z] = v.b("cobblestone")

    # ------------------------------------------------------------------ Die Spalte (West-Ost)
    FL = g + 1        # Boden der Schlucht
    wig = np.sin(np.arange(W) * 0.05) * 4 + (v.noise2(20, 9, 2)[:, 0] - 0.5) * 6
    n3 = v.noise3(5, 11)
    for x in range(W):
        cz = C + wig[x]
        hw_prev = 0.0
        for y in range(FL, H):
            hw = 6 + (y - FL) * 0.13 + (n3[x, min(y, H - 1), int(cz)] - 0.5) * 4
            hw = max(hw, hw_prev)                   # nach oben nie schmaler -> keine ueberhaengenden Felsen
            hw_prev = hw
            z0, z1 = int(cz - hw), int(cz + hw)
            z0, z1 = max(0, z0), min(L - 1, z1)
            seg = v.a[x, y, z0:z1 + 1]
            seg[seg > AIR] = AIR
    # Schluchtboden: Pflaster
    for x in range(W):
        cz = C + wig[x]
        for z in range(int(cz - 7), int(cz + 8)):
            if 0 <= z < L and foot[x, z] and hi[x, z] > FL:
                v.a[x, FL - 1, z] = v.b(["polished_andesite", "stone_bricks", "cobblestone", "andesite"][int(rng.integers(4))])

    # ------------------------------------------------------------------ Schmiedeplatz mit Goldblock
    GX = C
    GZ = int(round(C + wig[GX]))
    # Platz in der Schlucht etwas aufweiten, damit der Schmiedeplatz frei steht und nicht in der Felswand klebt
    PAV = ["polished_andesite", "stone_bricks", "cobblestone", "andesite"]
    for x in range(GX - 11, GX + 12):
        for z in range(GZ - 10, GZ + 11):
            for y in range(FL, FL + 14):
                rx, rz = 10.5 + (y - FL) * 0.25, 8.5 + (y - FL) * 0.25
                if ((x - GX) / rx) ** 2 + ((z - GZ) / rz) ** 2 > 1:
                    continue
                if y == FL and v.a[x, y, z] > AIR and v.a[x, FL - 1, z] > AIR:
                    v.a[x, FL - 1, z] = v.b(PAV[int(rng.integers(4))])
                v.a[x, y, z] = AIR
    v.box(GX - 6, FL - 1, GZ - 5, GX + 6, FL - 1, GZ + 5, "polished_blackstone_bricks")
    v.box(GX - 2, FL, GZ - 2, GX + 2, FL, GZ + 2, "chiseled_polished_blackstone")
    v.box(GX - 1, FL + 1, GZ - 1, GX + 1, FL + 1, GZ + 1, "polished_blackstone")
    v.set(GX, FL + 1, GZ, "gold_block")
    v.box(GX - 2, FL + 1, GZ - 2, GX + 2, H - 1, GZ + 2, "air") if False else None
    v.set(GX, FL + 1, GZ, "gold_block")
    # Lavarinnen (eingefasst) vor den Hallen
    for x in list(range(GX - 22, GX - 8)) + list(range(GX + 9, GX + 23)):
        cz = int(round(C + wig[x]))
        v.set(x, FL - 1, cz, "lava")
        v.set(x, FL - 2, cz, "magma_block")
        v.set(x, FL - 1, cz - 1, "polished_blackstone_bricks"); v.set(x, FL - 1, cz + 1, "polished_blackstone_bricks")
    for x in (GX - 23, GX - 8, GX + 8, GX + 23):
        v.set(x, FL - 1, int(round(C + wig[x])), "polished_blackstone_bricks")
    # Schmiede-Einrichtung um den Platz
    for (dx, dz, b) in ((-5, -4, "anvil[facing=east]"), (5, -4, "chipped_anvil[facing=west]"), (-5, 4, "smithing_table"),
                        (5, 4, "grindstone[face=floor,facing=north]"), (-6, 0, "blast_furnace[facing=east,lit=true]"),
                        (6, 0, "blast_furnace[facing=west,lit=true]"), (-6, 1, "furnace[facing=east,lit=true]"),
                        (6, -1, "furnace[facing=west,lit=true]")):
        v.set(GX + dx, FL, GZ + dz, b)
    for (dx, dz) in ((-6, -5), (6, -5), (-6, 5), (6, 5)):
        v.box(GX + dx, FL, GZ + dz, GX + dx, FL + 3, GZ + dz, "polished_blackstone_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
        v.set(GX + dx, FL + 4, GZ + dz, "lantern[hanging=false,waterlogged=false]")

    # ------------------------------------------------------------------ Zwergenhallen in beiden Felswaenden
    def facade(x, side):
        cz = C + wig[x]
        # Waende finden: erste feste Spalte von der Mitte nach aussen auf Bodenhoehe
        z = int(cz)
        while 0 < z < L - 1 and v.a[x, FL + 2, z] <= AIR:
            z += side
        wz = z
        fz0 = wz - side
        # Felsen hinter der Fassade schliessen: keine Luftluecken zwischen Fassade und Schluchtwand
        for xx in range(x - 7, x + 8):
            for yy in range(FL - 1, FL + 24):
                zz = fz0 + side
                n = 0
                while 0 <= zz < L and n < 14 and v.a[xx, yy, zz] <= AIR:
                    zz += side; n += 1
                if not (0 <= zz < L) or n >= 14 or n == 0:
                    continue          # kein Fels in der Naehe -> nichts auffuellen
                zz = fz0 + side
                for _ in range(n):
                    if yy == FL - 1 or v.a[xx, yy - 1, zz] > AIR:          # nur auf Halt -> keine Ueberhaenge
                        v.a[xx, yy, zz] = v.b(["stone", "andesite", "stone", "cobblestone", "tuff"][(xx * 7 + yy * 3 + zz) % 5])
                    zz += side
        # Halle in den Fels
        depth = 22
        za, zb = (wz, wz + side * depth)
        z0, z1 = sorted((za, zb))
        v.box(x - 5, FL - 1, z0, x + 5, FL + 9, z1, DWARF)
        # Innenraum: vorne offen, Rueckwand (Tiefenschiefer) bleibt auf beiden Seiten stehen
        if side > 0:
            v.box(x - 4, FL, z0, x + 4, FL + 7, z1 - 1, "air")
        else:
            v.box(x - 4, FL, z0 + 1, x + 4, FL + 7, z1, "air")
        v.box(x - 4, FL - 1, z0, x + 4, FL - 1, z1, "polished_deepslate")
        v.box(x - 1, FL - 1, z0, x + 1, FL - 1, z1, "deepslate_tiles")
        # Pfeilerpaare im Abstand 4, 9, 14 vom Eingang; Tisch hinten bei 19; Truhen an den Seitenwaenden bei 17
        hz = lambda dd: wz + side * dd
        for dd in (4, 9, 14):
            zz = hz(dd)
            for xx in (x - 3, x + 3):
                v.box(xx, FL, zz, xx, FL + 7, zz, "polished_deepslate")
            v.set(x, FL + 7, zz, "lantern[hanging=true,waterlogged=false]")
        far = hz(19)
        v.box(x - 2, FL, far, x + 2, FL, far, "spruce_slab[type=top,waterlogged=false]")
        v.set(x - 4, FL, hz(17), "chest[facing=east,type=single,waterlogged=false]")
        v.set(x + 4, FL, hz(17), "chest[facing=west,type=single,waterlogged=false]")
        v.set(x - 4, FL, far, "barrel[facing=up,open=false]")
        v.set(x + 4, FL, far, "barrel[facing=up,open=false]")
        v.set(x, FL + 1, far, "candle[candles=3,lit=true,waterlogged=false]")
        # Fassade: Pfeiler, Tor, Giebel
        fz = wz - side * 1
        v.box(x - 7, FL - 1, fz, x + 7, FL + 14, fz, DWARF)
        v.box(x - 3, FL, fz, x + 3, FL + 7, fz, "air")
        for i in range(3):
            v.box(x - 3 + i, FL + 8 + i, fz, x + 3 - i, FL + 8 + i, fz, "air")
            v.box(x - 3 + i, FL + 8 + i, fz + side, x + 3 - i, FL + 8 + i, fz + side, "polished_deepslate")   # Nische
        for xx in (x - 6, x - 5, x + 5, x + 6):
            v.box(xx, FL - 1, fz - side, xx, FL + 13, fz - side, "polished_deepslate" if xx in (x - 6, x + 6) else "deepslate_tiles")
        v.box(x - 7, FL + 15, fz, x + 7, FL + 15, fz, "polished_blackstone_bricks")
        for i in range(6):
            v.box(x - 6 + i, FL + 16 + i, fz, x + 6 - i, FL + 16 + i, fz, "polished_blackstone_bricks" if i < 5 else "chiseled_polished_blackstone")
        v.set(x, FL + 12, fz - side, "lantern[hanging=false,waterlogged=false]") if False else None
        for xx in (x - 4, x + 4):
            v.set(xx, FL + 8, fz - side, "soul_lantern[hanging=false,waterlogged=false]")
        # Waechterstatuen
        for xx in (x - 9, x + 9):
            v.box(xx - 1, FL, fz - side * 2, xx + 1, FL, fz - side * 2, "polished_andesite")
            v.box(xx, FL + 1, fz - side * 2, xx, FL + 3, fz - side * 2, "stone_bricks")
            v.box(xx - 1, FL + 4, fz - side * 2, xx + 1, FL + 5, fz - side * 2, "stone_bricks")
            v.set(xx, FL + 6, fz - side * 2, "chiseled_stone_bricks")
            v.box(xx + (1 if xx > x else -1), FL + 2, fz - side * 3, xx + (1 if xx > x else -1), FL + 8, fz - side * 3, "stone_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
            v.set(xx + (1 if xx > x else -1), FL + 9, fz - side * 3, "polished_deepslate")
        return wz
    for (x, side) in ((C - 34, -1), (C - 34, 1), (C + 34, -1), (C + 34, 1)):
        if 12 <= x < W - 12:
            facade(x, side)

    # ------------------------------------------------------------------ Steinbruecken ueber die Schlucht (nicht ueber dem Goldblock)
    for (x, y) in ((C - 20, FL + 22), (C + 18, FL + 38), (C - 46, FL + 40)):
        cz = C + wig[x]
        def anchored(sg):
            for d in range(4, 22):
                zz = int(cz + sg * d)
                if 0 <= zz < L and all(v.is_solid(xx, y, zz) for xx in (x - 2, x + 2)):
                    return True
            return False
        if not (anchored(1) and anchored(-1)):
            continue          # wuerde frei in der Luft haengen -> weglassen
        for z in range(int(cz - 30), int(cz + 31)):
            if not (0 <= z < L):
                continue
            arch = int(4 * (1 - ((z - cz) / 18.0) ** 2)) if abs(z - cz) < 18 else 0
            for xx in range(x - 2, x + 3):
                if v.a[xx, y, z] <= AIR:
                    v.set(xx, y, z, "stone_bricks" if abs(xx - x) < 2 else "polished_andesite")
                for k in range(1, arch + 1):
                    if v.a[xx, y - k, z] <= AIR and abs(z - cz) > 3 + k:
                        v.set(xx, y - k, z, "stone_bricks")
            for xx in (x - 2, x + 2):
                if v.a[xx, y + 1, z] <= AIR:
                    v.set(xx, y + 1, z, "stone_brick_wall[east=none,north=none,south=none,west=none,up=true,waterlogged=false]")
        v.ruin(x, y, cz + (6 if x % 2 else -5), 2.5, seed=x, rubble=0.2, floor_y=FL)

    # ------------------------------------------------------------------ Die riesige Axt, die den Berg gespalten hat (Ostende)
    AX = C + 44                     # zwischen den beiden Berghaelften (nicht mehr am Rand des Massivs)
    acz = float(np.mean([C + wig[x] for x in range(AX - 24, AX + 8)]))   # mittig in der Schlucht entlang der ganzen Axt
    top = int(max(hi[AX, int(acz) - 12], hi[AX, int(acz) + 12]))
    # Axtkopf (Bartaxt): Klinge in der x-y-Ebene, steckt schraeg (45 Grad) tief im Schluchtboden - wie in einen
    # Hackklotz geschlagen; nur Nacken, Auge und die obere Klingenhaelfte schauen heraus, der Stiel ragt schraeg hoch
    bz = int(round(acz))
    ex, ey = AX + 0.0, FL + 11.0                    # Auge (Stielloch)
    d = np.array([-0.71, 0.71])                     # Stielrichtung (nach Westen hoch)
    bdir = np.array([-0.71, -0.71])                 # Klingenrichtung (schraeg in den Boden)
    Lb = 21.0
    for xx in range(int(ex - 30), int(ex + 12)):
        for yy in range(int(ey - 26), int(ey + 10)):
            rel = np.array([xx - ex, yy - ey])
            sb, tb = rel @ bdir, rel @ d
            if -5.5 <= sb < 0:                      # Nacken (Hammerruecken) hinter dem Auge
                if abs(tb) <= 2.6:
                    for zz in range(bz - 2, bz + 3):
                        v.set(xx, yy, zz, "polished_blackstone_bricks" if abs(tb) > 1.6 or abs(zz - bz) == 2 else "polished_deepslate")
                continue
            if sb < 0:
                continue
            u = min(1.0, sb / Lb)
            wp = 2.2 + 7.0 * u ** 1.5                # Richtung Stiel
            wm = 2.2 + 12.0 * u ** 1.9               # Bart nach unten/hinten
            if not (-wm <= tb <= wp):
                continue
            tn = tb / (wp if tb >= 0 else wm)
            send = Lb + 2.8 * (1 - tn * tn)         # gewoelbte Schneide
            if sb > send:
                continue
            edge = sb > send - 1.7
            border = (tb > wp - 1.3) or (tb < -wm + 1.3)
            collar = 4.0 < sb < 5.2
            if edge:
                blk, th = "smooth_stone", 0
            elif collar:
                blk, th = "polished_blackstone_bricks", 2
            elif border:
                blk, th = "polished_andesite", 1
            else:
                blk, th = "polished_deepslate", 1 if sb < Lb - 5 else 0
            for zz in range(bz - th, bz + th + 1):
                v.set(xx, yy, zz, blk)
    # Auge mit Manschette
    for zz in range(bz - 2, bz + 3):
        v.fill(v.sphere(ex, ey, zz, 2.2, 1.0) & (v.Z == zz), "polished_blackstone_bricks")
    # Stiel steigt flach nach Westen, mit Knauf und Lederwicklung
    hx, hy, hz = ex, ey, bz
    HL = 30
    end = (hx + d[0] * HL, hy + d[1] * HL, hz)
    v.line((hx, hy, hz), end, 1.3, "stripped_dark_oak_log[axis=y]")
    v.line(end, (end[0] + d[0] * 2.5, end[1] + d[1] * 2.5, hz), 1.9, "polished_blackstone_bricks")
    for k in range(4):
        t = 0.62 + k * 0.07
        p0 = (hx + d[0] * HL * t, hy + d[1] * HL * t, hz)
        p1 = (hx + d[0] * HL * (t + 0.025), hy + d[1] * HL * (t + 0.025), hz)
        v.line(p0, p1, 1.6, "brown_wool")
    # Einschlagstelle: aufgebrochener Boden, Risse und Brocken rund um die Klinge
    for xx in range(int(ex - 24), int(ex + 6)):
        for zz in range(bz - 6, bz + 7):
            if not (0 <= xx < W and 0 <= zz < L):
                continue
            ys = FL - 1
            inblade = v.a[xx, ys, zz] > AIR and ("deepslate" in v.pal[v.a[xx, ys, zz]] or "andesite" in v.pal[v.a[xx, ys, zz]]
                                                 or "smooth_stone" in v.pal[v.a[xx, ys, zz]] or "blackstone" in v.pal[v.a[xx, ys, zz]]) and abs(zz - bz) <= 2
            if inblade or v.a[xx, ys, zz] <= AIR:
                continue
            dd = abs(zz - bz)
            r = rng.random()
            if dd <= 4 and r < 0.75:
                v.a[xx, ys, zz] = v.b(["cobbled_deepslate", "gravel", "cracked_stone_bricks", "tuff"][int(rng.integers(4))])
                if dd >= 3 and r < 0.25 and v.a[xx, FL, zz] <= AIR:
                    v.set(xx, FL, zz, "cobbled_deepslate")
    # Risse/Truemmer am Spaltrand
    for k in range(30):
        x = int(rng.integers(10, W - 10))
        cz = C + wig[x] + rng.choice([-1, 1]) * (9 + rng.random() * 4)
        y = FL
        zi = int(cz)
        if 0 <= zi < L and v.a[x, y, zi] <= AIR:
            for hh in range(int(rng.integers(1, 3))):
                v.set(x, y + hh, zi, ["cobblestone", "andesite", "stone", "mossy_cobblestone"][int(rng.integers(4))])
    # Eingaenge der Schlucht frei (West/Ost) - Bodenrampe aus der Schlucht nach draussen ist durch die Spalte gegeben
    # Baeume auf den unteren Hangflaechen (Fichten)
    for k in range(40):
        x, z = int(rng.integers(6, W - 6)), int(rng.integers(6, L - 6))
        if foot[x, z] and abs(z - (C + wig[x])) > 26 and v.a[x, hi[x, z], z] == v.b("grass_block[snowy=false]"):
            y = hi[x, z] + 1
            hh = int(rng.integers(6, 11))
            v.box(x, y, z, x, y + hh, z, "spruce_log[axis=y]")
            for i in range(hh - 1):
                r = 2.6 * (1 - i / hh) + 0.4
                if i % 2 == 0 or i > hh - 4:
                    v.fill(v.cyl(x, z, r, y + 2 + i, y + 2 + i) & (v.a <= AIR), "spruce_leaves[distance=1,persistent=true,waterlogged=false]")
            v.set(x, y + hh + 1, z, "spruce_leaves[distance=1,persistent=true,waterlogged=false]")
    for (dx, dz) in ((-7, -3), (7, 3)):
        v.set(GX + dx, FL, GZ + dz, "chest[facing=%s,type=single,waterlogged=false]" % ("east" if dx < 0 else "west"))
    v.allow.add("chest")
    v.rod = "polished_blackstone_wall"
    loot = []
    for i, p in enumerate(v.pal):
        if p.startswith("minecraft:chest["):
            for (x, y, z) in np.argwhere(v.a == i):
                loot.append([int(x), int(y), int(z), "artifactsmp:bergspalter"])
    tour = [[x, FL, int(round(C + wig[x]))] for x in range(3, GX - 14, 8)] + [[GX - 6, FL + 1, GZ]]
    return v, dict(META, gold=(GX, FL + 1, GZ), loot=loot, tour=tour)
