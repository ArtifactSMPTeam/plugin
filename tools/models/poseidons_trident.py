#!/usr/bin/env python3
"""Poseidons Dreizack: erzeugt Modell (in der Hand + Wurfhaltung), animierte Wasser-Textur und Item-Definition
direkt in resourcepack/assets/smp/.  Aufruf:  python3 tools/models/poseidons_trident.py   (braucht numpy + Pillow)

Aufbau (lokale Koordinaten): t = entlang des Schafts (0 = Griffmitte, ~29 = Spitze der Mittelzinke),
u = seitlich (Seitenzinken), d = Tiefe. Wie beim Chronos-Zepter wird alles um -45 Grad um den Griff gedreht,
damit der Dreizack wie ein Schwert-Sprite diagonal in der Hand liegt.
"""
import json
import math
import os

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "resourcepack", "assets", "smp"))
NS, MID = "smp", "poseidons_trident"
TS, TILE, N = 128, 32, 12          # Atlas 128x128, Kacheln 32x32, 12 Animationsbilder
GRIP = (3.0, 3.0, 8.0)             # Drehpunkt = Griffmitte = da, wo die Hand ein Schwert-Sprite haelt
G = 0.75                           # Geometrie verkleinert (passt in die Modellgrenzen), Anzeige entsprechend groesser
SIZE = 1.12 * 0.58 / G             # 1.12x so gross wie vorher (vorher Skala 0.58 bei G = 1)


def stretch(t):
    """Verlaengert den Dreizack: Schaft unter dem Griff x1.3, ueber dem Griff x1.41, Griff bleibt gleich."""
    if t <= -13.0:
        return t - 3.0
    if t < -3.0:
        return -3.0 + (t + 3.0) * 1.3
    if t <= 3.0:
        return t
    if t < 12.3:
        return 3.0 + (t - 3.0) * (13.1 / 9.3)
    return t + 3.8
ANGLE = -45
rng = np.random.default_rng(7)


# ------------------------------------------------------------------ Texturen
def hx(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float)


def vnoise(cx, cy, seed=None):
    r = rng if seed is None else np.random.default_rng(seed)
    g = (r.random((cy + 1, cx + 1)) * 255).astype(np.uint8)
    return np.asarray(Image.fromarray(g).resize((TILE, TILE), Image.BICUBIC)).astype(float) / 255


def pal(v, cols, edges):
    """v in beliebigem Bereich -> Farbe nach Schwellen (edges aufsteigend, len = len(cols) - 1)."""
    idx = np.digitize(v, edges)
    out = np.zeros(v.shape + (3,))
    for i, c in enumerate(cols):
        out[idx == i] = hx(c)
    return out


YY, XX = np.mgrid[0:TILE, 0:TILE].astype(float)
NOISE = vnoise(4, 4, 11)
NOISE2 = vnoise(8, 8, 12)


def water(ph):
    """Fliessendes Wasser: zwei gegenlaeufige Wellenmuster, helle Schaumkaemme auf den Spitzen."""
    v = (np.sin(2 * math.pi * (XX * 2 + YY) / TILE + ph)
         + 0.7 * np.sin(2 * math.pi * (XX - 2 * YY) / TILE - 2 * ph)
         + 0.6 * (NOISE - 0.5) * 2)
    return pal(v, ["#0b3d91", "#1565c0", "#1e88e5", "#42a5f5", "#81d4fa", "#e1f5fe"], [-1.2, -0.4, 0.3, 0.9, 1.45])


def foam(ph):
    v = NOISE2 + 0.25 * np.sin(2 * math.pi * (XX + YY) / TILE * 2 + ph)
    return pal(v, ["#9fe3f2", "#c9f3fb", "#e8fdff", "#ffffff"], [0.35, 0.55, 0.75])


def shaft(ph):
    base = pal(NOISE + 0.3 * NOISE2, ["#0a2238", "#0d2f4c", "#123d60", "#174b73"], [0.45, 0.7, 0.95])
    band = np.sin(2 * math.pi * (XX + YY) / 16 - ph)          # wandernde Wasserstreifen
    base[band > 0.82] = hx("#2a8fb8")
    base[band > 0.96] = hx("#7fd6f0")
    return base


