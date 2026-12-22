"""Steuert den Welt-Test: wartet auf die Strukturen, startet einen echten Minecraft-Client unter Xvfb,
teleportiert ihn (Zuschauermodus) zu jeder Struktur und macht Screenshots.
Aufruf: photos.py <server-dir> <structures.json> <out-dir>"""
import json
import math
import os
import re
import subprocess
import sys
import time

SRV, MANIFEST, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
os.makedirs(OUT, exist_ok=True)
LOG = os.path.join(SRV, "server.log")
NAME = "Fotograf"
report = []


def say(msg):
    print(msg, flush=True)
    report.append(msg)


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


def shot(name, wait=30):
    time.sleep(wait)
    path = os.path.join(OUT, name + ".png")
    subprocess.run(["import", "-display", ":99", "-window", "root", path], check=False)
    say(f"Bild: {name}.png ({os.path.getsize(path) // 1024 if os.path.exists(path) else 0} KB)")


def look(cam, target):
    dx, dy, dz = target[0] - cam[0], target[1] - cam[1], target[2] - cam[2]
    yaw = math.degrees(math.atan2(-dx, dz))
    pitch = -math.degrees(math.atan2(dy, math.hypot(dx, dz)))
    return yaw, pitch


def tp(cam, target):
    yaw, pitch = look(cam, target)
    console(f"tp {NAME} {cam[0]:.1f} {cam[1]:.1f} {cam[2]:.1f} {yaw:.1f} {pitch:.1f}")


# ---------------------------------------------------------------------- 1) Seed suchen, Server, Strukturen
SEED0 = int(sys.argv[4]) if len(sys.argv) > 4 else 20261213
server = None


def console(cmd):
    server.stdin.write((cmd + "\n").encode())
    server.stdin.flush()
    time.sleep(0.4)


def start_server(seed):
    global server
    props = open(os.path.join(SRV, "server.properties")).read()
    props = re.sub(r"level-seed=.*", f"level-seed={seed}", props)
    open(os.path.join(SRV, "server.properties"), "w").write(props)
    server = subprocess.Popen(["java", "-Xmx5G", "-jar", "purpur.jar", "--nogui"], cwd=SRV, stdin=subprocess.PIPE,
                              stdout=open(LOG, "w"), stderr=subprocess.STDOUT)


def stop_server():
    console("stop")
    try:
        server.wait(120)
    except subprocess.TimeoutExpired:
        server.kill()


import random as _r  # noqa: E402
ONLY = os.environ.get("ONLY", "").strip()
ONLY_NAME = json.load(open(MANIFEST))[ONLY]["name"] if ONLY else ""
cands = [SEED0] + [_r.Random(SEED0 + i).randrange(1, 2 ** 40) for i in range(1, 30)]
found = None
for seed in cands:
    for d in ("world", "world_nether", "world_the_end"):
        subprocess.run(["rm", "-rf", os.path.join(SRV, d)])
    try:
        os.remove(os.path.join(SRV, "plugins", "ArtifactSMP-plugin", "structures", "sites.yml"))
    except FileNotFoundError:
        pass
    start_server(seed)
    if not wait_log(r"Done \(", 900):
        say("FEHLER: Server startet nicht"); sys.exit(1)
    console("worldborder set 8000")
    n0 = len(log_text())
    console("astructure plan")
    end = time.time() + 300
    while time.time() < end:
        t = log_text()[n0:]
        if len(set(re.findall(r"\] ([^\]:]+?)(?: geplant bei|: kein passendes Biom)", t))) >= 8:
            break
        time.sleep(3)
    t = log_text()[n0:]
    planned = len(set(re.findall(r"\] ([^\]:]+?) geplant bei", t)))
    missing = sorted(set(re.findall(r"\] ([^\]:]+?): kein passendes Biom", t)))
    say(f"Seed {seed}: {planned}/8 Biome gefunden" + (f" (fehlt: {', '.join(missing)})" if missing else ""))
    if planned == 8 or (ONLY and re.search(re.escape(ONLY_NAME) + r" geplant bei", t)):
        found = seed
        break
    stop_server()
