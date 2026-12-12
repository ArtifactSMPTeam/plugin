#!/usr/bin/env python3
"""Erzeugt die 8 Altar-Modelle (resourcepack/assets/smp/.../altar_<waffe>).
Aufruf:  python3 tools/models/altars.py   (braucht numpy + Pillow)

Koordinaten: u (links/rechts) und w (hinten -24 / vorne +24) von -24 bis 24, h = Hoehe 0..48, 16 = 1 Block.
Die Vorderseite (w > 0) zeigt zum Spieler, der den Altar gesetzt hat.
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import numpy as np
from altarlib import (A, Altar, x_lava, x_flash, x_beam, glow_tile, a_clock, a_glow, a_lava, a_pulse, a_sand, a_sculk2, a_spark, a_water, hx, t_bricks,
                      t_bricks2, t_cloth, t_ice2, t_metal, t_obsidian2, t_plain, t_plank, t_rock, t_snow2, t_stone)

HQ = dict(stile=128, dens=(2.0, 1.0))      # hoehere Texturqualitaet

import altarlib

ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "resourcepack", "assets", "smp"))


def crying(seed):
    """Weinender Obsidian: Obsidian mit leuchtend lila Flecken."""
    o = t_obsidian2(seed)
    o[np.random.default_rng(seed).random(o.shape[:2]) > 0.975] = hx("#9b30ff")
    return o


def ring(a, r_out, r_in, h1, h2, tex, glow=0):
    """Ring aus Streifen; duenne Ringe mit feinen Streifen, sonst sieht der Rand treppig/zerrissen aus."""
    step = 0.5 if r_out - r_in <= 2.0 else 1.0
    a.disc(0, 0, r_out, h1, h2, tex, ring_inner=r_in, glow=glow, step=step)


# ------------------------------------------------------------------ Blutmond-Katana: Schwert im Blutstein
def katana():
    a = Altar("blutmond_katana", {
        "dark_bricks": lambda: t_bricks2(["#24110f", "#2d1614", "#371b19", "#42211e", "#4c2723"], "#0e0505", 11, bw=24, bh=12, chips=0.06),
        "blood_bricks": lambda: t_bricks2(["#3f0b11", "#4f0e16", "#60121c", "#721722", "#841c29"], "#150304", 12, bw=20, bh=10,
                                          chips=0.05, crack_col="#c4182f"),
        "stone": lambda: t_rock(["#4f4b4d", "#5c5859", "#6a6667", "#787475", "#878384", "#959192"], 13, crack_col="#3a1214", speck="#9c1b2c"),
        "stone_dark": lambda: t_rock(["#2f2b2c", "#3a3637", "#46423f", "#524d4a"], 14),
        "gold": lambda: t_metal(["#8a6a1f", "#b08a2c", "#d4ad45", "#f0d27a"], 15),
        "bone": lambda: t_stone(["#cfc6b0", "#ddd5c0", "#e9e2cf"], 16, 8, 0.3),
    }, {
        "rune": lambda ph: a_glow("#7a0618", "#ff2a4a", ph, 21),
        "blood": lambda ph: a_pulse(["#3d0208", "#5a040c", "#760712", "#8f0b18"], ph, 22),
        "moon": lambda ph: a_glow("#b3122e", "#ff6b80", ph, 23, "full"),
        "crystal": lambda ph: a_glow("#8a0a1f", "#ff4d6d", ph, 24, "veins"),
    }, **HQ)
    a.disc(0, 0, 23, 0, 2, "dark_bricks")
    a.disc(0, 0, 18, 2, 4, "blood_bricks")
    ring(a, 20.5, 19.2, 2, 2.4, "rune", glow=10)
    a.disc(0, 0, 13, 4, 6, "blood_bricks")
    # Blutlachen
    for u1, u2, w1, w2 in ((-12, -5, 4, 9), (5, 11, 6, 10), (-3, 4, 9, 12), (7, 12, -6, -1), (-12, -8, -8, -3)):
        a.box(u1, u2, 6, 6.25, w1, w2, "blood", glow=3)
    # Fels
    for u1, u2, h1, h2, w1, w2 in ((-9, 9, 6, 13, -7, 8), (-7, 8, 13, 18, -6, 6), (-5, 6, 18, 21, -4, 5), (-3, 4, 21, 23, -3, 3),
                                   (-12, -7, 6, 10, -4, 5), (7, 12, 6, 9, -6, 3), (-4, 5, 6, 9, 7, 10)):
        a.box(u1, u2, h1, h2, w1, w2, "stone")
    for u1, u2, h1, h2, w1, w2 in ((-9.2, -8.9, 7, 12, -2, 3), (2, 3, 8, 18, 5.9, 6.2), (-4, -3, 9, 17, 7.9, 8.2), (8.9, 9.2, 7, 12, 0, 4)):
        a.box(u1, u2, h1, h2, w1, w2, "rune", glow=12)          # gluehende Risse
    a.box(-1.5, 1.5, 23, 23.3, -1.5, 1.5, "rune", glow=12)       # Schlitz fuer die Klinge
    # Ecksaeulen mit Blutkristallen
    for su in (-1, 1):
        for sw in (-1, 1):
            cu, cw = su * 16, sw * 16
            a.box(cu - 2.5, cu + 2.5, 2, 13, cw - 2.5, cw + 2.5, "dark_bricks")
            a.box(cu - 3.2, cu + 3.2, 13, 14.5, cw - 3.2, cw + 3.2, "gold")
            a.spike(cu, cw, 14.5, 9, 2.2, "crystal", steps=5, r1=0.4, glow=12, lean=(0.02 * su, 0.02 * sw))
    # Blutmond (bewegliches Teil, schwebt hinter dem Fels)
    m = a.part("moon")
    r = 9
    for i in range(18):
        h1 = -r + i
        y = h1 + 0.5
        half = math.sqrt(max(0.0, r * r - y * y))
        inner = math.sqrt(max(0.0, 7.6 ** 2 - (h1 + 0.5 - 1.5) ** 2))
        cut_l, cut_r = 3.5 - inner, 3.5 + inner
        if inner > 0 and cut_l < half:
            if cut_l > -half:
                m.box(-half, cut_l, h1, h1 + 1, -0.75, 0.75, "moon", glow=15)
            if cut_r < half:
                m.box(cut_r, half, h1, h1 + 1, -0.75, 0.75, "moon", glow=15)
        elif half > 0.2:
            m.box(-half, half, h1, h1 + 1, -0.75, 0.75, "moon", glow=15)
    c = a.part("crystal")
    c.spike(0, 0, -3, 6, 1.4, "crystal", steps=4, r1=0.3, glow=14)
    c.spike(0, 0, -3, -2.5, 1.4, "crystal", steps=2, r1=0.5, glow=14)
    a.parts = [m, c]
    return a


# ------------------------------------------------------------------ Drachen-Armbrust: Vulkantor
def crossbow():
    a = Altar("dragons_crossbow", {
        "blackstone": lambda: t_stone(["#1d1a1f", "#25212a", "#2e2933", "#3a343f"], 31),
        "bricks": lambda: t_bricks(["#24202a", "#2c2731", "#352f3b"], "#120f15", 32, crack=1, cracks_col="#ff7a1a"),
        "basalt": lambda: t_stone(["#3b3b40", "#48484e", "#55555b", "#626268"], 33, 4, 0.2),
        "gold": lambda: t_metal(["#8a6a1f", "#b08a2c", "#d4ad45", "#f0d27a"], 34),
        "bone": lambda: t_stone(["#cfc6b0", "#ddd5c0", "#e9e2cf", "#b9ae94"], 35, 8, 0.3),
        "obsidian": lambda: t_stone(["#0f0a1a", "#160f26", "#1f1533", "#2b1d45"], 36),
    }, {
        "magma": lambda ph: a_glow("#5a1a08", "#ff8c1a", ph, 42, "veins"),
        "ember": lambda ph: a_glow("#c2300a", "#ffd36a", ph, 43, "full"),
    }, extra={"lava": dict(fn=x_lava(64, 64, 41, flow=(1, 1), crust=0.26), size=64, frames=64, frametime=3, interpolate=True)})
    a.disc(0, 0, 23, 0, 3, "basalt")
    ring(a, 17, 13, 3, 5, "bricks")
    a.disc(0, 0, 13, 3, 4, "lava", glow=15)
    for u1, u2, w1, w2 in ((-20, -16, 6, 12), (15, 21, -4, 3), (-6, 0, 17, 21)):
        a.box(u1, u2, 3, 3.3, w1, w2, "magma", glow=8)
    # Tor
    for su in (-1, 1):
        u0 = su * 15
        a.box(u0 - 4, u0 + 4, 3, 7, -12, -3, "bricks")
        a.box(u0 - 3, u0 + 3, 7, 34, -11, -4, "bricks")
        a.box(u0 - 0.8, u0 + 0.8, 8, 32, -4.5, -3.5, "magma", glow=12)
        a.box(u0 + su * 2.6, u0 + su * 3.5, 9, 30, -9, -6, "magma", glow=12)
    for i in range(16):
        u1 = -16 + i * 2
        m = u1 + 1
        inner = 26 + 8 * math.sqrt(max(0.0, 1 - (m / 13) ** 2)) if abs(m) < 13 else 26
        if abs(m) >= 12:      # ueber den Saeulen: liegt schon in der Saeule, keine doppelten Flaechen (Flimmern)
            if inner < 34:
                inner = 34
        a.box(u1, u1 + 2, inner, 40, -10.9, -4.1, "bricks")
    a.box(-12, 12, 39, 42, -12, -3, "blackstone")
    a.box(-3, 3, 32, 38, -3.8, -3.2, "gold")
    a.box(-1.5, 1.5, 33.5, 36.5, -3.4, -2.8, "ember", glow=15)
    # Hoerner
    for su in (-1, 1):
        a.spike(su * 9, -7.5, 42, 6, 2.0, "bone", steps=4, r1=0.5, lean=(su * 0.35, 0.05))
        a.spike(su * 15, -7.5, 40, 5, 1.6, "bone", steps=4, r1=0.4, lean=(su * 0.45, 0.0))
    # Obsidian-Stufe vor dem Tor
    a.box(-9, 9, 3, 5, 14, 19, "obsidian")
    rock = a.part("rock")
    rock.box(-1.8, 1.8, -1.6, 1.6, -1.6, 1.6, "blackstone")
    rock.box(-1.2, 1.3, -2.1, 1.0, -1.1, 1.4, "obsidian")
    rock.box(-1.85, 1.85, -0.4, 0.3, -1.65, 1.65, "magma", glow=12)
    ember = a.part("ember")
    ember.box(-0.7, 0.7, -0.7, 0.7, -0.7, 0.7, "ember", glow=15)
    a.parts = [rock, ember]
    return a


# ------------------------------------------------------------------ Donnerhammer: Sturm-Amboss
def hammer():
    """Sturmturm: Kupfer-Plattform mit Runen, vier Tesla-Spulen, zwischen denen Blitze ueberspringen."""
    a = Altar("donnerhammer", {
        "deepslate": lambda: t_bricks2(["#2e2f34", "#36373d", "#3f4047", "#484950", "#52535a"], "#18191c", 52, bw=12, bh=12, chips=0.05),
        "tiles": lambda: t_bricks2(["#3f8676", "#4f9c8a", "#5aae9b", "#6bbfa9"], "#2b5e53", 54, bw=16, bh=16, chips=0.04),
        "iron": lambda: t_metal(["#2c3036", "#363b42", "#41474f", "#4d545d"], 53, rivets="#d4ad45"),
        "copper": lambda: t_metal(["#4f9c8a", "#5aae9b", "#6bbfa9", "#3f8676"], 55),
        "copper_new": lambda: t_metal(["#a8552f", "#c2653a", "#d77b4a", "#e8955f"], 56),
        "brass": lambda: t_metal(["#7a5a12", "#9c7618", "#c19a26", "#e2bd3f"], 57),
    }, {
        "spark": lambda ph: a_spark(ph, 61, lo="#5a4300", hi="#f2c200", bolt="#fffbe0"),
        "rune": lambda ph: a_glow("#7a5a00", "#fff59d", ph, 62),
        "storm": lambda ph: a_glow("#1a2a6c", "#9fd9fb", ph, 63, "veins"),
        "bolt": lambda ph: a_glow("#fff176", "#ffffff", ph, 64, "full"),
    }, **HQ)
    a.disc(0, 0, 23, 0, 2, "deepslate")
    ring(a, 20.5, 19.3, 2, 2.35, "brass")                    # Messingring auf dem Deepslate
    for k in range(16):                                      # leuchtende Runen-Nieten darauf
        ang = 2 * math.pi * (k + 0.5) / 16
        cu, cw = 19.9 * math.cos(ang), 19.9 * math.sin(ang)
        a.box(cu - 0.55, cu + 0.55, 2.35, 2.6, cw - 0.55, cw + 0.55, "spark", glow=14)
    a.disc(0, 0, 15, 2, 5, "tiles")
    ring(a, 15.6, 14.6, 2, 5.4, "brass")
    # Mittelsaeule mit Blitzkern
    a.box(-4.5, 4.5, 5, 12, -4.5, 4.5, "copper_new")
    for su in (-1, 1):
        a.box(su * 4.5 - 0.1 * su, su * 4.5 + 0.15 * su, 6, 11, -1, 1, "rune", glow=13)
        a.box(-1, 1, 6, 11, su * 4.5 - 0.1 * su, su * 4.5 + 0.15 * su, "rune", glow=13)
    a.box(-6, 6, 12, 13.5, -6, 6, "iron")
    a.box(-2.2, 2.2, 13.5, 16, -2.2, 2.2, "spark", glow=15)
    # vier Tesla-Spulen (diagonal, vorne bleibt frei)
    for k in range(4):
        ang = math.radians(45 + k * 90)
        cu, cw = 17 * math.cos(ang), 17 * math.sin(ang)
        a.box(cu - 3, cu + 3, 2, 5, cw - 3, cw + 3, "iron")
        a.box(cu - 1.2, cu + 1.2, 5, 27, cw - 1.2, cw + 1.2, "copper")
        for hh in (9, 14, 19, 24):
            a.disc(cu, cw, 3.0 - (hh - 9) * 0.06, hh, hh + 1.2, "copper_new", step=1.0, ring_inner=1.1)
        a.box(cu - 2.6, cu + 2.6, 27, 31.5, cw - 2.6, cw + 2.6, "spark", glow=15)
        a.box(cu - 3, cu + 3, 28.6, 29.6, cw - 3, cw + 3, "brass")
        # Kupferkabel von der Spule zur Mittelsaeule (im Boden)
        for t in range(2, 8):
            f = t / 9
            a.box(cu * (1 - f) - 0.6, cu * (1 - f) + 0.6, 5, 5.5, cw * (1 - f) - 0.6, cw * (1 - f) + 0.6, "rune", glow=10)
    # bewegliche Teile: Funkenkugeln, Ringe, Lichtboegen zwischen den Spulen (das Plugin laesst sie zufaellig aufblitzen)
    orb = a.part("orb")
    orb.box(-1.3, 1.3, -1.3, 1.3, -1.3, 1.3, "spark", glow=15)
    orb.box(-1.8, 1.8, -0.3, 0.3, -1.8, 1.8, "brass")
    orb.box(-0.3, 0.3, -1.8, 1.8, -1.8, 1.8, "brass")
    arc = a.part("arc")                  # liegt entlang w (tangential), Mitte zwischen zwei Spulen
    pts = [(0, 0.2, -12), (0.8, 1.6, -9), (-0.6, -0.4, -6), (0.5, 1.8, -3), (-0.7, 0.0, 0), (0.6, 1.5, 3), (-0.5, -0.6, 6),
           (0.7, 1.1, 9), (0, 0.2, 12)]
    for (u1, h1, w1), (u2, h2, w2) in zip(pts, pts[1:]):
        n = 5
        for i in range(n):
            f = (i + 0.5) / n
            u, h, w = u1 + (u2 - u1) * f, h1 + (h2 - h1) * f, w1 + (w2 - w1) * f
            arc.box(u - 0.3, u + 0.3, h - 0.45, h + 0.45, w - 0.45, w + 0.45, "bolt", glow=15)
    for (u, h, w) in ((0.8, 1.6, -9), (0.5, 1.8, -3), (0.7, 1.1, 9)):      # kleine Seitenaeste
        arc.box(u - 0.2, u + 0.2, h, h + 1.6, w - 0.2, w + 0.2, "bolt", glow=15)
    rr = a.part("ring")
    rr.disc(0, 0, 9.5, -0.3, 0.3, "brass", step=1.2, ring_inner=8.7)
    for k in range(8):
        ang = k / 8 * 2 * math.pi
        rr.box(9.1 * math.cos(ang) - 0.8, 9.1 * math.cos(ang) + 0.8, -0.8, 0.8, 9.1 * math.sin(ang) - 0.8, 9.1 * math.sin(ang) + 0.8,
               "spark", glow=15)
    a.parts = [orb, rr, arc]
    return a


# ------------------------------------------------------------------ Shadow-Blade: Leere-Obelisk
def shadow():
    a = Altar("shadow_blade", {
        "tiles": lambda: t_bricks2(["#16161d", "#1c1c24", "#22222b", "#292933", "#30303b"], "#08080b", 71, bw=12, bh=12, chips=0.05),
        "obsidian": lambda: t_obsidian2(72),
        "crying": lambda: crying(73),
        "stone": lambda: t_rock(["#23232b", "#2b2b34", "#34343e", "#3d3d48", "#464652"], 74),
    }, {
        "sculk": lambda ph: a_sculk2(ph, 81),
        "rune": lambda ph: a_glow("#4a148c", "#d58bff", ph, 82),
        "void": lambda ph: a_pulse(["#0a0014", "#1a0033", "#2e0a5c", "#6a1bb5", "#b388ff"], ph, 83),
    }, **HQ)
    a.disc(0, 0, 23, 0, 2, "tiles")
    for u1, u2, w1, w2 in ((-18, -9, 5, 13), (10, 19, -12, -4), (-6, 3, -19, -13), (6, 15, 9, 15), (-20, -14, -10, -3)):
        a.box(u1, u2, 2, 2.3, w1, w2, "sculk", glow=6)
    ring(a, 10, 7, 2, 6, "stone")
    a.disc(0, 0, 7, 2, 5.5, "void", glow=13)
    # Obelisken
    for su in (-1, 1):
        cu = su * 15
        a.spike(cu, -2, 2, 40, 4.5, "obsidian", steps=10, r1=0.8, lean=(-su * 0.06, 0.0))
        for i in range(8):
            hh = 6 + i * 4.2
            r = 4.5 + (0.8 - 4.5) * (hh - 2) / 40 + 0.15
            off = -su * 0.06 * (hh - 2)
            a.box(cu + off - su * r - 0.15 * su, cu + off - su * r + 0.1 * su, hh, hh + 2.2, -3, -1, "rune", glow=12)
        a.box(cu - 5, cu + 5, 2, 4, -7, 3, "crying")
    # schwebende Splitter (bewegliche Teile)
    sh = a.part("shard")
    sh.spike(0, 0, -3.5, 7, 1.3, "obsidian", steps=4, r1=0.3)
    sh.box(-1.45, -1.25, -2.5, 1.5, -0.4, 0.4, "rune", glow=12)
    sh.box(1.25, 1.45, -2.5, 1.5, -0.4, 0.4, "rune", glow=12)
    rr = a.part("ring")
    rr.disc(0, 0, 8.5, -0.35, 0.35, "rune", step=1.2, ring_inner=7.6, glow=13)
    for k in range(6):
        ang = k / 6 * 2 * math.pi
        rr.box(8.0 * math.cos(ang) - 0.9, 8.0 * math.cos(ang) + 0.9, -0.6, 0.6, 8.0 * math.sin(ang) - 0.9, 8.0 * math.sin(ang) + 0.9, "void", glow=13)
    wisp = a.part("wisp")                     # aufsteigende Leere-Funken
    wisp.box(-0.7, 0.7, -0.7, 0.7, -0.7, 0.7, "void", glow=15)
    wisp.box(-0.35, 0.35, -1.3, 1.3, -0.35, 0.35, "rune", glow=15)
    orb = a.part("orb")                       # Kugeln um die Obelisk-Spitzen
    orb.box(-1.1, 1.1, -1.1, 1.1, -1.1, 1.1, "void", glow=15)
    orb.box(-1.5, 1.5, -0.25, 0.25, -0.25, 0.25, "rune", glow=15)
    orb.box(-0.25, 0.25, -0.25, 0.25, -1.5, 1.5, "rune", glow=15)
    eye = a.part("eye")                       # Leere-Auge ueber der Klinge
    eye.disc(0, 0, 3.2, -0.4, 0.4, "rune", step=0.8, ring_inner=2.4, glow=15)
    eye.disc(0, 0, 2.4, -0.25, 0.25, "void", step=0.8, glow=15)
    eye.box(-0.8, 0.8, -0.6, 0.6, -0.8, 0.8, "sculk", glow=15)
    a.parts = [sh, rr, wisp, orb, eye]
    return a


# ------------------------------------------------------------------ Poseidons Dreizack: Meeresschrein
def trident():
    a = Altar("poseidons_trident", {
        "prismarine": lambda: t_stone(["#3f8f84", "#4aa38f", "#5bb59f", "#6cc4a9", "#2f7f73"], 91),
        "pbricks": lambda: t_bricks(["#5fb7a3", "#6cc4ae", "#78d0b9"], "#3f8f84", 92, bw=16, bh=8),
        "dark": lambda: t_bricks(["#1d4a44", "#235a52", "#2a6960"], "#123330", 93, bw=8, bh=8),
        "sand": lambda: t_stone(["#d8c48f", "#e3d19f", "#ecdcab", "#cdb57d"], 94, 12, 0.6),
        "gold": lambda: t_metal(["#8a6a1f", "#b08a2c", "#d4ad45", "#f0d27a"], 95),
        "coral": lambda: t_stone(["#e0577a", "#f06b8a", "#ff8aa3", "#c43b5f"], 96, 8, 0.4),
    }, {
        "water": lambda ph: a_water(ph, 101),
        "lantern": lambda ph: a_glow("#7fd6c8", "#e6fffb", ph, 102, "runes"),
        "rune": lambda ph: a_glow("#00695c", "#64ffda", ph, 103),
    })
    a.disc(0, 0, 23, 0, 2, "sand")
    a.disc(0, 0, 21, 2, 4, "pbricks")
    ring(a, 17, 14, 4, 9, "dark")
    ring(a, 17.6, 16.8, 8.5, 9.5, "gold")
    a.disc(0, 0, 14, 4, 7.5, "water", glow=4)
    a.box(-3, 3, 4, 11, -3, 3, "pbricks")
    a.box(-4, 4, 11, 12.5, -4, 4, "gold")
    ring(a, 6, 4.6, 7.5, 7.8, "rune", glow=12)
    for su in (-1, 1):
        for sw in (-1, 1):
            cu, cw = su * 16, sw * 16
            a.box(cu - 3, cu + 3, 4, 6, cw - 3, cw + 3, "dark")
            a.box(cu - 2.2, cu + 2.2, 6, 30, cw - 2.2, cw + 2.2, "prismarine")
            for hh in (12, 22):
                a.box(cu - 2.7, cu + 2.7, hh, hh + 1.2, cw - 2.7, cw + 2.7, "gold")
            a.box(cu - 3, cu + 3, 30, 31.5, cw - 3, cw + 3, "dark")
            a.box(cu - 2.5, cu + 2.5, 31.5, 36.5, cw - 2.5, cw + 2.5, "lantern", glow=15)
            a.box(cu - 3, cu + 3, 36.5, 37.5, cw - 3, cw + 3, "dark")
    # Korallen
    for cu, cw, hh in ((-10, 8, 5), (9, -9, 4), (11, 9, 5), (-8, -11, 4)):
        a.box(cu - 0.6, cu + 0.6, 7, 7 + hh, cw - 0.6, cw + 0.6, "coral")
        a.box(cu - 2, cu + 0.6, 7 + hh * 0.6, 8 + hh * 0.6, cw - 0.6, cw + 0.6, "coral")
        a.box(cu - 0.6, cu + 2, 7 + hh * 0.3, 8 + hh * 0.3, cw - 0.6, cw + 0.6, "coral")
    ring_ = a.part("ring")
    ring_.disc(0, 0, 9, -0.6, 0.6, "water", step=1.5, ring_inner=7.6, glow=6)
    ring_.disc(0, 0, 9.4, -0.25, 0.25, "rune", step=1.5, ring_inner=8.9, glow=12)
    bub = a.part("bubble")
    bub.box(-0.9, 0.9, -0.9, 0.9, -0.9, 0.9, "lantern", glow=15)
    a.parts = [ring_, bub]
    return a


# ------------------------------------------------------------------ Bergspalter: gespaltener Berg
def bergspalter():
    a = Altar("bergspalter", {
        "stone": lambda: t_rock(["#5a5758", "#686566", "#777475", "#858283", "#939091", "#a19e9f"], 111, crack_col="#3b3233"),
        "cobble": lambda: t_bricks2(["#4f4c4d", "#5e5b5c", "#6d6a6b", "#7c797a", "#8b8889"], "#2c2a2b", 112, bw=14, bh=10, chips=0.08,
                                    moss="#56663a"),
        "granite": lambda: t_rock(["#7a4c3c", "#8c5a48", "#9d6a56", "#ad7a66", "#bd8a74"], 113, crack_col="#4f2c22", speck="#e3b49a"),
        "deepslate": lambda: t_bricks2(["#33302f", "#3e3a3b", "#4a4647", "#55514f"], "#1c1a1a", 114, bw=8, bh=8),
    }, {
        "magma": lambda ph: a_glow("#5a1a08", "#ff8c1a", ph, 122, "veins"),
    }, extra={"lava": dict(fn=x_lava(64, 32, 121, flow=(0, 2), crust=0.1,
                                     cols=["#7a1a04", "#b0300a", "#d9480c", "#f06a12", "#ff8c1a", "#ffab2e", "#ffc94a", "#ffe27a", "#fff3b0"]),
                            size=64, frames=32, frametime=2, interpolate=True)}, **HQ)
    a.disc(0, 0, 23, 0, 3, "cobble")
    for u1, u2, w1, w2 in ((-19, -12, 8, 15), (12, 20, -14, -6), (-5, 3, 15, 20)):
        a.box(u1, u2, 3, 3.3, w1, w2, "magma", glow=9)
    # zwei Felshaelften, nach aussen geneigt
    for su in (-1, 1):
        layers = [(1.2, 17, 3, 9, -11, 10), (1.5, 15, 9, 15, -10, 8), (2.2, 13, 15, 21, -8, 7), (3.0, 10, 21, 26, -6, 5), (4.0, 7, 26, 29, -4, 3)]
        for i, (gap, ext, h1, h2, w1, w2) in enumerate(layers):
            a.box(su * gap, su * (gap + ext - 1), h1, h2, w1, w2, "stone" if i % 2 == 0 else "granite")
        a.box(su * 13, su * 19, 3, 7, -6, 6, "deepslate")
    # Lava fuellt den Spalt, Lage fuer Lage hinter der Felskante (steht nirgends vor)
    for (gap, ext, h1, h2, w1, w2), top in zip(layers[:4], (9, 15, 21, 24)):
        a.box(-gap - 0.05, gap + 0.05, h1, top, w1 + 0.6, w2 - 0.7, "lava", glow=15)
    a.box(-2.2, 2.2, 3, 3.6, 6, 11.5, "lava", glow=15)          # kleiner Lavasee vor dem Spalt
    a.box(-2.8, 2.8, 3, 3.3, 5.4, 12.1, "deepslate")
    # Geroell
    for cu, cw, r in ((-15, 14, 2.2), (17, 12, 1.6), (-19, -10, 1.8), (6, -17, 2.0), (-8, 18, 1.4)):
        a.box(cu - r, cu + r, 3, 3 + 1.6 * r, cw - r, cw + r, "stone")
    rock = a.part("rock")
    rock.box(-2, 2, -1.7, 1.7, -1.8, 1.8, "stone")
    rock.box(-1.4, 1.6, -2.2, 1.2, -1.2, 1.3, "granite")
    rock.box(-2.05, 2.05, -0.3, 0.3, -1.85, 1.85, "magma", glow=12)
    # Lavatropfen: rutschen vor der Lava im Spalt nach unten (vom Plugin bewegt, laeuft auch ohne Textur-Animation)
    drip = a.part("drip")
    drip.box(-0.8, 0.8, -1.6, 1.6, -0.35, 0.35, "lava", glow=15)
    drip.box(-0.5, 0.5, -2.4, -1.6, -0.3, 0.3, "lava", glow=15)
    a.parts = [rock, drip]
    return a


# ------------------------------------------------------------------ Chronos-Zepter: Zeitheiligtum
# Sanduhr: Abschnitte (Hoehe von, bis) im unteren und oberen Glaskolben, Sand fuellt von unten
HG_LOW = [(6.0, 9.0, 2.4), (9.0, 11.0, 2.0), (11.0, 12.3, 1.2)]
HG_UP = [(13.7, 15.0, 1.2), (15.0, 17.0, 2.0), (17.0, 20.0, 2.4)]
HG_SAND = np.array([0.0])


def _hg_tile(seg, segs, rising, k):
    """32x32: unten Sand bis zum Fuellstand dieses Abschnitts, darueber Glas."""
    h0, h1 = segs[0][0], segs[-1][1]
    frac = k / 11 if rising else 1 - k / 11
    level = h0 + (h1 - h0) * frac * 0.85
    a0, a1, _ = seg
    f = min(1.0, max(0.0, (level - a0) / (a1 - a0)))
    t = np.zeros((A, A, 3)) + hx("#cfe8ef")
    yy, xx = np.mgrid[0:A, 0:A]
    t[(xx % 11) < 2] = hx("#eaf7fb")                    # Glanz auf dem Glas
    t[(xx == 0) | (xx == A - 1)] = hx("#b08a2c")         # Goldrand
    rows = int(round(f * A))
    if rows:
        sand = np.zeros((rows, A, 3)) + hx("#e6c77f")
        g = np.random.default_rng(int(a0 * 10) + k).random((rows, A))
        sand[g > 0.7] = hx("#f0d898")
        sand[g < 0.15] = hx("#c9a253")
        t[A - rows:] = sand
        t[A - rows] = hx("#f6e2a8")                     # Oberflaeche
    return t


def _stream(ph, seed=144):
    """Fallender Sand im Hals."""
    t = np.zeros((A, A, 3)) + hx("#cfe8ef")
    off = int(ph / (2 * math.pi) * A)
    yy, xx = np.mgrid[0:A, 0:A]
    t[((yy - off) % 4 < 2) & (np.abs(xx - 15.5) < 9)] = hx("#e6c77f")
    t[((yy - off + 2) % 4 < 1) & (np.abs(xx - 15.5) < 5)] = hx("#f6e2a8")
    return t


def x_clock(size=64, frames=60, hands=True):
    """Zifferblatt, der Zeiger springt jede Sekunde einen Schritt weiter (tickt), kein Ueberblenden."""
    c = (size - 1) / 2
    yy, xx = np.mgrid[0:size, 0:size].astype(float)
    d = np.hypot(xx - c, yy - c)
    face = np.zeros((size, size, 3)) + hx("#f3e3b0")
    face[(np.random.default_rng(7).random((size, size)) > 0.85) & (d < c - 5)] = hx("#ead6a0")
    face[d > c - 2] = hx("#b8860b")
    face[(d > c - 5) & (d <= c - 2)] = hx("#7e57c2")
    for i in range(60):
        ang = i / 60 * 2 * math.pi
        for r in ((c - 8, c - 6.5) if i % 5 == 0 else (c - 6.6,)):
            face[int(round(c - r * math.cos(ang))), int(round(c + r * math.sin(ang)))] = hx("#3e2723" if i % 5 == 0 else "#b59a6a")
        if i % 15 == 0:
            for dy in (-1, 0, 1):
                for dx in (-1, 0, 1):
                    face[int(round(c - (c - 8) * math.cos(ang))) + dy, int(round(c + (c - 8) * math.sin(ang))) + dx] = hx("#4a148c")

    def hand(img, ang, length, col, w):
        for r in np.linspace(-2, length, int(length * 3)):
            y, x = c - r * math.cos(ang), c + r * math.sin(ang)
            for o in np.linspace(-w / 2, w / 2, max(1, int(w * 2))):
                img[int(round(y + o * math.sin(ang))), int(round(x + o * math.cos(ang)))] = col

    def fn(k):
        img = face.copy()
        if not hands:            # Zeiger sind eigene, vom Plugin gedrehte Teile (laeuft auch ohne Textur-Animation)
            img[int(c) - 1:int(c) + 2, int(c) - 1:int(c) + 2] = hx("#ffd54f")
            return img
        hand(img, 2 * math.pi * (8 / 12 + k / 60 / 12), c * 0.42, hx("#3e2723"), 2.2)      # Stundenzeiger (fast fest)
        hand(img, 2 * math.pi * (k / 60), c * 0.72, hx("#4a148c"), 1.2)                   # tickender Zeiger
        img[int(c) - 1:int(c) + 2, int(c) - 1:int(c) + 2] = hx("#ffd54f")
        return img
    return fn


def zepter():
    slow = {}
    for i, seg in enumerate(HG_LOW):
        slow[f"low{i}"] = (lambda sg: lambda k: _hg_tile(sg, HG_LOW, True, k))(seg)
    for i, seg in enumerate(HG_UP):
        slow[f"up{i}"] = (lambda sg: lambda k: _hg_tile(sg, HG_UP, False, k))(seg)
    a = Altar("chronos_zepter", {
        "marble": lambda: t_bricks2(["#ddd6cb", "#e4ddd3", "#e9e4dc", "#f1ede6", "#f7f4ef"], "#b5ab9c", 131, bw=16, bh=16),
        "purpur": lambda: t_bricks2(["#7f5297", "#8e5fa8", "#9b6bb5", "#a877c2"], "#5c3572", 132, bw=8, bh=8),
        "gold": lambda: t_metal(["#8a6a1f", "#b08a2c", "#d4ad45", "#f0d27a"], 133),
        "glass": lambda: t_plain("#cfe8ef", 134, 0.05),
        "hand": lambda: t_plain("#4a148c", 135, 0.06),
        "handdark": lambda: t_plain("#3e2723", 136, 0.06),
        "brass": lambda: t_plain("#ffd54f", 137, 0.05),
    }, {
        "clock": lambda ph: a_clock(ph, 141),
        "sand": lambda ph: a_sand(ph, 142),
        "rune": lambda ph: a_glow("#6a1b9a", "#ffd54f", ph, 143),
        "stream": lambda ph: _stream(ph),
    }, slow_tiles=slow, slow_frametime=15,
        extra={"clock": dict(fn=x_clock(64, 1, hands=False), size=64, frames=1, frametime=20, interpolate=False),
               "rune": dict(fn=lambda k: glow_tile(64, "#6a1b9a", "#ffd54f", 2 * math.pi * k / 12, 143), size=64, frames=12,
                            frametime=3, interpolate=True)})
    a.disc(0, 0, 23, 0, 2, "marble")
    a.disc(0, 0, 19, 2, 4, "purpur")
    a.disc(0, 0, 15.4, 4, 4.5, "gold", step=0.5)                # Unterlage: keine Luecken zwischen Uhr und Ring
    ring(a, 15, 13, 4.5, 5, "gold")
    # rundes Zifferblatt (vorher eckig - die Ecken standen ueber den Ring hinaus, dazwischen waren Luecken)
    R = 13.4
    n0 = len(a.elements)
    a.disc(0, 0, R, 4.5, 4.6, "clock", glow=6, step=0.5)
    for el in a.elements[n0:]:
        u1, u2 = el["from"][0] - 8, el["to"][0] - 8
        w1, w2 = el["from"][2] - 8, el["to"][2] - 8
        if "up" in el["faces"]:
            el["faces"]["up"]["uv"] = [round((u1 + R) / (2 * R) * 16, 4), round((w1 + R) / (2 * R) * 16, 4),
                                       round((u2 + R) / (2 * R) * 16, 4), round((w2 + R) / (2 * R) * 16, 4)]
    ring(a, 18, 17, 4, 4.4, "rune", glow=12)
    # Sanduhr-Saeulen: Sand rinnt von oben nach unten (eigene langsame Animation)
    for ang in (45, 135, 225, 315):
        cu, cw = 17 * math.cos(math.radians(ang)), 17 * math.sin(math.radians(ang))
        a.box(cu - 3, cu + 3, 4, 6, cw - 3, cw + 3, "gold")
        for i, (h1, h2, r) in enumerate(HG_LOW):
            a.box(cu - r, cu + r, h1, h2, cw - r, cw + r, f"low{i}", glow=3, full="sides", face_tex={"up": "glass", "down": "glass"})
        a.box(cu - 0.5, cu + 0.5, 12.3, 13.7, cw - 0.5, cw + 0.5, "stream", glow=5, full="sides")
        for i, (h1, h2, r) in enumerate(HG_UP):
            a.box(cu - r, cu + r, h1, h2, cw - r, cw + r, f"up{i}", glow=3, full="sides", face_tex={"up": "glass", "down": "glass"})
        a.box(cu - 3, cu + 3, 20, 22, cw - 3, cw + 3, "gold")
        for su in (-1, 1):
            a.box(cu + su * 2.75 - 0.35, cu + su * 2.75 + 0.35, 6, 20, cw + su * 0 - 0.35, cw + 0.35, "gold")
            a.box(cu - 0.35, cu + 0.35, 6, 20, cw + su * 2.75 - 0.35, cw + su * 2.75 + 0.35, "gold")
    # schwebende Zahnraeder (bewegliche Teile)
    g = a.part("gear")
    g.disc(0, 0, 5, -0.5, 0.5, "gold", step=1.25, ring_inner=2.2)
    for k in range(10):
        ang = k / 10 * 2 * math.pi
        tu, tw = 5.6 * math.cos(ang), 5.6 * math.sin(ang)
        g.box(tu - 0.75, tu + 0.75, -0.5, 0.5, tw - 0.75, tw + 0.75, "gold")
    g.box(-0.8, 0.8, -0.7, 0.7, -0.8, 0.8, "rune", glow=12)
    for k in range(3):
        ang = k / 3 * 2 * math.pi
        g.box(-0.4 + 1.5 * math.cos(ang), 0.4 + 1.5 * math.cos(ang), -0.45, 0.45, -0.4 + 1.5 * math.sin(ang), 0.4 + 1.5 * math.sin(ang), "gold")
    # Uhrzeiger als bewegliche Teile (das Plugin dreht sie in Schritten = Ticken). Drehpunkt = Mitte.
    hs = a.part("hand_s")
    hs.box(-0.45, 0.45, -0.15, 0.15, -10.0, 1.5, "hand")
    hs.box(-0.8, 0.8, -0.2, 0.2, -0.8, 0.8, "brass")
    hm = a.part("hand_m")
    hm.box(-0.7, 0.7, -0.1, 0.1, -6.0, 1.0, "handdark")
    a.parts = [g, hs, hm]
    return a


# ------------------------------------------------------------------ Frost-Sense: gefrorene Spitze
def frost():
    a = Altar("frost_scythe", {
        "snow": lambda: t_snow2(151),
        "packed": lambda: t_ice2(["#6f9ad6", "#7ea6df", "#8fb4e8", "#9dc0ef", "#abcbf4"], 152),
        "blue": lambda: t_ice2(["#4f84d0", "#5c90d9", "#6fa3e8", "#7fb1ef", "#8fbff4"], 153, cracks="#cfe9ff"),
        "icebricks": lambda: t_bricks2(["#9cc4ec", "#a9cdf0", "#b7d7f4", "#c5e1f8", "#d3e9fb"], "#6b98c9", 154, bw=16, bh=12),
        "stone": lambda: t_rock(["#434a56", "#4d5460", "#59616d", "#656e7a"], 155),
    }, {
        "glow": lambda ph: a_glow("#4fc3f7", "#e0f7ff", ph, 161, "veins"),
        "rune": lambda ph: a_glow("#0277bd", "#b3e5fc", ph, 162),
    }, **HQ)
    a.disc(0, 0, 23, 0, 2, "snow")
    a.disc(0, 0, 16, 2, 5, "icebricks")
    ring(a, 17, 16, 2, 5.3, "rune", glow=10)
    a.box(-7, 7, 5, 13, -7, 7, "packed")
    a.box(-8, 8, 13, 15, -8, 8, "blue")
    a.box(-8.5, 8.5, 5, 6.2, -8.5, 8.5, "blue")
    for su in (-1, 1):
        a.box(su * 7 - 0.15, su * 7 + 0.15, 6.5, 12.5, -3, 3, "glow", glow=12)
        a.box(-3, 3, 6.5, 12.5, su * 7 - 0.15, su * 7 + 0.15, "glow", glow=12)
    spikes = [(-17, -6, 26, 3.4, "blue", (0.1, 0.05)), (16, -8, 30, 3.8, "packed", (-0.08, 0.06)), (-9, -16, 22, 3.0, "packed", (0.04, 0.1)),
              (10, -17, 18, 2.6, "blue", (-0.03, 0.12)), (-19, 9, 16, 2.6, "packed", (0.1, -0.05)), (18, 10, 20, 2.8, "blue", (-0.1, -0.05)),
              (0, -20, 34, 3.6, "blue", (0.0, 0.08)), (-12, 15, 10, 2.0, "glow", (0.05, -0.08)), (13, 16, 12, 2.0, "glow", (-0.05, -0.08))]
    for cu, cw, hgt, r, tex, lean in spikes:
        a.spike(cu, cw, 2, hgt, r, tex, steps=6, r1=0.35, glow=12 if tex == "glow" else 0, lean=lean)
    sh = a.part("shard")
    sh.spike(0, 0, -3, 6.5, 1.2, "glow", steps=4, r1=0.3, glow=13)
    sh.spike(0, 0, -3, -2.5, 1.2, "blue", steps=2, r1=0.5)
    a.parts = [sh]
    return a


ALTARS = [katana, crossbow, hammer, shadow, trident, bergspalter, zepter, frost]


BEAM_COLORS = {"blutmond_katana": "#ff2a4a", "dragons_crossbow": "#ff7a1a", "donnerhammer": "#ffd54f", "shadow_blade": "#b388ff",
               "poseidons_trident": "#4fc3f7", "bergspalter": "#ff9a3c", "chronos_zepter": "#ffe08a", "frost_scythe": "#b3e5fc"}


def beam(alt):
    """Leuchtstrahl ueber dem Altar (1 Block hoch, das Plugin streckt ihn in die Hoehe)."""
    col = BEAM_COLORS[alt.name]
    alt.extra["beam_core"] = dict(fn=x_beam(col, True), size=16, frames=16, frametime=2, interpolate=True)
    alt.extra["beam_glow"] = dict(fn=x_beam(col, False), size=16, frames=16, frametime=2, interpolate=True)
    b = alt.part("beam")
    b.box(-1.5, 1.5, -8, 8, -1.5, 1.5, "beam_core", glow=15, faces=("north", "south", "east", "west"))
    b.box(-3, 3, -8, 8, -3, 3, "beam_glow", glow=15, faces=("north", "south", "east", "west"))
    return b


def main(root=ROOT):
    for fn in ALTARS:
        alt = fn()
        alt.parts = list(getattr(alt, "parts", [])) + [beam(alt)]
        n = alt.write(root)
        parts = list(getattr(alt, "parts", []))
        for prt in parts:
            prt.write(root)
        print(f"altar_{alt.name}: {n} Elemente, Teile: {', '.join(p.mid for p in parts)}")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else ROOT)
