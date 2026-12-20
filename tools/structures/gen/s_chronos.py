"""Observatorium der Zeit (Chronos Zepter): halb im Wuestensand versunkene Anlage mit riesiger Sonnenuhr,
Armillarsphaere (Ringe aus Kupfer) ueber dem Goldblock, eingestuerztem Uhrturm, Saeulenhalle und einer
zerbrochenen Sanduhr-Statue."""
import math

import numpy as np
from scipy.ndimage import binary_dilation

from lib import Vol, AIR, VOID, stair, slab, underpin
from parts import gothic_window
from town import house, stall, palm, well, town_wall, POT_LOOT

META = dict(id="chronos_zepter", name="Observatory of Time", anchor="surface", ground=8, blend=12,
            biomes=["desert"], min_biome_score=0.6,
            weapon="Chronos Zepter")

SAND = [("sandstone", 4), ("cut_sandstone", 3), ("smooth_sandstone", 2), ("chiseled_sandstone", 1)]
RING = [("waxed_exposed_cut_copper", 3), ("waxed_weathered_cut_copper", 2), ("waxed_cut_copper", 1)]


def ring(v, cx, cy, cz, r, normal, spec):
    nrm = np.array(normal, float); nrm /= np.linalg.norm(nrm)
    a = np.cross(nrm, [0, 1, 0]) if abs(nrm[1]) < 0.9 else np.cross(nrm, [1, 0, 0])
    a /= np.linalg.norm(a); b = np.cross(nrm, a)
    for t in np.linspace(0, 2 * math.pi, int(2 * math.pi * r * 3)):
        p = np.array([cx, cy, cz]) + (a * math.cos(t) + b * math.sin(t)) * r
        v.set(*p, spec if isinstance(spec, str) else spec[int(t * 10) % len(spec)][0])


