"""Rundflug-Video, ein Abschnitt pro Job.
mode=bench : nur Client starten und messen, wie schnell er in 2560x1440 (mit Shader) rendert.
mode=render: Strukturen wie mit /astructure place auto planen, die eigene Struktur bauen (fehlende an vorgegebene
             Koordinaten), Altar setzen, Kamera folgt dem Weg vom Eingang bis zur Waffe, 2 s Halt; Bild fuer Bild
             aufgenommen (Spielzeit per /tick freeze + step synchron zum Video -> normale Geschwindigkeit).
Aufruf: video.py <server> <structures-dir> <out> <mode> <sid> <part> <parts>"""
import gzip
import json
import math
import os
import re
import struct
import subprocess
import sys
import time

import numpy as np

SRV, SDIR, OUT, MODE, SID, PART, PARTS = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5], int(sys.argv[6]), int(sys.argv[7])
os.makedirs(OUT, exist_ok=True)
LOG = os.path.join(SRV, "server.log")
NAME = "Kamera"
W_, H_ = 2560, 1440
FPS = 30
FRAME_WAIT = float(os.environ.get("FRAME_WAIT", "1.5"))
report = []
WEAPON = {"frost_scythe": "frost_scythe", "dragons_crossbow": "dragons_crossbow", "poseidons_trident": "poseidons_trident",
          "shadow_blade": "shadow_blade", "blood_moon_katana": "blutmond_katana", "thunder_hammer": "donnerhammer",
          "chronos_zepter": "chronos_zepter", "bergspalter": "bergspalter"}
# Ersatz-Koordinaten (Biom-Karte des Seeds), falls die automatische Planung keinen Platz findet
FALLBACK = {"thunder_hammer": (102, 3018), "chronos_zepter": (-2826, 786), "poseidons_trident": (2160, -2656),
            "dragons_crossbow": (2598, 1298), "bergspalter": (2860, -432)}


def say(msg):
    print(msg, flush=True)
    report.append(str(msg))
    open(os.path.join(OUT, f"bericht_{SID or MODE}_{PART}.txt"), "w").write("\n".join(report) + "\n")


def log_text():
    try:
        return open(LOG, encoding="utf-8", errors="replace").read()
    except FileNotFoundError:
        return ""


def wait_log(pattern, timeout, start=0):
    end = time.time() + timeout
    while time.time() < end:
        m = re.search(pattern, log_text()[start:])
        if m:
            return m
        time.sleep(2)
    return None


server = subprocess.Popen(["java", "-Xmx6G", "-jar", "purpur.jar", "--nogui"], cwd=SRV, stdin=subprocess.PIPE,
                          stdout=open(LOG, "w"), stderr=subprocess.STDOUT)


def console(cmd, pause=0.3):
    server.stdin.write((cmd + "\n").encode())
    server.stdin.flush()
    if pause:
        time.sleep(pause)


def stop_all(code=0):
    try:
        console("stop", 0)
        server.wait(120)
    except Exception:
        server.kill()
    sys.exit(code)


if not wait_log(r"Done \(", 900):
    say("FEHLER: Server startet nicht"); stop_all(1)
time.sleep(5)

manifest = json.load(open(os.path.join(SDIR, "structures.json")))
name2id = {d["name"]: k for k, d in manifest.items()}


def load_sgz(path):
    b = gzip.open(path).read()
    W, H, L, N = struct.unpack(">iiii", b[5:21]); o = 21; pal = []
    for _ in range(N):
        n, = struct.unpack(">H", b[o:o + 2]); pal.append(b[o + 2:o + 2 + n].decode()); o += 2 + n
    a = np.frombuffer(b[o:], "<u2").reshape(H, L, W).transpose(2, 0, 1)
    return a, pal


def read_sites():
    import yaml
    p = os.path.join(SRV, "plugins", "ArtifactSMP-plugin", "structures", "sites.yml")
    return (yaml.safe_load(open(p)) or {}).get("sites", {}) if os.path.exists(p) else {}


