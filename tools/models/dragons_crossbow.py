#!/usr/bin/env python3
"""Drachen-Armbrust: erzeugt 3 Modelle (ungespannt / spannen / geladen), animierte Textur und Item-Definition
direkt in resourcepack/assets/smp/.  Aufruf:  python3 tools/models/dragons_crossbow.py   (braucht numpy + Pillow)

Aufbau (lokale Koordinaten): t = entlang des Schafts (0 = Kolben, 22 = Drachenmaul), u = seitlich (Flügel),
d = Höhe (oben liegt der Bolzen). Wie beim Vanilla-Sprite liegt die Armbrust diagonal (+45 Grad, Spitze oben links), damit die
Vanilla-Haltewerte der Armbrust passen.
"""
import json
import math
import os

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "resourcepack", "assets", "smp"))
NS, MID = "smp", "dragons_crossbow"
TS, TILE, N = 128, 32, 12          # Atlas 128x128, Kacheln 32x32, 12 Animationsbilder
rng = np.random.default_rng(23)


# ------------------------------------------------------------------ Texturen
def hx(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float)


def vnoise(cx, cy):
    g = (rng.random((cy + 1, cx + 1)) * 255).astype(np.uint8)
    return np.asarray(Image.fromarray(g).resize((TILE, TILE), Image.BICUBIC)).astype(float) / 255


def quant(n, pal):
    qs = np.quantile(n, np.linspace(0, 1, len(pal) + 1)[1:-1])
    idx = np.digitize(n, qs)
    out = np.zeros((TILE, TILE, 3))
    for i, c in enumerate(pal):
        out[idx == i] = hx(c)
    return out


def speck(a, color, count, seed):
    r = np.random.default_rng(seed)
    for _ in range(count):
        x, y = r.integers(0, TILE, 2)
        a[y, x] = hx(color)


