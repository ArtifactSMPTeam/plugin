#!/usr/bin/env python3
"""ArtifactSMP-ConNite: weisse Riesenklinge mit Rot, ersetzt im ConNite-Pack das Blutmond-Katana.
Schreibt nach resourcepack-connite/ (wird in der CI ueber das normale Pack gelegt -> ArtifactSMP-ConNite.zip).
Aufruf:  python3 tools/models/connite_blade.py   (braucht numpy + Pillow)

Koordinaten wie beim Blutmond-Katana: Griff senkrecht bei x~4 / z=8, Klinge nach oben (+y),
alles um -45 Grad um denselben Punkt gedreht -> gleiche Haltung wie das Katana, nur groesser.
"""
import json
import math
import os

import numpy as np
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.normpath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(REPO, "resourcepack-connite")
ROOT = os.path.join(OUT, "assets", "smp")
NS, MID = "smp", "connite_blade"
TS, TILE, N = 128, 32, 12
ORIGIN = (12.1825, 0.6107, 8.0)      # Drehpunkt des Katana-Griffs
ANGLE = -45
K = 1.25                             # so viel groesser als das Katana in der Hand
rng = np.random.default_rng(31)


# ------------------------------------------------------------------ Texturen
def hx(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float)


def vnoise(cx, cy, seed):
    g = (np.random.default_rng(seed).random((cy + 1, cx + 1)) * 255).astype(np.uint8)
    return np.asarray(Image.fromarray(g).resize((TILE, TILE), Image.BICUBIC)).astype(float) / 255


YY, XX = np.mgrid[0:TILE, 0:TILE].astype(float)
NA, NB = vnoise(4, 4, 1), vnoise(8, 8, 2)


def pal(v, cols, edges):
    idx = np.digitize(v, edges)
    out = np.zeros(v.shape + (3,))
    for i, c in enumerate(cols):
        out[idx == i] = hx(c)
    return out


def sweep(ph, width, slope=1.0):
    """Wandernder Glanzstreifen (0..1)."""
    pos = ((XX * slope + YY) % TILE - ph / (2 * math.pi) * TILE) % TILE
    return np.clip(1 - pos / width, 0, 1)


def pearl(ph):
    a = pal(0.7 * NA + 0.3 * NB, ["#e3e1e8", "#ecebf0", "#f4f3f7", "#fbfbfd"], [0.35, 0.5, 0.65])
    a = a + (hx("#ffffff") - a) * sweep(ph, 5)[..., None] * 0.9
    return a


def edge_red(ph):
    g = XX / (TILE - 1)
    a = hx("#7a0618") * (1 - g)[..., None] + hx("#e0284a") * g[..., None]
    a *= (0.9 + 0.15 * NB)[..., None]
    a[XX > TILE - 4] = hx("#ff8a9b")                   # heller Schliff an der Schneide
    return a * (1 + 0.08 * math.sin(ph))


def blood(ph):
    a = pal(NB, ["#c3102e", "#e01e3c", "#ff3a55"], [0.4, 0.65])
    return np.clip(a * (1 + 0.25 * math.sin(ph)) + 30 * max(0, math.sin(ph)), 0, 255)


def steel(ph):
    a = pal(0.6 * NA + 0.4 * NB, ["#8f98a3", "#aab2bc", "#c6ccd4", "#e2e6eb"], [0.35, 0.5, 0.68])
    return a + (hx("#ffffff") - a) * sweep(ph, 3, -1)[..., None] * 0.8


def wrap(ph):
    a = np.zeros((TILE, TILE, 3)) + hx("#8e0b20")
    d = (np.abs((XX % 8) - 4) + np.abs((YY % 8) - 4))  # Rauten
    a[d >= 3] = hx("#f6f4f2")
    a[(d >= 3) & (((XX + YY) % 8) < 1)] = hx("#d9d6d2")
    return a


def silk(ph):
    return pal(NB + 0.2 * np.sin(YY / 2), ["#e8e6e4", "#f3f1ef", "#ffffff"], [0.45, 0.8])


def lacquer(ph):
    a = pal(NA, ["#6a0816", "#850b1d", "#a21026", "#c0172f"], [0.35, 0.5, 0.68])
    return a + (hx("#ff9aa8") - a) * sweep(ph, 2)[..., None] * 0.6