# ---------------------------------------------------------------------- Struktur(en) planen und bauen
site = None
if MODE == "render":
    n0 = len(log_text())
    console("astructure plan")
    wait_log(r"geplant bei|kein passendes", 900, n0)
    time.sleep(40)
    for line in re.findall(r"ArtifactSMP-Structures\]:? (.*(?:geplant bei|kein passendes)[^\n]*)", log_text()[n0:]):
        say(line)
    sites = read_sites()
    name = manifest[SID]["name"]
    if SID == "frost_scythe":
        # nicht bei ~650/-400, sondern weiter noerdlich in einer anderen Verschneiten Taiga
        target = None
        for zstart in (-1500, -1900, -2400):
            n1 = len(log_text())
            console(f"execute positioned 650 100 {zstart} run locate biome minecraft:snowy_taiga")
            m = wait_log(r"snowy_taiga is at \[(-?\d+), [^,]+, (-?\d+)\]", 120, n1)
            if m and int(m.group(2)) < -900:
                target = (int(m.group(1)), int(m.group(2)) - 60); break
        if target is None:
            target = (650, -1500)
        say(f"Frost Citadel nach Norden verschoben: {target}")
        n1 = len(log_text())
        console(f"astructure place frost_scythe {target[0]} {target[1]}")
    elif SID in sites and not sites[SID].get("built"):
        n1 = len(log_text())
        console(f"astructure build {SID}")
    else:
        fx, fz = FALLBACK.get(SID, (0, 0))
        say(f"{name}: automatisch kein Platz -> Koordinaten aus der Karte {fx} {fz}")
        n1 = len(log_text())
        console(f"astructure place {SID} {fx} {fz}")
    if not wait_log(re.escape(name) + r"[^\n]*fertig gebaut", 60 * 60, n1):
        say("FEHLER: Bau nicht fertig"); stop_all(1)
    time.sleep(5)
    site = read_sites()[SID]
    say(f"gebaut: {site}")