if not found:
    say("Kein Seed mit allen 8 Biomen gefunden - baue mit dem letzten Seed nur die gefundenen.")
say(f"Benutzter Seed: {found or seed}")
t0 = time.time()
n0 = len(log_text())
AT = os.environ.get("AT", "").replace(",", " ").split()      # feste Stelle statt der geplanten (z. B. halb am Berg)
console(f"astructure place {ONLY} {AT[0]} {AT[1]}" if ONLY and AT else f"astructure build {ONLY}" if ONLY else "astructure build all")
m = wait_log(re.escape(ONLY_NAME) + r"[^\n]*fertig gebaut" if ONLY else r"Alle Strukturen fertig", 40 * 60, n0)
say(f"Strukturen fertig nach {int(time.time() - t0)} s" if m else "FEHLER: Strukturen nicht fertig (Timeout)")
for line in re.findall(r".*ArtifactSMP-Structures\].*(?:geplant bei|fertig gebaut|Strukturbereich|kein passendes|Beutetruhen|WARN|Fehler).*", log_text()):
    say(line.split("]: ", 1)[-1])
ROTATE = os.environ.get("ROTATE", "")
if ROTATE and ONLY:
    n0 = len(log_text())
    console(f"astructure rotate {ONLY} {ROTATE}")
    m = wait_log(re.escape(ONLY_NAME) + r"[^\n]*fertig gebaut", 40 * 60, n0)
    say(f"Um {ROTATE} Grad gedreht" if m else "FEHLER: Drehen nicht fertig (Timeout)")
n0 = len(log_text())
console("astructure check")
time.sleep(3)
for c in re.findall(r"CHECK .*", log_text()[n0:]):
    say(c)

import yaml  # noqa: E402  (pyyaml)
sites = yaml.safe_load(open(os.path.join(SRV, "plugins", "ArtifactSMP-plugin", "structures", "sites.yml")))["sites"]
manifest = json.load(open(MANIFEST))

# ---------------------------------------------------------------------- 2) Client starten
mc_dir = os.path.expanduser("~/.minecraft")
os.makedirs(mc_dir, exist_ok=True)
with open(os.path.join(mc_dir, "options.txt"), "w") as f:
    f.write("\n".join([
        "renderDistance:12", "simulationDistance:5", "guiScale:2", "fov:0.25", "maxFps:30", "enableVsync:false",
        "onboardAccessibility:false", "skipMultiplayerWarning:true", "tutorialStep:none", "joinedFirstServer:true",
        "pauseOnLostFocus:false", "narrator:0", "renderClouds:\"false\"", "soundCategory_master:0.0", "hideMatchedNames:true",
        "graphicsMode:1", "ao:true", "entityShadows:true", "particles:2", "chatVisibility:2", "darkMojangStudiosBackground:false",
    ]) + "\n")
