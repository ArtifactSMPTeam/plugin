#!/usr/bin/env python3
"""Zwischen-Items fuer die Altar-Rezepte: 32x32-Pixel-Sprites (animiert) + Modelle + Item-Definitionen.
Aufruf:  python3 tools/models/ingredients.py [ziel-assets/smp]   (braucht numpy + Pillow)"""
import json
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", "resourcepack", "assets", "smp"))
F = 8          # Animationsbilder
P = 32         # Pixel


def hx(h, a=255):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (a,)


def shade(img, light=(-1, -1)):
    """Pixel-Art-Kontur + einfache Schattierung."""
    a = np.asarray(img).astype(int)
    alpha = a[..., 3] > 0
    out = a.copy()
    edge = alpha & ~(np.roll(alpha, 1, 0) & np.roll(alpha, -1, 0) & np.roll(alpha, 1, 1) & np.roll(alpha, -1, 1))
    out[edge, :3] = (out[edge, :3] * 0.55).astype(int)
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8), "RGBA")


def ingot(d, body, light, dark):
    pts = [(4, 18), (14, 10), (28, 14), (18, 22)]
    d.polygon(pts, fill=hx(body))
    d.polygon([(4, 18), (18, 22), (18, 26), (4, 22)], fill=hx(dark))
    d.polygon([(18, 22), (28, 14), (28, 18), (18, 26)], fill=hx(dark, 255))
    d.line([(6, 18), (14, 12), (26, 15)], fill=hx(light))


