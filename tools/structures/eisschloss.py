"""Eisschloss fuer den Frostsense-Altar (fuer Eiszapfen-/Ice-Spikes-Biome).

Erzeugt eine WorldEdit-Schematic (Sponge-Format v2, .schem). Der Altar wird NICHT mit gebaut:
in der Mitte der Thronhalle bleibt ein 7x7-Feld frei (Markierung: Schneeblock mit blauem Eis drumherum),
dort mit /artifact altar place frost_scythe den Altar setzen.

Aufruf: python3 eisschloss.py <ausgabe.schem> [vorschau.png]
"""
import gzip
import math
import sys

import numpy as np

W, H, L = 47, 44, 47          # x, y, z
GROUND = 5                    # y der Bodenebene (darunter Fundament)
CX, CZ = W // 2, L // 2       # Mitte (Thronhalle, Altar)

AIR = "minecraft:air"
PACKED = "minecraft:packed_ice"
BLUE = "minecraft:blue_ice"
SNOW = "minecraft:snow_block"
GLASS = "minecraft:light_blue_stained_glass"
WGLASS = "minecraft:white_stained_glass"
LANTERN = "minecraft:sea_lantern"
SOUL = "minecraft:soul_lantern[hanging=true]"
SOUL_UP = "minecraft:soul_lantern[hanging=false]"
ROD = "minecraft:end_rod[facing=up]"
CALCITE = "minecraft:calcite"
STONE = "minecraft:stone"
QUARTZ = "minecraft:quartz_bricks"
FROG = "minecraft:pearlescent_froglight[axis=y]"

grid = np.full((W, H, L), AIR, dtype=object)


def put(x, y, z, b):
    if 0 <= x < W and 0 <= y < H and 0 <= z < L:
        grid[x, y, z] = b


def box(x1, y1, z1, x2, y2, z2, b):
    for x in range(min(x1, x2), max(x1, x2) + 1):
        for y in range(min(y1, y2), max(y1, y2) + 1):
            for z in range(min(z1, z2), max(z1, z2) + 1):
                put(x, y, z, b)


def hollow(x1, y1, z1, x2, y2, z2, b, inner=AIR):
    box(x1, y1, z1, x2, y2, z2, b)
    box(x1 + 1, y1, z1 + 1, x2 - 1, y2, z2 - 1, inner)


def disc(cx, cz, r, y, b, inner_r=None):
    for x in range(int(cx - r - 1), int(cx + r + 2)):
        for z in range(int(cz - r - 1), int(cz + r + 2)):
            d = math.hypot(x - cx, z - cz)
            if d <= r + 0.3 and (inner_r is None or d > inner_r + 0.3):
                put(x, y, z, b)


def tower(cx, cz, r, top, roof_h):
    """Runder Turm mit Fenstern, Zinnenkranz und spitzem Dach."""
    for y in range(GROUND, top + 1):
        disc(cx, cz, r, y, PACKED)
        disc(cx, cz, r - 1.2, y, AIR)
        if y in (GROUND, top) or (y - GROUND) % 6 == 0:
            disc(cx, cz, r, y, BLUE, inner_r=r - 1.2)       # blaue Ringe
    for y in range(GROUND + 1, top, 6):                       # Boeden innen
        disc(cx, cz, r - 1.2, y - 1, SNOW)
    disc(cx, cz, r - 1.2, GROUND, SNOW)
    # Fenster (vier Richtungen, zwei Etagen)
    for wy in (GROUND + 7, GROUND + 13):
        if wy + 2 >= top:
            continue
        for dx, dz in ((r, 0), (-r, 0), (0, r), (0, -r)):
            for yy in (wy, wy + 1, wy + 2):
                put(cx + dx, yy, cz + dz, GLASS)
    # Kranz + Zinnen
    disc(cx, cz, r + 1, top + 1, BLUE)
    for k in range(16):
        a = 2 * math.pi * k / 16
        if k % 2 == 0:
            put(round(cx + (r + 1) * math.cos(a)), top + 2, round(cz + (r + 1) * math.sin(a)), PACKED)
    # Spitzdach
    for i in range(roof_h):
        rr = (r + 0.5) * (1 - i / roof_h)
        disc(cx, cz, max(0, rr), top + 2 + i, BLUE if i % 3 == 0 else PACKED)
    put(cx, top + 2 + roof_h, cz, ROD)
    put(cx, top - 1, cz, SOUL)