def steel(ph):
    """Zinken: aqua-silbernes Metall mit wanderndem Glanz."""
    g = YY / (TILE - 1)
    a = hx("#e4fbff") * (1 - g)[..., None] + hx("#4a9fb8") * g[..., None]
    a *= (0.92 + 0.12 * NOISE)[..., None]
    shine = ((XX - YY) % TILE - (ph / (2 * math.pi)) * TILE) % TILE
    a[shine < 2.5] = hx("#ffffff")
    return a


def prismarine(ph):
    a = pal(NOISE2 * 0.7 + 0.3 * rng.random((TILE, TILE)), ["#1d5953", "#2a786c", "#3f9884", "#63bfa5"], [0.35, 0.55, 0.72])
    a[(YY % 8 == 0) | (XX % 8 == 0)] = hx("#16443f")
    return a * (1 + 0.06 * math.sin(ph))


def gold(ph):
    a = pal(NOISE * 0.6 + 0.4 * NOISE2, ["#8a6a1f", "#a98428", "#c9a03a", "#e2bf55", "#f6dd8a"], [0.35, 0.5, 0.62, 0.75])
    shine = ((XX + YY) % TILE - (ph / (2 * math.pi)) * TILE) % TILE
    a[shine < 1.5] = hx("#fff3c4")
    return a


def gem(ph):
    d = np.hypot(XX - 15.5, YY - 15.5) / 16
    glow = np.clip(1.2 - d + 0.2 * math.sin(ph), 0, 1)[..., None]
    return hx("#00897b") * (1 - glow) + hx("#b9fff3") * glow


def grip(ph):
    a = pal(NOISE2, ["#0b1633", "#10214a", "#16305f"], [0.45, 0.65])
    a[((XX + YY) % 8 < 1) | ((XX - YY) % 8 < 1)] = hx("#c9a03a")
    return a


TEX = {"water": water, "foam": foam, "shaft": shaft, "steel": steel, "prismarine": prismarine,
       "gold": gold, "gem": gem, "grip": grip}
TILEPOS = {"water": (0, 0), "foam": (1, 0), "shaft": (2, 0), "steel": (3, 0),
           "prismarine": (0, 1), "gold": (1, 1), "gem": (2, 1), "grip": (3, 1)}


STREAM = N            # Strahl wiederholt sich alle 12 Stücke -> 1 Stück pro Animationsbild nach oben
SY = 2 * TILE         # Strahl-Bereich: Zeilen ab y=64, Spalte = Phase


def stream(k):
    """12 Spalten x 4 Zeilen RGBA. Spalte j: Abstand zur Wellenspitze e = (k - j) mod 12."""
    out = np.zeros((4, STREAM, 4), np.uint8)
    for j in range(STREAM):
        e = (k - j) % STREAM
        if e == 0:
            col, a = "#f2fdff", 255          # Schaumspitze
        elif e <= 2:
            col, a = "#7fd6f5", 245
        elif e <= 5:
            col, a = "#2f9be0", 215
        else:
            col, a = "#1565c0", 95           # dünner, durchsichtiger Strahl dazwischen
        for row in range(4):
            c = np.clip(hx(col) * (1.0 - 0.06 * row), 0, 255)
            out[row, j, :3] = c.astype(np.uint8)
            out[row, j, 3] = a
    return out


def atlas_frame(k):
    img = np.zeros((TS, TS, 4), np.uint8)
    ph = 2 * math.pi * k / N
    for name, (cx, cy) in TILEPOS.items():
        img[cy * TILE:(cy + 1) * TILE, cx * TILE:(cx + 1) * TILE, :3] = np.clip(TEX[name](ph), 0, 255).astype(np.uint8)
        img[cy * TILE:(cy + 1) * TILE, cx * TILE:(cx + 1) * TILE, 3] = 255
    img[SY:SY + 4, 0:STREAM] = stream(k)
    return img


