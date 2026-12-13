"""Wiederverwendbare Bauteile: Tuerme, Mauern, Hallen, Daecher, Fenster, Moebel."""
import math

import numpy as np

from lib import AIR, VOID, stair, slab


def round_tower(v, cx, cz, y0, h, r, wall="stone_bricks", trim="polished_andesite", roof="deepslate_tiles",
                roof_h=None, crown=True, windows=True, floors=True, light="soul_lantern[hanging=true]",
                floor_block="spruce_planks", batter=True, tip="lightning_rod", ladder=True, thick=2):
    """Runder Turm. roof: Block fuer Kegeldach | None (flach mit Zinnen) | 'broken'"""
    rin = r - thick + 0.2
    v.fill(v.cyl(cx, cz, r, y0, y0 + h - 1), wall)
    v.fill(v.cyl(cx, cz, rin, y0 + 1, y0 + h - 1), "air")
    if batter:   # verbreiterter Sockel
        v.fill(v.cyl(cx, cz, r + 1, y0 - 4, y0 + 2, r_in=r - 0.5), wall)
        v.fill(v.cyl(cx, cz, r + 1, y0 + 3, y0 + 3, r_in=r - 0.5), trim)
    v.fill(v.cyl(cx, cz, rin, y0, y0), floor_block)
    for yy in range(y0 + 9, y0 + h - 2, 9):     # Gesimse + Boeden
        v.fill(v.cyl(cx, cz, r + 0.6, yy, yy, r_in=r - 0.6), trim)
        if floors:
            v.fill(v.cyl(cx, cz, rin, yy - 1, yy - 1), floor_block)
            v.box(cx - 1, yy - 1, int(cz - rin) + 1, cx - 1, yy - 1, int(cz - rin) + 2, "air")
        if light:
            v.set(cx, yy - 2, cz, light)
    if ladder:
        for yy in range(y0 + 1, y0 + h - 1):
            if v.a[cx - 1, yy, int(cz - rin) + 1] <= AIR:
                v.set(cx - 1, yy, int(cz - rin) + 1, "ladder[facing=south,waterlogged=false]")
    if windows:
        for yy in range(y0 + 4, y0 + h - 4, 9):
            for ang in range(0, 360, 90):
                a = math.radians(ang + 45)
                wx, wz = cx + math.cos(a) * (r - 0.5), cz + math.sin(a) * (r - 0.5)
                for k in range(3):
                    v.set(wx, yy + k, wz, "air")
                    v.set(cx + math.cos(a) * (r - 1.5), yy + k, cz + math.sin(a) * (r - 1.5), "air")
    top = y0 + h
    if crown:    # Kragen (Maschikulis) + Zinnen
        v.fill(v.cyl(cx, cz, r + 1, top - 1, top, r_in=r - 1.5), trim)
        v.fill(v.cyl(cx, cz, r + 1, top - 2, top - 2, r_in=r - 0.5), wall)
        n = max(8, int(2 * math.pi * (r + 1) / 2))
        for k in range(n):
            if k % 2 == 0:
                a = 2 * math.pi * k / n
                v.set(cx + math.cos(a) * (r + 1), top + 1, cz + math.sin(a) * (r + 1), wall)
        v.fill(v.cyl(cx, cz, r - 0.5, top, top), floor_block)
    if ladder:      # Leiter bis aufs Dach (durch alle Boeden), damit alles im Survival erreichbar ist
        for yy in range(y0 + 1, top + 1):
            v.set(cx - 1, yy, int(cz - rin) + 1, "ladder[facing=south,waterlogged=false]")
    if roof and roof != "broken":
        rh = roof_h or int(r * 2.2)
        for i in range(rh):
            rr = (r + 1.5) * (1 - i / rh)
            v.fill(v.cyl(cx, cz, rr, top + 1 + i, top + 1 + i, r_in=max(-1, rr - 1.6)), roof)
        if tip:
            v.set(cx, top + 1 + rh, cz, tip)
    return top


