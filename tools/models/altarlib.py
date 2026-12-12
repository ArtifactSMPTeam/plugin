"""Gemeinsame Bausteine fuer die Altar-Modelle (tools/models/altars.py).

Ein Altar ist ein grosses Item-Modell, das das Plugin per ItemDisplay in die Welt stellt (3 x 3 Bloecke, bis 3 hoch).
Koordinaten beim Bauen: u/w = -24..24 (Mitte 0, 16 = 1 Block), h = 0..48 (0 = Boden).
Zwei Texturen pro Modell: #0 = statischer Atlas (64er-Kacheln), #1 = animierter Atlas (32er-Kacheln, 12 Bilder).
"""
import json
import math
import os

import numpy as np
from PIL import Image

N_FRAMES = 12


# ------------------------------------------------------------------ Farben / Rauschen
def hx(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float)


def noise(size, cells, seed):
    g = (np.random.default_rng(seed).random((cells + 1, cells + 1)) * 255).astype(np.uint8)
    return np.asarray(Image.fromarray(g).resize((size, size), Image.BICUBIC)).astype(float) / 255


def grain(size, seed):
    return np.random.default_rng(seed).random((size, size))


def pal(v, cols):
    """v (0..1) gleichmaessig auf die Farbliste verteilen."""
    idx = np.clip((v * len(cols)).astype(int), 0, len(cols) - 1)
    out = np.zeros(v.shape + (3,))
    for i, c in enumerate(cols):
        out[idx == i] = hx(c)
    return out


def mix(a, b, t):
    t = np.asarray(t, float)
    if t.ndim >= 2 or (t.ndim == 1 and t.shape[-1] != 3):
        t = t[..., None]
    return a * (1 - t) + b * t


# ------------------------------------------------------------------ statische Kacheln (64 x 64, 1 Texel = 1 Einheit)
S = 64


def _yx(size=None):
    size = size or S
    return np.mgrid[0:size, 0:size].astype(float)


def t_stone(cols, seed, cells=10, g=0.45):
    v = noise(S, cells, seed) * (1 - g) + grain(S, seed + 1) * g
    return pal(v, cols)