# ------------------------------------------------------------------ Geometrie
def build():
    E = []

    def box(u1, u2, t1, t2, d1, d2, mat, mirror=False):
        u1, u2, d1, d2 = u1 * G, u2 * G, d1 * G, d2 * G
        t1, t2 = stretch(t1) * G, stretch(t2) * G
        E.append((min(u1, u2), max(u1, u2), min(t1, t2), max(t1, t2), min(d1, d2), max(d1, d2), mat))
        if mirror:
            E.append((-max(u1, u2), -min(u1, u2), min(t1, t2), max(t1, t2), min(d1, d2), max(d1, d2), mat))

    # Knauf: leuchtender Meeres-Edelstein mit Goldkappe
    box(-0.3, 0.3, -16.0, -15.2, -0.3, 0.3, "gold")
    box(-0.8, 0.8, -15.2, -13.8, -0.8, 0.8, "gem#glow")
    box(-1.0, 1.0, -13.8, -13.0, -1.0, 1.0, "gold")
    # Schaft mit Griff
    box(-0.55, 0.55, -13.0, 13.2, -0.55, 0.55, "shaft")
    box(-0.7, 0.7, -2.5, 2.5, -0.7, 0.7, "grip")
    for t in (-2.9, 2.5):
        box(-0.82, 0.82, t, t + 0.4, -0.82, 0.82, "gold")
    box(-0.85, 0.85, 12.5, 13.2, -0.85, 0.85, "gold")
    # Animierter Wasserstrahl: windet sich vom Knauf bis zur Mittelzinke. Jedes Stück bekommt eine eigene
    # Spalte im Strahl-Bereich der Textur; die Animation schiebt helle Wellen Spalte für Spalte nach oben.
    t, i = -12.6, 0
    while t < 25.0:
        a = t * 0.8
        rad = 0.85
        if -3.2 < t < 3.2:
            rad = 1.0                                   # über den Griff
        elif 12.3 < t < 16.4:
            rad = 1.45                                  # um Kragen und Querstange
        elif t > 21.0:
            rad = 0.85 - 0.25 * (t - 21.0) / 4.0       # wird zur Spitze hin enger
        cu, cd = rad * math.cos(a), rad * math.sin(a)
        s = 0.26 if t < 21.0 else 0.26 - 0.1 * (t - 21.0) / 4.0
        box(cu - s, cu + s, t, t + 0.5, cd - s, cd + s, "stream@%d" % (i % STREAM))
        t += 0.42
        i += 1
    # Kopf: Kragen, Querstange, Edelstein
    box(-1.1, 1.1, 13.2, 15.0, -0.9, 0.9, "prismarine")
    for u0 in (1.25, 2.45):
        box(u0, u0 + 0.8, 14.2, 15.0, -0.45, 0.45, "prismarine", mirror=True)
    box(-3.7, 3.7, 15.0, 16.2, -0.6, 0.6, "gold")
    box(-0.6, 0.6, 14.1, 15.7, -1.0, 1.0, "gem#glow")
    # Mittelzinke, spitz zulaufend, mit Widerhaken
    box(-0.55, 0.55, 16.2, 24.0, -0.45, 0.45, "steel")
    box(-0.4, 0.4, 24.0, 26.5, -0.33, 0.33, "steel")
    box(-0.25, 0.25, 26.5, 28.2, -0.2, 0.2, "steel")
    box(-0.12, 0.12, 28.2, 29.0, -0.1, 0.1, "foam")
    box(0.4, 0.95, 24.0, 25.0, -0.25, 0.25, "steel", mirror=True)
    box(0.7, 1.05, 23.3, 24.0, -0.2, 0.2, "steel", mirror=True)
    # Seitenzinken mit Widerhaken nach aussen
    box(2.6, 3.5, 16.2, 21.5, -0.4, 0.4, "steel", mirror=True)
    box(2.75, 3.35, 21.5, 23.0, -0.3, 0.3, "steel", mirror=True)
    box(2.88, 3.22, 23.0, 24.2, -0.18, 0.18, "foam", mirror=True)
    box(3.5, 4.1, 21.0, 22.0, -0.25, 0.25, "steel", mirror=True)
    box(3.85, 4.25, 20.3, 21.0, -0.2, 0.2, "steel", mirror=True)
    # Brechende Welle an beiden Seiten des Kopfes (Wasser mit Schaumkrone)
    curl = [(3.8, 15.0), (4.7, 15.6), (5.2, 16.6), (5.35, 17.6), (5.05, 18.5), (4.45, 19.05), (3.85, 18.9)]
    pts = []
    for (a0, b0), (a1, b1) in zip(curl, curl[1:]):          # dicht entlang der Kurve verteilen
        for f in np.linspace(0, 1, 4, endpoint=False):
            pts.append((a0 + (a1 - a0) * f, b0 + (b1 - b0) * f))
    for i, (cu, ct) in enumerate(pts):
        s = 0.5 - 0.22 * i / len(pts)
        box(cu - s, cu + s, ct - s, ct + s, -0.4 + 0.1 * i / len(pts), 0.4 - 0.1 * i / len(pts), "water", mirror=True)
    for cu, ct in ((3.55, 18.6), (3.4, 18.1), (4.6, 19.45), (5.4, 19.0)):
        box(cu - 0.22, cu + 0.22, ct - 0.22, ct + 0.22, -0.28, 0.28, "foam", mirror=True)
    # Luftblasen im Wasser
    for cu, ct, dd in ((5.6, 16.0, 0.1), (5.9, 17.2, -0.1), (5.6, 18.6, 0.15)):
        box(cu - 0.15, cu + 0.15, ct - 0.15, ct + 0.15, dd - 0.15, dd + 0.15, "foam", mirror=True)
    return E