# ---------------------------------------------------------------------- Kamerapfad
frames = []          # (cam(x,y,z), target(x,y,z), tick_step)
if MODE == "render":
    d = manifest[SID]
    sx_, sy_, sz_ = d["size"]
    ox, oz = site["x"] - sx_ // 2, site["z"] - sz_ // 2
    oy = site["y0"]
    # echte Welt rund um die Struktur scannen (inkl. Gelaende, Baeume, Berge) -> Kamera weicht allem aus
    py0s = site.get("pieces_y0") or [oy]
    sy0 = min([oy] + py0s) - 6
    sy1 = min(318, max([oy + sy_] + [y + 60 for y in py0s]) + 30)
    M = 10
    n1 = len(log_text())
    console(f"astructure scan {ox - M} {sy0} {oz - M} {ox + sx_ + M} {sy1} {oz + sz_ + M}")
    if not wait_log(r"Scan fertig", 300, n1):
        say("FEHLER: Scan fehlgeschlagen"); stop_all(1)
    sb = gzip.open(os.path.join(SRV, "plugins", "ArtifactSMP-plugin", "structures", "scan.bin.gz")).read()
    WX0, WY0, WZ0, NX, NY, NZ = struct.unpack(">iiiiii", sb[:24])
    wmask = np.frombuffer(sb[24:], np.uint8).reshape(NX, NY, NZ)
    say(f"Scan: {NX}x{NY}x{NZ} ab {WX0} {WY0} {WZ0}")

    def solid_w(wx, wy, wz):
        i, j, k_ = wx - WX0, wy - WY0, wz - WZ0
        if 0 <= i < NX and 0 <= j < NY and 0 <= k_ < NZ:
            return wmask[i, j, k_] in (1, 3)                   # fest oder Lava
        return False

    def is_solid(lx, ly, lz):
        return solid_w(ox + lx, oy + ly, oz + lz)

    def blocked(x, y, z, r=0.35):
        """Kamera-Box (lokal, Mitte des Blocks = +0.5) steckt in einem festen Block?"""
        return any(is_solid(int(math.floor(x + 0.5 + ddx)), int(math.floor(y + ddy)), int(math.floor(z + 0.5 + ddz)))
                   for ddx in (-r, r) for ddz in (-r, r) for ddy in (-0.3, 0.3))

    def walk_y(lx, lz, hint):
        lx, lz = int(round(lx)), int(round(lz))
        for y in list(range(int(hint), int(hint) + 7)) + list(range(int(hint) - 1, int(hint) - 12, -1)):
            if is_solid(lx, y - 1, lz) and not is_solid(lx, y, lz) and not is_solid(lx, y + 1, lz):
                return y
        return hint

    tour = d["tour"]
    pts = []
    for (p, q) in zip(tour, tour[1:]):
        n = max(1, int(math.dist((p[0], p[2]), (q[0], q[2]))))
        for k in range(n):
            t = k / n
            pts.append((p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t, p[2] + (q[2] - p[2]) * t))
    pts.append(tuple(tour[-1]))
    ys = np.array([walk_y(x, z, h) for (x, h, z) in pts], float)
    k = 7
    ys_s = np.convolve(np.pad(ys, k, mode="edge"), np.ones(2 * k + 1) / (2 * k + 1), mode="same")[k:-k]
    walk = [(x, max(y0, y1), z) for (x, _, z), y0, y1 in zip(pts, ys, ys_s)]

    def free_h(x, y, z):
        """freie Kamerahoehe nahe 2.4 ueber dem Weg (erst hoeher suchen, dann tiefer)"""
        # naechste freie Hoehe; lieber durch Tore/Tueren hindurch (etwas tiefer) als ueber Daecher hinweg
        for h in sorted([1.4 + 0.2 * i for i in range(46)], key=lambda h: abs(h - 2.4) * (1.0 if h < 2.4 else 1.4)):
            if not blocked(x, y + h, z):
                return y + h
        return y + 2.4

    cams = [(x, free_h(x, y, z), z) for (x, y, z) in walk]
    if SID == "dragons_crossbow":
        # am Vulkanhang nicht an der Felswand kleben: weiter nach aussen und etwas hoeher (Blick auf Hang + Landschaft)
        gl = (site["gold"]["x"] - ox, site["gold"]["z"] - oz)
        out_ = []
        for (x, y, z) in cams:
            vx, vz = x - gl[0], z - gl[1]; r = math.hypot(vx, vz)
            w = min(1.0, max(0.0, (r - 16) / 8.0)); w = w * w * (3 - 2 * w)
            q = (x + vx / max(r, 1e-6) * 4.5 * w, y + 2.0 * w, z + vz / max(r, 1e-6) * 4.5 * w)
            out_.append(q if not blocked(*q) else (x, y, z))
        cams = out_
    # Abstand halten: von nahen festen Bloecken (Felswand, Berg, Mauern) seitlich weg- und nach oben druecken
    R = 3
    pushed = []
    for (x, y, z) in cams:
        fx = fz = fy = 0.0
        for dx in range(-R, R + 1):
            for dz in range(-R, R + 1):
                for dy in (-1, 0, 1):
                    dd = math.sqrt(dx * dx + dz * dz + dy * dy)
                    if dd == 0 or dd > R:
                        continue
                    if is_solid(int(round(x + dx)), int(math.floor(y + dy)), int(round(z + dz))):
                        wgt = (R + 0.5 - dd) / (R + 0.5)
                        fx -= dx / dd * wgt; fz -= dz / dd * wgt; fy -= dy / dd * wgt
        m = math.hypot(fx, fz)
        if m > 1.6:
            fx, fz = fx / m * 1.6, fz / m * 1.6
        q = (x + fx * 0.6, y + max(0.0, fy) * 0.4, z + fz * 0.6)
        pushed.append(q if not blocked(*q) else (x, y, z))

    def smooth(arr, k):
        arr = np.array(arr, float)
        g = np.exp(-0.5 * (np.arange(-2 * k, 2 * k + 1) / k) ** 2); g /= g.sum()
        return np.stack([np.convolve(np.pad(arr[:, j], 2 * k, mode="edge"), g, mode="same")[2 * k:-2 * k] for j in range(3)], 1)

    raw = np.array(pushed, float)
    sm = smooth(raw, 5)                                        # Ecken rund, keine Ruckler
    sm[:, 1] = np.maximum(sm[:, 1], smooth(raw, 12)[:, 1])     # Hoehe ruhiger, nie tiefer als geplant
    # Stellen, an denen die geglaettete Kamera in Bloecken steckt: dort weniger glaetten bzw. anheben (sanft eingeblendet)
    for it in range(4):
        bad = np.array([blocked(*p) for p in sm])
        if not bad.any():
            break
        wgt = np.convolve(bad.astype(float), np.ones(9), mode="same").clip(0, 1)
        wgt = np.convolve(wgt, np.hanning(11) / np.hanning(11).sum(), mode="same").clip(0, 1)[:, None]
        sm = sm * (1 - wgt) + raw * wgt
        for i in np.where([blocked(*p) for p in sm])[0]:
            for up in np.arange(0.2, 8.0, 0.2):
                if not blocked(sm[i, 0], sm[i, 1] + up, sm[i, 2]):
                    raw[i, 1] = max(raw[i, 1], sm[i, 1] + up); break
        sm[:, 1] = np.maximum(sm[:, 1], smooth(raw, 4)[:, 1])
    nbad = int(sum(blocked(*p) for p in sm))
    say(f"Kamera-Punkte in Bloecken nach Korrektur: {nbad} von {len(sm)}")
    cams = [tuple(p) for p in sm]
    L = len(cams)
    speed = min(6.0, max(3.5, L / 45.0))                        # Bloecke pro Sekunde: ruhig
    if SID == "dragons_crossbow":
        speed = 7.5                                             # langer Weg aussen am Berg, Motive weit weg
    gold = site["gold"]
    gw = (gold["x"] + 0.5, gold["y"] + 0.5, gold["z"] + 0.5)
    altar_t = (gw[0], gw[1] + 2.4, gw[2])
    # Ausrichtung des Altars: Vorderseite zeigt dem Ankommenden entgegen
    ex_, ez_ = walk[-1][0] - walk[-6][0], walk[-1][2] - walk[-6][2]
    yaw_arrive = math.degrees(math.atan2(-ex_, ez_))
    # Bildfolge: Weg mit Anfahren/Abbremsen, letzter Teil schwenkt auf den Altar, dann 2 s Halt
    # Zeit pro Wegpunkt: Grundtempo, in engen Kurven langsamer (Blick dreht hoechstens ~22 Grad/s)
    P = np.array(cams)
    hd = np.unwrap(np.arctan2(np.gradient(P[:, 2]), np.gradient(P[:, 0])))
    hd = np.convolve(np.pad(hd, 6, mode="edge"), np.ones(13) / 13, mode="same")[6:-6]
    turn = np.abs(np.gradient(hd))                                   # Radiant pro Block
    vloc = np.minimum(speed, math.radians(22) / np.maximum(turn, 1e-4))
    vloc = np.convolve(np.pad(vloc, 10, mode="edge"), np.ones(21) / 21, mode="same")[10:-10]
    # sanft anfahren / abbremsen (erste/letzte ~6 Bloecke)
    ramp = np.minimum(1, np.minimum(np.arange(L) + 1, L - np.arange(L)) / 6.0)
    vloc = np.maximum(0.8, vloc * (0.35 + 0.65 * ramp))
    seglen = np.linalg.norm(np.diff(P, axis=0), axis=1)              # echte 3D-Strecke: auch Steigungen ruhig
    tcum = np.concatenate([[0], np.cumsum(seglen / vloc[:-1])])
    total_t = float(tcum[-1])
    nF = int(total_t * FPS)

    def at(sv):
        sv = max(0.0, min(L - 1.0, sv))
        i0 = int(sv); f = sv - i0
        i1 = min(L - 1, i0 + 1)
        return tuple(cams[i0][j] + (cams[i1][j] - cams[i0][j]) * f for j in range(3))

    def world(p):
        return (ox + p[0] + 0.5, oy + p[1], oz + p[2] + 0.5)

    seq = []
    if SID == "shadow_blade" and d.get("tour_shaft") is not None:
        pi = d["tour_shaft"] + 1
        pc = d["pieces"][pi]
        tcx, tcz = ox + pc["dx"] + pc["shaft"]["x"] + 0.5, oz + pc["dz"] + pc["shaft"]["z"] + 0.5
        py0 = site.get("pieces_y0", [oy] * 5)[pi]
        ytop, ybot = py0 + 34, world(cams[0])[1]
        step = pc["shaft"]["step"]
        nS = int(13 * FPS)
        p0_, p1_ = world(at(0)), world(at(14))
        ang_end = math.atan2(p1_[2] - p0_[2], p1_[0] - p0_[0])
        for i in range(nS):
            t = i / (nS - 1)
            te = t * t * (3 - 2 * t)
            y = ytop + (ybot - ytop) * te
            ang = ang_end - (1 - te) * math.pi * 0.6           # langsame Drehung, endet in Wegrichtung
            seq.append(((tcx, y, tcz), (tcx + math.cos(ang) * 4, y - 3.0, tcz + math.sin(ang) * 4)))
    base = len(seq)
    for i in range(nF):
        t = i / max(1, nF - 1)
        # sanft anfahren / abbremsen
        sv = float(np.interp(t * total_t, tcum, np.arange(L)))
        cam = world(at(sv))
        # Blick entlang der (stark geglaetteten) Wegrichtung statt auf einen Punkt voraus -> in Kurven nicht in die Wand
        tv = np.array(world(at(sv + 8))) - np.array(world(at(sv - 8)))
        tv[1] *= 0.5
        tv /= max(1e-6, float(np.linalg.norm(tv)))
        if sv + 8 > L - 1:
            tv = np.array(world(at(L - 1))) - np.array(cam); tv[1] *= 0.5; tv /= max(1e-6, float(np.linalg.norm(tv)))
        ahead = (cam[0] + tv[0] * 12, cam[1] + tv[1] * 12 - 1.0, cam[2] + tv[2] * 12)
        w = max(0.0, (t - 0.75) / 0.25)                         # letzte 25 %: Blick wandert zur Waffe
        w = w * w * (3 - 2 * w)
        tgt = tuple(ahead[j] + (altar_t[j] - ahead[j]) * w for j in range(3))
        seq.append((cam, tgt))
    # Blickziel ueber ~1 s glaetten (keine hektischen Schwenks), Kamera bleibt exakt auf dem Weg
    if nF > 10:
        tg = smooth([q[1] for q in seq[base:]], int(FPS * 0.5))
        k_ = int(FPS * 0.8)                                        # Ende weich genau auf den Altar ziehen
        wv = np.clip(np.arange(len(tg)) - (len(tg) - k_), 0, k_)[:, None] / k_
        wv = wv * wv * (3 - 2 * wv)
        tg = tg * (1 - wv) + np.array(altar_t)[None, :] * wv
        seq[base:] = [(q[0], tuple(t_)) for q, t_ in zip(seq[base:], tg)]
    # Praesentation: vom Wegende ruhig bis ~5.5 Bloecke an den Altar heran (wenn frei), Blick fest auf die Waffe
    def blocked_w(c, r=0.3):
        return any(solid_w(int(math.floor(c[0] + ddx)), int(math.floor(c[1] + ddy)), int(math.floor(c[2] + ddz)))
                   for ddx in (-r, r) for ddz in (-r, r) for ddy in (-r, r))
    end_c = np.array(seq[-1][0]); at_ = np.array(altar_t)
    hv = end_c[[0, 2]] - at_[[0, 2]]; dist = float(np.linalg.norm(hv))
    if dist > 5.0:
        u = hv / dist
        best = None
        for dd in np.arange(4.2, dist - 0.9, 0.4):
            pres = np.array([at_[0] + u[0] * dd, at_[1] + 0.8, at_[2] + u[1] * dd])
            line = [end_c + (pres - end_c) * f for f in np.linspace(0, 1, 40)]
            if not any(blocked_w(c) for c in line):
                best = pres; break
        if best is not None:
            nG = int(max(2.0, float(np.linalg.norm(best - end_c)) / 2.2) * FPS)
            for i in range(1, nG + 1):
                w = i / nG; w = w * w * (3 - 2 * w)
                seq.append((tuple(end_c + (best - end_c) * w), tuple(at_)))
            say(f"Praesentation: {dist:.1f} -> {np.linalg.norm(best[[0, 2]] - at_[[0, 2]]):.1f} Bloecke vom Altar")
    if base > 0 and len(seq) > base + 2 * FPS:
        # Uebergang Schacht -> Weg weich (keine Spruenge in Position/Blick)
        c0, t0_ = np.array(seq[base - 1][0]), np.array(seq[base - 1][1])
        off = c0 - np.array(seq[base][0])
        B = int(2 * FPS)
        for i in range(B):
            w = i / B; w = w * w * (3 - 2 * w)
            c, tg_ = seq[base + i]
            seq[base + i] = (tuple(np.array(c) + off * (1 - w)), tuple(t0_ * (1 - w) + np.array(tg_) * w))
    hold = seq[-1]
    seq += [hold] * (2 * FPS)                                    # 2 Sekunden auf der Waffe
    C = np.array([q[0] for q in seq], float)
    n_ = len(C)
    # Bewegungsrichtung je Bild -> Ausweichen bevorzugt seitlich/nach oben, nicht vor/zurueck (sonst nur verschoben)
    mv = np.gradient(C, axis=0); mv[:, 1] = 0
    mv /= np.maximum(np.linalg.norm(mv, axis=1, keepdims=True), 1e-6)
    GRID = np.array([(dx, dy, dz) for dx in np.arange(-3, 3.01, 0.25) for dy in np.arange(-1, 9.01, 0.25)
                     for dz in np.arange(-3, 3.01, 0.25)])
    need = np.zeros_like(C)
    nbad0 = sum(blocked_w(C[i], 0.25) for i in range(n_))
    corr = np.zeros_like(C)
    gk = np.exp(-0.5 * (np.arange(-30, 31) / 10.0) ** 2)
    for it in range(6):
        badf = [i for i in range(n_) if blocked_w(C[i] + corr[i], 0.25)]
        if not badf:
            break
        last, last_i = None, -9
        for i in badf:
            along = GRID[:, [0, 2]] @ mv[i, [0, 2]]
            cost = 6 * along ** 2 + (GRID ** 2).sum(1) - along ** 2 + np.where(GRID[:, 1] < 0, 3, 0.5) * GRID[:, 1] ** 2
            if last is not None and i - last_i <= 8:                # gleiche Seite wie das Bild davor (kein Hin und Her)
                cost = cost + 3 * ((GRID - last) ** 2).sum(1)
            for j in np.argsort(cost):
                o = GRID[j] * (1 + 0.25 * it)
                if not blocked_w(C[i] + o, 0.32):
                    if np.linalg.norm(o) > np.linalg.norm(need[i]):
                        need[i] = o
                    last, last_i = need[i] / (1 + 0.25 * it), i
                    break
        # weich verteilen: glatteste Korrektur, die an den Problem-Bildern die noetige Verschiebung erreicht
        # (min  lam*|zweite Ableitung|^2 + Treffer an den Problemstellen + leichter Zug zurueck auf den Weg)
        wgt = np.where(np.linalg.norm(need, axis=1) > 0, 50.0, 0.02)
        D = np.diff(np.eye(n_), 2, axis=0)
        A = 3e4 * D.T @ D + np.diag(wgt)
        corr = np.linalg.solve(A, wgt[:, None] * need)
    nbadf = sum(blocked_w(C[i] + corr[i], 0.25) for i in range(n_))
    say(f"Bilder mit Kamera im Block: {nbad0} -> nach Korrektur {nbadf}")
    seq = [(tuple(C[i] + corr[i]), q[1]) for i, q in enumerate(seq)]
    # Spielzeit synchron: 20 Ticks pro 30 Bilder
    for i, (c, tg) in enumerate(seq):
        frames.append((c, tg, (i + 1) * 20 // FPS - i * 20 // FPS))
    say(f"Weg: {L} Bloecke, {speed:.1f} B/s, {len(frames)} Bilder ({len(frames) / FPS:.1f} s), Altar-Blick {yaw_arrive:.0f}")
    # Altar auf den Goldblock
    console(f"artifact altar place {WEAPON[SID]} {gold['x']} {gold['y'] + 1} {gold['z']} world {yaw_arrive:.0f}")

# ---------------------------------------------------------------------- Client
mc_dir = os.path.expanduser("~/.minecraft")
with open(os.path.join(mc_dir, "options.txt"), "w") as f:
    f.write("\n".join([
        "renderDistance:12", "simulationDistance:5", "guiScale:2", "fov:0.3", "maxFps:260", "enableVsync:false",
        "onboardAccessibility:false", "skipMultiplayerWarning:true", "tutorialStep:none", "joinedFirstServer:true",
        "pauseOnLostFocus:false", "narrator:0", "renderClouds:\"false\"", "soundCategory_master:0.0",
        "graphicsMode:1", "ao:true", "entityShadows:true", "particles:0", "chatVisibility:2", "bobView:false",
        "resourcePacks:[\"vanilla\",\"file/artifactsmp.zip\"]", "hideServerAddress:true",
    ]) + "\n")
xvfb = subprocess.Popen(["Xvfb", ":99", "-screen", "0", f"{W_}x{H_}x24", "-nolisten", "tcp"])
time.sleep(3)
env = dict(os.environ, DISPLAY=":99", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", MESA_GL_VERSION_OVERRIDE="4.6",
           MESA_GLSL_VERSION_OVERRIDE="460", LP_NUM_THREADS=str(os.cpu_count() or 4))
client_log = open(os.path.join(OUT, f"client_{SID or MODE}_{PART}.log"), "w")
n0 = len(log_text())
client = subprocess.Popen(["portablemc", "start", os.environ.get("VERSION_ARG", "26.2"), "-u", NAME, "--join-server", "127.0.0.1",
                           "--resolution", f"{W_}x{H_}", "--jvm-arg=-Xmx5G"], env=env, stdout=client_log, stderr=subprocess.STDOUT)
if not wait_log(NAME + r" joined the game", 25 * 60, n0):
    subprocess.run(["import", "-display", ":99", "-window", "root", os.path.join(OUT, f"kein_beitritt_{SID or MODE}.png")])
    say("FEHLER: Client ist nicht beigetreten"); client.kill(); xvfb.kill(); stop_all(1)
say("Client ist beigetreten (Shader: %s)" % os.environ.get("SHADERS", "0"))
cmds = [f"op {NAME}", f"gamemode spectator {NAME}", "tp @e[type=minecraft:shulker] 0 -250 0",
        "time set 5200", "gamerule doDaylightCycle false", "weather clear 1000000", "gamerule doWeatherCycle false"]
if SID == "shadow_blade":
    cmds.append(f"effect give {NAME} night_vision infinite 0 true")
for c in cmds:
    console(c)
time.sleep(25)
from Xlib import X, display as xdisplay  # noqa: E402
dsp = xdisplay.Display(":99")
root = dsp.screen().root


def grab():
    return root.get_image(0, 0, W_, H_, X.ZPixmap, 0xffffffff).data


def look(cam, target):
    dx, dy, dz = target[0] - cam[0], target[1] - cam[1], target[2] - cam[2]
    return math.degrees(math.atan2(-dx, dz)), -math.degrees(math.atan2(dy, math.hypot(dx, dz)))


EYE = 1.62   # alle Kamerapunkte sind Augenpositionen; tp setzt die Fuesse


def tp(cam, target):
    yaw, pitch = look(cam, target)
    console(f"tp {NAME} {cam[0]:.3f} {cam[1] - EYE:.3f} {cam[2]:.3f} {yaw:.2f} {pitch:.2f}", 0)


if MODE == "bench":
    console("tp Kamera 0 140 0 0 20")
    time.sleep(40)
    prev = None; changes = 0; t0 = time.time()
    for i in range(60):
        console(f"tp {NAME} 0 140 0 {i * 3} 20", 0)
        time.sleep(0.25)
        img = grab()
        if prev is not None and img != prev:
            changes += 1
        prev = img
    dt = time.time() - t0
    import zlib
    say(f"BENCH: {changes} neue Bilder in {dt:.1f} s bei 4 Abfragen/s -> ca. {changes / dt:.2f} gerenderte Bilder/s (Obergrenze 4)")
    # zweite Messung: wie lange bis ein neues Bild nach tp erscheint
    waits = []
    for i in range(8):
        prev = grab(); console(f"tp {NAME} 0 140 0 {200 + i * 20} 20", 0); t1 = time.time()
        while time.time() - t1 < 60:
            time.sleep(0.05)
            if grab() != prev:
                break
        waits.append(time.time() - t1)
    say("BENCH: Zeit bis zum neuen Bild nach tp: " + ", ".join(f"{w:.2f}" for w in waits))
    import PIL.Image as Image
    Image.frombytes("RGB", (W_, H_), grab(), "raw", "BGRX").save(os.path.join(OUT, "bench.png"))
    client.kill(); xvfb.kill(); stop_all(0)

# ---------------------------------------------------------------------- Aufnahme (Teilbereich)
n = len(frames)
a_, b_ = n * PART // PARTS, n * (PART + 1) // PARTS
# vorladen: an mehreren Punkten des eigenen Bereichs warten
if MODE == "partikel":
    # drei Altaere frei in der Luft; erst Echtzeit-Referenz, dann genau wie bei der Aufnahme (freeze + step)
    for gx_, w_ in ((-7, "frost_scythe"), (0, "blutmond_katana"), (7, "dragons_crossbow")):
        console(f"setblock {gx_} 180 0 minecraft:gold_block")
        console(f"artifact altar place {w_} {gx_} 181 0 world 180")
    PCAM, PTGT = (0.5, 183.6, 9.5), (0.5, 182.2, 0.5)
    frames = [(PCAM, PTGT, (i + 1) * 20 // FPS - i * 20 // FPS) for i in range(120)]
    a_, b_ = 0, len(frames)
    tp(PCAM, PTGT); time.sleep(60)
    import PIL.Image as Image
    Image.frombytes("RGB", (W_, H_), grab(), "raw", "BGRX").resize((1280, 720)).save(os.path.join(OUT, "p0_echtzeit.png"))
else:
    for idx in np.linspace(a_, b_ - 1, 6).astype(int):
        tp(frames[idx][0], frames[idx][1]); time.sleep(20)
    tp(frames[a_][0], frames[a_][1]); time.sleep(40)
# die unsichtbaren Kollisions-Shulker der Altare sieht man als Zuschauer -> wegraeumen, sobald ihr Chunk geladen ist
console("tp @e[type=minecraft:shulker] 0 -250 0"); time.sleep(3)
console("tick freeze")


def fresh(prev, n=2, limit=25):
    changes, t1 = 0, time.time()
    while changes < n and time.time() - t1 < limit:
        time.sleep(0.15)
        img = grab()
        if img != prev:
            changes += 1; prev = img
    return grab()


# HUD und Hand ausblenden (F1) - erst jetzt, wenn die Welt sicher angezeigt wird, und pruefen, ob es gewirkt hat:
# bei stillstehender Kamera und eingefrorener Welt aendert sich unten in der Mitte (Hotbar) nur durch F1 etwas
def hotbar(img):
    arr = np.frombuffer(img, np.uint8).reshape(H_, W_, 4)
    return arr[H_ - 60:H_ - 4, W_ // 2 - 200:W_ // 2 + 200, :3].astype(np.int16)


# im Zuschauermodus gibt es keine Hotbar/Hand; F1 einmal druecken blendet den Rest (Fadenkreuz, Effekte) aus
subprocess.run(["xdotool", "key", "F1"], env=env, check=False)
time.sleep(5)
out = os.path.join(OUT, f"seg_{SID}_{PART:02d}.mp4")
ff = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "bgr0", "-s", f"{W_}x{H_}", "-r", str(FPS),
                       "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-crf", "15", "-pix_fmt", "yuv420p", out], stdin=subprocess.PIPE)
def render_only(cam, tgt, st):
    prev = grab()
    tp(cam, tgt)
    if st:
        console(f"tick step {st}", 0)
    changes, t1 = 0, time.time()
    while changes < 2 and time.time() - t1 < 20:
        time.sleep(0.15)
        img = grab()
        if img != prev:
            changes += 1; prev = img


# Vorlauf ohne Aufnahme: die Belichtung des Shaders passt sich pro gerendertem Bild an -> die Bilder vor dem eigenen
# Bereich (bzw. das erste Bild) einmal rendern, damit die Teile nahtlos aneinander passen
WARM = 75
if MODE == "render":
    warm = list(range(max(0, a_ - WARM), a_)) if a_ > 0 else [a_] * 45
    tw = time.time()
    for i in warm:
        render_only(frames[i][0], frames[i][1], 0)
    say(f"Vorlauf: {len(warm)} Bilder in {(time.time() - tw) / 60:.1f} min")
t0 = time.time()
for i in range(a_, b_):
    cam, tgt, st = frames[i]
    prev = grab()
    tp(cam, tgt)
    if st:
        console(f"tick step {st}", 0)
    # warten, bis zwei neue Bilder fertig sind (das erste kann noch vor dem Teleport begonnen worden sein)
    changes, t1 = 0, time.time()
    while changes < 2 and time.time() - t1 < 20:
        time.sleep(0.15)
        img = grab()
        if img != prev:
            changes += 1; prev = img
    time.sleep(0.1)
    img = grab()
    ff.stdin.write(img)
    if i == a_:
        import PIL.Image as Image
        Image.frombytes("RGB", (W_, H_), img, "raw", "BGRX").resize((1280, 720)).save(os.path.join(OUT, f"vorschau_{SID}_{PART:02d}.png"))
    if MODE == "partikel" and (i - a_) % 30 == 29:
        import PIL.Image as Image
        Image.frombytes("RGB", (W_, H_), img, "raw", "BGRX").resize((1280, 720)).save(os.path.join(OUT, f"p{(i - a_) // 30 + 1}_aufnahme.png"))
    if (i - a_) % 100 == 0:
        say(f"Bild {i - a_}/{b_ - a_}  ({(time.time() - t0) / max(1, i - a_):.2f} s/Bild)")
ff.stdin.close(); ff.wait()
say(f"fertig: {out} ({b_ - a_} Bilder, {(time.time() - t0) / 60:.1f} min)")
if MODE == "partikel":
    console("tick unfreeze"); time.sleep(20)
    import PIL.Image as Image
    Image.frombytes("RGB", (W_, H_), grab(), "raw", "BGRX").resize((1280, 720)).save(os.path.join(OUT, "p9_echtzeit_ohne_hud.png"))
    client.kill(); xvfb.kill(); stop_all(0)
json.dump({"sid": SID, "part": PART, "name": manifest[SID]["name"], "frames": b_ - a_}, open(out + ".json", "w"))
client.kill(); xvfb.kill(); stop_all(0)