def blood_infused(k):
    im = Image.new("RGBA", (P, P), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    ingot(d, "#3b3437", "#6a5e63", "#231e20")
    ph = 2 * math.pi * k / F
    glow = int(160 + 90 * math.sin(ph))
    for (x1, y1, x2, y2) in ((8, 17, 13, 14), (13, 14, 16, 16), (16, 16, 22, 15), (11, 19, 17, 20)):
        d.line([(x1, y1), (x2, y2)], fill=(glow, 20, 40, 255))
    # Tropfen
    dy = (k % F) * 0.75
    d.rectangle([9, 22 + int(dy), 10, 23 + int(dy)], fill=hx("#b3122e"))
    d.rectangle([22, 21 + int((dy + 3) % 6), 22, 22 + int((dy + 3) % 6)], fill=hx("#8a0a1f"))
    return shade(im)


def shadow_essence(k):
    im = Image.new("RGBA", (P, P), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rectangle([13, 4, 18, 6], fill=hx("#6d4c41"))            # Korken
    d.rectangle([12, 7, 19, 11], fill=hx("#b0bec5", 200))      # Hals
    d.ellipse([5, 10, 26, 29], fill=hx("#cfd8dc", 170))         # Flasche
    ph = 2 * math.pi * k / F
    inner = Image.new("RGBA", (P, P), (0, 0, 0, 0))
    di = ImageDraw.Draw(inner)
    di.ellipse([7, 13, 24, 27], fill=hx("#311b92"))
    for i in range(3):
        a = ph + i * 2.1
        cx, cy = 15.5 + 5 * math.cos(a), 20 + 3 * math.sin(a)
        di.ellipse([cx - 2, cy - 2, cx + 2, cy + 2], fill=hx("#b388ff"))
    di.ellipse([14, 18, 17, 21], fill=hx("#ede7f6"))
    im.alpha_composite(inner)
    d.line([(9, 15), (10, 13)], fill=hx("#ffffff", 200))
    return shade(im)


def molten_core(k):
    im = Image.new("RGBA", (P, P), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.polygon([(16, 5), (27, 11), (27, 23), (16, 29), (5, 23), (5, 11)], fill=hx("#3a3b40"))
    d.polygon([(16, 5), (27, 11), (16, 17), (5, 11)], fill=hx("#55565c"))
    d.polygon([(16, 17), (27, 11), (27, 23), (16, 29)], fill=hx("#2b2c30"))
    ph = 2 * math.pi * k / F
    g = int(170 + 85 * math.sin(ph))
    col = (255, g, 40, 255)
    for seg in (((16, 17), (16, 28)), ((16, 17), (8, 12)), ((16, 17), (24, 12)), ((10, 20), (7, 22)), ((21, 21), (25, 18))):
        d.line(seg, fill=col)
    d.rectangle([15, 16, 17, 18], fill=(255, 240, 160, 255))
    return shade(im)


def molten_netherite(k):
    im = Image.new("RGBA", (P, P), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    ph = 2 * math.pi * k / F
    t = 0.5 + 0.5 * math.sin(ph)
    body = "#%02x%02x%02x" % (int(200 + 40 * t), int(70 + 60 * t), 20)
    ingot(d, body, "#ffe08a", "#7a1a05")
    for i in range(3):                                         # Tropfen
        y = 23 + int(((k + i * 3) % F) * 0.6)
        d.rectangle([7 + i * 6, y, 7 + i * 6, y + 1], fill=hx("#ff8c1a"))
    return shade(im)


def essence_of_time(k):
    im = Image.new("RGBA", (P, P), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    ph = 2 * math.pi * k / F
    d.ellipse([4, 4, 27, 27], fill=hx("#7e57c2", 120))
    d.ellipse([7, 7, 24, 24], fill=hx("#d4ad45"))
    d.ellipse([9, 9, 22, 22], fill=hx("#f3e3b0"))
    for i in range(12):
        a = i / 12 * 2 * math.pi
        d.point((15.5 + 6 * math.cos(a), 15.5 + 6 * math.sin(a)), fill=hx("#5d4037"))
    d.line([(15.5, 15.5), (15.5 + 5 * math.sin(ph), 15.5 - 5 * math.cos(ph))], fill=hx("#4a148c"))
    d.line([(15.5, 15.5), (15.5 + 3 * math.sin(ph / 8), 15.5 - 3 * math.cos(ph / 8))], fill=hx("#3e2723"))
    d.rectangle([14, 3, 17, 6], fill=hx("#b08a2c"))
    for i in range(4):                                         # Funken
        a = ph * 0.5 + i * math.pi / 2
        d.point((15.5 + 13 * math.cos(a), 15.5 + 13 * math.sin(a)), fill=hx("#ffd54f"))
    return shade(im)


def northstar(k):
    im = Image.new("RGBA", (P, P), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    ph = 2 * math.pi * k / F
    s = 1 + 0.12 * math.sin(ph)
    c = 15.5
    long_, short = 13 * s, 4
    d.polygon([(c, c - long_), (c + short, c), (c, c + long_), (c - short, c)], fill=hx("#b3e5fc"))
    d.polygon([(c - long_ * 0.8, c), (c, c - short), (c + long_ * 0.8, c), (c, c + short)], fill=hx("#e1f5fe"))
    d.polygon([(c, c - 7), (c + 2, c), (c, c + 7), (c - 2, c)], fill=hx("#ffffff"))
    d.ellipse([c - 3, c - 3, c + 3, c + 3], fill=hx("#ffffff"))
    for i, (x, y) in enumerate(((6, 7), (25, 9), (8, 25), (24, 24))):
        if (k + i * 2) % F < 4:
            d.point((x, y), fill=hx("#4fc3f7"))
    return shade(im)


SPRITES = {"blood_infused_netherite": blood_infused, "shadow_essence": shadow_essence, "molten_core": molten_core,
           "molten_netherite": molten_netherite, "essence_of_time": essence_of_time, "northstar": northstar}


def main(root=ROOT):
    for d in ("models/item", "textures/item", "items"):
        os.makedirs(os.path.join(root, d), exist_ok=True)
    for name, fn in SPRITES.items():
        strip = Image.new("RGBA", (P, P * F))
        for k in range(F):
            strip.paste(fn(k), (0, P * k))
        strip.save(os.path.join(root, "textures", "item", name + ".png"))
        with open(os.path.join(root, "textures", "item", name + ".png.mcmeta"), "w") as f:
            json.dump({"animation": {"interpolate": False, "frametime": 3}}, f)
        with open(os.path.join(root, "models", "item", name + ".json"), "w") as f:
            json.dump({"parent": "minecraft:item/generated", "textures": {"layer0": f"smp:item/{name}"}}, f, indent=1)
        with open(os.path.join(root, "items", name + ".json"), "w") as f:
            json.dump({"model": {"type": "minecraft:model", "model": f"smp:item/{name}"}}, f, indent=1)
    print("Zwischen-Items erzeugt:", ", ".join(SPRITES))


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else ROOT)