# ------------------------------------------------------------------ Modell-JSON
FACES = ("north", "south", "east", "west", "up", "down")
uvrng = np.random.default_rng(5)


def face_uv(face, e):
    u1, u2, t1, t2, d1, d2, mat = e
    mat = mat.split("#")[0]
    if mat.startswith("stream@"):           # 1 Texel aus der Spalte dieses Stücks
        j = int(mat.split("@")[1])
        row = FACES.index(face) % 4
        return [round(v * 16 / TS, 4) for v in (j + 0.1, SY + row + 0.1, j + 0.9, SY + row + 0.9)]
    wx, wy, wz = u2 - u1, t2 - t1, d2 - d1
    w, h = {"north": (wx, wy), "south": (wx, wy), "east": (wz, wy), "west": (wz, wy), "up": (wx, wz), "down": (wx, wz)}[face]
    cw, ch = max(1, min(TILE, round(w * 2))), max(1, min(TILE, round(h * 2)))
    ox, oy = int(uvrng.integers(0, TILE - cw + 1)), int(uvrng.integers(0, TILE - ch + 1))
    px, py = TILEPOS[mat]
    x0, y0 = px * TILE + ox, py * TILE + oy
    return [round(v * 16 / TS, 4) for v in (x0, y0, x0 + cw, y0 + ch)]


def r(v):
    return round(v + 0.0, 4)


def rotm(axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    return {"x": np.array([[1, 0, 0], [0, c, -s], [0, s, c]]), "y": np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]]),
            "z": np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])}[axis]