xvfb = subprocess.Popen(["Xvfb", ":99", "-screen", "0", "1600x900x24", "-nolisten", "tcp"])
time.sleep(3)
env = dict(os.environ, DISPLAY=":99", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", MESA_GL_VERSION_OVERRIDE="4.5")
client_log = open(os.path.join(OUT, "client.log"), "w")
n0 = len(log_text())
client = subprocess.Popen(["portablemc", "start", os.environ.get("MC_VERSION", "26.2"), "-u", NAME, "--join-server", "127.0.0.1",
                           "--resolution", "1600x900", "--jvm-arg=-Xmx3G"], env=env, stdout=client_log, stderr=subprocess.STDOUT)
joined = wait_log(NAME + r" joined the game", 20 * 60, n0)
if not joined:
    shot("00_kein_beitritt", 0)
    say("FEHLER: Client ist nicht beigetreten (siehe client.log)")
    client.kill(); xvfb.kill(); stop_server()
    open(os.path.join(OUT, "bericht.txt"), "w").write("\n".join(report) + "\n")
    sys.exit(1)
say("Client ist beigetreten")
for c in (f"op {NAME}", f"gamemode spectator {NAME}", "time set 6000", "gamerule doDaylightCycle false",
          "weather clear 100000", "gamerule doWeatherCycle false", f"effect give {NAME} night_vision infinite 0 true"):
    console(c)
shot("00_beigetreten", 25)
subprocess.run(["xdotool", "key", "F1"], env=env, check=False)

# ---------------------------------------------------------------------- 3) Fotos
ORDER = ["frost_scythe", "dragons_crossbow", "poseidons_trident", "shadow_blade", "blood_moon_katana", "thunder_hammer", "chronos_zepter", "bergspalter"]
for i, sid in enumerate(ORDER, 1):
    if ONLY and sid != ONLY:
        continue
    s = sites.get(sid)
    d = manifest.get(sid)
    if not s or not d or "gold" not in s:
        say(f"{sid}: kein Standort/Goldblock"); continue
    cx, cz = s["x"], s["z"]
    gx, gy, gz = s["gold"]["x"] + 0.5, s["gold"]["y"] + 0.5, s["gold"]["z"] + 0.5
    sx, sy, sz = d["size"]
    S = max(sx, sz)
    tag = f"{i:02d}_{sid}"
    if sid == "shadow_blade":
        # von oben: Tuerme + eingebrochene Decke; dann unten in der Stadt
        console(f"tp {NAME} {cx} 200 {cz}")
        time.sleep(4)
        tp((cx - S * 0.45, 150, cz + S * 0.45), (cx, 70, cz))
        shot(tag + "_a_oberflaeche", 40)
        tp((cx + 34, 105, cz + 30), (cx, 70, cz))
        shot(tag + "_a2_turm_oben", 30)
        for n, h in enumerate((112, 85, 60, 48)):        # im Spalt zwischen Turm und Trichterwand
            tp((gx + 7.5, gy + h, gz + 7.5), (gx - 1, gy + h - 3, gz + 14))
            shot(tag + f"_a3_trichterwand_{n}", 25)
        for n, y0 in enumerate(s.get("pieces_y0", [])[1:]):       # die vier kleinen Tuerme an der Oberflaeche
            p = d["pieces"][n + 1]
            tx, tz = cx - sx // 2 + p["dx"] + 15.5, cz - sz // 2 + p["dz"] + 15.5
            for q, (ax, az) in enumerate(((30, 30), (-30, -30))):
                tp((tx + ax, y0 + 26, tz + az), (tx, y0 + 6, tz))
                shot(tag + f"_t{n}_{q}", 22)
        tp((gx + 0.5, gy + 4, gz + 0.5), (gx + 0.5, gy + 60, gz + 3))
        shot(tag + "_a4_turm_innen", 30)
        tp((gx + 18, gy + 4, gz + 15), (gx, gy + 8, gz))
        shot(tag + "_a5_turm_tor", 30)
        tp((gx - 26, gy + 16, gz + 30), (gx, gy, gz - 10))
        shot(tag + "_b_stadt", 40)
        tp((gx, gy + 5, gz + 14), (gx, gy + 8, gz - 30))
        shot(tag + "_c_portal", 30)
        tp((gx + 2, gy + 9, gz - 14), (gx, gy + 13, gz - 34))
        shot(tag + "_d_portal_nah", 25)
        continue
    top = gy + sy * 0.35
    cam = (cx - S * 0.62, top + S * 0.32, cz + S * 0.62)
    tp(cam, (cx, gy - 4, cz))
    shot(tag + "_a_uebersicht", 45)
    cam2 = (cx + S * 0.55, top + S * 0.18, cz - S * 0.45)
    tp(cam2, (cx, gy, cz))
    shot(tag + "_b_andere_seite", 35)
    vx, vz = cx - gx, cz - gz
    ln = math.hypot(vx, vz)
    if ln < 4:
        vx, vz, ln = -0.63, 0.77, 1.0
    tp((gx + vx / ln * 9, gy + 13, gz + vz / ln * 9), (gx, gy, gz))
    shot(tag + "_c_altarplatz", 30)
    if sid == "thunder_hammer":
        tp((gx - 14, gy + 6, gz - 2), (cx, gy + 8, cz - 8))
        shot(tag + "_d_tempel_nah", 25)
    if sid == "thunder_hammer":
        tp((cx, gy + 14, cz + S * 0.55), (cx, gy, cz + 5))
        shot(tag + "_e_stadt", 25)
        tp((gx + 0.5, gy + 8, gz - 19), (gx + 0.5, gy + 10, gz - 31))
        shot(tag + "_f_statue", 25)
    if sid == "chronos_zepter":
        tp((gx + 12, gy + 5, gz + 9), (gx + 32, gy + 4, gz))
        shot(tag + "_d_tempel_nah", 25)
        tp((gx - 40, gy + 10, gz - 40), (gx - 25, gy - 2, gz - 72))
        shot(tag + "_e_dorf", 25)
        tp((gx - 26, gy + 14, gz + 26), (gx, gy, gz))
        shot(tag + "_f_zentrum", 25)
    if sid == "bergspalter":
        tp((cx + 40, gy + 28, gz + 8), (cx + 46, gy + 6, gz - 2))
        shot(tag + "_d_axt", 25)
    if sid == "blood_moon_katana":
        tp((gx + 7, gy + 5, gz - 7), (gx, gy + 2, gz - 18))
        shot(tag + "_d_pagode_treppe", 25)
        tp((gx + 0.5, gy + 3, gz - 23), (gx + 0.5, gy + 2, gz - 34))
        shot(tag + "_e_pagode_innen", 25)
        tp((gx + 21.5, gy + 2, gz + 22), (gx + 21.5, gy + 1, gz + 28))
        shot(tag + "_f_teehaus_innen", 25)
        tp((gx - 12, gy + 10, gz - 6), (gx - 24, gy - 2, gz + 4))
        shot(tag + "_g_teich", 25)
    if sid == "dragons_crossbow":
        ca, sa = math.cos(1.3 * math.pi), math.sin(1.3 * math.pi)
        tp((cx + ca * 108, gy - 68, cz + sa * 108), (cx + ca * 86, gy - 84, cz + sa * 86))
        shot(tag + "_d_eingang_unten", 25)
        tp((gx + 0.5, gy + 22, gz + 36), (gx + 0.5, gy + 8, gz + 22))
        shot(tag + "_e_tor", 25)
        tp((gx + 0.5, gy + 4, gz + 6), (gx + 0.5, gy + 3, gz + 18))
        shot(tag + "_f_plattform", 25)
    if sid == "poseidons_trident":
        tp((gx + 28, gy + 12, gz + 10), (gx + 40, gy - 2, gz))
        shot(tag + "_e_damm", 25)
        tp((gx + 24, gy + 38, gz + 24), (gx, gy + 18, gz))
        shot(tag + "_d_kuppel", 25)
    if sid == "frost_scythe":
        tp((cx - 36, gy + 32, cz + 43), (cx - 11, gy + 12, cz + 18))
        shot(tag + "_d_halle", 25)
        # Bergfried: Mitte lokal (109, 97), Wehrgang auf F+57 = Goldblock-Hoehe + 56
        kx, kz, ky = cx + 19.5, cz + 7.5, gy + 56
        tp((kx + 30, ky + 12, kz + 28), (kx, ky + 6, kz))
        shot(tag + "_e_bergfried_dach", 25)
        tp((kx - 32, ky - 4, kz + 22), (kx, ky + 4, kz))
        shot(tag + "_f_bergfried_seite", 25)
        tp((kx - 3, ky + 1.2, kz - 2), (kx + 4, ky, kz + 1))
        shot(tag + "_g_turmzimmer", 25)

client.kill(); xvfb.kill()
stop_server()
say("fertig")
open(os.path.join(OUT, "bericht.txt"), "w").write("\n".join(report) + "\n")