def observatory():
    W = L = 118; H = 72; g = 8
    v = Vol(W, H, L, seed=71)
    v.rod = "sandstone_wall"
    C = W // 2
    rng = np.random.default_rng(17)
    G = g
    xs = np.arange(W)[:, None]; zs = np.arange(L)[None, :]
    rr = np.sqrt((xs - C) ** 2 + (zs - C) ** 2)
    n = v.noise2(16, 5, 3)
    area = rr < 56 + (n - 0.5) * 10
    v.fill(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y < G), [("sandstone", 3), ("sand", 2)])
    v.fill(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y >= G), "air")

    # ------------------------------------------------------------------ Zentrum: "Platz der Stunden" (neu)
    # Gestufte runde Plattform, buendiges Zifferblatt-Mosaik mit Stundenmarken und kupfernen Zeigern (10:10),
    # Kranz aus 12 Saeulen mit umlaufendem Architrav, gestuftes Podest mit dem Goldblock unter freiem Himmel.
    PR = 24
    for i in range(4):
        v.fill(v.cyl(C, C, PR + 3 - i, G - 1 + i, G - 1 + i), SAND if i < 3 else "smooth_sandstone")
    PY = G + 3                                      # Laufhoehe auf der Plattform (Boden = PY - 1)
    FY = PY - 1
    xx_, zz_ = np.meshgrid(np.arange(W), np.arange(L), indexing="ij")
    rr_ = np.sqrt((xx_ - C) ** 2 + (zz_ - C) ** 2)
    ang_ = (np.arctan2(zz_ - C, xx_ - C) + math.pi / 2) % (2 * math.pi)      # 0 = Norden (12 Uhr), im Uhrzeigersinn
    def floor(mask, blk):
        for (x, z) in zip(*np.nonzero(mask)):
            v.set(x, FY, z, blk)
    floor(rr_ <= PR, "smooth_sandstone")
    floor((rr_ > PR - 1.6) & (rr_ <= PR), "cut_sandstone")
    floor((rr_ > 20.2) & (rr_ <= 20.9), "chiseled_sandstone")
    floor((rr_ > 14.2) & (rr_ <= 14.9), "chiseled_sandstone")
    floor((rr_ > 7.6) & (rr_ <= 8.4), "blue_terracotta")
    hour = ang_ / (2 * math.pi) * 12
    dh = np.abs(((hour + 0.5) % 1.0) - 0.5)                                 # Abstand zur naechsten vollen Stunde
    big = (np.round(hour) % 3 == 0)
    floor((rr_ > 15.5) & (rr_ < 19.8) & big & (dh * rr_ * 2 * math.pi / 12 < 1.1), "blue_terracotta")
    floor((rr_ > 16.8) & (rr_ < 19.8) & ~big & (dh * rr_ * 2 * math.pi / 12 < 0.6), "orange_terracotta")
    def hand(hour_pos, r0, r1, wdt, blk):
        a = -math.pi / 2 + 2 * math.pi * hour_pos / 12
        for t in np.arange(r0, r1, 0.25):
            for w in np.arange(-wdt, wdt + 0.01, 0.25):
                x = C + math.cos(a) * t - math.sin(a) * w; z = C + math.sin(a) * t + math.cos(a) * w
                v.set(x, FY, z, blk)
    hand(10.15, 5, 11.5, 0.8, "waxed_cut_copper")                # Stundenzeiger
    hand(2.0, 5, 17.5, 0.4, "waxed_exposed_cut_copper")          # Minutenzeiger
    # Podest in drei Stufen, Goldblock oben in der Mitte
    v.fill(v.cyl(C, C, 5.5, PY, PY), "cut_sandstone")
    v.fill(v.cyl(C, C, 4.4, PY + 1, PY + 1), "chiseled_sandstone")
    v.fill(v.cyl(C, C, 3.3, PY + 2, PY + 2), "smooth_sandstone")
    for (dx, dz, f) in ((0, 1, "north"), (0, -1, "south"), (1, 0, "west"), (-1, 0, "east")):
        for (rad, yy) in ((6, PY), (5, PY + 1), (4, PY + 2)):
            for w in (-1, 0, 1):
                v.set(C + dx * rad + (w if dz else 0), yy, C + dz * rad + (w if dx else 0), stair("sandstone", f))
    v.set(C, PY + 2, C, "gold_block")
    # vier Saeulchen mit Kupferlampen auf den Diagonalen
    for k in range(4):
        a = math.pi / 4 + k * math.pi / 2
        x, z = int(round(C + math.cos(a) * 9)), int(round(C + math.sin(a) * 9))
        v.set(x, PY, z, "chiseled_sandstone")
        v.box(x, PY + 1, z, x, PY + 2, z, "smooth_sandstone")
        v.set(x, PY + 3, z, "waxed_copper_bulb[lit=true,powered=false]")
    # Saeulenkranz: 12 Saeulen (versetzt zwischen den Stunden, Eingaenge N/O/S/W frei), Architrav-Ring oben
    CR = 22
    for k in range(12):
        a = -math.pi / 2 + 2 * math.pi * (k + 0.5) / 12
        x, z = int(round(C + math.cos(a) * CR)), int(round(C + math.sin(a) * CR))
        v.box(x - 1, PY, z - 1, x + 1, PY, z + 1, "chiseled_sandstone")
        v.box(x, PY + 1, z, x, PY + 6, z, "cut_sandstone")
        v.set(x, PY + 3, z, "orange_terracotta")
        v.box(x - 1, PY + 7, z - 1, x + 1, PY + 7, z + 1, "chiseled_sandstone")
    v.fill(v.cyl(C, C, CR + 1.6, PY + 8, PY + 8, r_in=CR - 1.6), "smooth_sandstone")
    v.fill(v.cyl(C, C, CR + 1.6, PY + 9, PY + 9, r_in=CR + 0.6), "cut_sandstone")
    v.fill(v.cyl(C, C, CR - 0.6, PY + 9, PY + 9, r_in=CR - 1.6), "cut_sandstone")
    for k in range(12):
        a = -math.pi / 2 + 2 * math.pi * (k + 0.5) / 12
        x, z = int(round(C + math.cos(a) * CR)), int(round(C + math.sin(a) * CR))
        v.set(x, PY + 9, z, "chiseled_sandstone")
        v.set(x, PY + 10, z, "lantern[hanging=false,waterlogged=false]")
        v.set(x, PY + 7, z, "chiseled_sandstone")
    for k in range(12):                                            # Stundenmarken aussen am Ring (blau, alle 3 Std)
        a = -math.pi / 2 + 2 * math.pi * k / 12
        x, z = C + math.cos(a) * (CR + 1.6), C + math.sin(a) * (CR + 1.6)
        v.set(x, PY + 8, z, "blue_terracotta" if k % 3 == 0 else "orange_terracotta")
    # Treppen auf die Plattform (4 Seiten)
    for (dx, dz, f) in ((0, 1, "north"), (0, -1, "south"), (1, 0, "west"), (-1, 0, "east")):
        for i in range(4):
            for w in range(-3, 4):
                x = C + dx * (PR + 3 - i) + (w if dz else 0); z = C + dz * (PR + 3 - i) + (w if dx else 0)
                v.set(x, G - 1 + i, z, stair("sandstone", f))

    # ------------------------------------------------------------------ Eingestuerzter Uhrturm (Norden)
    TX0, TZ0, TS = C - 7, 6, 15
    TX0c, TZ0c = TX0, TZ0
    TH = 46
    v.box(TX0, G - 1, TZ0, TX0 + TS - 1, G + TH, TZ0 + TS - 1, SAND)
    v.box(TX0 + 2, G, TZ0 + 2, TX0 + TS - 3, G + TH, TZ0 + TS - 3, "air")
    for y in range(G + 8, G + TH, 9):
        v.box(TX0 - 1, y, TZ0 - 1, TX0 + TS, y, TZ0 + TS, "cut_sandstone")
        v.box(TX0 + 2, y, TZ0 + 2, TX0 + TS - 3, y, TZ0 + TS - 3, "air")          # Gesims nur aussen
        v.box(TX0 + 2, y - 1, TZ0 + 2, TX0 + TS - 3, y - 1, TZ0 + TS - 3, "smooth_sandstone")
        v.box(TX0 + 2, y - 1, TZ0 + 2, TX0 + 3, y - 1, TZ0 + 3, "air")
    for y in range(G, G + TH - 8):
        v.set(TX0 + 2, y, TZ0 + 2, "ladder[facing=south,waterlogged=false]")
    # Eingang durch die ganze (2 Bloecke dicke) Mauer, Rahmen aussen
    v.box(C - 2, G, TZ0 + TS - 2, C + 2, G + 5, TZ0 + TS - 1, "air")
    v.box(C - 3, G + 6, TZ0 + TS - 1, C + 3, G + 6, TZ0 + TS - 1, "chiseled_sandstone")
    # Erdgeschoss: Leiter-Ecke frei, etwas Einrichtung
    v.box(TX0 + 2, G - 1, TZ0 + 2, TX0 + TS - 3, G - 1, TZ0 + TS - 3, "smooth_sandstone")
    # Zifferblatt (Sueden) mit Zeigern
    FC, FY, FR = C, G + 30, 6
    fz = TZ0 + TS - 1
    for x in range(FC - FR - 1, FC + FR + 2):
        for y in range(FY - FR - 1, FY + FR + 2):
            d = math.hypot(x - FC, y - FY)
            if d <= FR + 1.3:
                v.set(x, y, fz + 1, "chiseled_sandstone" if d > FR + 0.2 else "smooth_quartz")
    for k in range(12):
        a = 2 * math.pi * k / 12
        v.set(FC + math.cos(a) * (FR - 0.6), FY + math.sin(a) * (FR - 0.6), fz + 2, "polished_blackstone_button[face=wall,facing=south,powered=false]")
    v.line((FC, FY, fz + 2), (FC + 3.5, FY + 2.5, fz + 2), 0.5, "polished_blackstone")
    v.line((FC, FY, fz + 2), (FC - 1, FY + 5, fz + 2), 0.5, "polished_blackstone")
    v.set(FC, FY, fz + 2, "waxed_cut_copper")
    for xs_, fac in ((TX0 - 1, "west"), (TX0 + TS, "east")):
        sx = -1 if fac == "west" else 1
        for z in range(TZ0 + TS // 2 - FR - 1, TZ0 + TS // 2 + FR + 2):
            for y in range(FY - FR - 1, FY + FR + 2):
                d = math.hypot(z - (TZ0 + TS // 2), y - FY)
                if d <= FR + 1.3:
                    v.set(xs_, y, z, "chiseled_sandstone" if d > FR + 0.2 else "smooth_quartz")
        for k in range(12):
            a = 2 * math.pi * k / 12
            v.set(xs_ + sx, FY + math.sin(a) * (FR - 0.6), TZ0 + TS // 2 + math.cos(a) * (FR - 0.6),
                  f"polished_blackstone_button[face=wall,facing={fac},powered=false]")
        zc = TZ0 + TS // 2
        v.line((xs_ + sx, FY, zc), (xs_ + sx, FY + 4, zc + 2), 0.5, "polished_blackstone")
        v.line((xs_ + sx, FY, zc), (xs_ + sx, FY - 1, zc - 3), 0.5, "polished_blackstone")
    for y in range(G + 3, G + 26, 9):                               # Lichtschlitze
        for zz in (TZ0 + 4, TZ0 + TS - 5):
            v.box(TX0, y, zz, TX0, y + 2, zz, "air"); v.box(TX0 + TS - 1, y, zz, TX0 + TS - 1, y + 2, zz, "air")
    for (cx_, cz_, dx, dz) in ((TX0, TZ0, -1, -1), (TX0 + TS - 1, TZ0, 1, -1), (TX0, TZ0 + TS - 1, -1, 1), (TX0 + TS - 1, TZ0 + TS - 1, 1, 1)):
        v.box(cx_ + dx, G - 1, cz_, cx_ + dx, G + 34, cz_, "chiseled_sandstone")
        v.box(cx_, G - 1, cz_ + dz, cx_, G + 34, cz_ + dz, "chiseled_sandstone")
    # obere Haelfte eingestuerzt, Truemmer im Sand
    v.ruin(TX0 + 4, G + TH - 2, TZ0 + 4, 9, seed=3, rubble=0.0)
    v.ruin(TX0 + 12, G + TH - 6, TZ0 + 10, 6, seed=4, rubble=0.0)
    for k in range(60):
        x, z = int(TX0 - 6 + rng.integers(0, 30)), int(TZ0 + TS + rng.integers(0, 14))
        hgt = v.heights()[x, z] if k % 10 == 0 else None
        y = G
        while y < H - 1 and v.a[x, y, z] > AIR:
            y += 1
        if y < G + 3 and math.hypot(x - C, z - C) > PR + 4 and not (abs(x - C) <= 4 and z < TZ0 + TS + 8):
            v.set(x, y, z, ["cut_sandstone", "sandstone", "chiseled_sandstone", "smooth_sandstone"][int(rng.integers(4))])

    # ------------------------------------------------------------------ Tempel der Stunden (Osten), aegyptisch:
    # Pylon-Tor mit begehbaren Tuermen -> Saeulenhof -> Saeulenhalle -> Allerheiligstes mit Sanduhr und 12 Stunden-Kerzen
    TX0, TX1, TZ0, TZ1 = C + 29, C + 52, C - 12, C + 12
    v.box(TX0, G - 1, TZ0 - 1, TX1, G - 1, TZ1 + 1, "smooth_sandstone")
    # Pylon (zwei geboeschte Tuerme, hohl, innen Leiter aufs Dach)
    PX0, PX1, PH = TX0, TX0 + 4, 15
    for (z0, z1, outer) in ((TZ0 - 1, C - 3, -1), (C + 3, TZ1 + 1, 1)):
        for h in range(PH):
            ins = h // 5
            xa = PX0 + ins
            za, zb = (z0 + ins, z1) if outer < 0 else (z0, z1 - ins)
            v.box(xa, G + h, za, PX1, G + h, zb, SAND)
            if h < PH - 1:
                v.box(xa + 1, G + h, za + 1, PX1 - 1, G + h, zb - 1, "air")
        for z in range(z0 + 1, z1, 2):          # Zinnen
            zz = z
            if (outer < 0 and z >= z0 + 2) or (outer > 0 and z <= z1 - 2):
                v.set(PX1, G + PH, zz, "cut_sandstone")
        lz = C - 6 if outer < 0 else C + 6
        for y in range(G, G + PH):
            v.set(PX1 - 1, y, lz, "ladder[facing=west,waterlogged=false]")
        dz = lz + (-2 if outer < 0 else 2)
        v.box(PX1, G, dz, PX1, G + 1, dz, "air")                    # Tuer zum Hof
        v.set(PX1 - 1, G, dz, "air"); v.set(PX1 - 1, G + 1, dz, "air")
        # Reliefband auf der Westseite
        for h in range(2, PH - 2, 3):
            xa = PX0 + h // 5
            for z in range(z0 + 2 + h // 5, z1 - 1):
                if (z + h) % 3 == 0:
                    v.set(xa, G + h, z, "chiseled_sandstone")
    # Tor mit Sturz und gefluegelter Sonnenscheibe
    v.box(PX0 + 1, G, C - 2, PX1, G + 7, C + 2, "air")
    v.box(PX0 + 1, G + 8, C - 2, PX1, G + 10, C + 2, SAND)
    v.box(PX0 + 1, G + 8, C - 2, PX0 + 1, G + 10, C + 2, "cut_sandstone")
    for z in range(C - 6, C + 7):
        w = abs(z - C)
        if w <= 1:
            v.set(PX0 + (1 if w == 0 else 1), G + 9, z, "orange_terracotta")
        else:
            xa = PX0 + 1 if w <= 2 else PX0 + 9 // 5
            v.set(xa, G + 9, z, "blue_terracotta" if w % 2 else "yellow_terracotta")
    v.box(PX0 + 1, G + 8, C - 1, PX0 + 1, G + 10, C + 1, "orange_terracotta")          # Sonnenscheibe
    # Saeulenhof (offen), Saeulengaenge an Nord- und Suedseite
    HX0, HX1 = PX1 + 1, PX1 + 6
    for zz in (TZ0, TZ1):
        v.box(HX0, G, zz, HX1, G + 6, zz, SAND)
    v.box(HX0, G - 1, TZ0 + 1, HX1, G - 1, TZ1 - 1, "cut_sandstone")
    v.box(HX0, G - 1, C - 1, HX1, G - 1, C + 1, "blue_terracotta")
    for zz, zc in ((TZ0, TZ0 + 3), (TZ1, TZ1 - 3)):
        for x in (HX0 + 1, HX0 + 4):
            v.box(x, G, zc, x, G + 5, zc, "cut_sandstone")
            v.set(x, G, zc, "chiseled_sandstone"); v.set(x, G + 4, zc, "orange_terracotta"); v.set(x, G + 5, zc, "chiseled_sandstone")
        za, zb = sorted((zz, zc))
        v.box(HX0, G + 6, za, HX1, G + 6, zb, "smooth_sandstone")
    for zc in (C - 6, C + 6):                   # zwei kleine Obelisken
        v.box(HX0 + 2, G, zc, HX0 + 3, G, zc + 1, "chiseled_sandstone")
        v.box(HX0 + 2, G + 1, zc, HX0 + 2, G + 7, zc, "smooth_sandstone")
        v.set(HX0 + 2, G + 8, zc, "sandstone_wall")
    # Saeulenhalle
    AX0, AX1 = HX1 + 1, TX1
    v.box(AX0, G, TZ0, AX1, G + 10, TZ1, SAND)
    v.box(AX0 + 1, G, TZ0 + 1, AX1 - 1, G + 10, TZ1 - 1, "air")
    v.box(AX0, G + 11, TZ0, AX1, G + 11, TZ1, "smooth_sandstone")
    v.box(AX0 + 1, G - 1, TZ0 + 1, AX1 - 1, G - 1, TZ1 - 1, "cut_sandstone")
    v.box(AX0 + 1, G - 1, C - 1, AX1 - 1, G - 1, C + 1, "blue_terracotta")
    for x in range(AX0, AX1 + 1, 2):
        v.set(x, G + 12, TZ0, "cut_sandstone"); v.set(x, G + 12, TZ1, "cut_sandstone")
    for z in range(TZ0, TZ1 + 1, 2):
        v.set(AX0, G + 12, z, "cut_sandstone"); v.set(AX1, G + 12, z, "cut_sandstone")
    v.box(AX0, G, C - 2, AX0, G + 6, C + 2, "air")                  # Eingang
    v.box(AX0, G + 7, C - 2, AX0, G + 7, C + 2, "chiseled_sandstone")
    for x in range(AX0 + 3, AX1 - 1, 4):                            # Lichtschlitze
        v.box(x, G + 7, TZ0, x, G + 9, TZ0, "air"); v.box(x, G + 7, TZ1, x, G + 9, TZ1, "air")
    for cx0 in (AX0 + 2, AX0 + 5):
        for cz0 in (C - 9, C - 5, C + 4, C + 8):
            v.box(cx0, G, cz0, cx0 + 1, G + 10, cz0 + 1, "cut_sandstone")
            v.box(cx0, G, cz0, cx0 + 1, G, cz0 + 1, "chiseled_sandstone")
            v.box(cx0, G + 7, cz0, cx0 + 1, G + 7, cz0 + 1, "orange_terracotta")
            v.box(cx0, G + 8, cz0, cx0 + 1, G + 8, cz0 + 1, "blue_terracotta")
            v.box(cx0, G + 10, cz0, cx0 + 1, G + 10, cz0 + 1, "chiseled_sandstone")
    for x in (AX0 + 3, AX0 + 6):                                    # Oberlichter ueber dem Mittelgang
        v.box(x, G + 11, C - 1, x, G + 11, C + 1, "air")
    # Allerheiligstes: Podest, Sanduhr, 12 Stunden-Kerzen
    SX0 = AX1 - 3
    v.box(SX0, G, C - 3, AX1 - 1, G, C + 3, "chiseled_sandstone")
    v.box(SX0, G, C - 3, SX0, G, C + 3, stair("sandstone", "west"))
    hx = AX1 - 2
    for i in range(6):
        r = 0.6 + abs(i - 2.5) * 0.55
        v.fill(v.cyl(hx, C, r, G + 1 + i, G + 1 + i, r_in=r - 1.0), "yellow_stained_glass")
        if i < 2:
            v.fill(v.cyl(hx, C, r - 1.0, G + 1 + i, G + 1 + i), "sand")
    v.box(hx - 1, G + 7, C - 1, hx + 1, G + 7, C + 1, "chiseled_sandstone")
    v.set(hx, G + 8, C, "waxed_copper_bulb[lit=true,powered=false]")
    for k in range(12):
        a = math.pi / 2 + math.pi * k / 11
        x, z = int(round(hx + math.cos(a) * 5.5)), int(round(C + math.sin(a) * 5.5))
        if v.a[x, G, z] <= AIR and v.a[x, G + 1, z] <= AIR:
            v.set(x, G, z, "cut_sandstone")
            v.set(x, G + 1, z, "candle[candles=%d,lit=true,waterlogged=false]" % (1 + k % 4))
    for z in (TZ0 + 2, TZ1 - 2):
        for x in (AX0 + 4, AX1 - 4):
            v.set(x, G + 9, z, "chiseled_sandstone")
    # Treppe aufs Hallendach (Nordwand)
    for i in range(11):
        x = AX0 + 1 + i
        v.set(x, G + i, TZ0 + 1, stair("sandstone", "east"))
        v.box(x, G + i + 1, TZ0 + 1, x, G + 11, TZ0 + 1, "air")
    v.keep_open = np.zeros(v.a.shape, bool)
    v.keep_open[AX0 + 1:AX1, G:G + 13, TZ0 + 1] = True
    v.keep_open[PX0:PX1 + 1, G:G + PH + 1, TZ0 - 1:TZ1 + 2] = True
    # Dachterrasse: Fernrohr der Sternwarte auf einem Dreibein
    tx, tz = AX0 + 6, C + 5
    for (dx, dz) in ((-1, -1), (1, -1), (0, 1)):
        v.set(tx + dx, G + 12, tz + dz, "dark_oak_fence")
    v.set(tx, G + 12, tz, "dark_oak_fence"); v.set(tx, G + 13, tz, "dark_oak_fence")
    v.line((tx - 2, G + 13, tz + 2), (tx + 3, G + 17, tz - 3), 0.5, "waxed_weathered_cut_copper")
    v.set(tx + 3, G + 17, tz - 3, "waxed_copper_bulb[lit=true,powered=false]")
    # bemalte Friesbaender und ueberhaengendes Gesims (aegyptische Hohlkehle)
    for x in range(AX0, AX1 + 1):
        for z in (TZ0, TZ1):
            if v.a[x, G + 9, z] > AIR:
                v.set(x, G + 9, z, "blue_terracotta" if x % 3 else "orange_terracotta")
        v.set(x, G + 11, TZ0 - 1, stair("smooth_sandstone", "south", "top"))
        v.set(x, G + 11, TZ1 + 1, stair("smooth_sandstone", "north", "top"))
    for z in range(TZ0, TZ1 + 1):
        if v.a[AX1, G + 9, z] > AIR:
            v.set(AX1, G + 9, z, "blue_terracotta" if z % 3 else "orange_terracotta")
        v.set(AX1 + 1, G + 11, z, stair("smooth_sandstone", "west", "top"))
    for (z0, z1, outer) in ((TZ0 - 1, C - 3, -1), (C + 3, TZ1 + 1, 1)):
        h = PH - 2; ins = h // 5
        for z in range(z0 + ins, z1 + 1 - (ins if outer > 0 else 0)):
            if v.a[PX0 + ins, G + h, z] > AIR:
                v.set(PX0 + ins, G + h, z, "blue_terracotta" if z % 3 else "orange_terracotta")
    for x in range(HX0, HX1 + 1):
        for z in (TZ0, TZ1):
            if v.a[x, G + 5, z] > AIR:
                v.set(x, G + 5, z, "blue_terracotta" if x % 3 else "orange_terracotta")
    # teilweise eingestuerzt (Suedostecke), versandet
    v.ruin(AX1 - 1, G + 11, TZ1 - 1, 4.5, seed=31, rubble=0.3, floor_y=G)
    v.ruin(PX0, G + PH, TZ1 + 1, 3.5, seed=32, rubble=0.0)
    TEMPLE_CHESTS = [(HX0, G, TZ0 + 1, "south"), (AX1 - 1, G, TZ0 + 3, "west")]

    # ------------------------------------------------------------------ Prozessionsweg (Sueden) mit Saeulenpaaren
    for z in range(C + PR + 4, C + 52):
        for x in range(C - 2, C + 3):
            if v.a[x, G - 1, z] > AIR:
                v.set(x, G - 1, z, "smooth_sandstone" if abs(x - C) < 2 else "cut_sandstone")
    for i, z in enumerate(range(C + PR + 7, C + 50, 5)):
        for x in (C - 4, C + 4):
            hh = [6, 3, 5, 2, 6, 4][(i * 2 + (x > C)) % 6]
            v.box(x, G - 1, z, x, G + hh - 1, z, "cut_sandstone")
            v.set(x, G - 1, z, "chiseled_sandstone")
            if hh == 6:
                v.set(x, G + 3, z, "orange_terracotta"); v.set(x, G + 5, z, "chiseled_sandstone")
    v.box(C + 6, G, C + 36, C + 10, G, C + 36, "cut_sandstone")             # umgestuerzte Saeule
    v.set(C + 6, G, C + 36, "chiseled_sandstone")

    # Statue: Waechter mit Sanduhr (zerbrochen) im Westen
    SX, SZ = C - 38, C + 2
    v.box(SX - 4, G - 1, SZ - 4, SX + 4, G + 1, SZ + 4, SAND)
    # Sanduhr aus Glas mit Sand
    for i in range(14):
        y = G + 2 + i
        r = 0.6 + abs(i - 6.5) * 0.55
        v.fill(v.cyl(SX, SZ, r, y, y, r_in=r - 1.0), "yellow_stained_glass")
        if i < 5:
            v.fill(v.cyl(SX, SZ, r - 1.0, y, y), "sand")
    v.box(SX - 4, G + 16, SZ - 4, SX + 4, G + 16, SZ + 4, "chiseled_sandstone")
    v.box(SX - 4, G + 2, SZ - 4, SX + 4, G + 2, SZ + 4, "chiseled_sandstone")
    for (dx, dz) in ((-4, -4), (4, -4), (-4, 4), (4, 4)):
        v.box(SX + dx, G + 3, SZ + dz, SX + dx, G + 15, SZ + dz, "cut_sandstone")
    v.ruin(SX + 4, G + 15, SZ - 3, 4, seed=9, rubble=0.4, floor_y=G)

    # ------------------------------------------------------------------ Duenen (verschuetten Teile der Anlage)
    dune = v.noise2(14, 8, 3)
    built = (v.a[:, G:, :] > AIR).any(axis=1)
    protect = binary_dilation(built, iterations=3)
    protect[C - 4:C + 5, C + PR:] = True                       # Prozessionsweg frei
    for x in range(W):
        for z in range(L):
            if not area[x, z] or protect[x, z]:
                continue
            dd = rr[x, z]
            hh = int(max(0, (dune[x, z] - 0.45) * 14) * np.clip((dd - PR - 6) / 10, 0, 1) * np.clip((55 - dd) / 8, 0, 1))
            y = G
            while hh > 0 and y < H - 1:
                if v.a[x, y, z] <= AIR:
                    v.a[x, y, z] = v.b("sand")
                hh -= 1; y += 1
    # Wuestendeko
    v.scatter(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y >= G) & (v.Y < G + 6), "dead_bush", 0.002, seed=4)
    v.fill(v.cyl(C, C, 6.5, PY + 3, H - 1), "air", only=None) if False else None
    v.allow.add("chest")
    loot = []
    for (x, y, z, f) in TEMPLE_CHESTS + [(TX0c + TS - 4, G + 8, TZ0c + TS - 4, "north")]:
        v.set(x, y, z, f"chest[facing={f},type=single,waterlogged=false]")
        if v.a[x, y - 1, z] <= AIR:
            v.set(x, y - 1, z, "cut_sandstone")
        loot.append([x, y, z, "artifactsmp:chronos_zepter"])
    for (x, z) in ((AX0 + 1, C - 7), (AX0 + 1, C + 7), (HX0 + 1, C - 3)):     # Toepfe mit Beute (wie Trial Chambers)
        if v.a[x, G, z] <= AIR:
            v.set(x, G, z, "decorated_pot[cracked=false,facing=east,waterlogged=false]")
            loot.append([x, G, z, POT_LOOT])
    return v, (C, PY + 2, C), loot


# ====================================================================== das verlassene Wuestendorf um das Observatorium
def build():
    ov, (gx0, gy, gz0), oloot = observatory()
    W = L = 176; H = 72; G = 8
    v = Vol(W, H, L, seed=72)
    v.rod = "sandstone_wall"
    v.allow.add("chest")
    rng = np.random.default_rng(171)
    C = W // 2
    xs = np.arange(W)[:, None]; zs = np.arange(L)[None, :]
    rr = np.sqrt((xs - C) ** 2 + (zs - C) ** 2)
    n = v.noise2(18, 6, 3)
    area = rr < 84 + (n - 0.5) * 8
    v.fill(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y < G), [("sandstone", 3), ("sand", 2)])
    v.fill(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y >= G), "air")
    for x in range(W):
        for z in range(L):
            if area[x, z]:
                v.a[x, G - 1, z] = v.b("sand")
    # Observatorium in die Mitte setzen
    OX = OZ = C - ov.W // 2
    lut = np.array([v.b(p) if i > 1 else i for i, p in enumerate(ov.pal)], np.uint16)
    keep = ov.a != VOID
    region = v.a[OX:OX + ov.W, :ov.H, OZ:OZ + ov.L]
    region[keep] = lut[ov.a][keep]
    loot = [[x + OX, y, z + OZ, t] for (x, y, z, t) in oloot]
    gold = (gx0 + OX, gy, gz0 + OZ)
    from scipy.ndimage import binary_dilation
    nonsand = (v.a[:, G:, :] > AIR) & (v.a[:, G:, :] != v.b("sand")) & (v.a[:, G:, :] != v.b("dead_bush"))
    occ = binary_dilation(nonsand.any(axis=1), iterations=3) | (rr < 31)
    occ[C - 5:C + 6, C:] = True                                                  # Prozessionsweg
    # ------------------------------------------------------------------ Ringstrasse + Ausfallstrassen
    for x in range(W):
        for z in range(L):
            if 58 <= rr[x, z] <= 61.5 and area[x, z] and rng.random() < 0.85:
                v.a[x, G - 1, z] = v.b(["smooth_sandstone", "cut_sandstone", "sandstone"][int(rng.integers(3))])
    for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        for s_ in range(50, 86):
            for w_ in range(-2, 3):
                x, z = C + dx * s_ + dz * w_, C + dz * s_ + dx * w_
                if 0 <= x < W and 0 <= z < L and area[x, z] and rng.random() < 0.85:
                    v.a[x, G - 1, z] = v.b("smooth_sandstone" if abs(w_) < 2 else "cut_sandstone")
                    occ[x, z] = True
    occ |= (rr >= 57.5) & (rr <= 62)
    # ------------------------------------------------------------------ Haeuser im Ring (Tuer zur Ringstrasse)
    kinds = ["home", "home", "pottery", "home", "granary", "home", "scholar", "home", "smith", "home", "home", "pottery",
             "home", "granary", "home", "home", "scholar", "home", "home", "home", "home", "home"]
    chests_left = 3
    placed = 0
    nplaced = {}
    for (rad, cnt, smin, smax) in ((68.5, 40, 7, 10), (78, 46, 7, 10), (45, 26, 8, 12)):
      for i in range(cnt):
        ang = 2 * math.pi * (i + 0.5) / cnt + (rng.random() - 0.5) * 0.05
        if True:
            w, d = int(rng.integers(smin, smax)), int(rng.integers(smin, smax))
            cx, cz = C + math.cos(ang) * rad, C + math.sin(ang) * rad
            x0, z0 = int(cx - w / 2), int(cz - d / 2)
            if x0 < 2 or z0 < 2 or x0 + w > W - 3 or z0 + d > L - 3:
                continue
            if occ[max(0, x0 - 1):x0 + w + 1, max(0, z0 - 1):z0 + d + 1].any() or not area[x0 - 1:x0 + w + 1, z0 - 1:z0 + d + 1].all():
                continue
            vx, vz = C - cx, C - cz
            door = ("west" if vx < 0 else "east") if abs(vx) > abs(vz) else ("north" if vz < 0 else "south")
            kind = kinds[placed % len(kinds)]
            chest = None
            if chests_left > 0 and kind in ("home", "scholar") and placed % 5 == 2:
                chest = "chronos_zepter"; chests_left -= 1
            fl = 2 if placed % 4 == 1 else 1
            sb = v.b("sand")
            blk = v.a[x0 - 2:x0 + w + 2, G:, z0 - 2:z0 + d + 2]
            blk[blk == sb] = AIR                                   # Duenensand rund ums Haus wegraeumen
            house(v, x0, z0, w, d, G, "desert", door, rng, floors=fl, chest_pool=chest, loot=loot,
                  pots=(1 if placed % 2 else 0) + (2 if kind == "pottery" else 0), ruin=(placed % 3 == 0), kind=kind)
            # Sand weht durch die Tuer herein
            occ[x0 - 2:x0 + w + 2, z0 - 2:z0 + d + 2] = True
            placed += 1
            nplaced[rad] = nplaced.get(rad, 0) + 1
    print('  Haeuser:', nplaced)
    # ------------------------------------------------------------------ Marktplatz an der Ausfallstrasse West + Brunnen
    mx, mz = C - 70, C
    for (sx_, sz_) in ((mx - 3, mz - 9), (mx + 3, mz - 9), (mx - 3, mz + 7), (mx + 3, mz + 7)):
        if not occ[sx_ - 1:sx_ + 4, sz_ - 1:sz_ + 4].any():
            stall(v, sx_, sz_, G, ["orange", "red", "yellow", "cyan"][int(rng.integers(4))], "jungle", rng, loot, pots=1)
            occ[sx_ - 1:sx_ + 4, sz_ - 1:sz_ + 4] = True
    for (wx, wz) in ((C + 64, C + 30), (C - 30, C - 64)):
        if not occ[wx - 3:wx + 4, wz - 3:wz + 4].any():
            well(v, wx, wz, G)
            occ[wx - 3:wx + 4, wz - 3:wz + 4] = True
    # Palmen und vertrocknete Felder
    for k in range(70):
        x, z = int(rng.integers(6, W - 6)), int(rng.integers(6, L - 6))
        if area[x, z] and rr[x, z] > 57 and not occ[x - 3:x + 4, z - 3:z + 4].any():
            if k % 3:
                palm(v, x, z, G, rng)
                occ[x - 2:x + 3, z - 2:z + 3] = True
            else:
                for fx in range(x - 2, x + 3):
                    for fz in range(z - 2, z + 2):
                        v.set(fx, G - 1, fz, "coarse_dirt" if (fx + fz) % 3 else "farmland[moisture=0]")
                        if rng.random() < 0.3:
                            v.set(fx, G, fz, "dead_bush") if (fx + fz) % 3 else None
                occ[x - 3:x + 4, z - 3:z + 3] = True
    # ------------------------------------------------------------------ Lehmziegel-Mauer am Dorfrand mit 4 Toren
    pts = []
    for k in range(73):
        a = 2 * math.pi * k / 72
        pts.append((C + math.cos(a) * 84, C + math.sin(a) * 84))
    town_wall(v, pts, G, 4, [("mud_bricks", 4), ("packed_mud", 1)], rng,
              gaps=[(C + 84, C, 3), (C - 84, C, 3), (C, C + 84, 3), (C, C - 84, 3)], crenel="mud_brick_slab[type=bottom,waterlogged=false]")
    # Sanddünen zwischen den Haeusern (nicht in Haeusern/Strassen)
    built = (v.a[:, G:, :] > AIR).any(axis=1)
    protect = binary_dilation(built, iterations=2) | occ | (rr < 58)
    dune = v.noise2(14, 18, 3)
    for x in range(W):
        for z in range(L):
            if area[x, z] and not protect[x, z]:
                hh = int(max(0, (dune[x, z] - 0.5) * 10))
                for y in range(G, G + hh):
                    if v.a[x, y, z] <= AIR:
                        v.a[x, y, z] = v.b("sand")
    v.scatter(np.broadcast_to(area[:, None, :], v.a.shape) & (v.Y >= G) & (v.Y < G + 4) & (rr[:, None, :] > 57), "dead_bush", 0.003, seed=14)
    v.keep_open = np.zeros(v.a.shape, bool)
    v.keep_open[:, G:, :] = np.broadcast_to((rr > 31)[:, None, :], (W, H - G, L))
    sub = v.keep_open[OX:OX + ov.W, :, OZ:OZ + ov.L]
    sub |= getattr(ov, "keep_open", np.zeros(ov.a.shape, bool))
    assert v.get(*gold).endswith("gold_block")
    gxx, gyy, gzz = gold
    tour = [[gxx, G, C + 86], [gxx, G, gzz + 30], [gxx, G + 3, gzz + 22], [gxx, G + 3, gzz + 8], [gxx, G + 4, gzz + 5]]
    return v, dict(META, gold=gold, loot=loot, tour=tour)