def spike(x, z, h, base_y=GROUND, r=1.5):
    """Eiszapfen-Saeule (wie Ice Spikes)."""
    for i in range(h):
        rr = r * (1 - i / h) + 0.3
        disc(x, z, rr, base_y + i, PACKED if i % 4 else BLUE)


# ------------------------------------------------------------------ Fundament (gleicht unebenes Gelaende aus)
for y in range(0, GROUND):
    disc(CX, CZ, 23.5 - (GROUND - 1 - y) * 0.6, y, STONE if y < 2 else (PACKED if y < 4 else SNOW))
disc(CX, CZ, 23.5, GROUND - 1, SNOW)

# ------------------------------------------------------------------ Hof-Boden
box(4, GROUND, 4, W - 5, GROUND, L - 5, SNOW)
# Weg vom Tor (Sueden = +z) zur Halle
box(CX - 2, GROUND, CZ + 8, CX + 2, GROUND, L - 4, CALCITE)
for z in range(CZ + 9, L - 4, 3):
    put(CX - 2, GROUND, z, LANTERN)
    put(CX + 2, GROUND, z, LANTERN)

# ------------------------------------------------------------------ Aussenmauer (39x39) mit Wehrgang und Zinnen
X1, X2, Z1, Z2 = 4, W - 5, 4, L - 5
WALL_TOP = GROUND + 9
for y in range(GROUND, WALL_TOP + 1):
    for x in range(X1, X2 + 1):
        for z in (Z1, Z1 + 1, Z2 - 1, Z2):
            put(x, y, z, BLUE if y in (GROUND, WALL_TOP) or y == GROUND + 5 else PACKED)
    for z in range(Z1, Z2 + 1):
        for x in (X1, X1 + 1, X2 - 1, X2):
            put(x, y, z, BLUE if y in (GROUND, WALL_TOP) or y == GROUND + 5 else PACKED)
# Wehrgang innen (1 breit) + Zinnen aussen
for x in range(X1, X2 + 1):
    put(x, WALL_TOP, Z1 + 2, SNOW)
    put(x, WALL_TOP, Z2 - 2, SNOW)
    if x % 2 == 0:
        put(x, WALL_TOP + 1, Z1, PACKED)
        put(x, WALL_TOP + 1, Z2, PACKED)
for z in range(Z1, Z2 + 1):
    put(X1 + 2, WALL_TOP, z, SNOW)
    put(X2 - 2, WALL_TOP, z, SNOW)
    if z % 2 == 0:
        put(X1, WALL_TOP + 1, z, PACKED)
        put(X2, WALL_TOP + 1, z, PACKED)
# Schiessscharten (Glas)
for i in range(X1 + 5, X2 - 4, 6):
    for y in (GROUND + 3, GROUND + 4):
        for (x, z) in ((i, Z1), (i, Z1 + 1), (i, Z2), (i, Z2 - 1)):
            put(x, y, z, WGLASS)
        for (x, z) in ((X1, i), (X1 + 1, i), (X2, i), (X2 - 1, i)):
            put(x, y, z, WGLASS)

