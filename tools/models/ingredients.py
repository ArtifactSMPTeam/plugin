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
import math

from altarlib import Altar, a_glow, a_lava, a_pulse, a_sand, a_spark, a_stream, a_water, hx, t_metal, t_plain, t_stone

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
    "brass": lambda: t_metal(["#7a5a12", "#9c7618", "#c19a26", "#e2bd3f", "#f7dc6f"], 210, rivets="#fff3b0"),
    "iron_dark": lambda: t_metal(["#2b2d31", "#36393e", "#42464c", "#50555c"], 211, rivets="#c19a26"),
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
    "storm": lambda ph: a_spark(ph, 221, lo="#5a4300", hi="#f2c200", bolt="#fffbe0"),
    "storm_glow": lambda ph: a_glow("#7a5a00", "#fff59d", ph, 222, "full"),
    # Fliess-Kacheln (Spitze, Koerper, Schweif, Rest)
    "s_water": a_stream(["#e1f5fe", "#4fc3f7", "#1e88e5", "#1565c0"], 110),
    "s_bolt": a_stream(["#fffde7", "#ffeb3b", "#f9a825", "#7a5a00"], 0),
    "s_blood": a_stream(["#ff8a9b", "#e01e3c", "#9b0d22", "#5a040c"], 0),
    "s_void": a_stream(["#f3e5ff", "#b388ff", "#7c4dff", "#311b92"], 0),
    "s_ember": a_stream(["#fff3a0", "#ffc13b", "#ff7a1a", "#8a1a05"], 0),
    "s_gold": a_stream(["#fffbe0", "#ffd54f", "#d4ad45", "#8a6a1f"], 0),
    "s_frost": a_stream(["#ffffff", "#b3e5fc", "#4fc3f7", "#0277bd"], 0),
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
    # Blut tropft fortlaufend nach unten
    for u, w in ((-2, 3.1), (2.5, 3.1), (5, 2.6)):
        m.path([(u, -3.3 - k * 0.7, w) for k in range(6)], 0.3, "s_blood", glow=12)
    # Blutstrom kreist um den Kristall
    m.path(m.circle(2.6, 16, "uw", center=(1.6, 3.6, -0.4), tilt=0.25), 0.25, "s_blood", glow=13)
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
    # Schattenschleier windet sich spiralfoermig nach oben
    m.path([(4.2 * math.cos(t * 0.55), -6 + t * 0.55, 4.2 * math.sin(t * 0.55)) for t in range(24)], 0.35, "s_void", glow=14)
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
    # Glut kreist um den Kaefig
    m.path(m.circle(5.6, 26, "uw", tilt=0.2), 0.32, "s_ember", glow=15)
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
    # Lava tropft fortlaufend, Funken steigen auf
    for u in (-3.5, 1.5, 4.5):
        m.path([(u, -3.3 - k * 0.7, 3.0) for k in range(5)], 0.32, "s_ember", glow=15)
    for u, w in ((-1.5, 0.2), (2.2, -0.8)):
        m.path([(u, 1.8 + k * 0.8, w) for k in range(5)], 0.22, "s_ember", glow=15)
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
    # goldene Funken kreisen wie Zeiger
    m.path(m.circle(6.0, 24, "uw", tilt=0.15), 0.28, "s_gold", glow=15)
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
    # Frostfunken kreisen um den Stern
    m.path(m.circle(6.2, 26, "uw", tilt=0.5), 0.3, "s_frost", glow=15)
    m.path(m.circle(5.0, 22, "uw", tilt=-0.9), 0.26, "s_frost", glow=15, reverse=True)
    return m


def storm_core(base):
    """Sturmkern (Donnerhammer): gelb blitzende Kugel in einem Kaefig aus dunklem Eisen und Messing, Blitze kreisen."""
    m = base.part("storm_core", origin=(8, 8, 8))
    m.mid = "storm_core"
    m.box(-2.6, 2.6, -2.6, 2.6, -2.6, 2.6, "storm", glow=15)
    m.box(-1.6, 1.6, -3.1, 3.1, -1.6, 1.6, "storm_glow", glow=15)
    m.box(-3.1, 3.1, -1.6, 1.6, -1.6, 1.6, "storm_glow", glow=15)
    m.box(-1.6, 1.6, -1.6, 1.6, -3.1, 3.1, "storm_glow", glow=15)
    m.box(-4.2, 4.2, -5.0, -3.9, -4.2, 4.2, "iron_dark")
    m.box(-3.4, 3.4, -5.6, -5.0, -3.4, 3.4, "brass")
    m.box(-4.2, 4.2, 3.9, 5.0, -4.2, 4.2, "iron_dark")
    m.box(-4.4, 4.4, 4.0, 4.3, -4.4, 4.4, "brass")
    m.box(-4.4, 4.4, -4.3, -4.0, -4.4, 4.4, "brass")
    for su in (-1, 1):
        for sw in (-1, 1):
            m.box(su * 3.6 - 0.45, su * 3.6 + 0.45, -3.9, 3.9, sw * 3.6 - 0.45, sw * 3.6 + 0.45, "iron_dark")
            m.box(su * 3.6 - 0.6, su * 3.6 + 0.6, -0.4, 0.4, sw * 3.6 - 0.6, sw * 3.6 + 0.6, "brass")
    m.box(-0.45, 0.45, 5.0, 7.0, -0.45, 0.45, "brass")
    m.spike(0, 0, 7.0, 1.4, 0.6, "storm_glow", steps=2, r1=0.2, glow=15)
    for su in (-1, 1):
        m.box(su * 2.4 - 0.3, su * 2.4 + 0.3, 5.0, 6.2, -0.3, 0.3, "brass")
    # zwei kreisende Blitzbahnen (gekreuzt)
    m.path(m.circle(5.4, 24, "uh"), 0.32, "s_bolt", glow=15)
    m.path(m.circle(5.4, 24, "wh"), 0.32, "s_bolt", glow=15, reverse=True)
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
    # Wasser fliesst permanent um das Herz (zwei geneigte Stroeme wie beim Dreizack)
    m.path(m.circle(5.4, 28, "uw", tilt=0.35), 0.45, "s_water", glow=8)
    m.path(m.circle(4.8, 24, "uw", tilt=-0.6), 0.35, "s_water", glow=8, reverse=True)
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