def gem(ph):
    d = np.hypot(XX - 15.5, YY - 15.5) / 16
    glow = np.clip(1.2 - d + 0.2 * math.sin(ph), 0, 1)[..., None]
    return hx("#7a0010") * (1 - glow) + hx("#ffb3bf") * glow


def tassel(ph):
    a = pal(np.sin(XX * 1.7) * 0.5 + 0.5 + 0.3 * NB, ["#7a0618", "#a50f27", "#cf1d38"], [0.45, 0.8])
    return a


TEX = {"pearl": pearl, "edge_red": edge_red, "blood": blood, "steel": steel,
       "wrap": wrap, "silk": silk, "lacquer": lacquer, "gem": gem, "tassel": tassel}
TILEPOS = {"pearl": (0, 0), "edge_red": (1, 0), "blood": (2, 0), "steel": (3, 0),
           "wrap": (0, 1), "silk": (1, 1), "lacquer": (2, 1), "gem": (3, 1), "tassel": (0, 2)}


def atlas_frame(k):
    img = np.zeros((TS, TS, 4), np.uint8)
    ph = 2 * math.pi * k / N
    for name, (cx, cy) in TILEPOS.items():
        img[cy * TILE:(cy + 1) * TILE, cx * TILE:(cx + 1) * TILE, :3] = np.clip(TEX[name](ph), 0, 255).astype(np.uint8)
        img[cy * TILE:(cy + 1) * TILE, cx * TILE:(cx + 1) * TILE, 3] = 255
    return img


# ------------------------------------------------------------------ Geometrie (x, y, z wie im Katana-Modell)
def build():
    E = []

    def box(x1, x2, y1, y2, z1, z2, mat):
        E.append((min(x1, x2), max(x1, x2), min(y1, y2), max(y1, y2), min(z1, z2), max(z1, z2), mat))

    # Quaste
    box(3.75, 4.25, -12.4, -10.6, 7.75, 8.25, "silk")
    box(3.35, 4.65, -13.4, -12.4, 7.35, 8.65, "lacquer")
    for i, x in enumerate((3.4, 3.8, 4.2, 4.6)):
        box(x - 0.2, x + 0.2, -15.6 + 0.3 * (i % 2), -13.4, 7.75, 8.25, "tassel")
    # Knauf
    box(2.7, 5.3, -10.8, -10.4, 7.0, 9.0, "steel")
    box(2.5, 5.5, -10.4, -9.0, 6.8, 9.2, "lacquer")
    # Griff: rot-weisse Wicklung
    box(2.85, 5.15, -9.0, 0.2, 7.05, 8.95, "wrap")
    y = -8.8
    while y < 0:
        box(2.72, 5.28, y, y + 0.55, 6.92, 9.08, "silk")
        y += 1.1
    box(3.5, 4.5, -5.4, -4.0, 8.95, 9.25, "gem#glow")
    box(3.5, 4.5, -5.4, -4.0, 6.75, 7.05, "gem#glow")
    box(2.45, 5.55, 0.2, 1.0, 6.7, 9.3, "steel")              # Fuchi
    # Stichblatt: weisser Sichelmond (Oeffnung zur Schneide), roter Stein
    S = 0.5
    for zi in range(int(3.0 / S), int(13.0 / S)):
        z = zi * S
        run = None
        for xi in range(int(-1.0 / S), int(9.0 / S) + 1):
            x = xi * S
            cx, cz = x + S / 2, z + S / 2
            inside = math.hypot(cx - 4.0, cz - 8.0) <= 3.6 and math.hypot(cx - 5.6, cz - 8.0) >= 2.7
            if inside and run is None:
                run = x
            if not inside and run is not None:
                box(run, x, 1.0, 1.9, z, z + S, "pearl")
                run = None
    box(1.6, 5.9, 1.05, 1.85, 6.0, 10.0, "steel")             # inneres Blatt um die Klinge
    box(0.55, 1.15, 0.95, 1.95, 7.5, 8.5, "gem#glow")         # Stein an der dicksten Stelle
    box(2.6, 5.6, 1.9, 3.4, 7.2, 8.8, "steel")                # Habaki
    # Klinge: Ruecken bei x=2.3, Schneide verjuengt sich, abgeschraegte Spitze
    spine, y0, ytip, ytop = 2.3, 3.4, 26.0, 30.6
    box(2.05, spine + 0.05, y0, ytip, 7.65, 8.35, "steel")    # Ruecken
    box(spine, 5.3, y0, ytip, 7.55, 8.45, "pearl")            # Klingenkoerper
    y = y0
    while y < ytip - 1e-6:
        y2 = min(y + 0.75, ytip)
        edge = 6.7 - 0.6 * (y - y0) / (ytip - y0)
        box(5.3, edge, y, y2, 7.78, 8.22, "edge_red")
        # rote Blutlinie (Hamon) auf beiden Seiten, leicht gewellt
        hx_ = 4.5 + 0.35 * math.sin(y * 0.9)
        box(hx_ - 0.25, hx_ + 0.25, y, y2, 8.45, 8.52, "blood#glow")
        box(hx_ - 0.25, hx_ + 0.25, y, y2, 7.48, 7.55, "blood#glow")
        y = y2
    y = ytip
    while y < ytop - 1e-6:                                   # Spitze
        y2 = min(y + 0.5, ytop)
        f = (y2 - ytip) / (ytop - ytip)
        right = 6.1 - 3.5 * (1 - math.cos(f * math.pi / 2)) - 0.4 * f
        right = max(right, spine + 0.35)
        body = max(spine + 0.15, right - 0.6)
        box(2.05 + 0.25 * f, body, y, y2, 7.6 + 0.25 * f, 8.4 - 0.25 * f, "pearl")
        if right > body + 0.05:
            box(body, right, y, y2, 7.82, 8.18, "edge_red")
        y = y2
    # roter Sichelmond eingraviert nahe dem Ansatz (beide Seiten)
    for a in np.linspace(-1.1, 1.1, 7):
        cx, cy = 3.4 + 0.9 * math.cos(a), 6.2 + 1.1 * math.sin(a)
        for z1, z2 in ((8.45, 8.53), (7.47, 7.55)):
            box(cx - 0.22, cx + 0.22, cy - 0.22, cy + 0.22, z1, z2, "blood#glow")
    return E


