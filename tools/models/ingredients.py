#!/usr/bin/env python3
"""Zwischen-Items fuer die Altar-Rezepte als 3D-Modelle im Stil der Waffen (animierte, leuchtende Texturen).
Aufruf:  python3 tools/models/ingredients.py [ziel-assets/smp]   (braucht numpy + Pillow)

Koordinaten: Mitte = 0, ein Item ist 16 Einheiten gross (-8..8). Alle sechs teilen sich einen Textur-Atlas.
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from altarlib import Altar, a_glow, a_lava, a_pulse, a_sand, a_spark, a_water, hx, t_metal, t_plain, t_stone

ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "resourcepack", "assets", "smp"))

STATIC = {
    "netherite": lambda: t_metal(["#2a2427", "#342d31", "#3f373b", "#4b4247"], 201),
    "netherite_hi": lambda: t_metal(["#4b4247", "#5a5056", "#6a5e63", "#7a6d73"], 202),
    "gold": lambda: t_metal(["#8a6a1f", "#b08a2c", "#d4ad45", "#f0d27a"], 203),
    "obsidian": lambda: t_stone(["#0f0a1a", "#160f26", "#1f1533", "#2b1d45"], 204),
    "bone": lambda: t_stone(["#cfc6b0", "#ddd5c0", "#e9e2cf", "#b9ae94"], 205, 8, 0.3),
    "crust": lambda: t_stone(["#1d1a1f", "#25212a", "#2e2933", "#3a343f"], 206),
    "glass": lambda: t_plain("#d8eef5", 207, 0.04),
    "ice": lambda: t_stone(["#8fbff4", "#a3cdf7", "#b9dcfa", "#d4ebfd"], 208, 6, 0.25),
    "silver": lambda: t_metal(["#8f98a3", "#aab2bc", "#c6ccd4", "#e2e6eb"], 209),
    "copper": lambda: t_metal(["#4f9c8a", "#5aae9b", "#6bbfa9", "#3f8676"], 210),
    "copper_new": lambda: t_metal(["#a8552f", "#c2653a", "#d77b4a", "#e8955f"], 211),
    "prismarine": lambda: t_stone(["#2f7f73", "#3f8f84", "#4aa38f", "#5bb59f", "#6cc4a9"], 212),
    "shell": lambda: t_stone(["#e9dcc6", "#f2e8d6", "#d9c7a8", "#c9b08a"], 213, 6, 0.3),
}
ANIM = {
    "blood": lambda ph: a_glow("#5a040c", "#ff2a4a", ph, 211, "veins"),
    "blood_crystal": lambda ph: a_glow("#8a0a1f", "#ff6b80", ph, 212, "full"),
    "void": lambda ph: a_pulse(["#0a0014", "#1a0033", "#2e0a5c", "#6a1bb5", "#b388ff"], ph, 213),
    "rune_purple": lambda ph: a_glow("#4a148c", "#d58bff", ph, 214, "full"),
    "lava": lambda ph: a_lava(ph, 215),
    "magma": lambda ph: a_glow("#5a1a08", "#ff8c1a", ph, 216, "veins"),
    "sand": lambda ph: a_sand(ph, 217),
    "gem_purple": lambda ph: a_glow("#6a1b9a", "#ffd54f", ph, 218, "full"),
    "star": lambda ph: a_glow("#4fc3f7", "#ffffff", ph, 219, "full"),
    "frost": lambda ph: a_glow("#0277bd", "#b3e5fc", ph, 220, "veins"),
    "storm": lambda ph: a_spark(ph, 221),
    "storm_glow": lambda ph: a_glow("#1a2a6c", "#9fd9fb", ph, 222, "full"),
    "water": lambda ph: a_water(ph, 223),
    "sea": lambda ph: a_glow("#00695c", "#b9fff3", ph, 224, "full"),
}

DISPLAY = {
    "gui": {"rotation": [25, -35, 0], "translation": [0, 0, 0], "scale": [0.95, 0.95, 0.95]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.45, 0.45, 0.45]},
    "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
    "head": {"rotation": [0, 0, 0], "translation": [0, 6, 0], "scale": [0.8, 0.8, 0.8]},
    "thirdperson_righthand": {"rotation": [70, 30, 0], "translation": [0, 2.5, 1], "scale": [0.45, 0.45, 0.45]},
    "thirdperson_lefthand": {"rotation": [70, -30, 0], "translation": [0, 2.5, 1], "scale": [0.45, 0.45, 0.45]},
    "firstperson_righthand": {"rotation": [5, -35, 0], "translation": [1.5, 3, 0], "scale": [0.55, 0.55, 0.55]},
    "firstperson_lefthand": {"rotation": [5, 35, 0], "translation": [1.5, 3, 0], "scale": [0.55, 0.55, 0.55]},
}


def ingot(m, body, top, rim=None):
    """Barren: breite Grundplatte, schmalere Oberseite (abgeschraegt)."""
    m.box(-6.5, 6.5, -3, -0.5, -3.5, 3.5, body)
    m.box(-5.5, 5.5, -0.5, 1.2, -2.6, 2.6, top)
    m.box(-6, 6, -0.6, -0.4, -3.1, 3.1, rim or body)


def blood_infused(base):
    m = base.part("blood_infused_netherite", origin=(8, 8, 8))
    m.mid = "blood_infused_netherite"
    ingot(m, "netherite", "netherite_hi")
    # leuchtende Blutadern auf Oberseite und Seiten
    for u1, u2, w1, w2 in ((-4.5, -1, -0.4, 0.4), (-1, 0.4, -1.8, -0.4), (0.4, 4.5, 0.6, 1.4), (-2.5, 2.5, 1.6, 2.3)):
        m.box(u1, u2, 1.2, 1.35, w1, w2, "blood", glow=12)
    m.box(-6.6, -6.4, -2.5, -1, -2.5, 2, "blood", glow=12)
    m.box(-5, 3, -2.6, -1.4, 3.5, 3.65, "blood", glow=12)
    # Blutkristall oben
    m.spike(1.8, -0.6, 1.2, 5.5, 1.3, "blood_crystal", steps=4, r1=0.3, glow=15, lean=(0.08, 0.0))
    m.spike(-0.4, 0.8, 1.2, 3.5, 0.9, "blood_crystal", steps=3, r1=0.25, glow=15, lean=(-0.1, 0.05))
    m.spike(3.4, 1.0, 1.2, 2.6, 0.7, "blood_crystal", steps=3, r1=0.2, glow=15, lean=(0.1, 0.05))
    # goldene Mondsichel vorne
    for hh, u1, u2 in ((-2.6, -4.6, -3.6), (-2.2, -5.0, -4.2), (-1.6, -5.1, -4.4), (-1.0, -4.9, -4.2), (-0.7, -4.5, -3.6)):
        m.box(u1, u2, hh, hh + 0.45, 3.5, 3.75, "gold")
    # Tropfen
    for u, d in ((-2, 1.2), (2.5, 0.8), (5, 1.6)):
        m.box(u - 0.3, u + 0.3, -3 - d, -3, 3.0, 3.5, "blood_crystal", glow=12)
    return m


def shadow_essence(base):
    m = base.part("shadow_essence", origin=(8, 8, 8))
    m.mid = "shadow_essence"
    m.box(-3.6, 3.6, -7.5, -6, -3.6, 3.6, "obsidian")
    m.box(-2.8, 2.8, -6, 3, -2.8, 2.8, "void", glow=13)
    for su in (-1, 1):
        for sw in (-1, 1):
            m.box(su * 2.6 - 0.45, su * 2.6 + 0.45, -6, 3, sw * 2.6 - 0.45, sw * 2.6 + 0.45, "obsidian")
    m.box(-3.2, 3.2, 3, 4, -3.2, 3.2, "obsidian")
    m.box(-1.2, 1.2, 4, 5.5, -1.2, 1.2, "obsidian")
    m.box(-1.6, 1.6, 5.5, 6.3, -1.6, 1.6, "silver")
    m.spike(0, 0, 6.3, 2.2, 1.0, "rune_purple", steps=3, r1=0.25, glow=15)
    for u, h, w in ((4.6, 1.5, -1.5), (-4.8, -2, 1.2), (3.6, -4.5, 3.4)):
        m.box(u - 0.45, u + 0.45, h - 0.45, h + 0.45, w - 0.45, w + 0.45, "rune_purple", glow=14)
    return m


def molten_core(base):
    m = base.part("molten_core", origin=(8, 8, 8))
    m.mid = "molten_core"
    m.box(-2.7, 2.7, -2.7, 2.7, -2.7, 2.7, "lava", glow=15)
    m.box(-4.2, 4.2, -5.2, -4.0, -4.2, 4.2, "crust")
    m.box(-4.2, 4.2, 4.0, 5.2, -4.2, 4.2, "crust")
    m.box(-4.5, 4.5, -4.3, -3.9, -4.5, 4.5, "gold")
    m.box(-4.5, 4.5, 3.9, 4.3, -4.5, 4.5, "gold")
    # Drachenknochen-Kaefig
    for su in (-1, 1):
        for sw in (-1, 1):
            cu, cw = su * 3.6, sw * 3.6
            m.box(cu - 0.55, cu + 0.55, -4, 4, cw - 0.55, cw + 0.55, "bone")
            m.box(cu - 0.4 + su * 0.5, cu + 0.4 + su * 0.5, -1, 1, cw - 0.4 + sw * 0.5, cw + 0.4 + sw * 0.5, "bone")
            m.spike(cu, cw, 5.2, 2.2, 0.6, "bone", steps=3, r1=0.15, lean=(su * 0.25, sw * 0.25))
    m.box(-4.25, -4.15, -2.5, 2.5, -1.5, 1.5, "magma", glow=12)
    m.box(4.15, 4.25, -2.5, 2.5, -1.5, 1.5, "magma", glow=12)
    return m


def molten_netherite(base):
    m = base.part("molten_netherite", origin=(8, 8, 8))
    m.mid = "molten_netherite"
    m.box(-6.5, 6.5, -3, -0.5, -3.5, 3.5, "lava", glow=15)
    m.box(-5.5, 5.5, -0.5, 1.2, -2.6, 2.6, "lava", glow=15)
    # dunkle Kruste in Platten
    for u1, u2, w1, w2 in ((-5.4, -2.2, -2.5, 0.5), (0.5, 3.5, -1.2, 2.5), (3.8, 5.4, -2.5, -0.8)):
        m.box(u1, u2, 1.2, 1.7, w1, w2, "crust")
    m.box(-6.6, -2, -3.1, -1.0, 3.4, 3.6, "crust")
    m.box(2.5, 6.6, -2.4, -0.8, -3.6, -3.4, "crust")
    # Glut darueber und Tropfen
    for u, h, w in ((-1.5, 3.5, 0.2), (2.2, 4.6, -0.8), (4.6, 3.2, 1.2)):
        m.box(u - 0.35, u + 0.35, h - 0.35, h + 0.35, w - 0.35, w + 0.35, "magma", glow=15)
    for u, d in ((-3.5, 1.4), (1.5, 0.9), (4.5, 1.8)):
        m.box(u - 0.35, u + 0.35, -3 - d, -3, 2.8, 3.5, "lava", glow=15)
    return m


def essence_of_time(base):
    m = base.part("essence_of_time", origin=(8, 8, 8))
    m.mid = "essence_of_time"
    for hh in (-7.5, 6):
        m.box(-4.2, 4.2, hh, hh + 1.5, -4.2, 4.2, "gold")
    for su in (-1, 1):
        for sw in (-1, 1):
            m.box(su * 3.4 - 0.4, su * 3.4 + 0.4, -6, 6, sw * 3.4 - 0.4, sw * 3.4 + 0.4, "gold")
    m.box(-2.6, 2.6, -6, -2.5, -2.6, 2.6, "sand", glow=6)
    m.box(-1.8, 1.8, -2.5, -1, -1.8, 1.8, "glass")
    m.box(-0.5, 0.5, -1, 1, -0.5, 0.5, "sand", glow=10)
    m.box(-1.8, 1.8, 1, 2.5, -1.8, 1.8, "glass")
    m.box(-2.6, 2.6, 2.5, 6, -2.6, 2.6, "glass")
    m.box(-2.0, 2.0, 2.5, 3.6, -2.0, 2.0, "sand", glow=6)
    m.spike(0, 0, 7.5, 1.6, 0.9, "gem_purple", steps=2, r1=0.3, glow=15)
    # kleines Zahnrad an der Seite
    m.disc(5.2, 0, 1.8, -0.5, 0.5, "gold", step=0.6, ring_inner=0.7)
    return m


def northstar(base):
    m = base.part("northstar", origin=(8, 8, 8))
    m.mid = "northstar"
    m.box(-1.6, 1.6, -1.6, 1.6, -1.6, 1.6, "star", glow=15)
    for i in range(5):                           # lange Spitzen oben/unten/links/rechts
        r = 1.3 - i * 0.24
        a1, a2 = 1.6 + i * 1.3, 1.6 + (i + 1) * 1.3
        m.box(-r, r, a1, a2, -r * 0.7, r * 0.7, "star", glow=15)
        m.box(-r, r, -a2, -a1, -r * 0.7, r * 0.7, "star", glow=15)
        m.box(a1, a2, -r, r, -r * 0.7, r * 0.7, "star", glow=15)
        m.box(-a2, -a1, -r, r, -r * 0.7, r * 0.7, "star", glow=15)
    for su in (-1, 1):                           # kurze diagonale Spitzen
        for sh in (-1, 1):
            for k in range(3):
                d = 1.4 + k * 0.9
                r = 0.6 - k * 0.15
                m.box(su * d - r, su * d + r, sh * d - r, sh * d + r, -r, r, "ice")
    for u, h in ((3.5, 3.5), (-3.8, -3.2)):
        m.box(u - 0.3, u + 0.3, h - 0.3, h + 0.3, -0.3, 0.3, "frost", glow=13)
    return m


def storm_core(base):
    """Sturmkern (Donnerhammer): blitzende Kugel in einem Kupfer-Kaefig mit Blitzableiter-Spitzen."""
    m = base.part("storm_core", origin=(8, 8, 8))
    m.mid = "storm_core"
    m.box(-2.6, 2.6, -2.6, 2.6, -2.6, 2.6, "storm", glow=15)
    m.box(-1.6, 1.6, -3.1, 3.1, -1.6, 1.6, "storm_glow", glow=15)
    m.box(-3.1, 3.1, -1.6, 1.6, -1.6, 1.6, "storm_glow", glow=15)
    m.box(-1.6, 1.6, -1.6, 1.6, -3.1, 3.1, "storm_glow", glow=15)
    # Kaefig: Ringe und Streben aus Kupfer
    m.box(-4.2, 4.2, -5.0, -3.9, -4.2, 4.2, "copper")
    m.box(-3.4, 3.4, -5.6, -5.0, -3.4, 3.4, "copper_new")
    m.box(-4.2, 4.2, 3.9, 5.0, -4.2, 4.2, "copper")
    for su in (-1, 1):
        for sw in (-1, 1):
            m.box(su * 3.6 - 0.45, su * 3.6 + 0.45, -3.9, 3.9, sw * 3.6 - 0.45, sw * 3.6 + 0.45, "copper")
            m.box(su * 3.6 - 0.6, su * 3.6 + 0.6, -0.4, 0.4, sw * 3.6 - 0.6, sw * 3.6 + 0.6, "copper_new")
    # Blitzableiter oben
    m.box(-0.45, 0.45, 5.0, 7.0, -0.45, 0.45, "copper_new")
    m.spike(0, 0, 7.0, 1.4, 0.6, "storm_glow", steps=2, r1=0.2, glow=15)
    for su in (-1, 1):
        m.box(su * 2.4 - 0.3, su * 2.4 + 0.3, 5.0, 6.2, -0.3, 0.3, "copper_new")
    return m


def tidal_heart(base):
    """Gezeitenherz (Poseidons Dreizack): leuchtendes Meeresherz in einer Prismarin-Muschel mit Wasserring."""
    m = base.part("tidal_heart", origin=(8, 8, 8))
    m.mid = "tidal_heart"
    m.box(-2.4, 2.4, -2.4, 2.4, -2.4, 2.4, "sea", glow=15)
    m.box(-1.5, 1.5, -2.9, 2.9, -1.5, 1.5, "sea", glow=15)
    m.box(-2.9, 2.9, -1.5, 1.5, -1.5, 1.5, "sea", glow=15)
    m.box(-1.5, 1.5, -1.5, 1.5, -2.9, 2.9, "sea", glow=15)
    # Muschelschalen oben und unten (Prismarin, goldener Rand)
    for sh in (-1, 1):
        m.box(-4.2, 4.2, sh * 3.1 - 0.5, sh * 3.1 + 0.5, -3.6, 3.6, "prismarine")
        m.box(-3.2, 3.2, sh * 3.9 - 0.4, sh * 3.9 + 0.4, -2.6, 2.6, "prismarine")
        m.box(-4.4, 4.4, sh * 3.1 - 0.15, sh * 3.1 + 0.15, -3.8, 3.8, "gold")
        for k in (-2.4, 0, 2.4):                     # Rippen der Muschel
            m.box(k - 0.3, k + 0.3, sh * 3.7 - 0.5, sh * 3.7 + 0.5, -3.7, 3.7, "shell")
    # Wasserring um das Herz
    m.disc(0, 0, 5.6, -0.4, 0.4, "water", step=0.9, ring_inner=4.4, glow=6)
    for u, h, w in ((5.2, 1.8, 1.0), (-4.8, -1.5, -2.2), (1.4, 5.4, -1.6)):
        m.box(u - 0.35, u + 0.35, h - 0.35, h + 0.35, w - 0.35, w + 0.35, "sea", glow=14)
    return m


def main(root=ROOT):
    base = Altar("ingredients", STATIC, ANIM, mid="ingredients", origin=(8, 8, 8), dens=(2.0, 1.0))
    base.write(root)                             # nur fuer die Texturen
    for path in (os.path.join(root, "models", "item", "ingredients.json"), os.path.join(root, "items", "ingredients.json")):
        if os.path.exists(path):
            os.remove(path)
    for fn in (blood_infused, shadow_essence, molten_core, molten_netherite, essence_of_time, northstar, storm_core, tidal_heart):
        mdl = fn(base)
        mdl.write(root, display=DISPLAY)
        print(f"{mdl.mid}: {len(mdl.elements)} Elemente")
    for old in ("blood_infused_netherite", "shadow_essence", "molten_core", "molten_netherite", "essence_of_time", "northstar"):
        for ext in (".png", ".png.mcmeta"):
            p = os.path.join(root, "textures", "item", old + ext)
            if os.path.exists(p):
                os.remove(p)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else ROOT)