# Tor im Sueden: 5 breit, 7 hoch, Spitzbogen, Torhaus
box(CX - 2, GROUND + 1, Z2 - 1, CX + 2, GROUND + 6, Z2, AIR)
put(CX - 2, GROUND + 6, Z2, PACKED); put(CX + 2, GROUND + 6, Z2, PACKED)
put(CX - 2, GROUND + 6, Z2 - 1, PACKED); put(CX + 2, GROUND + 6, Z2 - 1, PACKED)
for su in (-1, 1):                                  # Torhaus-Tuerme
    tx = CX + su * 5
    hollow(tx - 2, GROUND, Z2 - 2, tx + 2, WALL_TOP + 4, Z2 + 1, PACKED)
    box(tx - 2, WALL_TOP + 4, Z2 - 2, tx + 2, WALL_TOP + 4, Z2 + 1, BLUE)
    for x in range(tx - 2, tx + 3, 2):
        put(x, WALL_TOP + 5, Z2 + 1, PACKED); put(x, WALL_TOP + 5, Z2 - 2, PACKED)
    put(tx, GROUND + 7, Z2 + 1, GLASS); put(tx, GROUND + 8, Z2 + 1, GLASS)
    put(tx, GROUND + 1, Z2 + 2, SOUL_UP)
box(CX - 3, WALL_TOP + 1, Z2 - 2, CX + 3, WALL_TOP + 2, Z2 + 1, PACKED)    # Bruecke ueber dem Tor
box(CX - 3, WALL_TOP + 2, Z2 - 2, CX + 3, WALL_TOP + 2, Z2 + 1, BLUE)
put(CX, GROUND + 7, Z2 + 1, FROG)

# ------------------------------------------------------------------ Ecktuerme
for tx, tz in ((X1 + 1, Z1 + 1), (X2 - 1, Z1 + 1), (X1 + 1, Z2 - 1), (X2 - 1, Z2 - 1)):
    tower(tx, tz, 4, GROUND + 17, 9)
    for y in range(GROUND + 1, GROUND + 4):          # Durchgang vom Hof in den Turm
        put(tx + (2 if tx < CX else -2), y, tz + (2 if tz < CZ else -2), AIR)
        put(tx + (3 if tx < CX else -3), y, tz + (3 if tz < CZ else -3), AIR)

# ------------------------------------------------------------------ Thronhalle (Mitte) mit Hauptturm
HX1, HX2, HZ1, HZ2 = CX - 8, CX + 8, CZ - 8, CZ + 8
HALL_TOP = GROUND + 13
for y in range(GROUND, HALL_TOP + 1):
    for x in range(HX1, HX2 + 1):
        for z in range(HZ1, HZ2 + 1):
            edge = x in (HX1, HX2) or z in (HZ1, HZ2)
            if not edge:
                continue
            corner = x in (HX1, HX2) and z in (HZ1, HZ2)
            pillar = (x - HX1) % 4 == 0 and (z - HZ1) % 4 == 0 or corner
            if pillar:
                put(x, y, z, BLUE)
            elif y in (GROUND, HALL_TOP, GROUND + 7):
                put(x, y, z, BLUE)
            elif GROUND + 2 <= y <= GROUND + 5 and ((x - HX1) % 4 == 2 or (z - HZ1) % 4 == 2):
                put(x, y, z, GLASS)                   # hohe Fenster
            elif GROUND + 9 <= y <= GROUND + 11 and ((x - HX1) % 4 == 2 or (z - HZ1) % 4 == 2):
                put(x, y, z, GLASS)
            else:
                put(x, y, z, PACKED)
# Boden der Halle: Muster, Mitte frei fuer den Altar
box(HX1 + 1, GROUND, HZ1 + 1, HX2 - 1, GROUND, HZ2 - 1, PACKED)
for x in range(HX1 + 1, HX2):
    for z in range(HZ1 + 1, HZ2):
        if (x + z) % 4 == 0:
            put(x, GROUND, z, BLUE)
box(CX - 4, GROUND, CZ - 4, CX + 4, GROUND, CZ + 4, BLUE)        # Rahmen um das Altarfeld
box(CX - 3, GROUND, CZ - 3, CX + 3, GROUND, CZ + 3, SNOW)        # 7x7 Altarfeld (hier den Altar setzen)
for x, z in ((CX - 4, CZ - 4), (CX + 4, CZ - 4), (CX - 4, CZ + 4), (CX + 4, CZ + 4)):
    put(x, GROUND, z, LANTERN)