# ------------------------------------------------------------------ Modell-JSON
FACES = ("north", "south", "east", "west", "up", "down")
uvrng = np.random.default_rng(5)


def face_uv(face, e):
    x1, x2, y1, y2, z1, z2, mat = e
    mat = mat.split("#")[0]
    wx, wy, wz = x2 - x1, y2 - y1, z2 - z1
    w, h = {"north": (wx, wy), "south": (wx, wy), "east": (wz, wy), "west": (wz, wy), "up": (wx, wz), "down": (wx, wz)}[face]
    cw, ch = max(1, min(TILE, round(w * 2))), max(1, min(TILE, round(h * 2)))
    ox, oy = int(uvrng.integers(0, TILE - cw + 1)), int(uvrng.integers(0, TILE - ch + 1))
    px, py = TILEPOS[mat]
    x0, y0 = px * TILE + ox, py * TILE + oy
    return [round(v * 16 / TS, 4) for v in (x0, y0, x0 + cw, y0 + ch)]


def r(v):
    return round(float(v) + 0.0, 4)


def rotm(axis, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    return {"x": np.array([[1, 0, 0], [0, c, -s], [0, s, c]]), "y": np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]]),
            "z": np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])}[axis]


def bigger(d, grip):
    """Display K-mal groesser, Griff bleibt in der Hand."""
    R = rotm("x", d["rotation"][0]) @ rotm("y", d["rotation"][1]) @ rotm("z", d["rotation"][2])
    s = d["scale"][0]
    t = np.array(d["translation"]) + (1 - K) * (R @ ((grip - 8.0) * s))
    return {"rotation": d["rotation"], "translation": [r(v) for v in t], "scale": [r(s * K)] * 3}