def model(throwing):
    E = build()
    gx, gy, gz = GRIP
    els = []
    for e in E:
        u1, u2, t1, t2, d1, d2, mat = e
        el = {
            "name": mat.split("#")[0].split("@")[0],
            "from": [r(gx + u1), r(gy + t1), r(gz + d1)],
            "to": [r(gx + u2), r(gy + t2), r(gz + d2)],
            "rotation": {"angle": ANGLE, "axis": "z", "origin": [gx, gy, gz]},
            "faces": {f: {"uv": face_uv(f, e), "texture": "#0"} for f in FACES},
        }
        if mat.endswith("#glow"):
            el["light_emission"] = 12
        els.append(el)
    for el in els:
        assert all(-16 <= v <= 32 for v in el["from"] + el["to"]), el
    # GUI: gedrehte Umrisse in 16x16 einpassen
    c, s = math.cos(math.radians(ANGLE)), math.sin(math.radians(ANGLE))
    xs, ys = [], []
    for el in els:
        for x in (el["from"][0], el["to"][0]):
            for y in (el["from"][1], el["to"][1]):
                xs.append(gx + c * (x - gx) - s * (y - gy))
                ys.append(gy + s * (x - gx) + c * (y - gy))
    sc = round(15.5 / max(max(xs) - min(xs), max(ys) - min(ys)), 3)
    cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
    fp_size, tp_size = round(SIZE * 0.45 / 0.58, 3), round(SIZE, 3)
    tp_r = {"rotation": [0, -90, 55], "translation": [0, 4, 0.5], "scale": [tp_size] * 3}
    fp_r = {"rotation": [0, -90, 25], "translation": [1.13, 3.2, 1.13], "scale": [fp_size] * 3}
    if throwing:
        # Ausholen: Haltung so berechnet (Arm ueber dem Kopf bzw. Speer-Animation in der Ich-Ansicht),
        # dass die Spitze nach vorn oben zeigt und die Hand am Griff bleibt.
        tp_r = {"rotation": [-155, -180, 45], "translation": [0, -7.58, -1.03], "scale": [tp_size] * 3}
        fp_r = {"rotation": [-135, -115, -80], "translation": [0.6, 2.36, -13.08], "scale": [fp_size] * 3}

    def left(d):
        x, y, z = d["rotation"]
        tx, ty, tz = d["translation"]
        return {"rotation": [x, -y, -z], "translation": [-tx if throwing else tx, ty, tz], "scale": d["scale"]}

    display = {
        "thirdperson_righthand": tp_r,
        "thirdperson_lefthand": left(tp_r),
        "firstperson_righthand": fp_r,
        "firstperson_lefthand": left(fp_r),
        "gui": {"rotation": [0, 0, 0], "translation": [r(-sc * (cx - 8)), r(-sc * (cy - 8)), 0], "scale": [sc, sc, sc]},
        "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.4, 0.4, 0.4]},
        "fixed": {"rotation": [0, 180, 0], "translation": [r(sc * (cx - 8)), r(-sc * (cy - 8)), 0], "scale": [sc, sc, sc]},
        "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [0.7, 0.7, 0.7]},
    }
    return {"texture_size": [TS, TS], "textures": {"0": f"{NS}:item/{MID}", "particle": f"{NS}:item/{MID}"},
            "elements": els, "display": display, "gui_light": "front"}


def main():
    os.makedirs(os.path.join(ROOT, "models", "item"), exist_ok=True)
    os.makedirs(os.path.join(ROOT, "textures", "item"), exist_ok=True)
    os.makedirs(os.path.join(ROOT, "items"), exist_ok=True)
    for throwing, name in ((False, MID), (True, MID + "_throwing")):
        with open(os.path.join(ROOT, "models", "item", name + ".json"), "w") as f:
            json.dump(model(throwing), f, indent=1)
    strip = np.concatenate([atlas_frame(k) for k in range(N)], axis=0)
    Image.fromarray(strip, "RGBA").save(os.path.join(ROOT, "textures", "item", MID + ".png"))
    with open(os.path.join(ROOT, "textures", "item", MID + ".png.mcmeta"), "w") as f:
        json.dump({"animation": {"interpolate": True, "width": TS, "height": TS, "frametime": 2}}, f, indent=1)
    m = lambda n: {"type": "minecraft:model", "model": f"{NS}:item/{n}"}
    item = {"model": {"type": "minecraft:condition", "property": "minecraft:using_item",
                      "on_true": m(MID + "_throwing"), "on_false": m(MID)}}
    with open(os.path.join(ROOT, "items", MID + ".json"), "w") as f:
        json.dump(item, f, indent=1)
    print("Poseidons Dreizack erzeugt | Elemente:", len(build()))


if __name__ == "__main__":
    main()