def t_bricks(cols, mortar, seed, bw=16, bh=8, crack=0.0, cracks_col=None):
    y, x = _yx()
    a = t_stone(cols, seed, 12, 0.5)
    row = (y // bh).astype(int)
    off = (row % 2) * (bw // 2)
    edge = ((y % bh) == 0) | (((x + off) % bw) == 0)
    a[edge] = hx(mortar)
    # leichte Helligkeit pro Stein
    rng = np.random.default_rng(seed + 7)
    shade = rng.random((S // bh + 1, S // bw + 2)) * 0.18 + 0.91
    a *= shade[row, ((x + off) // bw).astype(int)][..., None]
    if crack > 0:
        c = noise(S, 6, seed + 3)
        line = np.abs(c - 0.5) < crack * 0.03
        a[line] = hx(cracks_col or mortar)
    return a


def t_plank(cols, seed):
    y, x = _yx()
    a = t_stone(cols, seed, 16, 0.3)
    a[(y % 16) == 0] = hx(cols[0]) * 0.7
    a *= (0.9 + 0.1 * np.sin(x / 3 + noise(S, 4, seed) * 6))[..., None]
    return a


def t_metal(cols, seed, rivets=None):
    y, x = _yx()
    a = pal(noise(S, 5, seed) * 0.7 + 0.3 * grain(S, seed), cols)
    a *= (0.92 + 0.12 * (1 - y / S))[..., None]
    if rivets:
        m = ((x % 16) - 3) ** 2 + ((y % 16) - 3) ** 2 <= 2
        a[m] = hx(rivets)
    return a


def t_cloth(cols, seed, stripe=None):
    y, x = _yx()
    a = pal(noise(S, 16, seed) * 0.5 + 0.5 * ((x + y) % 4 < 2), cols)
    if stripe:
        a[(y % 32) < 3] = hx(stripe)
    return a


def t_plain(col, seed, var=0.08):
    return hx(col) * (1 - var + 2 * var * grain(S, seed))[..., None]


# ------------------------------------------------------------------ hochwertigere Kacheln (Kanten, Glanz, Risse)
def _bevel(a, mask_edge_top, mask_edge_bot, hi=1.25, lo=0.62):
    a[mask_edge_top] *= hi
    a[mask_edge_bot] *= lo
    return a


def t_bricks2(cols, mortar, seed, bw=16, bh=8, chips=0.0, crack_col=None, moss=None):
    """Ziegel mit Fase (heller Rand oben/links, Schatten unten/rechts), eigener Farbe pro Stein, Absplitterungen."""
    y, x = _yx()
    rng = np.random.default_rng(seed)
    base = pal(noise(S, S // 8, seed) * 0.45 + grain(S, seed + 1) * 0.55, cols)
    row = (y // bh).astype(int)
    off = (row % 2) * (bw // 2)
    col = ((x + off) // bw).astype(int)
    shade = rng.random((S // bh + 2, S // bw + 3)) * 0.22 + 0.89
    a = base * shade[row, col][..., None]
    ly, lx = y % bh, (x + off) % bw
    a = _bevel(a, (ly == 1) | (lx == 1), (ly == bh - 1) | (lx == bw - 1))
    a[(ly == 0) | (lx == 0)] = hx(mortar)
    if chips:
        n = noise(S, S // 6, seed + 5)
        a[(n > 1 - chips) & (ly > 1) & (lx > 1)] *= 0.7
    if crack_col:
        c = noise(S, S // 10, seed + 9)
        a[np.abs(c - 0.5) < 0.012] = hx(crack_col)
    if moss:
        m = noise(S, S // 12, seed + 13)
        a[(m > 0.68) & (grain(S, seed + 14) > 0.4)] = hx(moss)
    return a


def t_rock(cols, seed, crack_col=None, speck=None):
    """Felsen: grobe Helligkeitsflaechen, Poren, helle Kanten, feine Risse."""
    big = noise(S, max(3, S // 24), seed)
    mid = noise(S, max(6, S // 10), seed + 1)
    v = big * 0.45 + mid * 0.35 + grain(S, seed + 2) * 0.2
    a = pal(v, cols)
    pores = grain(S, seed + 3) > 0.965
    a[pores] *= 0.6
    a[np.abs(mid - 0.5) < 0.015] *= 0.7
    a[(np.abs(big - 0.62) < 0.01)] *= 1.2
    if crack_col:
        c = noise(S, S // 14, seed + 4)
        a[np.abs(c - 0.5) < 0.01] = hx(crack_col)
    if speck:
        a[grain(S, seed + 5) > 0.985] = hx(speck)
    return a


def t_obsidian2(seed):
    y, x = _yx()
    v = noise(S, S // 10, seed) * 0.6 + grain(S, seed + 1) * 0.4
    a = pal(v, ["#07040e", "#0d0818", "#140c24", "#1c1131", "#26173f"])
    streak = np.abs(((x * 0.7 + y) % 37) - 18) < 0.6
    a[streak & (noise(S, S // 16, seed + 2) > 0.55)] = hx("#4a2d7a")
    a[grain(S, seed + 3) > 0.992] = hx("#8e5cff")
    return a


def t_ice2(cols, seed, cracks="#eaf6ff"):
    y, x = _yx()
    v = noise(S, S // 16, seed) * 0.5 + (1 - y / S) * 0.25 + grain(S, seed + 1) * 0.25
    a = pal(np.clip(v, 0, 0.999), cols)
    c = noise(S, S // 12, seed + 2)
    a[np.abs(c - 0.5) < 0.012] = hx(cracks)
    c2 = noise(S, S // 7, seed + 3)
    a[np.abs(c2 - 0.5) < 0.008] = hx(cracks) * 0.92
    a[(x + y) % 23 == 0] *= 1.12
    return a


def t_snow2(seed):
    v = noise(S, S // 12, seed) * 0.6 + grain(S, seed + 1) * 0.4
    a = pal(v, ["#cfdde8", "#dfe9f1", "#eef4f8", "#f8fbfd", "#ffffff"])
    a[grain(S, seed + 2) > 0.99] = hx("#bfe6ff")
    return a


def a_sculk2(ph, seed=81):
    """Sculk: dunkle Masse, verzweigte Adern, die von innen nach aussen pulsieren, helle Seelenpunkte."""
    n = noise(A, 5, seed)
    base = pal(noise(A, 8, seed + 1) * 0.6 + n * 0.4, ["#020c11", "#041820", "#062330", "#0a2f3d"])
    vein = np.abs(n - 0.5) < 0.05
    d = np.hypot(XA - 15.5, YA - 15.5) / 22
    pulse = 0.5 + 0.5 * np.sin(ph * 1 - d * 6)
    lit = mix(hx("#0f6c7a"), hx("#4ff6ff"), pulse)
    base[vein] = lit[vein]
    dots = noise(A, 10, seed + 2) > 0.82
    base[dots] = mix(hx("#1d8a96"), hx("#d6fdff"), pulse)[dots]
    return base


# ------------------------------------------------------------------ animierte Kacheln (32 x 32, 12 Bilder)
A = 32
YA, XA = np.mgrid[0:A, 0:A].astype(float)


def a_lava(ph, seed=1):
    n1, n2 = noise(A, 4, seed), noise(A, 8, seed + 1)
    v = 0.5 + 0.5 * np.sin(2 * math.pi * (XA + YA * 0.5) / A + ph + n1 * 5) * 0.6 + (n2 - 0.5) * 0.6
    return pal(np.clip(v, 0, 0.999), ["#8a1a05", "#c2300a", "#e8590c", "#ff8c1a", "#ffc13b", "#fff3a0"])


def a_water(ph, seed=2):
    v = (np.sin(2 * math.pi * (XA * 2 + YA) / A + ph) + 0.7 * np.sin(2 * math.pi * (XA - 2 * YA) / A - 2 * ph)
         + (noise(A, 4, seed) - 0.5) * 1.2) / 3.4 + 0.5
    return pal(np.clip(v, 0, 0.999), ["#0b3d91", "#1257b5", "#1e6fd9", "#2f8be8", "#55aaf2", "#9fd9fb"])


def a_glow(col_lo, col_hi, ph, seed, pattern="runes"):
    """Leuchtende Runen / Adern, pulsierend."""
    n = noise(A, 5, seed)
    if pattern == "runes":
        m = ((XA % 8 < 1) & (YA % 16 > 3)) | ((YA % 8 < 1) & (XA % 16 > 4)) | (np.abs(n - 0.5) < 0.04)
    elif pattern == "veins":
        m = np.abs(n - 0.5) < 0.07
    else:  # full
        m = np.ones_like(n, bool)
    p = 0.55 + 0.45 * math.sin(ph)
    base = mix(hx(col_lo) * 0.35, hx(col_lo), n * 0.5)
    lit = mix(hx(col_lo), hx(col_hi), p * (0.6 + 0.4 * noise(A, 3, seed + 2)))
    base = np.broadcast_to(base, (A, A, 3)).copy()
    base[m] = lit[m]
    return base


def glow_tile(size, col_lo, col_hi, ph, seed, pattern="runes"):
    """Wie a_glow, aber in beliebiger Groesse (fuer eigene, feinere Texturen)."""
    yy, xx = np.mgrid[0:size, 0:size].astype(float)
    n = noise(size, max(5, size // 6), seed)
    if pattern == "runes":
        m = ((xx % 8 < 1) & (yy % 16 > 3)) | ((yy % 8 < 1) & (xx % 16 > 4)) | (np.abs(n - 0.5) < 0.04)
    elif pattern == "veins":
        m = np.abs(n - 0.5) < 0.07
    else:
        m = np.ones_like(n, bool)
    p = 0.55 + 0.45 * math.sin(ph)
    base = mix(hx(col_lo) * 0.35, hx(col_lo), n * 0.5)
    lit = mix(hx(col_lo), hx(col_hi), p * (0.6 + 0.4 * noise(size, 3, seed + 2)))
    base = np.broadcast_to(base, (size, size, 3)).copy()
    base[m] = lit[m]
    return base


def x_beam(col, core=True, size=16, frames=16):
    """Leuchtstrahl (wie Leuchtfeuer): Kern fast deckend, Huelle durchsichtig; Streifen wandern nach oben."""
    c = hx(col)
    yy, xx = np.mgrid[0:size, 0:size].astype(float)

    def fn(k):
        out = np.zeros((size, size, 4))
        wave = 0.5 + 0.5 * np.sin(2 * math.pi * ((yy + k) / size) * 2)
        if core:
            out[..., :3] = mix(c, np.array([255.0, 255.0, 255.0]), 0.35 + 0.25 * wave)
            out[..., 3] = 200 + 40 * wave
        else:
            out[..., :3] = mix(c, np.array([255.0, 255.0, 255.0]), 0.15 * wave)
            out[..., 3] = 55 + 30 * wave
        return out
    return fn


def a_pulse(cols, ph, seed):
    v = noise(A, 6, seed) * 0.7 + 0.3 * (0.5 + 0.5 * np.sin(ph + noise(A, 3, seed + 1) * 4))
    return pal(np.clip(v, 0, 0.999), cols)


def a_spark(ph, seed=9, lo="#1a2a6c", hi="#3fa9ff", bolt="#e8f6ff"):
    """Elektrische Funken (Blitzableiter-Spitzen)."""
    a = mix(hx(lo), hx(hi), noise(A, 4, seed))
    k = int(ph / (2 * math.pi) * N_FRAMES)
    rng = np.random.default_rng(seed + k)
    for _ in range(3):
        x, y = rng.integers(0, A), 0
        while y < A:
            a[y, x % A] = hx(bolt)
            x += rng.integers(-1, 2)
            y += 1
    return a


def a_stream(cols, faint_alpha=0):
    """Fliess-Kachel: Spalte j (0..11) = Phase j. Ein Stueck mit Spalte j leuchtet auf, wenn die Welle dort ist.
    cols = (Spitze, Koerper, Schweif, Rest); faint_alpha = Deckkraft zwischen den Wellen (0 = unsichtbar)."""
    head, body, tail, rest = (hx(c) for c in cols)

    def fn(ph):
        k = int(round(ph / (2 * math.pi) * N_FRAMES)) % N_FRAMES
        out = np.zeros((A, A, 4))
        for j in range(N_FRAMES):
            e = (k - j) % N_FRAMES
            if e == 0:
                c, al = head, 255
            elif e <= 2:
                c, al = body, 245
            elif e <= 4:
                c, al = tail, 215
            else:
                c, al = rest, faint_alpha
            out[:, j * 2:j * 2 + 2, :3] = c
            out[:, j * 2:j * 2 + 2, 3] = al
        return out
    return fn




def a_clock(ph, seed=3):
    """Zifferblatt mit drehendem Zeiger."""
    a = np.zeros((A, A, 3)) + hx("#f3e3b0")
    d = np.hypot(XA - 15.5, YA - 15.5)
    a[d > 14] = hx("#b8860b")
    a[(d > 12.5) & (d <= 14)] = hx("#7e57c2")
    for i in range(12):
        ang = i / 12 * 2 * math.pi
        a[int(15.5 - 11 * math.cos(ang)), int(15.5 + 11 * math.sin(ang))] = hx("#3e2723")
    for r in np.linspace(0, 10, 20):
        a[int(15.5 - r * math.cos(ph)), int(15.5 + r * math.sin(ph))] = hx("#4a148c")
        a[int(15.5 - r * 0.6 * math.cos(ph / 12)), int(15.5 + r * 0.6 * math.sin(ph / 12))] = hx("#3e2723")
    return a


def a_sand(ph, seed=4):
    v = (noise(A, 8, seed) + ((YA + ph / (2 * math.pi) * A) % A) / A * 0.3) % 1.0
    return pal(v, ["#d8b56a", "#e6c77f", "#f0d898", "#c9a253"])



# ------------------------------------------------------------------ eigene Texturen (eigene Aufloesung, Bildzahl, Takt)
def pnoise(size, scale, seed):
    """Kachelbares (periodisches) Rauschen 0..1: weisses Rauschen, im Frequenzraum weichgezeichnet."""
    r = np.random.default_rng(seed).standard_normal((size, size))
    fy = np.fft.fftfreq(size)[:, None]
    fx = np.fft.fftfreq(size)[None, :]
    f = np.exp(-(fx ** 2 + fy ** 2) * (scale ** 2) * 40)
    v = np.real(np.fft.ifft2(np.fft.fft2(r) * f))
    v = (v - v.min()) / (v.max() - v.min() + 1e-9)
    return v


LAVA_COLS = ["#3a0d04", "#5e1606", "#8a2208", "#b8360b", "#de5a10", "#f5841a", "#ffad2e", "#ffd45a", "#fff09a"]


def x_lava(size=64, frames=32, seed=1, flow=(0, 2), crust=0.22, cols=None):
    """Pixel-Lava wie im Spiel: kachelbar, fliesst um flow Pixel pro Bild, blubbert, dunkle Kruste treibt mit."""
    cols = cols or LAVA_COLS
    a, b, c = pnoise(size, size / 20, seed), pnoise(size, size / 14, seed + 1), pnoise(size, size / 14, seed + 2)
    cr = pnoise(size, size / 16, seed + 3)
    gr = np.random.default_rng(seed + 4).random((size, size))

    def fn(k):
        t = 2 * math.pi * k / frames
        dx, dy = flow[0] * k, flow[1] * k
        sa = np.roll(np.roll(a, dy, 0), dx, 1)
        scr = np.roll(np.roll(cr, dy, 0), dx, 1)
        sg = np.roll(np.roll(gr, dy, 0), dx, 1)
        v = sa * 0.6 + (b * math.cos(t) + c * math.sin(t)) * 0.32 + sg * 0.03
        v = (v - 0.12) / 0.78
        img = pal(np.clip(v, 0, 0.999), cols)
        dark = scr < crust
        img[dark] = mix(hx(cols[0]), hx(cols[1]), sg[dark] > 0.6)
        edge = (scr >= crust) & (scr < crust + 0.03)
        img[edge] = hx(cols[2])
        return img
    return fn


def x_flash(size=16, frames=12, cols=("#fffde7", "#fff176")):
    """Blitz-Kachel: Spalte j blitzt in Bild j und j+1 auf, sonst unsichtbar (fuer zeitversetzte Blitze)."""
    def fn(k):
        out = np.zeros((size, size, 4))
        for j in range(frames):
            e = (k - j) % frames
            if e in (0, 1, 5):
                out[:, j, :3] = hx(cols[0] if e == 0 else cols[1])
                out[:, j, 3] = 255
        return out
    return fn

# ------------------------------------------------------------------ Modell
FACES = ("north", "south", "east", "west", "up", "down")


class Altar:
    def __init__(self, name, static_tiles, anim_tiles, mid=None, origin=(8, -16, 8), dens=(1.0, 1.0), parent=None,
                 stile=64, slow_tiles=None, slow_frametime=10, extra=None):
        """static_tiles: {name: fn() -> 64x64x3}, anim_tiles: {name: fn(ph) -> 32x32x3} (max 16 je Atlas).
        mid: Modellname (Standard altar_<name>), origin: wo (u,h,w)=0 im Modell liegt, dens: Texel pro Einheit,
        parent: anderes Modell, dessen Texturen mitbenutzt werden (fuer bewegliche Teile)."""
        self.sgrid = 4 if len(static_tiles) <= 16 else 8
        self.agrid = 4 if len(anim_tiles) <= 16 else 8
        assert len(static_tiles) <= 64 and len(anim_tiles) <= 64 and len(slow_tiles or {}) <= 16
        self.name = name
        self.mid = mid or ("altar_" + name)
        self.origin = origin
        self.dens = dens
        self.parent = parent
        self.stile = stile
        self.slow = slow_tiles or {}
        self.extra = extra or {}      # name -> dict(fn=k->img, size, frames, frametime, interpolate, dens)
        self.slow_frametime = slow_frametime
        self.lpos = {n: (i % 4, i // 4) for i, n in enumerate(self.slow)}
        self.static = static_tiles
        self.anim = anim_tiles
        self.spos = {n: (i % self.sgrid, i // self.sgrid) for i, n in enumerate(static_tiles)}
        self.apos = {n: (i % self.agrid, i // self.agrid) for i, n in enumerate(anim_tiles)}
        self.elements = []
        self.rng = np.random.default_rng(sum(ord(c) * 31 ** i for i, c in enumerate(name)) % 2 ** 32)

    def part(self, suffix, origin=(8, 8, 8)):
        """Bewegliches Teil mit eigenem Modell, gleichen Texturen (Mittelpunkt bei 0,0,0)."""
        return Altar(self.name + "_" + suffix, self.static, self.anim, mid=self.mid + "_" + suffix, origin=origin,
                     dens=self.dens, parent=self, stile=self.stile, slow_tiles=self.slow, slow_frametime=self.slow_frametime,
                     extra=self.extra)

    # u, h, w in Altar-Einheiten -> Modellkoordinaten
    def conv(self, u, h, w):
        return self.origin[0] + u, self.origin[1] + h, self.origin[2] + w

    def box(self, u1, u2, h1, h2, w1, w2, tex, rot=None, glow=0, faces=FACES, full=False, face_tex=None):
        """rot = (axis, angle, (u, h, w) origin); angle in -45/-22.5/0/22.5/45."""
        f = self.conv(min(u1, u2), min(h1, h2), min(w1, w2))
        t = self.conv(max(u1, u2), max(h1, h2), max(w1, w2))
        f, t = [round(v, 4) for v in f], [round(v, 4) for v in t]
        if min(f) < -16 or max(t) > 32:
            raise ValueError(f"{self.name}: Element ausserhalb -16..32: {f} {t}")
        el = {"from": f, "to": t, "faces": {}}
        if rot:
            ax, ang, o = rot
            el["rotation"] = {"angle": ang, "axis": ax, "origin": [round(v, 4) for v in self.conv(*o)]}
        if "@" in tex:                                   # Fliess-Stueck: eine Spalte der Fliess-Kachel
            base, j = tex.split("@")
            if base in self.extra:                       # eigene Textur: Spalte j, 1 Pixel breit
                sz = self.extra[base]["size"]
                x0 = int(j) + 0.25
                uv = [round(v * 16 / sz, 4) for v in (x0, 4.25, x0 + 0.5, 4.75)]
                ref = "#" + base
            else:
                tile, atlas, pos, _ = self._tile(base, "anim")
                x0, y0 = pos[0] * tile + int(j) * 2 + 0.5, pos[1] * tile + 4
                uv = [round(v * 16 / atlas, 4) for v in (x0, y0, x0 + 1, y0 + 1)]
                ref = "#1"
            for fc in faces:
                el["faces"][fc] = {"uv": uv, "texture": ref}
            if glow:
                el["light_emission"] = glow
            el["name"] = base
            self.elements.append(el)
            return el
        for fc in faces:
            tx = (face_tex or {}).get(fc, tex)
            kind = "extra" if tx in self.extra else ("slow" if tx in self.slow else ("anim" if tx in self.anim else "static"))
            use_full = full is True and fc == "up" or full == "all" or (full == "sides" and fc not in ("up", "down"))
            uv = self._full(tx, kind) if use_full and tx == tex else self._uv(fc, f, t, tx, kind)
            el["faces"][fc] = {"uv": uv, "texture": "#" + tx if kind == "extra" else {"static": "#0", "anim": "#1", "slow": "#2"}[kind]}
        if glow:
            el["light_emission"] = glow
        el["name"] = tex
        self.elements.append(el)
        return el

    def _tile(self, tex, kind):
        if kind is True:
            kind = "anim"
        elif kind is False:
            kind = "static"
        if kind == "anim":
            return A, A * self.agrid, self.apos[tex], self.dens[1]
        if kind == "slow":
            return A, A * 4, self.lpos[tex], self.dens[1]
        if kind == "extra":
            x = self.extra[tex]
            return x["size"], x["size"], (0, 0), x.get("dens") or self.dens[0]
        return self.stile, self.stile * self.sgrid, self.spos[tex], self.dens[0]

    def _full(self, tex, kind):
        tile, atlas, pos, _ = self._tile(tex, kind)
        x0, y0 = pos[0] * tile, pos[1] * tile
        return [round(v * 16 / atlas, 4) for v in (x0, y0, x0 + tile, y0 + tile)]

    def _uv(self, face, f, t, tex, kind):
        """Weltausgerichtete UVs: gleiche Texelgroesse auf allen Flaechen, Muster laeuft ueber Kanten weiter
        (keine gestauchten/gestreckten Pixel)."""
        wx, wy, wz = t[0] - f[0], t[1] - f[1], t[2] - f[2]
        # Breite, Hoehe und Ursprung der Flaeche in Modelleinheiten (v von oben gezaehlt)
        w, h, a, b = {"north": (wx, wy, -t[0], -t[1]), "south": (wx, wy, f[0], -t[1]),
                      "east": (wz, wy, -t[2], -t[1]), "west": (wz, wy, f[2], -t[1]),
                      "up": (wx, wz, f[0], f[2]), "down": (wx, wz, f[0], -t[2])}[face]
        tile, atlas, pos, dens = self._tile(tex, kind)          # dens = Texel pro Einheit
        # mindestens 1 Texel: sehr duenne Flaechen wuerden sonst Bruchteile eines Pixels zeigen (Streifen/Flimmern)
        cw, ch = min(tile, max(1.0, w * dens)), min(tile, max(1.0, h * dens))
        ox, oy = math.floor((a * dens) % tile), math.floor((b * dens) % tile)   # an ganzen Texeln ausrichten
        if ox + cw > tile:
            ox = max(0.0, tile - cw)
        if oy + ch > tile:
            oy = max(0.0, tile - ch)
        x0, y0 = pos[0] * tile + ox, pos[1] * tile + oy
        return [round(v * 16 / atlas, 5) for v in (x0, y0, x0 + cw, y0 + ch)]

    # ---------- Formen
    def path(self, pts, size, tex, glow=0, reverse=False):
        """Fliessender Strom: kleine Wuerfel entlang der Punkte, die Welle laeuft in Punkt-Reihenfolge."""
        n = len(pts)
        for i, (u, h, w) in enumerate(pts):
            j = (n - 1 - i if reverse else i) % N_FRAMES
            self.box(u - size, u + size, h - size, h + size, w - size, w + size, f"{tex}@{j}", glow=glow)

    @staticmethod
    def circle(r, n, plane="uw", center=(0, 0, 0), tilt=0.0):
        """Punkte auf einem Kreis (plane 'uw' = waagerecht, 'uh' / 'wh' = senkrecht), optional geneigt."""
        out = []
        for i in range(n):
            a = 2 * math.pi * i / n
            x, y = r * math.cos(a), r * math.sin(a)
            if plane == "uw":
                p = (x, y * math.sin(tilt), y * math.cos(tilt))
            elif plane == "uh":
                p = (x, y, 0.0)
            else:
                p = (0.0, y, x)
            out.append((center[0] + p[0], center[1] + p[1], center[2] + p[2]))
        return out

    def disc(self, cu, cw_, r, h1, h2, tex, step=2.0, glow=0, ring_inner=None):
        """Scheibe (oder Ring) aus Streifen entlang u."""
        k = -r
        while k < r - 1e-6:
            k2 = min(k + step, r)
            m = (k + k2) / 2
            half = math.sqrt(max(0.0, r * r - m * m))
            if half > 0.3:
                if ring_inner and abs(m) < ring_inner:
                    inner = math.sqrt(ring_inner ** 2 - m * m)
                    self.box(cu - half, cu - inner, h1, h2, cw_ + k, cw_ + k2, tex, glow=glow)
                    self.box(cu + inner, cu + half, h1, h2, cw_ + k, cw_ + k2, tex, glow=glow)
                else:
                    self.box(cu - half, cu + half, h1, h2, cw_ + k, cw_ + k2, tex, glow=glow)
            k = k2

    def spike(self, cu, cw_, h1, height, r0, tex, steps=5, r1=0.4, glow=0, lean=(0.0, 0.0)):
        """Kegel/Kristall aus kleiner werdenden Quadern."""
        for i in range(steps):
            f = i / steps
            r = r0 + (r1 - r0) * f
            dh = height / steps
            ou, ow = lean[0] * f * height, lean[1] * f * height
            self.box(cu + ou - r, cu + ou + r, h1 + i * dh, h1 + (i + 1) * dh, cw_ + ow - r, cw_ + ow + r, tex, glow=glow)

    # ---------- Ausgabe
    def write(self, root, ns="smp", display=None):
        mid = self.mid
        os.makedirs(os.path.join(root, "models", "item"), exist_ok=True)
        os.makedirs(os.path.join(root, "textures", "item"), exist_ok=True)
        os.makedirs(os.path.join(root, "items"), exist_ok=True)
        if self.parent is not None:
            tex = self.parent.mid
            self._write_model(root, ns, mid, tex, display)
            return len(self.elements)
        global S
        old_s, S = S, self.stile
        T = self.stile
        st = np.zeros((T * self.sgrid, T * self.sgrid, 4), np.uint8)
        for n, (cx, cy) in self.spos.items():
            st[cy * T:(cy + 1) * T, cx * T:(cx + 1) * T, :3] = np.clip(self.static[n](), 0, 255).astype(np.uint8)
            st[cy * T:(cy + 1) * T, cx * T:(cx + 1) * T, 3] = 255
        S = old_s
        if self.slow:
            frames = []
            for k in range(N_FRAMES):
                fr = np.zeros((A * 4, A * 4, 4), np.uint8)
                for n, (cx, cy) in self.lpos.items():
                    fr[cy * A:(cy + 1) * A, cx * A:(cx + 1) * A, :3] = np.clip(self.slow[n](k), 0, 255).astype(np.uint8)
                    fr[cy * A:(cy + 1) * A, cx * A:(cx + 1) * A, 3] = 255
                frames.append(fr)
            Image.fromarray(np.concatenate(frames, 0), "RGBA").save(os.path.join(root, "textures", "item", mid + "_slow.png"))
            with open(os.path.join(root, "textures", "item", mid + "_slow.png.mcmeta"), "w") as f:
                json.dump({"animation": {"interpolate": True, "frametime": self.slow_frametime}}, f)
        for xn, x in self.extra.items():
            frs = []
            for k in range(x["frames"]):
                img = np.clip(x["fn"](k), 0, 255).astype(np.uint8)
                fr = np.zeros((x["size"], x["size"], 4), np.uint8)
                fr[..., :3] = img[..., :3]
                fr[..., 3] = img[..., 3] if img.shape[-1] == 4 else 255
                frs.append(fr)
            Image.fromarray(np.concatenate(frs, 0), "RGBA").save(os.path.join(root, "textures", "item", f"{mid}_{xn}.png"))
            with open(os.path.join(root, "textures", "item", f"{mid}_{xn}.png.mcmeta"), "w") as f:
                json.dump({"animation": {"interpolate": bool(x.get("interpolate", False)), "frametime": x["frametime"]}}, f)
        Image.fromarray(st, "RGBA").save(os.path.join(root, "textures", "item", mid + ".png"))
        frames = []
        for k in range(N_FRAMES):
            fr = np.zeros((A * self.agrid, A * self.agrid, 4), np.uint8)
            ph = 2 * math.pi * k / N_FRAMES
            for n, (cx, cy) in self.apos.items():
                img = np.clip(self.anim[n](ph), 0, 255).astype(np.uint8)
                fr[cy * A:(cy + 1) * A, cx * A:(cx + 1) * A, :3] = img[..., :3]
                fr[cy * A:(cy + 1) * A, cx * A:(cx + 1) * A, 3] = img[..., 3] if img.shape[-1] == 4 else 255
            frames.append(fr)
        Image.fromarray(np.concatenate(frames, 0), "RGBA").save(os.path.join(root, "textures", "item", mid + "_anim.png"))
        with open(os.path.join(root, "textures", "item", mid + "_anim.png.mcmeta"), "w") as f:
            json.dump({"animation": {"interpolate": True, "frametime": 3}}, f)
        self._write_model(root, ns, mid, mid, display)
        return len(self.elements)

    def _nudge(self):
        """Gleich ausgerichtete Flaechen zweier Teile in derselben Ebene flimmern (Z-Fighting).
        Spaetere Teile werden dort minimal (0.03) nach aussen geschoben."""
        els = [e for e in self.elements if "rotation" not in e]
        moved = 0
        for i, a in enumerate(els):
            for b in els[:i]:
                for ax in range(3):
                    o1, o2 = [k for k in range(3) if k != ax]
                    ov = (min(a["to"][o1], b["to"][o1]) - max(a["from"][o1], b["from"][o1]) > 1e-4 and
                          min(a["to"][o2], b["to"][o2]) - max(a["from"][o2], b["from"][o2]) > 1e-4)
                    if not ov:
                        continue
                    if abs(a["to"][ax] - b["to"][ax]) < 1e-4 and a["to"][ax] + 0.03 <= 32:
                        a["to"][ax] = round(a["to"][ax] + 0.03, 4)
                        moved += 1
                    if abs(a["from"][ax] - b["from"][ax]) < 1e-4 and a["from"][ax] - 0.03 >= -16:
                        a["from"][ax] = round(a["from"][ax] - 0.03, 4)
                        moved += 1
        return moved

    def _write_model(self, root, ns, mid, tex, display):
        self.nudged = self._nudge()
        model = {
            "texture_size": [64, 64],
            "textures": {"0": f"{ns}:item/{tex}", "1": f"{ns}:item/{tex}_anim", "particle": f"{ns}:item/{tex}",
                         **({"2": f"{ns}:item/{tex}_slow"} if self.slow else {}),
                         **{xn: f"{ns}:item/{tex}_{xn}" for xn in self.extra}},
            "elements": self.elements,
            "display": display or {
                "gui": {"rotation": [30, 225, 0], "translation": [0, 0, 0], "scale": [0.3, 0.3, 0.3]},
                "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.2, 0.2, 0.2]},
                "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.33, 0.33, 0.33]},
            },
        }
        with open(os.path.join(root, "models", "item", mid + ".json"), "w") as f:
            json.dump(model, f, separators=(",", ":"))
        with open(os.path.join(root, "items", mid + ".json"), "w") as f:
            json.dump({"model": {"type": "minecraft:model", "model": f"{ns}:item/{mid}"}}, f, indent=1)