# Dach der Halle (flach, Zinnen) + Galerie
box(HX1, HALL_TOP, HZ1, HX2, HALL_TOP, HZ2, BLUE)
box(HX1 + 1, HALL_TOP, HZ1 + 1, HX2 - 1, HALL_TOP, HZ2 - 1, PACKED)
for x in range(HX1, HX2 + 1, 2):
    put(x, HALL_TOP + 1, HZ1, PACKED); put(x, HALL_TOP + 1, HZ2, PACKED)
for z in range(HZ1, HZ2 + 1, 2):
    put(HX1, HALL_TOP + 1, z, PACKED); put(HX2, HALL_TOP + 1, z, PACKED)
# Oberlicht ueber dem Altar (Glas), Leuchter
box(CX - 2, HALL_TOP, CZ - 2, CX + 2, HALL_TOP, CZ + 2, GLASS)
for x, z in ((CX - 5, CZ - 5), (CX + 5, CZ - 5), (CX - 5, CZ + 5), (CX + 5, CZ + 5)):
    put(x, HALL_TOP - 1, z, SOUL)
# Eingang Sued: 5 breit, 8 hoch
box(CX - 2, GROUND + 1, HZ2, CX + 2, GROUND + 8, HZ2, AIR)
put(CX - 2, GROUND + 8, HZ2, BLUE); put(CX + 2, GROUND + 8, HZ2, BLUE)
# Eis-Saeulen innen (Eiszapfen von der Decke und vom Boden)
for x, z in ((HX1 + 3, HZ1 + 3), (HX2 - 3, HZ1 + 3), (HX1 + 3, HZ2 - 3), (HX2 - 3, HZ2 - 3)):
    spike(x, z, 5, GROUND + 1, 1.2)
    for i in range(4):
        disc(x, z, 1.0 * (1 - i / 4) + 0.3, HALL_TOP - 1 - i, PACKED if i % 2 else BLUE)

# Hauptturm auf der Halle (hohler Kegel-Turm mit Spitze)
KT = HALL_TOP + 1
for y in range(KT, KT + 10):
    disc(CX, CZ, 4.5, y, PACKED)
    disc(CX, CZ, 3.3, y, AIR)
    if (y - KT) % 5 == 0:
        disc(CX, CZ, 4.5, y, BLUE, inner_r=3.3)
for dx, dz in ((4, 0), (-4, 0), (0, 4), (0, -4)):
    for yy in (KT + 3, KT + 4, KT + 5):
        put(CX + dx, yy, CZ + dz, GLASS)
disc(CX, CZ, 5.5, KT + 10, BLUE)
for i in range(12):
    disc(CX, CZ, max(0, 5.0 * (1 - i / 12)), KT + 11 + i, BLUE if i % 3 == 0 else PACKED)
put(CX, KT + 23, CZ, ROD)
box(CX - 2, KT + 9, CZ - 2, CX + 2, KT + 9, CZ + 2, AIR)
put(CX, KT + 8, CZ, SOUL)

# ------------------------------------------------------------------ Hof-Deko: Eiszapfen, Laternen-Saeulen
for x, z, h in ((10, 12, 7), (36, 12, 6), (10, 30, 6), (36, 30, 7), (14, 36, 5), (32, 36, 5), (23, 9, 6)):
    spike(x, z, h)
for x, z in ((CX - 6, CZ + 11), (CX + 6, CZ + 11), (CX - 11, CZ), (CX + 11, CZ)):
    box(x, GROUND + 1, z, x, GROUND + 3, z, BLUE)
    put(x, GROUND + 4, z, LANTERN)
# Aussen-Eiszapfen am Fundament
for k in range(12):
    a = 2 * math.pi * (k + 0.5) / 12
    x, z = CX + 22.5 * math.cos(a), CZ + 22.5 * math.sin(a)
    if abs(x - CX) < 4 and z > CZ:                  # vor dem Tor frei lassen
        continue
    spike(x, z, 4 + k % 3, GROUND - 1, 1.0)