def obsidian():
    a = quant(0.6 * vnoise(5, 5) + 0.4 * rng.random((TILE, TILE)), ["#120a1c", "#1a0f29", "#231436", "#2d1a45"])
    for y in range(TILE):                     # Schuppen
        for x in range(TILE):
            if y % 6 == 5 and (x + (y // 6) * 3) % 6 in (0, 1, 2, 3):
                a[y, x] = hx("#0b0612")
    speck(a, "#4a2d6e", 14, 1)
    return a


TILEPOS = {"obsidian": (0, 0), "obsidian_edge": (1, 0), "lava": (2, 0), "bone": (3, 0),
           "membrane": (0, 1), "gold": (1, 1), "string": (2, 1), "eye": (3, 1), "ember": (0, 2),
           "hot": (1, 2), "hot_edge": (2, 2)}
BASE = {
    "obsidian": obsidian(),
    "obsidian_edge": quant(0.6 * vnoise(5, 5) + 0.4 * rng.random((TILE, TILE)), ["#3a2357", "#4a2d6e", "#5b3885", "#6d469c"]),
    "lava": quant(0.7 * vnoise(3, 9) + 0.3 * rng.random((TILE, TILE)), ["#7a1405", "#b8260a", "#e8480f", "#ff7a1a", "#ffb13b", "#ffe07a"]),
    "bone": quant(0.6 * vnoise(3, 8) + 0.4 * rng.random((TILE, TILE)), ["#bcae8c", "#cdbf9f", "#dccfb0", "#e8dcc0", "#f3e9d2"]),
    "gold": quant(0.6 * vnoise(2, 8) + 0.4 * rng.random((TILE, TILE)), ["#8a6a1f", "#a98428", "#c9a03a", "#e2bf55", "#f6dd8a"]),
    "string": quant(rng.random((TILE, TILE)), ["#2b2a2a", "#3a3838", "#4a4646"]),
    "ember": quant(0.6 * vnoise(4, 4) + 0.4 * rng.random((TILE, TILE)), ["#3b0a0a", "#5a0f0f", "#7a1a10"]),
}
# Glühender Drachenkopf (geladen): Obsidian mit leuchtenden Lava-Rissen
def hot(base, seed):
    a = base.copy()
    n = vnoise(4, 4)
    crack = np.abs(n - 0.5) < 0.09
    a = a * 0.5 + hx("#a8320c") * 0.7
    a[crack] = hx("#ffd36a")
    a[np.abs(n - 0.5) < 0.03] = hx("#fff2b0")
    speck(a, "#ff9a2a", 30, seed)
    return np.clip(a, 0, 255)


BASE["hot"] = hot(BASE["obsidian"], 41)
BASE["hot_edge"] = hot(BASE["obsidian_edge"], 42)
# Flughaut: Verlauf von dunkelrot (innen) nach orange (aussen) mit Adern
mem = np.zeros((TILE, TILE, 3))
for y in range(TILE):
    f = y / (TILE - 1)
    mem[y, :] = hx("#5e0a18") * (1 - f) + hx("#ff6a1a") * f
mem *= (0.85 + 0.3 * vnoise(6, 6))[..., None]
for x in range(0, TILE, 8):
    mem[:, x] = mem[:, x] * 0.6
BASE["membrane"] = np.clip(mem, 0, 255)


def frame_tile(name, k):
    a = BASE[name].copy() if name in BASE else None
    ph = 2 * math.pi * k / N
    if name == "lava":                        # Lava fliesst
        a = np.roll(a, int(round(k * TILE / N)), axis=0) * (1 + 0.12 * math.sin(ph))
    elif name in ("hot", "hot_edge"):          # Kopf pulsiert
        a = a * (1 + 0.18 * math.sin(ph))
    elif name == "membrane":                  # Flughaut glueht leicht
        a = a * (1 + 0.15 * math.sin(ph))
    elif name == "ember":                     # Glut flackert
        speck(a, "#ff7a1a", 10, 100 + k)
    elif name == "eye":                       # Augen pulsieren
        a = np.zeros((TILE, TILE, 3))
        yy, xx = np.mgrid[0:TILE, 0:TILE]
        d = np.hypot(xx - 15.5, yy - 15.5) / 16
        glow = np.clip(1.15 - d + 0.15 * math.sin(ph), 0, 1)[..., None]
        a = hx("#ff6a00") * (1 - glow) + hx("#fff2a0") * glow
    return np.clip(a, 0, 255)


def atlas_frame(k):
    img = np.zeros((TS, TS, 4), np.uint8)
    for name, (cx, cy) in TILEPOS.items():
        img[cy * TILE:(cy + 1) * TILE, cx * TILE:(cx + 1) * TILE, :3] = frame_tile(name, k).astype(np.uint8)
        img[cy * TILE:(cy + 1) * TILE, cx * TILE:(cx + 1) * TILE, 3] = 255
    return img


# ------------------------------------------------------------------ Geometrie
def base_parts():
    E = []

    def box(u1, u2, t1, t2, d1, d2, mat, mirror=False):
        E.append((min(u1, u2), max(u1, u2), min(t1, t2), max(t1, t2), min(d1, d2), max(d1, d2), mat))
        if mirror:
            E.append((-max(u1, u2), -min(u1, u2), min(t1, t2), max(t1, t2), min(d1, d2), max(d1, d2), mat))

    # Kolben und Schaft (Kolben/Griff schlank gehalten)
    box(-1.4, 1.4, 2.5, 3.2, -1.3, 1.3, "gold")
    box(-1.25, 1.25, 3.2, 5.0, -1.15, 1.15, "obsidian_edge")
    box(-1.0, 1.0, 5.0, 16.5, -1.0, 1.0, "obsidian")
    box(-0.4, 0.4, 5.5, 16.0, 1.0, 1.12, "lava")                   # glühende Rinne oben
    box(1.0, 1.1, 6.0, 14.0, -0.3, 0.3, "lava", mirror=True)        # Lava-Adern an den Seiten
    for t in (8.0, 11.5):
        box(1.1, 1.3, t, t + 1.4, -0.7, 0.7, "obsidian_edge", mirror=True)
    for t0, h in ((3.5, 0.8), (4.2, 0.55)):                        # Rückenstacheln am Kolben
        box(-0.2, 0.2, t0, t0 + 0.5, 1.15, 1.15 + h, "bone")
    # Abzug und Griff (kleiner)
    box(-0.6, 0.6, 7.4, 9.2, -1.7, -1.0, "obsidian_edge")
    box(-0.2, 0.2, 7.9, 8.4, -2.4, -1.7, "gold")
    box(-0.65, 0.65, 5.4, 7.2, -2.9, -1.0, "obsidian")
    box(-0.72, 0.72, 5.9, 6.3, -2.5, -2.2, "gold")
    # Drachenkopf
    box(-1.3, 1.3, 16.5, 18.0, -1.2, 1.2, "obsidian_edge#head")
    box(-1.7, 1.7, 18.0, 20.2, -1.4, 1.4, "obsidian#head")
    box(-1.15, 1.15, 20.2, 22.4, -0.95, 0.85, "obsidian#head")
    box(-0.95, 0.95, 19.5, 22.0, -1.6, -0.95, "obsidian_edge#head")
    box(-0.75, 0.75, 21.0, 22.45, -0.95, -0.75, "lava#head")             # glühendes Maul
    box(0.45, 0.85, 22.4, 22.6, 0.2, 0.55, "ember#head", mirror=True)     # Nüstern
    box(1.7, 1.85, 19.2, 19.9, 0.3, 0.9, "eye#head", mirror=True)         # Augen seitlich
    box(0.95, 1.5, 19.3, 20.0, 1.4, 1.52, "eye#head", mirror=True)        # Augen oben
    for u0, t0, d0 in ((1.3, 17.2, 1.1), (1.7, 16.2, 1.4), (2.1, 15.2, 1.7)):   # Hörner
        box(u0, u0 + 0.45, t0, t0 + 1.2, d0, d0 + 0.6, "bone#head", mirror=True)
    wing(box)
    return E, box


def _seg_dist(p, a, b):
    ax, ay = a; bx, by = b; px, py = p
    dx, dy = bx - ax, by - ay
    f = max(0.0, min(1.0, ((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)))
    return math.hypot(px - ax - f * dx, py - ay - f * dy)


def _inside(pt, poly):
    x, y = pt
    c = False
    for (x1, y1), (x2, y2) in zip(poly, poly[1:] + poly[:1]):
        if (y1 > y) != (y2 > y) and x < x1 + (y - y1) * (x2 - x1) / (y2 - y1):
            c = not c
    return c


def wing(box):
    """Fledermaus-/Drachenflügel als Bogenarm (rechte Seite, gespiegelt): Armknochen bis zum Handgelenk,
    drei Fingerknochen fächern nach hinten, dazwischen Flughaut mit nach innen geschwungenem Rand.
    Wird auf einem 0.5er-Raster gezeichnet und zeilenweise zu Quadern zusammengefasst."""
    S = 0.5
    shoulder, wrist = (1.0, 15.2), (5.2, 17.6)
    tips = [(10.8, 13.6), (9.0, 9.6), (5.8, 7.4)]
    body = (1.0, 9.2)
    bones = [(shoulder, wrist)] + [(wrist, t) for t in tips]

    def scallop(a, b, depth):
        mx, my = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
        cx, cy = mx + (wrist[0] - mx) * depth, my + (wrist[1] - my) * depth
        return [((1 - f) ** 2 * a[0] + 2 * (1 - f) * f * cx + f * f * b[0],
                 (1 - f) ** 2 * a[1] + 2 * (1 - f) * f * cy + f * f * b[1]) for f in np.linspace(0, 1, 12)]

    poly = [shoulder, wrist, tips[0]]
    poly += scallop(tips[0], tips[1], 0.35)[1:]
    poly += scallop(tips[1], tips[2], 0.35)[1:]
    poly += scallop(tips[2], body, 0.25)[1:]
    reach = max(math.hypot(t[0] - wrist[0], t[1] - wrist[1]) for t in tips)

    def cell(u, t):
        c = (u + S / 2, t + S / 2)
        if any(_seg_dist(c, a, b) <= 0.33 for a, b in bones):
            return "bone"
        if _inside(c, poly):
            g = min(1.0, math.hypot(c[0] - wrist[0], c[1] - wrist[1]) / reach)
            return "membrane@%d" % round(g * 4)       # 5 Farbstufen: innen dunkelrot, aussen orange
        return None

    for k in range(int(6.5 / S), int(18.5 / S)):
        t = k * S
        run, start = None, None
        us = [1.0 + i * S for i in range(int(10.5 / S))]
        for u in us + [None]:
            m = cell(u, t) if u is not None else None
            if m != run:
                if run is not None:
                    th = 0.38 if run == "bone" else 0.14
                    box(start, u if u is not None else us[-1] + S, t, t + S, -th, th, run, mirror=True)
                run, start = m, u
    # Krallen an Flügelspitze und Handgelenk
    box(10.8, 11.6, 13.3, 13.9, -0.4, 0.4, "gold", mirror=True)
    box(11.5, 12.0, 13.0, 13.5, -0.3, 0.3, "bone", mirror=True)
    box(5.0, 5.6, 17.6, 18.8, -0.35, 0.35, "bone", mirror=True)
    box(5.1, 5.5, 18.8, 19.4, -0.25, 0.25, "gold", mirror=True)


def bolt_parts(box):
    box(-0.3, 0.3, 8.6, 21.0, 1.12, 1.48, "ember")                   # Bolzen
    box(-0.6, 0.6, 21.0, 22.7, 1.07, 1.57, "lava")                   # glühende Spitze
    box(0.3, 0.75, 8.6, 9.8, 1.17, 1.42, "membrane@2", mirror=True)  # Federn


HOT = {"obsidian": "hot", "obsidian_edge": "hot_edge"}


def build(variant):
    E, box = base_parts()
    out = []
    for e in E:                       # Kopfteile: geladen glühend, sonst normal
        mat = e[6]
        if mat.endswith("#head"):
            mat = mat[:-5]
            if variant == "loaded":
                mat = HOT.get(mat, mat) + "#glow"
        out.append(e[:6] + (mat,))
    E[:] = out
    if variant == "loaded":
        bolt_parts(box)
    return E


# ------------------------------------------------------------------ Modell-JSON
FACES = ("north", "south", "east", "west", "up", "down")
uvrng = np.random.default_rng(5)


def face_uv(face, e):
    u1, u2, t1, t2, d1, d2, mat = e
    mat = mat.split("#")[0]
    wx, wy, wz = u2 - u1, t2 - t1, d2 - d1
    w, h = {"north": (wx, wy), "south": (wx, wy), "east": (wz, wy), "west": (wz, wy), "up": (wx, wz), "down": (wx, wz)}[face]
    cw, ch = max(1, min(TILE, round(w * 2))), max(1, min(TILE, round(h * 2)))
    ox, oy = int(uvrng.integers(0, TILE - cw + 1)), int(uvrng.integers(0, TILE - ch + 1))
    if "@" in mat:                         # Flughaut: Farbstufe 0..4 waehlt die Hoehe im Verlauf
        mat, g = mat.split("@")
        oy = round(int(g) / 4 * (TILE - ch))
    px, py = TILEPOS[mat]
    x0, y0 = px * TILE + ox, py * TILE + oy
    return [round(v * 16 / TS, 4) for v in (x0, y0, x0 + cw, y0 + ch)]


def r(v):
    return round(v + 0.0, 4)


def model(variant):
    E = build(variant)
    els = []
    for i, e in enumerate(E):
        u1, u2, t1, t2, d1, d2, mat = e
        glow = mat.endswith("#glow")
        el = {
            "name": f"{mat.split('#')[0].split('@')[0]}_{i}",
            "from": [r(8 + u1), r(8 + t1 - 11), r(8 + d1)],
            "to": [r(8 + u2), r(8 + t2 - 11), r(8 + d2)],
            "rotation": {"angle": 45, "axis": "z", "origin": [8, 8, 8]},   # Spitze nach oben links wie das Vanilla-Armbrust-Bild
            "faces": {f: {"uv": face_uv(f, e), "texture": "#0"} for f in FACES},
        }
        if glow:
            el["light_emission"] = 15      # leuchtet auch im Dunkeln
        els.append(el)
    for el in els:
        assert all(-16 <= v <= 32 for v in el["from"] + el["to"]), el
    # GUI: zusaetzlich -90 Grad gedreht (Spitze oben rechts); Umrisse in 16x16 einpassen
    c, s = math.cos(math.radians(-45)), math.sin(math.radians(-45))
    xs, ys = [], []
    for el in els:
        for x in (el["from"][0], el["to"][0]):
            for y in (el["from"][1], el["to"][1]):
                xs.append(8 + c * (x - 8) - s * (y - 8))
                ys.append(8 + s * (x - 8) + c * (y - 8))
    sc = round(15.0 / max(max(xs) - min(xs), max(ys) - min(ys)), 3)
    cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
    display = {   # Vanilla-Armbrust-Haltung
        "thirdperson_righthand": {"rotation": [-90, 0, -60], "translation": [2, 0.1, -3], "scale": [0.9, 0.9, 0.9]},
        "thirdperson_lefthand": {"rotation": [-90, 0, 30], "translation": [2, 0.1, -3], "scale": [0.9, 0.9, 0.9]},
        "firstperson_righthand": {"rotation": [-90, 0, -55], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
        "firstperson_lefthand": {"rotation": [-90, 0, 35], "translation": [1.13, 3.2, 1.13], "scale": [0.68, 0.68, 0.68]},
        "gui": {"rotation": [0, 0, -90], "translation": [r(-sc * (cx - 8)), r(-sc * (cy - 8)), 0], "scale": [sc, sc, sc]},
        "ground": {"rotation": [-90, 0, -90], "translation": [0, 0, 0], "scale": [0.5, 0.5, 0.5]},   # liegt flach auf dem Boden
        "fixed": {"rotation": [0, 180, -90], "translation": [r(sc * (cx - 8)), r(-sc * (cy - 8)), 0], "scale": [sc, sc, sc]},
        "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1, 1, 1]},
    }
    return {"texture_size": [TS, TS], "textures": {"0": f"{NS}:item/{MID}", "particle": f"{NS}:item/{MID}"},
            "elements": els, "display": display, "gui_light": "front"}


def main():
    os.makedirs(os.path.join(ROOT, "models", "item"), exist_ok=True)
    os.makedirs(os.path.join(ROOT, "textures", "item"), exist_ok=True)
    os.makedirs(os.path.join(ROOT, "items"), exist_ok=True)
    names = {"standby": MID, "pulling": MID + "_pulling", "loaded": MID + "_loaded"}
    for variant, name in names.items():
        with open(os.path.join(ROOT, "models", "item", name + ".json"), "w") as f:
            json.dump(model(variant), f, indent=1)
    strip = np.concatenate([atlas_frame(k) for k in range(N)], axis=0)
    Image.fromarray(strip, "RGBA").save(os.path.join(ROOT, "textures", "item", MID + ".png"))
    with open(os.path.join(ROOT, "textures", "item", MID + ".png.mcmeta"), "w") as f:
        json.dump({"animation": {"interpolate": True, "width": TS, "height": TS, "frametime": 3}}, f, indent=1)
    # Item-Definition: geladen / spannen / ungespannt
    m = lambda n: {"type": "minecraft:model", "model": f"{NS}:item/{n}"}
    item = {"model": {
        "type": "minecraft:condition", "property": "minecraft:using_item",
        "on_true": m(names["pulling"]),
        "on_false": {"type": "minecraft:select", "property": "minecraft:charge_type",
                     "cases": [{"when": "arrow", "model": m(names["loaded"])}, {"when": "rocket", "model": m(names["loaded"])}],
                     "fallback": m(names["standby"])},
    }}
    with open(os.path.join(ROOT, "items", MID + ".json"), "w") as f:
        json.dump(item, f, indent=1)
    print("Drachen-Armbrust erzeugt:", ", ".join(names.values()), "| Elemente:", len(build("loaded")))


if __name__ == "__main__":
    main()