def square_tower(v, x0, z0, s, y0, h, wall="stone_bricks", trim="polished_andesite", roof="deepslate_tiles",
                 roof_h=None, light="soul_lantern[hanging=true]", floor_block="spruce_planks", buttress=True):
    x1, z1 = x0 + s - 1, z0 + s - 1
    v.box(x0, y0, z0, x1, y0 + h - 1, z1, wall)
    v.box(x0 + 2, y0 + 1, z0 + 2, x1 - 2, y0 + h - 1, z1 - 2, "air")
    v.box(x0 + 2, y0, z0 + 2, x1 - 2, y0, z1 - 2, floor_block)
    for yy in range(y0 + 10, y0 + h - 2, 10):
        v.box(x0 - 1, yy, z0 - 1, x1 + 1, yy, z1 + 1, trim)
        v.box(x0 + 2, yy - 1, z0 + 2, x1 - 2, yy - 1, z1 - 2, floor_block)
        v.box(x0 + 2, yy - 1, z0 + 2, x0 + 2, yy - 1, z0 + 3, "air")
        if light:
            v.set((x0 + x1) // 2, yy - 2, (z0 + z1) // 2, light)
        # hohe Spitzbogenfenster auf allen Seiten
        for (wx, wz, axis) in (((x0 + x1) // 2, z0, "x"), ((x0 + x1) // 2, z1, "x"), (x0, (z0 + z1) // 2, "z"), (x1, (z0 + z1) // 2, "z")):
            gothic_window(v, wx, yy - 8, wz, axis, w=2, h=5, depth=2, inward=(1 if wz == z0 or wx == x0 else -1))
    for yy in range(y0 + 1, y0 + h - 1):
        if v.a[x0 + 2, yy, z0 + 2] <= AIR:
            v.set(x0 + 2, yy, z0 + 2, "ladder[facing=south,waterlogged=false]")
    if buttress:   # Strebepfeiler an den Ecken
        for (bx, bz) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
            sx = -1 if bx == x0 else 1; sz = -1 if bz == z0 else 1
            for k in range(3):
                v.box(bx + sx, y0 - 3, bz + sz, bx + sx, y0 + h - 6 - k * 6, bz + sz, wall)
    top = y0 + h
    v.box(x0 - 1, top - 1, z0 - 1, x1 + 1, top, z1 + 1, trim)
    v.box(x0, top, z0, x1, top, z1, floor_block)
    for x in range(x0 - 1, x1 + 2):
        for z in range(z0 - 1, z1 + 2):
            if (x in (x0 - 1, x1 + 1) or z in (z0 - 1, z1 + 1)) and (x + z) % 2 == 0:
                v.set(x, top + 1, z, wall)
    # Ecktuermchen
    for (bx, bz) in ((x0 - 1, z0 - 1), (x1 + 1, z0 - 1), (x0 - 1, z1 + 1), (x1 + 1, z1 + 1)):
        v.box(bx, top + 1, bz, bx, top + 4, bz, wall)
        v.set(bx, top + 5, bz, "lightning_rod")
    for yy in range(y0 + 1, top + 1):          # Leiter bis aufs Dach
        v.set(x0 + 2, yy, z0 + 2, "ladder[facing=south,waterlogged=false]")
    if roof:
        rh = roof_h or s + 6
        cx, cz = (x0 + x1) / 2, (z0 + z1) / 2
        for i in range(rh):
            hw = (s / 2 - 0.5) * (1 - i / rh)
            v.fill(v.rect(int(round(cx - hw)), int(round(cz - hw)), int(round(cx + hw)), int(round(cz + hw))) & v.ybetween(top + 1 + i, top + 1 + i), roof)
        v.set(cx, top + 1 + rh, cz, "lightning_rod")
    return top


def gothic_window(v, x, y, z, axis, w=2, h=5, depth=2, inward=1, fill="air"):
    """Spitzbogenfenster in einer Wand. axis: Richtung entlang der Wand ('x' oder 'z')."""
    for d in range(depth):
        for k in range(h):
            half = w / 2 if k < h - 2 else (w / 2 - 0.5 if k == h - 2 else 0.01)
            for o in np.arange(-w / 2 + 0.5, w / 2, 1.0):
                if abs(o) <= half:
                    if axis == "x":
                        v.set(x + o, y + k, z + d * inward, fill)
                    else:
                        v.set(x + d * inward, y + k, z + o, fill)


def wall_seg(v, x0, z0, x1, z1, y0, h, thick=3, wall="stone_bricks", trim="polished_andesite", walk="stone_brick_slab[type=bottom,waterlogged=false]"):
    """Achsparallele Wehrmauer mit Wehrgang und Zinnen. (x0,z0)-(x1,z1) = Mittellinie."""
    if z0 == z1:
        xa, xb = sorted((x0, x1))
        v.box(xa, y0 - 3, z0 - thick // 2, xb, y0 + h - 1, z0 + thick // 2, wall)
        v.box(xa, y0 + h - 1, z0 - thick // 2 - 1, xb, y0 + h - 1, z0 + thick // 2 + 1, trim)
        for x in range(xa, xb + 1):
            if x % 2 == 0:
                v.set(x, y0 + h, z0 - thick // 2 - 1, wall)
                v.set(x, y0 + h, z0 + thick // 2 + 1, wall)
    else:
        za, zb = sorted((z0, z1))
        v.box(x0 - thick // 2, y0 - 3, za, x0 + thick // 2, y0 + h - 1, zb, wall)
        v.box(x0 - thick // 2 - 1, y0 + h - 1, za, x0 + thick // 2 + 1, y0 + h - 1, zb, trim)
        for z in range(za, zb + 1):
            if z % 2 == 0:
                v.set(x0 - thick // 2 - 1, y0 + h, z, wall)
                v.set(x0 + thick // 2 + 1, y0 + h, z, wall)


WOODS = ("spruce", "dark_oak", "oak", "cherry", "birch", "mangrove", "crimson", "warped", "jungle", "acacia", "bamboo", "pale_oak")


def solid_of(block):
    return block + "_planks" if block in WOODS else block + "s"


def gable_roof(v, x0, z0, x1, z1, y, block, axis="x", overhang=1, fill_gable=None, hollow=True):
    """Satteldach aus Treppen; First entlang 'axis'."""
    if axis == "x":
        za, zb = z0 - overhang, z1 + overhang
        n = (zb - za + 1) // 2
        for i in range(n + 1):
            yy = y + i
            if za + i > zb - i:
                break
            if za + i == zb - i:
                v.box(x0 - overhang, yy, za + i, x1 + overhang, yy, za + i, slab(block, "bottom"))
                break
            v.box(x0 - overhang, yy, za + i, x1 + overhang, yy, za + i, stair(block, "south"))
            v.box(x0 - overhang, yy, zb - i, x1 + overhang, yy, zb - i, stair(block, "north"))
            if i > 0 and not hollow:
                v.box(x0 + 1, yy - 1, za + i, x1 - 1, yy - 1, zb - i, solid_of(block))
            # Giebelwaende
            if fill_gable:
                v.box(x0, yy, za + i + 1, x0, yy, zb - i - 1, fill_gable)
                v.box(x1, yy, za + i + 1, x1, yy, zb - i - 1, fill_gable)
        return y + n
    else:
        xa, xb = x0 - overhang, x1 + overhang
        n = (xb - xa + 1) // 2
        for i in range(n + 1):
            yy = y + i
            if xa + i > xb - i:
                break
            if xa + i == xb - i:
                v.box(xa + i, yy, z0 - overhang, xa + i, yy, z1 + overhang, slab(block, "bottom"))
                break
            v.box(xa + i, yy, z0 - overhang, xa + i, yy, z1 + overhang, stair(block, "east"))
            v.box(xb - i, yy, z0 - overhang, xb - i, yy, z1 + overhang, stair(block, "west"))
            if i > 0 and not hollow:
                v.box(xa + i, yy - 1, z0 + 1, xb - i, yy - 1, z1 - 1, solid_of(block))
            if fill_gable:
                v.box(xa + i + 1, yy, z0, xb - i - 1, yy, z0, fill_gable)
                v.box(xa + i + 1, yy, z1, xb - i - 1, yy, z1, fill_gable)
        return y + n


def table(v, x0, z0, x1, z1, y, top="spruce_slab[type=top,waterlogged=false]", leg="spruce_fence[waterlogged=false]"):
    v.box(x0, y + 1, z0, x1, y + 1, z1, top)
    for (x, z) in ((x0, z0), (x1, z0), (x0, z1), (x1, z1)):
        v.set(x, y, z, leg)


def chairs_along(v, x0, x1, z, y, facing, block="spruce", step=2):
    for x in range(x0, x1 + 1, step):
        v.set(x, y, z, stair(block, facing))


def ring_path(v, cx, cz, r, y, spec, width=2):
    v.fill(v.cyl(cx, cz, r + width / 2, y, y, r_in=r - width / 2), spec)


def rubble_pile(v, cx, cz, r, spec, seed=0, max_h=3):
    rng = np.random.default_rng(seed)
    H = v.heights()
    for x in range(int(cx - r), int(cx + r) + 1):
        for z in range(int(cz - r), int(cz + r) + 1):
            if not (0 <= x < v.W and 0 <= z < v.L):
                continue
            d = math.hypot(x - cx, z - cz) / r
            if d > 1:
                continue
            n = int(max_h * (1 - d) * rng.random() + 0.5)
            y = H[x, z] + 1
            if y <= 0:
                continue
            for k in range(n):
                if y + k < v.H and v.a[x, y + k, z] <= AIR:
                    v.a[x, y + k, z] = v.b(spec[rng.integers(len(spec))])


def tube(v, p0, direction, length, r, spec, thick=2.0, gaps=(), seed=0, decay=0.0):
    """Schraeg liegender, hohler Zylinder (z.B. umgestuerzter Turm). gaps: Liste (t0,t1) in Bloecken."""
    p0 = np.array(p0, float); dvec = np.array(direction, float); dvec /= np.linalg.norm(dvec)
    p1 = p0 + dvec * length
    lo = np.floor(np.minimum(p0, p1) - r - 1).astype(int); hi = np.ceil(np.maximum(p0, p1) + r + 1).astype(int)
    lo = np.maximum(lo, 0); hi = np.minimum(hi, [v.W - 1, v.H - 1, v.L - 1])
    X, Y, Z = np.ogrid[lo[0]:hi[0] + 1, lo[1]:hi[1] + 1, lo[2]:hi[2] + 1]
    rx, ry, rz = X - p0[0], Y - p0[1], Z - p0[2]
    t = rx * dvec[0] + ry * dvec[1] + rz * dvec[2]
    px, py, pz = rx - t * dvec[0], ry - t * dvec[1], rz - t * dvec[2]
    dist = np.sqrt(px * px + py * py + pz * pz)
    m = (t >= 0) & (t <= length) & (dist <= r + 0.3) & (dist >= r - thick)
    for (a, b) in gaps:
        m &= ~((t >= a) & (t <= b))
    if decay > 0:
        rng = np.random.default_rng(seed)
        m &= rng.random(m.shape) > decay * (0.4 + t / length)
    sub = v.a[lo[0]:hi[0] + 1, lo[1]:hi[1] + 1, lo[2]:hi[2] + 1]
    n = int(m.sum())
    if n:
        sub[m] = v.pick(spec, n)
    # Inneres freiraeumen (Gelaende darin)
    inner = (t >= 0) & (t <= length) & (dist < r - thick)
    for (a, b) in gaps:
        inner &= ~((t >= a) & (t <= b))
    sub[inner & (sub > 0)] = 1