def model():
    E = build()
    els = []
    for e in E:
        x1, x2, y1, y2, z1, z2, mat = e
        el = {"name": mat.split("#")[0], "from": [r(x1), r(y1), r(z1)], "to": [r(x2), r(y2), r(z2)],
              "rotation": {"angle": ANGLE, "axis": "z", "origin": list(ORIGIN)},
              "faces": {f: {"uv": face_uv(f, e), "texture": "#0"} for f in FACES}}
        if mat.endswith("#glow"):
            el["light_emission"] = 10
        els.append(el)
    for el in els:
        assert all(-16 <= v <= 32 for v in el["from"] + el["to"]), el
    # Griffmitte nach der Element-Drehung
    o = np.array(ORIGIN)
    grip = o + rotm("z", ANGLE) @ (np.array([4.0, -4.4, 8.0]) - o)
    katana = json.load(open(os.path.join(REPO, "resourcepack", "assets", "smp", "models", "item", "blutmond_katana.json")))
    disp = {k: dict(v) for k, v in katana["display"].items()}
    for k in ("thirdperson_righthand", "thirdperson_lefthand", "firstperson_righthand", "firstperson_lefthand"):
        disp[k] = bigger(disp[k], grip)
    # GUI/Rahmen: gedrehte Umrisse einpassen
    c, s = math.cos(math.radians(ANGLE)), math.sin(math.radians(ANGLE))
    xs, ys = [], []
    for el in els:
        for x in (el["from"][0], el["to"][0]):
            for y in (el["from"][1], el["to"][1]):
                xs.append(o[0] + c * (x - o[0]) - s * (y - o[1]))
                ys.append(o[1] + s * (x - o[0]) + c * (y - o[1]))
    sc = round(15.5 / max(max(xs) - min(xs), max(ys) - min(ys)), 3)
    cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
    disp["gui"] = {"rotation": [0, 0, 0], "translation": [r(-sc * (cx - 8)), r(-sc * (cy - 8)), 0], "scale": [sc] * 3}
    # +0.543: Klinge steht auf dem Altar genau mittig (wie das normale Katana)
    disp["fixed"] = {"rotation": [0, 180, 0], "translation": [r(sc * (cx - 8) + 0.543), r(-sc * (cy - 8)), 0], "scale": [sc] * 3}
    return {"texture_size": [TS, TS], "textures": {"0": f"{NS}:item/{MID}", "particle": f"{NS}:item/{MID}"},
            "elements": els, "display": disp, "gui_light": "front"}


LORE = {
    "artifactsmp.connite.lore1": "§7§oWas forged by §c§o§lConNite",
    "artifactsmp.connite.lore2": "§f§oand only the §c§oWorthy§f§o can wield it.",
    "artifactsmp.connite.lore3": "§7§oSome say it hides its real form from the unworthy.",
}


def main():
    for d in ("models/item", "textures/item", "items"):
        os.makedirs(os.path.join(ROOT, d), exist_ok=True)
    with open(os.path.join(ROOT, "models", "item", MID + ".json"), "w") as f:
        json.dump(model(), f, indent=1)
    strip = np.concatenate([atlas_frame(k) for k in range(N)], axis=0)
    Image.fromarray(strip, "RGBA").save(os.path.join(ROOT, "textures", "item", MID + ".png"))
    with open(os.path.join(ROOT, "textures", "item", MID + ".png.mcmeta"), "w") as f:
        json.dump({"animation": {"interpolate": True, "width": TS, "height": TS, "frametime": 3}}, f, indent=1)
    # Das Blutmond-Katana zeigt in diesem Pack die weisse Klinge
    with open(os.path.join(ROOT, "items", "blutmond_katana.json"), "w") as f:
        json.dump({"model": {"type": "minecraft:model", "model": f"{NS}:item/{MID}"}}, f, indent=1)
    # Versteckte Tooltip-Zeilen (nur in diesem Pack uebersetzt)
    lang = os.path.join(OUT, "assets", "minecraft", "lang")
    os.makedirs(lang, exist_ok=True)
    for code in ("en_us", "de_de"):
        with open(os.path.join(lang, code + ".json"), "w", encoding="utf-8") as f:
            json.dump(LORE, f, indent=1, ensure_ascii=False)
    normal = json.load(open(os.path.join(REPO, "resourcepack", "pack.mcmeta")))
    normal["pack"]["description"] = "§fArtifactSMP§7-§cConNite"
    with open(os.path.join(OUT, "pack.mcmeta"), "w", encoding="utf-8") as f:
        json.dump(normal, f, indent=1, ensure_ascii=False)
    print("ArtifactSMP-ConNite erzeugt | Elemente:", len(build()))


if __name__ == "__main__":
    main()
