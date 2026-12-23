"""Voxel-Bibliothek fuer die ArtifactSMP-Strukturen.

Ein Volumen speichert Paletten-Indizes (uint16). Index 0 = structure_void (Gelaende bleibt),
Index 1 = Luft (wird freigeraeumt). Export als .sgz (gzip):
  b"ASTR1", int32 W,H,L, int32 N, N x (uint16 len + utf8), dann W*H*L uint16 (Index x + z*W + y*W*L).
"""
import gzip
import math
import os
import re
import struct
import subprocess

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
VOID, AIR = 0, 1

# Bloecke, die nicht vorkommen duerfen (wertvoll / Loot)
FORBIDDEN = ("diamond", "netherite", "beacon", "emerald_block", "chest", "spawner", "iron_block", "ancient_debris",
             "trial_spawner", "vault", "shulker_box", "enchanting_table", "lapis_block", "raw_gold", "gold_ore")
GRAVITY = {"sand": "sandstone", "red_sand": "red_sandstone", "gravel": "cobblestone", "suspicious_sand": "sandstone",
           "suspicious_gravel": "cobblestone", "anvil": "stone_bricks"}


def mc(name):
    return name if ":" in name else "minecraft:" + name


class Vol:
    def __init__(self, W, H, L, seed=1):
        self.W, self.H, self.L = W, H, L
        self.a = np.zeros((W, H, L), np.uint16)
        self.pal = [mc("structure_void"), mc("air")]
        self.idx = {p: i for i, p in enumerate(self.pal)}
        self.rng = np.random.default_rng(seed)
        self.X, self.Y, self.Z = np.ogrid[0:W, 0:H, 0:L]
        self.allow = set()      # ausdruecklich erlaubte Bloecke (z.B. Beutetruhen in der Uralten Stadt)
        self.rod = "stone_brick_wall"   # Blitzableiter werden durch diese Mauer ersetzt
        self.fill_slits = True

    # ---------------------------------------------------------------- Paletten
    def b(self, name):
        name = mc(name)
        if name not in self.idx:
            self.idx[name] = len(self.pal)
            self.pal.append(name)
        return self.idx[name]

    def pick(self, spec, shape):
        """spec: 'stone' | [('stone',3),('cobblestone',1)] -> Index-Array"""
        if isinstance(spec, str):
            return np.full(shape, self.b(spec), np.uint16)
        names = [s[0] for s in spec]
        w = np.array([s[1] for s in spec], float)
        ids = np.array([self.b(n) for n in names], np.uint16)
        return ids[self.rng.choice(len(names), size=shape, p=w / w.sum())]

    def fill(self, mask, spec, only=None):
        """mask: bool-Array (broadcastbar). only: None | 'solid' | 'empty' | 'void'"""
        m = np.broadcast_to(mask, self.a.shape)
        if only == "solid":
            m = m & (self.a > AIR)
        elif only == "empty":
            m = m & (self.a <= AIR)
        elif only == "void":
            m = m & (self.a == VOID)
        n = int(m.sum())
        if n:
            self.a[m] = self.pick(spec, n)

    def box(self, x0, y0, z0, x1, y1, z1, spec):
        x0, x1 = sorted((x0, x1)); y0, y1 = sorted((y0, y1)); z0, z1 = sorted((z0, z1))
        x0, y0, z0 = max(x0, 0), max(y0, 0), max(z0, 0)
        x1, y1, z1 = min(x1, self.W - 1), min(y1, self.H - 1), min(z1, self.L - 1)
        if x1 < x0 or y1 < y0 or z1 < z0:
            return
        shp = (x1 - x0 + 1, y1 - y0 + 1, z1 - z0 + 1)
        self.a[x0:x1 + 1, y0:y1 + 1, z0:z1 + 1] = self.pick(spec, shp)

    def set(self, x, y, z, name):
        x, y, z = int(round(x)), int(round(y)), int(round(z))
        if 0 <= x < self.W and 0 <= y < self.H and 0 <= z < self.L:
            self.a[x, y, z] = self.b(name)

    def get(self, x, y, z):
        x, y, z = int(round(x)), int(round(y)), int(round(z))
        if 0 <= x < self.W and 0 <= y < self.H and 0 <= z < self.L:
            return self.pal[self.a[x, y, z]]
        return None

    def is_solid(self, x, y, z):
        return 0 <= x < self.W and 0 <= y < self.H and 0 <= z < self.L and self.a[x, y, z] > AIR

    # ---------------------------------------------------------------- Formen (Masken)
    def dist2(self, cx, cz):
        return np.sqrt((self.X - cx) ** 2.0 + (self.Z - cz) ** 2.0)

    def cyl(self, cx, cz, r, y0, y1, r_in=None):
        d = self.dist2(cx, cz)
        m = (d <= r + 0.35) & (self.Y >= y0) & (self.Y <= y1)
        if r_in is not None:
            m = m & (d > r_in + 0.35)
        return m

    def sphere(self, cx, cy, cz, r, sy=1.0):
        return ((self.X - cx) ** 2 + ((self.Y - cy) / sy) ** 2 + (self.Z - cz) ** 2) <= r * r

    def ybetween(self, y0, y1):
        return (self.Y >= y0) & (self.Y <= y1)

    def rect(self, x0, z0, x1, z1):
        return (self.X >= min(x0, x1)) & (self.X <= max(x0, x1)) & (self.Z >= min(z0, z1)) & (self.Z <= max(z0, z1))

    def line(self, p0, p1, r, spec):
        p0, p1 = np.array(p0, float), np.array(p1, float)
        n = int(np.linalg.norm(p1 - p0) * 2) + 1
        for t in np.linspace(0, 1, n):
            c = p0 + (p1 - p0) * t
            if r <= 0.5:
                self.set(*c, spec if isinstance(spec, str) else spec[0][0])
            else:
                ri = int(math.ceil(r))
                for dx in range(-ri, ri + 1):
                    for dy in range(-ri, ri + 1):
                        for dz in range(-ri, ri + 1):
                            if dx * dx + dy * dy + dz * dz <= r * r:
                                self.set(c[0] + dx, c[1] + dy, c[2] + dz, spec if isinstance(spec, str) else
                                         spec[self.rng.integers(len(spec))][0])

    # ---------------------------------------------------------------- Noise
    def noise2(self, scale, seed, octaves=3):
        rng = np.random.default_rng(seed)
        out = np.zeros((self.W, self.L))
        amp, tot = 1.0, 0.0
        for o in range(octaves):
            s = scale / (2 ** o)
            gw, gl = int(self.W / s) + 3, int(self.L / s) + 3
            g = rng.random((gw, gl))
            xs = np.arange(self.W) / s
            zs = np.arange(self.L) / s
            x0 = np.floor(xs).astype(int); z0 = np.floor(zs).astype(int)
            fx = xs - x0; fz = zs - z0
            fx = fx * fx * (3 - 2 * fx); fz = fz * fz * (3 - 2 * fz)
            a = g[x0][:, z0]; b_ = g[x0 + 1][:, z0]; c = g[x0][:, z0 + 1]; d = g[x0 + 1][:, z0 + 1]
            fxx = fx[:, None]; fzz = fz[None, :]
            v = a * (1 - fxx) * (1 - fzz) + b_ * fxx * (1 - fzz) + c * (1 - fxx) * fzz + d * fxx * fzz
            out += v * amp; tot += amp; amp *= 0.5
        return out / tot

    def noise3(self, scale, seed):
        rng = np.random.default_rng(seed)
        s = scale
        g = rng.random((int(self.W / s) + 3, int(self.H / s) + 3, int(self.L / s) + 3)).astype(np.float32)
        def ax(n):
            v = np.arange(n) / s; i = np.floor(v).astype(int); f = v - i; return i, (f * f * (3 - 2 * f)).astype(np.float32)
        xi, fx = ax(self.W); yi, fy = ax(self.H); zi, fz = ax(self.L)
        out = np.zeros((self.W, self.H, self.L), np.float32)
        for dx in (0, 1):
            wx = (fx if dx else 1 - fx)[:, None, None]
            for dy in (0, 1):
                wy = (fy if dy else 1 - fy)[None, :, None]
                for dz in (0, 1):
                    wz = (fz if dz else 1 - fz)[None, None, :]
                    out += g[np.ix_(xi + dx, yi + dy, zi + dz)] * wx * wy * wz
        return out

    # ---------------------------------------------------------------- Bau-Helfer
    def texture(self, mask, layers, seed=0, scale=6, jitter=0.18, by="y", y0=None, y1=None):
        """Gradient (z.B. dunkel unten -> hell oben) mit Noise-Clustern. layers: Liste von Bloecken in Reihenfolge."""
        m = np.broadcast_to(mask, self.a.shape) & (self.a > AIR)
        if not m.any():
            return
        idx = np.nonzero(m)
        if by == "y":
            ys = idx[1].astype(float)
            lo = ys.min() if y0 is None else y0; hi = ys.max() if y1 is None else y1
            t = (ys - lo) / max(1.0, hi - lo)
        else:
            t = np.zeros(len(idx[0]))
        n = self.noise3(scale, seed)[idx]
        t = np.clip(t + (n - 0.5) * 2 * jitter * 2 + self.rng.normal(0, jitter * 0.4, len(t)), 0, 0.9999)
        ids = np.array([self.b(l) for l in layers], np.uint16)
        self.a[idx] = ids[(t * len(layers)).astype(int)]

    def ruin(self, cx, cy, cz, r, seed=0, sy=1.0, rubble=0.35, rubble_spec=None, floor_y=None):
        """Bricht ein unregelmaessiges Loch (Kugel + Noise) und schuettet Truemmer darunter auf."""
        rr = int(r * 1.6) + 2
        x0, x1 = max(0, int(cx - rr)), min(self.W, int(cx + rr) + 1)
        y0, y1 = max(0, int(cy - rr * sy)), min(self.H, int(cy + rr * sy) + 1)
        z0, z1 = max(0, int(cz - rr)), min(self.L, int(cz + rr) + 1)
        if x1 <= x0 or y1 <= y0 or z1 <= z0:
            return
        sub = self.a[x0:x1, y0:y1, z0:z1]
        X, Y, Z = np.ogrid[x0:x1, y0:y1, z0:z1]
        rng = np.random.default_rng(seed)
        d = np.sqrt((X - cx) ** 2 + ((Y - cy) / sy) ** 2 + (Z - cz) ** 2)
        noise = rng.random(sub.shape) * 0.45 * r + np.sin(X * 0.7 + seed) * 0.12 * r + np.cos(Z * 0.6 + seed) * 0.12 * r
        hole = (d + noise * 0.6 < r) & (sub > AIR)
        removed = sub[hole].copy()
        sub[hole] = AIR
        if rubble > 0 and len(removed):
            cnt = int(len(removed) * rubble)
            spec = rubble_spec
            for i in range(cnt):
                ang = rng.random() * 2 * math.pi; rad = rng.random() ** 0.5 * r * 1.3
                x = int(cx + math.cos(ang) * rad); z = int(cz + math.sin(ang) * rad)
                if not (0 <= x < self.W and 0 <= z < self.L):
                    continue
                y = int(cy if floor_y is None else min(cy, floor_y + 30))
                y = min(y, self.H - 1)
                while y > 0 and self.a[x, y - 1, z] <= AIR:
                    y -= 1
                if y <= 0 or self.a[x, y, z] > AIR:
                    continue
                if floor_y is not None and y < floor_y:
                    continue
                b = self.b(spec[rng.integers(len(spec))]) if spec else removed[rng.integers(len(removed))]
                if re.search(r"candle|carpet|torch|(?<!sea_)lantern|flower|button|_rod|potted", self.pal[self.a[x, y - 1, z]]):
                    continue                             # Truemmer bleiben nicht auf Kerzen und Teppichen liegen
                self.a[x, y, z] = b

    def scatter(self, mask, name, chance, seed=0, need_below_solid=True, need_air=True):
        m = np.broadcast_to(mask, self.a.shape).copy()
        if need_air:
            m &= self.a <= AIR
        if need_below_solid:
            below = np.zeros_like(m)
            below[:, 1:, :] = self.a[:, :-1, :] > AIR
            m &= below
        r = np.random.default_rng(seed).random(self.a.shape) < chance
        m &= r
        self.a[m] = self.b(name)

    def surface_cover(self, mask2d, name, chance=1.0, seed=0, top_only_of=None):
        """Legt auf jede oberste feste Flaeche (Spalte) einen Block (z.B. Schnee) - nur wenn darueber Luft/Void."""
        solid = self.a > AIR
        top = np.where(solid.any(axis=1), self.H - 1 - np.argmax(solid[:, ::-1, :], axis=1), -1)
        r = np.random.default_rng(seed).random((self.W, self.L))
        xs, zs = np.nonzero(mask2d & (top >= 0) & (top < self.H - 1) & (r < chance))
        for x, z in zip(xs, zs):
            y = top[x, z]
            if top_only_of and not any(t in self.pal[self.a[x, y, z]] for t in top_only_of):
                continue
            self.a[x, y + 1, z] = self.b(name)

    def heights(self):
        solid = self.a > AIR
        return np.where(solid.any(axis=1), self.H - 1 - np.argmax(solid[:, ::-1, :], axis=1), -1)

    # ---------------------------------------------------------------- Pruefen + Export
    def close_slits(self, max_w=2, min_run=4):
        """Fuellt schmale Luftspalten (1-2 Bloecke) zwischen massiven Bloecken, die sich mindestens min_run Bloecke
        lang an einer Wand entlang ziehen (z.B. Luecken zwischen Fassade und Fels). Fenster/Tueren bleiben (zu kurz)."""
        thin = ("leaves", "fence", "_wall", "pane", "lantern", "torch", "rod", "carpet", "candle", "petals", "bamboo", "grass",
                "bush", "cobweb", "bars", "button", "ladder", "campfire", "pot", "pickle", "lily", "snow[", "slab", "stairs", "fire",
                "sensor", "shrieker", "vein", "bell", "anvil", "chest", "barrel", "glass", "trapdoor", "door", "lichen", "vine", "water", "lava")
        mass_ids = np.array([i > AIR and not any(t in p for t in thin) for i, p in enumerate(self.pal)])
        mass = mass_ids[self.a]
        keep = getattr(self, "keep_open", None)          # Zellen, die bewusst frei bleiben (Treppenschaechte usw.)
        empty = self.a <= AIR
        if keep is not None:
            empty &= ~keep
        total = 0
        for axis, run_axis in ((0, 2), (2, 0)):
            for w in range(1, max_w + 1):
                lo = np.zeros_like(mass); hi = np.zeros_like(mass)
                # Zelle ist leer, w-1 Nachbarn in +axis leer, davor/dahinter massiv
                ok = empty.copy()
                sl = [slice(None)] * 3
                def sh(arr, k):
                    out = np.zeros_like(arr)
                    src = [slice(None)] * 3; dst = [slice(None)] * 3
                    if k > 0:
                        src[axis] = slice(0, -k); dst[axis] = slice(k, None)
                    else:
                        src[axis] = slice(-k, None); dst[axis] = slice(0, k)
                    out[tuple(dst)] = arr[tuple(src)]
                    return out
                for k in range(1, w):
                    ok &= sh(empty, -k)
                ok &= sh(mass, 1) & sh(mass, -w)
                # Lauflaenge entlang run_axis
                cnt = np.zeros(ok.shape, np.int16)
                k5 = np.ones(min_run, np.int16)
                from numpy.lib.stride_tricks import sliding_window_view
                pad = [(0, 0)] * 3; pad[run_axis] = (min_run - 1, min_run - 1)
                okp = np.pad(ok, pad)
                win = sliding_window_view(okp, min_run, axis=run_axis).all(axis=-1)
                # Zelle liegt in irgendeinem vollen Fenster
                full = np.zeros_like(ok)
                for off in range(min_run):
                    sl2 = [slice(None)] * 3
                    sl2[run_axis] = slice(off, off + ok.shape[run_axis])
                    full |= win[tuple(sl2)]
                full &= ok
                if not full.any():
                    continue
                idx = np.nonzero(full)
                src = list(idx); src[axis] = np.clip(idx[axis] - 1, 0, ok.shape[axis] - 1)
                for k in range(w):
                    cells = list(idx); cells[axis] = np.clip(idx[axis] + k, 0, ok.shape[axis] - 1)
                    self.a[tuple(cells)] = self.a[tuple(src)]
                total += len(idx[0]) * w
                mass = mass_ids[self.a]; empty = self.a <= AIR
                if keep is not None:
                    empty &= ~keep
        return total

    def remove_floating(self, ground, min_keep=300):
        """Entfernt lose/schwebende Bloecke: zusammenhaengende Gruppen, die den Boden (Schichten <= ground) nicht
        beruehren und kleiner als min_keep sind (z.B. Truemmer-Inseln aus dem Verfall)."""
        from scipy import ndimage
        solid = self.a > AIR
        lab, n = ndimage.label(solid, structure=np.ones((3, 3, 3), bool))   # auch diagonal (Treppen-Daecher)
        if n == 0:
            return 0
        grounded = np.zeros(n + 1, bool)
        grounded[np.unique(lab[:, :ground + 1, :])] = True
        # was den Rand der Struktur beruehrt, haengt am Gelaende (z.B. Fels eines Berges)
        for sl in (lab[0], lab[-1], lab[:, :, 0], lab[:, :, -1]):
            grounded[np.unique(sl)] = True
        sizes = np.bincount(lab.ravel(), minlength=n + 1)
        bad = (~grounded) & (sizes < min_keep)
        bad[0] = False
        m = bad[lab]
        cnt = int(m.sum())
        self.a[m] = AIR
        return cnt

    # ------------------------------------------------------------------ Blockklassen fuer die Nachbearbeitung
    NONFULL = ("slab", "stairs", "_wall", "fence", "pane", "_bars", "lantern", "torch", "carpet", "door", "button",
               "pressure_plate", "ladder", "rail", "sign", "banner", "candle", "petals", "flower", "grass", "fern", "bush",
               "sapling", "vine", "lichen", "chain", "rod", "pot", "chest", "campfire", "bell", "anvil", "grindstone",
               "lectern", "cobweb", "water", "lava", "light[", "bed[", "cauldron", "composter", "brewing", "skull", "head",
               "dripleaf", "pickle", "coral_fan", "kelp", "seagrass", "cluster", "bud", "pointed", "vein", "sensor",
               "shrieker", "snow[", "scaffold", "bamboo[", "lily", "mushroom[", "azalea[", "flowering_azalea[", "cactus",
               "sugar_cane", "fire", "end_rod", "hopper", "stonecutter", "enchanting", "frame", "heavy_core", "conduit",
               "decorated_pot", "pumpkin_stem", "air")
    SEETHROUGH = ("glass", "leaves", "ice", "barrier", "honey_block", "slime_block", "spawner")

    def _flags(self):
        n = len(self.pal)
        full = np.zeros(n, bool); opaque = np.zeros(n, bool)
        wall = np.zeros(n, bool); fence = np.zeros(n, bool); pane = np.zeros(n, bool); gate = np.zeros(n, bool)
        for i, p in enumerate(self.pal):
            if i <= AIR:
                continue
            base = p.split("[")[0]
            nf = any(t in p for t in self.NONFULL)
            full[i] = not nf
            opaque[i] = full[i] and not any(t in base for t in self.SEETHROUGH) and "tinted" not in base or ("tinted_glass" in base)
            wall[i] = base.endswith("_wall")
            fence[i] = base.endswith("_fence")
            pane[i] = base.endswith("_pane") or base.endswith("_bars")
            gate[i] = base.endswith("_fence_gate")
        return full, opaque, wall, fence, pane, gate

    def replace_rods(self):
        rods = [i for i, p in enumerate(self.pal) if "lightning_rod" in p]
        if rods:
            wall = mc(self.rod) + "[east=none,north=none,south=none,west=none,up=true,waterlogged=false]"
            self.a[np.isin(self.a, rods)] = self.b(wall)

    def connect_blocks(self):
        """Mauern, Zaeune, Scheiben und Gitter verbinden sich wie im Spiel (der Bau setzt Bloecke ohne Physik, sonst
        stehen nur einzelne Pfosten da)."""
        full, opaque, wall, fence, pane, gate = self._flags()
        fam = {}
        for i, p in enumerate(self.pal):
            if fence[i]:
                fam[i] = "nether" if "nether" in p else "wood"
        kinds = np.where(wall, 1, np.where(fence, 2, np.where(pane, 3, 0)))
        pos = np.argwhere(kinds[self.a] > 0)
        changed = 0
        dirs = (("north", 0, -1), ("south", 0, 1), ("west", -1, 0), ("east", 1, 0))
        cache = {}
        for (x, y, z) in pos:
            i = int(self.a[x, y, z]); k = kinds[i]
            p = self.pal[i]; base = p.split("[")[0]
            wl = "waterlogged=true" in p
            con = {}
            if len(full) < len(self.pal):
                full, opaque, wall, fence, pane, gate = self._flags()
                for ii, pp in enumerate(self.pal):
                    if fence[ii]:
                        fam[ii] = "nether" if "nether" in pp else "wood"
            for (nm, dx, dz) in dirs:
                xx, zz = x + dx, z + dz
                if not (0 <= xx < self.W and 0 <= zz < self.L):
                    con[nm] = False; continue
                j = int(self.a[xx, y, zz])
                if k == 1:
                    c = wall[j] or full[j] or pane[j] or gate[j]
                elif k == 2:
                    c = (fence[j] and fam.get(j) == fam.get(i)) or full[j] or gate[j]
                else:
                    c = pane[j] or full[j] or wall[j]
                con[nm] = bool(c)
            if k == 1:
                above = int(self.a[x, y + 1, z]) if y + 1 < self.H else 0
                if above >= len(full):
                    full, opaque, wall, fence, pane, gate = self._flags()
                straight = (con["north"] and con["south"] and not con["east"] and not con["west"]) or \
                           (con["east"] and con["west"] and not con["north"] and not con["south"])
                up = (not straight) or above > AIR
                tall = full[above] or wall[above]
                st = lambda c: ("tall" if tall else "low") if c else "none"
                name = f"{base}[east={st(con['east'])},north={st(con['north'])},south={st(con['south'])},up={'true' if up else 'false'},waterlogged={'true' if wl else 'false'},west={st(con['west'])}]"
            else:
                tf = lambda c: "true" if c else "false"
                name = f"{base}[east={tf(con['east'])},north={tf(con['north'])},south={tf(con['south'])},waterlogged={'true' if wl else 'false'},west={tf(con['west'])}]"
            if name != p:
                self.a[x, y, z] = self.b(name); changed += 1
        return changed

    def remove_unsupported(self):
        """Entfernt duenne Deko-Bloecke ohne Halt (Mauern/Zaeune/Teppiche/Kerzen/Toepfe ... ueber Luft)."""
        full, opaque, wall, fence, pane, gate = self._flags()
        need = np.zeros(len(self.pal), bool)
        for i, p in enumerate(self.pal):
            base = p.split("[")[0]
            if wall[i] or fence[i] or any(t in base for t in ("carpet", "candle", "flower_pot", "potted_", "decorated_pot",
                                                                "campfire", "pressure_plate", "rail", "pickle", "anvil", "lectern",
                                                                "cauldron", "brewing", "_bed", "chest", "barrel", "bell", "grindstone[face=floor")):
                need[i] = True
        total = 0
        for _ in range(12):
            m = need[self.a]
            below = np.zeros_like(m); below[:, 1:, :] = self.a[:, :-1, :] > AIR
            # Wasser traegt nichts
            wat = np.array(["water" in p and "waterlogged" not in p for p in self.pal])
            below[:, 1:, :] &= ~wat[self.a[:, :-1, :]]
            above = np.zeros_like(m); above[:, :-1, :] = full[self.a[:, 1:, :]] | ((wall | fence)[self.a[:, 1:, :]])
            hang = (wall | fence)[self.a] & above            # an der Decke haengende Zaunpfosten/Mauern
            # waagerecht an etwas Festem verbundene Zaeune/Mauern (Gelaender an Waenden)
            side = np.zeros_like(m)
            for (dx, dz) in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                sh = np.zeros_like(m)
                xs = slice(max(0, dx), self.W + min(0, dx)); xd = slice(max(0, -dx), self.W + min(0, -dx))
                zs = slice(max(0, dz), self.L + min(0, dz)); zd = slice(max(0, -dz), self.L + min(0, -dz))
                sh[xd, :, zd] = full[self.a[xs, :, zs]]
                side |= sh
            side &= (wall | fence)[self.a]
            bad = m & ~below & ~hang & ~side
            cnt = int(bad.sum())
            if cnt == 0:
                break
            self.a[bad] = AIR
            total += cnt
        return total

    def close_pillar_gaps(self, min_run=4):
        """Ein Pfeiler, der mit 1 Block Luft neben einer Wand steht, wird mit der Wand verbunden."""
        full, opaque, wall, fence, pane, gate = self._flags()
        F = full[self.a]
        E = self.a <= AIR
        keep = getattr(self, "keep_open", None)
        if keep is not None:
            E = E & ~keep
        total = 0
        for (ax, bx) in ((0, 2), (2, 0)):
            def sh(arr, k, axis):
                out = np.zeros_like(arr)
                src = [slice(None)] * 3; dst = [slice(None)] * 3
                if k > 0:
                    src[axis] = slice(0, -k); dst[axis] = slice(k, None)
                else:
                    src[axis] = slice(-k, None); dst[axis] = slice(0, arr.shape[axis] + k)
                out[tuple(dst)] = arr[tuple(src)]
                return out
            for sgn in (1, -1):
                # Pfeiler auf Seite -sgn, Wand auf Seite +sgn
                P = sh(F, sgn, ax)                    # Zelle c-sgn ist fest
                Wl = sh(F, -sgn, ax)                  # Zelle c+sgn ist fest
                P_iso = sh(E, 2 * sgn, ax) & sh(sh(E, 1, bx), sgn, ax) & sh(sh(E, -1, bx), sgn, ax)
                cand = E & P & Wl & P_iso & sh(E, 1, bx) & sh(E, -1, bx)
                # senkrechte Laenge >= min_run
                run = cand.copy()
                for k in range(1, min_run):
                    run_up = np.zeros_like(cand); run_up[:, :-k, :] = cand[:, k:, :]
                    run &= run_up
                full_run = run.copy()
                for k in range(1, min_run):
                    tmp = np.zeros_like(cand); tmp[:, k:, :] = run[:, :-k, :]
                    full_run |= tmp
                full_run &= cand
                idx = np.nonzero(full_run)
                if len(idx[0]) == 0:
                    continue
                srcx = list(idx); srcx[ax] = idx[ax] - sgn
                self.a[idx] = self.a[tuple(srcx)]
                total += len(idx[0])
                F = full[self.a]; E = self.a <= AIR
                if keep is not None:
                    E = E & ~keep
        return total

    LIGHT_SRC = (("soul_lantern", 10), ("sea_lantern", 15), ("lantern", 15), ("soul_torch", 10), ("redstone_torch", 7),
                 ("torch", 14), ("soul_campfire[", 10), ("campfire[", 15), ("glowstone", 15), ("shroomlight", 15),
                 ("froglight", 15), ("jack_o_lantern", 15), ("end_rod", 14), ("lava", 15), ("magma_block", 3),
                 ("sea_pickle", 9), ("glow_lichen", 7), ("sculk_catalyst", 6), ("crying_obsidian", 10), ("fire", 15),
                 ("amethyst_cluster", 5), ("copper_bulb", 12), ("beacon", 15), ("conduit", 15), ("enchanting_table", 7))

    def block_light(self):
        full, opaque, wall, fence, pane, gate = self._flags()
        emit = np.zeros(len(self.pal), np.int16)
        for i, p in enumerate(self.pal):
            if p.startswith("minecraft:light["):
                lv = int(p.split("level=")[1].split(",")[0].split("]")[0]); emit[i] = lv; continue
            for (t, lv) in self.LIGHT_SRC:
                if t in p:
                    if ("campfire" in t or "copper_bulb" in t) and "lit=false" in p:
                        break
                    if t == "sea_pickle":
                        lv = 0 if "waterlogged=false" in p else 3 + 3 * int(p.split("pickles=")[1][0])
                    emit[i] = lv; break
            if "candle" in p and "lit=true" in p and "cake" not in p:
                emit[i] = 3 * int(p.split("candles=")[1][0]) if "candles=" in p else 3
        L = emit[self.a].astype(np.int16)
        T = ~opaque[self.a]
        for _ in range(15):
            M = L.copy()
            M[1:] = np.maximum(M[1:], L[:-1] - 1); M[:-1] = np.maximum(M[:-1], L[1:] - 1)
            M[:, 1:] = np.maximum(M[:, 1:], L[:, :-1] - 1); M[:, :-1] = np.maximum(M[:, :-1], L[:, 1:] - 1)
            M[:, :, 1:] = np.maximum(M[:, :, 1:], L[:, :, :-1] - 1); M[:, :, :-1] = np.maximum(M[:, :, :-1], L[:, :, 1:] - 1)
            M = np.where(T, M, emit[self.a])
            if (M == L).all():
                break
            L = M
        return L

    def light_everything(self, exclude_cols=(), spacing=9, rounds=10):
        """Nirgends in der Struktur soll ein Monster spawnen koennen: auf jeder begehbaren Flaeche (Luft ueber
        festem Block, 2 Bloecke Platz) muss Blocklicht > 0 sein. Wo es dunkel ist, kommen unsichtbare Lichtbloecke hin."""
        lb = self.b("light[level=15,waterlogged=false]")
        full, opaque, wall, fence, pane, gate = self._flags()
        spawn_floor = opaque.copy()
        for i, p in enumerate(self.pal):
            if "type=top" in p or ("stairs" in p and "half=top" in p):
                spawn_floor[i] = True
            if any(t in p for t in ("magma_block", "bedrock", "barrier")):
                spawn_floor[i] = False
        placed = 0
        for _ in range(rounds):
            L = self.block_light()
            A = self.a == AIR
            S = np.zeros_like(A)
            S[:, 1:-1, :] = A[:, 1:-1, :] & A[:, 2:, :] & spawn_floor[self.a[:, :-2, :]]
            S &= L == 0
            for (cx, cz) in exclude_cols:
                S[cx, :, cz] = False
            idx = np.argwhere(S)
            if len(idx) == 0:
                break
            taken = set()
            for (x, y, z) in idx:
                key = (x // spacing, y // spacing, z // spacing)
                if key in taken:
                    continue
                taken.add(key)
                self.a[x, y, z] = lb
                placed += 1
        return placed

    def fix_lanterns(self, max_chain=8):
        """Keine schwebenden Laternen: stehende brauchen festen Block darunter, haengende einen darueber (sonst Kette
        nach oben bis zur Decke). Was nirgends Halt findet, wird umgedreht oder entfernt."""
        nonsolid = ("lantern", "torch", "carpet", "cobweb", "vine", "bush", "grass", "fern", "petals", "candle", "button",
                    "ladder", "sapling", "flower", "water", "lava", "fire", "rail", "pressure_plate", "sign", "banner", "vein")
        solid = np.array([i > AIR and not any(t in p for t in nonsolid) for i, p in enumerate(self.pal)])
        fixed = 0
        for i, p in list(enumerate(self.pal)):
            if "lantern" not in p or "sea_lantern" in p:
                continue
            base = p.split("[")[0]
            for (x, y, z) in np.argwhere(self.a == i):
                hang = "hanging=true" in p
                below = solid[self.a[x, y - 1, z]] if y > 0 else False
                above = solid[self.a[x, y + 1, z]] if y + 1 < self.H else False
                if (hang and above) or (not hang and below):
                    continue
                fixed += 1
                if hang and below:
                    self.a[x, y, z] = self.b(base + "[hanging=false,waterlogged=false]"); continue
                if not hang and above:
                    self.a[x, y, z] = self.b(base + "[hanging=true,waterlogged=false]"); continue
                top = None
                for k in range(1, max_chain + 1):
                    yy = y + k
                    if yy >= self.H:
                        break
                    if solid[self.a[x, yy, z]]:
                        top = yy; break
                    if self.a[x, yy, z] > AIR:
                        break
                if top is not None:
                    self.a[x, y + 1:top, z] = self.b("iron_chain[axis=y,waterlogged=false]")
                    self.a[x, y, z] = self.b(base + "[hanging=true,waterlogged=false]")
                else:
                    self.a[x, y, z] = AIR
        return fixed

    def cleanup_plants(self):
        """Pflanzen/Kerzen/Laternen o.ae. ohne passenden Halt darunter entfernen (keine schwebenden Graeser)."""
        need_soil = ("short_grass", "tall_grass", "fern", "dead_bush", "pink_petals", "sapling", "flower", "poppy", "dandelion", "bamboo[")
        soils = [i for i, p in enumerate(self.pal) if any(k in p for k in ("grass_block", "dirt", "podzol", "moss_block", "sand", "terracotta", "mud", "bamboo[", "rooted"))]
        removed = 0
        for i, p in enumerate(self.pal):
            base = p.split("[")[0]
            if any(k in p for k in need_soil) or base in ("minecraft:azalea", "minecraft:flowering_azalea", "minecraft:sugar_cane"):
                m = self.a == i
                below = np.zeros_like(m)
                below[:, 1:, :] = np.isin(self.a[:, :-1, :], soils + ([i] if "sugar_cane" in p else []))
                bad = m & ~below
                removed += int(bad.sum())
                self.a[bad] = AIR
        return removed

    def finalize(self):
        snow = [i for i, p in enumerate(self.pal) if p.startswith("minecraft:snow[")]
        if snow:
            self.a[np.isin(self.a, snow)] = AIR       # keine Schneeschichten (sahen komisch aus / schmelzen)
        rods = [i for i, p in enumerate(self.pal) if "lightning_rod" in p]
        if rods:
            wall = mc(self.rod) + "[east=none,north=none,south=none,west=none,up=true,waterlogged=false]"
            self.a[np.isin(self.a, rods)] = self.b(wall)
        # Schwerkraftbloecke ohne Halt ersetzen
        for i, p in enumerate(self.pal):
            short = p.split(":")[1].split("[")[0]
            if short in GRAVITY or short.endswith("concrete_powder"):
                m = self.a == i
                below = np.ones_like(m)
                below[:, 1:, :] = self.a[:, :-1, :] > AIR
                bad = m & ~below
                bad[:, 0, :] = False
                if bad.any():
                    self.a[bad] = self.b(GRAVITY.get(short, "stone"))
            for f in FORBIDDEN:
                if f in short and short not in self.allow and (self.a == i).any():
                    raise ValueError(f"verbotener Block: {p}")
        gold = int((self.a == self.idx.get("minecraft:gold_block", -1)).sum()) if "minecraft:gold_block" in self.idx else 0
        return gold

    def save(self, path, require_gold=True):
        gold = self.finalize()
        if require_gold and gold != 1:
            raise ValueError(f"{path}: {gold} Goldbloecke (genau 1 erwartet)")
        # unbenutzte Palette entfernen
        used = np.unique(self.a)
        remap = np.zeros(len(self.pal), np.uint16)
        pal = []
        for u in [0, 1] + [int(u) for u in used if u > 1]:
            remap[u] = len(pal); pal.append(self.pal[u])
        data = remap[self.a].transpose(1, 2, 0).astype("<u2").tobytes()
        out = bytearray(b"ASTR1")
        out += struct.pack(">iiii", self.W, self.H, self.L, len(pal))
        for p in pal:
            e = p.encode(); out += struct.pack(">H", len(e)) + e
        out += data
        with gzip.open(path, "wb", compresslevel=9) as f:
            f.write(bytes(out))
        if require_gold:
            g = np.argwhere(self.a == self.idx["minecraft:gold_block"])[0]
            above = self.a[g[0], g[1] + 1:, g[2]]
            if (above > AIR).any():
                raise ValueError(f"{path}: ueber dem Goldblock ist kein freier Himmel")
        return os.path.getsize(path), len(pal)

    # ---------------------------------------------------------------- Vorschau
    def render(self, path, size=900, az=45, el=35, clip=None, water_below=None, scale=None):
        cols = np.zeros((256, 3), np.uint8)
        lut = np.zeros(len(self.pal), np.uint8)
        for i, p in enumerate(self.pal):
            if i <= AIR:
                continue
            ci = min(254, i)
            cols[ci] = color_of(p)
            lut[i] = ci
        v = lut[self.a]
        if water_below is not None:
            w = (self.a <= AIR) & (self.Y < water_below)
            v[np.broadcast_to(w, v.shape)] = 255
        tmp = path + ".bin"
        with open(tmp, "wb") as f:
            f.write(struct.pack("<iiii", self.W, self.H, self.L, 256))
            f.write(cols.tobytes())
            f.write(v.transpose(1, 2, 0).tobytes())
        exe = os.path.join(HERE, "render")
        if not os.path.exists(exe) or os.path.getmtime(exe) < os.path.getmtime(exe + ".c"):
            subprocess.run(["gcc", "-O3", "-march=native", "-ffast-math", "-o", exe, exe + ".c", "-lm"], check=True)
        diag = math.sqrt(self.W ** 2 + self.H ** 2 + self.L ** 2)
        s = scale or diag * 1.02 / size
        args = [exe, tmp, path + ".ppm", str(size), str(int(size * 0.8)), str(s), str(az), str(el)]
        if clip:
            args += [str(clip[0]), str(clip[1])]
        subprocess.run(args, check=True)
        from PIL import Image
        Image.open(path + ".ppm").save(path)
        os.remove(path + ".ppm"); os.remove(tmp)


COLORS = {
    "stone_bricks": (122, 121, 122), "mossy_stone_bricks": (105, 118, 92), "cracked_stone_bricks": (112, 110, 110),
    "stone": (125, 125, 125), "cobblestone": (115, 115, 115), "andesite": (136, 136, 137), "tuff": (108, 109, 102),
    "deepslate": (80, 80, 82), "cobbled_deepslate": (77, 77, 80), "deepslate_bricks": (70, 70, 71),
    "deepslate_tiles": (54, 54, 55), "polished_deepslate": (72, 72, 73), "snow_block": (249, 254, 254),
    "snow": (249, 254, 254), "packed_ice": (141, 180, 250), "blue_ice": (116, 167, 253), "ice": (145, 183, 253),
    "calcite": (223, 224, 220), "diorite": (188, 188, 188), "polished_diorite": (192, 193, 194),
    "quartz": (235, 229, 222), "sandstone": (216, 203, 155), "cut_sandstone": (217, 206, 159),
    "smooth_sandstone": (223, 214, 170), "chiseled_sandstone": (216, 203, 155), "sand": (219, 207, 163),
    "red_sandstone": (186, 99, 29), "red_sand": (190, 102, 33), "terracotta": (152, 94, 67),
    "basalt": (81, 81, 86), "blackstone": (42, 36, 41), "polished_blackstone": (53, 48, 56),
    "magma_block": (142, 63, 31), "lava": (230, 110, 20), "obsidian": (15, 10, 24), "crying_obsidian": (40, 10, 70),
    "bone_block": (229, 225, 207), "prismarine": (99, 156, 151), "dark_prismarine": (51, 91, 75),
    "prismarine_bricks": (99, 171, 158), "sea_lantern": (172, 199, 190), "sculk": (12, 29, 36),
    "sculk_catalyst": (20, 60, 70), "sculk_sensor": (10, 70, 85), "sculk_shrieker": (190, 190, 160),
    "reinforced_deepslate": (80, 82, 78), "soul_lantern": (80, 200, 220), "lantern": (250, 200, 100),
    "soul": (70, 190, 200), "cherry_leaves": (229, 172, 194), "cherry_log": (54, 33, 44), "cherry_planks": (226, 178, 172),
    "cherry_wood": (54, 33, 44), "dark_oak": (66, 43, 20), "spruce": (100, 70, 40), "crimson": (101, 48, 70),
    "mangrove": (117, 54, 48), "red_terracotta": (143, 61, 46), "white_concrete": (207, 213, 214),
    "grass_block": (95, 150, 60), "dirt": (134, 96, 67), "moss": (89, 109, 45), "water": (40, 90, 170),
    "copper": (192, 107, 79), "exposed_copper": (161, 125, 103), "weathered_copper": (108, 153, 110),
    "oxidized_copper": (82, 162, 132), "tuff_bricks": (98, 102, 92), "polished_tuff": (97, 104, 99),
    "chiseled_tuff": (90, 95, 88), "lightning_rod": (200, 110, 80), "gold_block": (246, 208, 61),
    "glass": (190, 220, 235), "end_rod": (240, 240, 230), "froglight": (245, 230, 220), "glowstone": (250, 210, 140),
    "shroomlight": (240, 146, 70), "amethyst": (133, 97, 191), "mud_bricks": (137, 104, 79),
    "packed_mud": (142, 106, 79), "oak": (162, 130, 78), "birch": (192, 175, 121), "bamboo": (193, 173, 80),
    "smooth_stone": (158, 158, 158), "polished_andesite": (132, 134, 133), "granite": (149, 103, 85),
    "dripstone": (134, 107, 92), "iron_bars": (140, 140, 140), "cobweb": (220, 220, 220), "lily_pad": (32, 128, 48),
    "pink_petals": (240, 170, 200), "azalea": (95, 120, 50), "candle": (230, 220, 180), "brick": (150, 97, 83),
    "nether_brick": (44, 21, 26), "gilded_blackstone": (56, 43, 38), "resin": (210, 100, 30), "pale": (220, 220, 210),
    "chiseled_stone_bricks": (119, 118, 119), "purpur": (169, 125, 169), "barrel": (110, 80, 50),
    "smithing": (60, 60, 70), "blast_furnace": (100, 100, 100), "furnace": (110, 110, 110), "campfire": (240, 140, 50),
    "white_wool": (233, 236, 236), "red_wool": (160, 39, 34), "cyan": (21, 119, 136), "light_blue": (58, 175, 217),
    "lapis": (30, 67, 140), "glow_lichen": (112, 131, 121), "mud": (60, 57, 60), "light_gray": (142, 142, 135),
    "gray": (62, 68, 71), "black": (20, 21, 25), "red": (142, 32, 32), "orange": (224, 97, 0), "yellow": (240, 175, 21),
    "purple": (100, 31, 156), "blue": (44, 46, 143), "brown": (96, 59, 31), "green": (73, 91, 36), "lime": (94, 168, 24),
    "gravel": (131, 127, 126), "coarse_dirt": (119, 85, 59), "smooth_basalt": (72, 72, 78), "hay": (166, 136, 38),
    "light_blue_glazed": (95, 165, 209), "coral": (200, 90, 140), "tube_coral": (49, 87, 207), "quartz_pillar": (235, 230, 222),
    "sea_pickle": (100, 110, 50), "pink": (213, 101, 142), "magenta": (169, 48, 159), "white": (233, 236, 236),
}


def color_of(name):
    n = name.split(":")[1].split("[")[0]
    if "copper" in n and "lightning" not in n:
        base = (82, 162, 132) if "oxidized" in n else (108, 153, 110) if "weathered" in n else (161, 125, 103) if "exposed" in n else (192, 107, 79)
        if "grate" in n:
            base = tuple(int(c * 0.75) for c in base)
        if "bulb" in n:
            base = (250, 200, 120)
        return base
    if n in COLORS:
        return COLORS[n]
    best = None
    for k, c in COLORS.items():
        if k in n and (best is None or len(k) > len(best[0])):
            best = (k, c)
    return best[1] if best else (180, 120, 200)


# --------------------------------------------------------------------------- Stufen/Treppen-Helfer
def stair(block, facing, half="bottom", shape="straight"):
    return f"{block}_stairs[facing={facing},half={half},shape={shape},waterlogged=false]"


def slab(block, typ="bottom"):
    return f"{block}_slab[type={typ},waterlogged=false]"


def facing_out(dx, dz):
    """Richtung nach aussen fuer Treppen an einer Kante."""
    if abs(dx) >= abs(dz):
        return "east" if dx > 0 else "west"
    return "south" if dz > 0 else "north"


def opp(f):
    return {"north": "south", "south": "north", "east": "west", "west": "east"}[f]


def underpin(v, y_from, spec, region=None, max_depth=200):
    """Fuellt unter schwebenden Bauteilen (ab y_from) bis zum naechsten festen Block auf (Fundamente)."""
    solid = v.a > AIR
    for x in range(v.W):
        for z in range(v.L):
            if region is not None and not region[x, z]:
                continue
            col = v.a[x, :, z]
            ys = np.nonzero(col[y_from:] > AIR)[0]
            if not len(ys):
                continue
            y = y_from + ys[0]
            k = y - 1; n = 0
            while k >= 0 and col[k] == VOID and n < max_depth:
                k -= 1; n += 1
            if n and (k < 0 or col[k] > AIR):
                v.a[x, k + 1:y, z] = v.pick(spec, y - k - 1) if not isinstance(spec, str) else v.b(spec)
