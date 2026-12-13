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


def console(cmd):
    with open(os.path.join(SRV, "console.in"), "w") as f:
        f.write(cmd + "\n")
    time.sleep(0.4)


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


# ---------------------------------------------------------------------- 1) Server + Strukturen
if not wait_log(r"Done \(", 900):
    say("FEHLER: Server startet nicht"); sys.exit(1)
console("worldborder set 4000")
t0 = time.time()
m = wait_log(r"Alle Strukturen fertig", 40 * 60)
say(f"Strukturen fertig nach {int(time.time() - t0)} s" if m else "FEHLER: Strukturen nicht fertig (Timeout)")
for line in re.findall(r".*ArtifactSMP-Structures\].*(?:geplant bei|fertig gebaut|Strukturbereich|WARN|Fehler).*", log_text()):
    say(line.split("]: ", 1)[-1])
n0 = len(log_text())
console("astructure check")
time.sleep(3)
checks = re.findall(r"CHECK .*", log_text()[n0:])
for c in checks:
    say(c)

import yaml  # noqa: E402  (pyyaml)
sites = yaml.safe_load(open(os.path.join(SRV, "plugins", "ArtifactSMP-Structures", "sites.yml")))["sites"]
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
    client.kill(); xvfb.kill()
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
        tp((gx - 26, gy + 16, gz + 30), (gx, gy, gz - 10))
        shot(tag + "_b_stadt", 40)
        tp((gx, gy + 5, gz + 14), (gx, gy + 8, gz - 30))
        shot(tag + "_c_portal", 30)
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
    tp((gx + vx / ln * 11, gy + 7, gz + vz / ln * 11), (gx, gy, gz))
    shot(tag + "_c_altarplatz", 30)

client.kill(); xvfb.kill()
open(os.path.join(OUT, "bericht.txt"), "w").write("\n".join(report) + "\n")
say("fertig")