# ------------------------------------------------------------------ Schreiben (Sponge Schematic v2)
def write_schem(path):
    import nbtlib
    from nbtlib.tag import Compound, Int, Short, ByteArray, IntArray
    palette = {}
    data = bytearray()
    for y in range(H):
        for z in range(L):
            for x in range(W):
                b = grid[x, y, z]
                idx = palette.setdefault(b, len(palette))
                while True:                         # VarInt
                    byte = idx & 0x7F
                    idx >>= 7
                    if idx:
                        data.append(byte | 0x80)
                    else:
                        data.append(byte)
                        break
    root = Compound({
        "Version": Int(2),
        "DataVersion": Int(4189),                     # 1.21.4 - WorldEdit wandelt fuer neuere Versionen um
        "Width": Short(W), "Height": Short(H), "Length": Short(L),
        "PaletteMax": Int(len(palette)),
        "Palette": Compound({k: Int(v) for k, v in palette.items()}),
        "BlockData": ByteArray([b - 256 if b > 127 else b for b in data]),
        # Einfuegepunkt = Mitte der Bodenebene (Altarfeld): //paste setzt das Altarfeld dort, wo du stehst
        "Offset": IntArray([0, 0, 0]),
        "Metadata": Compound({"WEOffsetX": Int(-CX), "WEOffsetY": Int(-GROUND), "WEOffsetZ": Int(-CZ)}),
    })
    nbtlib.File(root, root_name="Schematic").save(path, gzipped=True)
    return palette


COLORS = {PACKED: (141, 180, 254), BLUE: (116, 167, 253), SNOW: (249, 254, 254), GLASS: (102, 153, 216),
          WGLASS: (230, 240, 250), LANTERN: (172, 199, 190), SOUL: (80, 200, 220), SOUL_UP: (80, 200, 220),
          ROD: (240, 240, 230), CALCITE: (223, 224, 220), STONE: (125, 125, 125), FROG: (245, 230, 240)}


def preview(path):
    """Isometrische Vorschau (Maler-Algorithmus, nur sichtbare Flaechen)."""
    from PIL import Image, ImageDraw
    s = 9
    img = Image.new("RGB", (int((W + L) * s * 0.9) + 40, int(H * s + (W + L) * s * 0.45) + 60), (150, 190, 230))
    d = ImageDraw.Draw(img)
    ox, oy = img.width / 2, 40 + H * s

    def iso(x, y, z):
        return ox + (x - z) * s * 0.866, oy + (x + z) * s * 0.5 - y * s

    solid = grid != AIR
    order = sorted(((x, y, z) for x in range(W) for y in range(H) for z in range(L) if solid[x, y, z]),
                   key=lambda p: (p[0] + p[2], p[1]))
    for x, y, z in order:
        c = np.array(COLORS.get(grid[x, y, z], (200, 200, 200)), float)
        faces = []
        if y + 1 >= H or not solid[x, y + 1, z]:
            faces.append(([(x, y + 1, z), (x + 1, y + 1, z), (x + 1, y + 1, z + 1), (x, y + 1, z + 1)], 1.0))
        if x + 1 >= W or not solid[x + 1, y, z]:
            faces.append(([(x + 1, y, z), (x + 1, y + 1, z), (x + 1, y + 1, z + 1), (x + 1, y, z + 1)], 0.8))
        if z + 1 >= L or not solid[x, y, z + 1]:
            faces.append(([(x, y, z + 1), (x + 1, y, z + 1), (x + 1, y + 1, z + 1), (x, y + 1, z + 1)], 0.62))
        for pts, sh in faces:
            d.polygon([iso(*p) for p in pts], fill=tuple(int(v * sh) for v in c), outline=tuple(int(v * sh * 0.85) for v in c))
    img.save(path)


if __name__ == "__main__":
    pal = write_schem(sys.argv[1])
    n = int((grid != AIR).sum())
    print(f"{sys.argv[1]}: {W}x{H}x{L}, {n} Bloecke, {len(pal)} Blocktypen")
    if len(sys.argv) > 2:
        preview(sys.argv[2])
