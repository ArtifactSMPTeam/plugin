"""Rundflug-Video: Server ohne World Border, alle Strukturen per /astructure place auto bauen, auf jeden Goldblock den
passenden Altar setzen, dann fliegt ein echter Minecraft-Client (Zuschauermodus, Xvfb) um jede Struktur und zum Altar.
Aufnahme Bild fuer Bild (teleportieren -> rendern lassen -> Bildschirm abgreifen), damit das Video trotz
Software-Rendering fluessig ist. Am Ende werden die Abschnitte mit Titel zu einem Video zusammengeschnitten.
Aufruf: video.py <server-dir> <structures.json> <out-dir> <seed> <resourcepack.zip>"""
import json
import math
import os
import re
import shutil
import subprocess
import sys
import time

SRV, MANIFEST, OUT, SEED, PACK = sys.argv[1], sys.argv[2], sys.argv[3], int(sys.argv[4]), sys.argv[5]
os.makedirs(OUT, exist_ok=True)
LOG = os.path.join(SRV, "server.log")
NAME = "Kamera"
FPS = 25
W_, H_ = 1280, 720
FRAME_WAIT = float(os.environ.get("FRAME_WAIT", "0.45"))
report = []

TITLES = {
    "frost_scythe": ("Frostfeste", "Frost Scythe"),
    "dragons_crossbow": ("Drachenvulkan", "Dragons Crossbow"),
    "poseidons_trident": ("Versunkene Akropolis", "Poseidons Dreizack"),
    "shadow_blade": ("Verschlungene Stadt", "Shadow Blade"),
    "blood_moon_katana": ("Kirschblütenschrein", "Blutmond-Katana"),
    "thunder_hammer": ("Heiligtum des Zeus", "Donnerhammer"),
    "chronos_zepter": ("Observatorium der Zeit", "Chronos Zepter"),
    "bergspalter": ("Gespaltener Berg", "Bergspalter"),
}
WEAPON = {"frost_scythe": "frost_scythe", "dragons_crossbow": "dragons_crossbow", "poseidons_trident": "poseidons_trident",
          "shadow_blade": "shadow_blade", "blood_moon_katana": "blutmond_katana", "thunder_hammer": "donnerhammer",
          "chronos_zepter": "chronos_zepter", "bergspalter": "bergspalter"}
ORDER = ["frost_scythe", "dragons_crossbow", "poseidons_trident", "shadow_blade", "blood_moon_katana", "thunder_hammer",
         "chronos_zepter", "bergspalter"]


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


server = None


def console(cmd, pause=0.4):
    server.stdin.write((cmd + "\n").encode())
    server.stdin.flush()
    if pause:
        time.sleep(pause)


def look(cam, target):
    dx, dy, dz = target[0] - cam[0], target[1] - cam[1], target[2] - cam[2]
    yaw = math.degrees(math.atan2(-dx, dz))
    pitch = -math.degrees(math.atan2(dy, math.hypot(dx, dz)))
    return yaw, pitch


def tp(cam, target, pause=0.0):
    yaw, pitch = look(cam, target)
    console(f"tp {NAME} {cam[0]:.2f} {cam[1]:.2f} {cam[2]:.2f} {yaw:.2f} {pitch:.2f}", pause)


def ease(t):
    return t * t * (3 - 2 * t)


# ---------------------------------------------------------------------- 1) Server ohne Border, Strukturen bauen
props = open(os.path.join(SRV, "server.properties")).read()
props = re.sub(r"level-seed=.*", f"level-seed={SEED}", props)
open(os.path.join(SRV, "server.properties"), "w").write(props)
server = subprocess.Popen(["java", "-Xmx5G", "-jar", "purpur.jar", "--nogui"], cwd=SRV, stdin=subprocess.PIPE,
                          stdout=open(LOG, "w"), stderr=subprocess.STDOUT)
if not wait_log(r"Done \(", 900):
    say("FEHLER: Server startet nicht"); sys.exit(1)
console("worldborder set 59999968")
time.sleep(8)
n0 = len(log_text())
console("astructure place auto")
m = wait_log(r"Alle Strukturen fertig", 50 * 60, n0)
say("Strukturen fertig" if m else "FEHLER: Strukturen nicht fertig (Timeout)")
for line in re.findall(r".*ArtifactSMP-Structures\].*(?:geplant bei|fertig gebaut|kein passendes).*", log_text()):
    say(line.split("]: ", 1)[-1])

import yaml  # noqa: E402
sites = yaml.safe_load(open(os.path.join(SRV, "plugins", "ArtifactSMP-plugin", "structures", "sites.yml")))["sites"]
manifest = json.load(open(MANIFEST))

# Altaere auf die Goldbloecke (Vorderseite zeigt zur Strukturmitte)
for sid in ORDER:
    s = sites.get(sid)
    if not s or "gold" not in s:
        continue
    g = s["gold"]
    yaw, _ = look((s["x"], 0, s["z"]), (g["x"], 0, g["z"]))     # Vorderseite zeigt dann zur Mitte
    if abs(g["x"] - s["x"]) + abs(g["z"] - s["z"]) < 4:
        yaw = 0.0
    console(f"artifact altar place {WEAPON[sid]} {g['x']} {g['y'] + 1} {g['z']} world {yaw:.0f}")
time.sleep(3)
say("Altaere gesetzt: " + str(len(re.findall(r"altar|Altar", log_text()[n0:]))))

# ---------------------------------------------------------------------- 2) Client (mit Resourcepack fuer die Altar-Modelle)
mc_dir = os.path.expanduser("~/.minecraft")
os.makedirs(os.path.join(mc_dir, "resourcepacks"), exist_ok=True)
shutil.copy(PACK, os.path.join(mc_dir, "resourcepacks", "artifactsmp.zip"))
with open(os.path.join(mc_dir, "options.txt"), "w") as f:
    f.write("\n".join([
        "renderDistance:12", "simulationDistance:5", "guiScale:2", "fov:0.25", "maxFps:60", "enableVsync:false",
        "onboardAccessibility:false", "skipMultiplayerWarning:true", "tutorialStep:none", "joinedFirstServer:true",
        "pauseOnLostFocus:false", "narrator:0", "renderClouds:\"fast\"", "soundCategory_master:0.0", "hideMatchedNames:true",
        "graphicsMode:1", "ao:true", "entityShadows:true", "particles:1", "chatVisibility:2", "darkMojangStudiosBackground:false",
        "resourcePacks:[\"vanilla\",\"file/artifactsmp.zip\"]", "incompatibleResourcePacks:[\"file/artifactsmp.zip\"]",
        "bobView:false", "hideServerAddress:true",
    ]) + "\n")
xvfb = subprocess.Popen(["Xvfb", ":99", "-screen", "0", f"{W_}x{H_}x24", "-nolisten", "tcp"])
time.sleep(3)
env = dict(os.environ, DISPLAY=":99", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", MESA_GL_VERSION_OVERRIDE="4.5")
client_log = open(os.path.join(OUT, "client.log"), "w")
n0 = len(log_text())
client = subprocess.Popen(["portablemc", "start", os.environ.get("MC_VERSION", "26.2"), "-u", NAME, "--join-server", "127.0.0.1",
                           "--resolution", f"{W_}x{H_}", "--jvm-arg=-Xmx3G"], env=env, stdout=client_log, stderr=subprocess.STDOUT)
if not wait_log(NAME + r" joined the game", 20 * 60, n0):
    subprocess.run(["import", "-display", ":99", "-window", "root", os.path.join(OUT, "kein_beitritt.png")])
    say("FEHLER: Client ist nicht beigetreten")
    client.kill(); xvfb.kill(); console("stop")
    open(os.path.join(OUT, "bericht.txt"), "w").write("\n".join(report) + "\n")
    sys.exit(1)
say("Client ist beigetreten")
for c in (f"op {NAME}", f"gamemode spectator {NAME}", "time set 5000", "gamerule doDaylightCycle false",
          "weather clear 1000000", "gamerule doWeatherCycle false", f"effect give {NAME} night_vision infinite 0 true"):
    console(c)
time.sleep(20)
subprocess.run(["xdotool", "key", "F1"], env=env, check=False)          # HUD aus

# ---------------------------------------------------------------------- 3) Aufnahme
FR = os.path.join(OUT, "frames")
segments = []


def grab(i):
    subprocess.run(["xwd", "-root", "-silent", "-display", ":99", "-out", os.path.join(FR, f"f{i:05d}.xwd")], check=False)


def record(path):
    """path: Liste von (cam, target) je Bild."""
    shutil.rmtree(FR, ignore_errors=True)
    os.makedirs(FR)
    for i, (cam, tgt) in enumerate(path):
        tp(cam, tgt)
        time.sleep(FRAME_WAIT)
        grab(i)
    return len(path)


def encode(name, title, sub):
    out = os.path.join(OUT, f"seg_{name}.mp4")
    font = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
    font2 = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
    n = len(os.listdir(FR))
    dur = n / FPS
    t = title.replace(":", r"\:").replace("'", "")
    st = sub.replace(":", r"\:").replace("'", "")
    vf = (f"drawtext=fontfile={font}:text='{t}':fontcolor=white:fontsize=52:x=60:y=h-150:borderw=3:bordercolor=black@0.7:"
          f"alpha='if(lt(t,0.4),t/0.4,if(lt(t,3.6),1,if(lt(t,4.2),(4.2-t)/0.6,0)))',"
          f"drawtext=fontfile={font2}:text='{st}':fontcolor=0xFFD86B:fontsize=32:x=62:y=h-88:borderw=2:bordercolor=black@0.7:"
          f"alpha='if(lt(t,0.4),t/0.4,if(lt(t,3.6),1,if(lt(t,4.2),(4.2-t)/0.6,0)))',"
          f"fade=t=in:st=0:d=0.5,fade=t=out:st={max(0, dur - 0.5):.2f}:d=0.5,format=yuv420p")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-framerate", str(FPS), "-i", os.path.join(FR, "f%05d.xwd"),
                    "-vf", vf, "-c:v", "libx264", "-preset", "medium", "-crf", "23", "-pix_fmt", "yuv420p", out], check=False)
    shutil.rmtree(FR, ignore_errors=True)
    if os.path.exists(out):
        segments.append(out)
        say(f"Abschnitt {name}: {n} Bilder, {dur:.1f} s")


def preload(points):
    for (cam, tgt) in points:
        tp(cam, tgt)
        time.sleep(7)


for sid in ORDER:
    s = sites.get(sid)
    d = manifest.get(sid)
    if not s or not d or "gold" not in s:
        say(f"{sid}: nicht gebaut - uebersprungen"); continue
    cx, cz = s["x"] + 0.5, s["z"] + 0.5
    gx, gy, gz = s["gold"]["x"] + 0.5, s["gold"]["y"] + 0.5, s["gold"]["z"] + 0.5
    sx, sy, sz = d["size"]
    S = max(sx, sz)
    alt = (gx, gy + 2.2, gz)                        # Altar (steht auf dem Goldblock)
    path = []
    if sid == "shadow_blade":
        # oben um die eingestuerzten Tuerme, dann durch den Einbruch hinab in die Stadt, Runde, Altar
        top_y = gy + 120
        R = S * 0.55
        N1 = 9 * FPS
        for i in range(N1):
            a = 2 * math.pi * 0.6 * i / N1 + 0.6
            path.append(((cx + math.cos(a) * R, top_y, cz + math.sin(a) * R), (cx, gy + 80, cz)))
        last = path[-1][0]
        N2 = 3 * FPS                                   # ueber den Einbruch fliegen
        for i in range(N2):
            t = ease(i / (N2 - 1))
            cam = (last[0] + (gx - last[0]) * t, top_y, last[2] + (gz + 2 - last[2]) * t)
            path.append((cam, (gx, gy + 80 - 60 * t, gz)))
        N2b = 5 * FPS                                  # senkrecht hinab in die Stadt
        for i in range(N2b):
            t = ease(i / (N2b - 1))
            y = top_y + (gy + 16 - top_y) * t
            path.append(((gx, y, gz + 2 + 1 * t), (gx, y - 30 + 25 * t, gz - 12 * t)))
        N3 = 8 * FPS
        for i in range(N3):
            a = math.pi / 2 + 2 * math.pi * 0.75 * i / N3
            r = 3 + 21 * ease(min(1, i / (N3 * 0.3)))
            path.append(((gx + math.cos(a) * r, gy + 16 - 4 * i / N3, gz + math.sin(a) * r), (gx, gy + 2, gz)))
        pre = [((cx, top_y, cz), (cx, gy, cz)), ((gx, gy + 14, gz + 18), (gx, gy, gz)), ((gx - 18, gy + 12, gz), (gx, gy, gz))]
    else:
        top = gy + sy * 0.3
        R = S * 0.68
        H0 = top + S * 0.28
        N1 = 14 * FPS
        a0 = math.atan2(gz - cz, gx - cx) + math.pi          # Start gegenueber dem Altar, Runde endet ueber dem Altar
        for i in range(N1):
            a = a0 + 2 * math.pi * i / N1
            path.append(((cx + math.cos(a) * R, H0, cz + math.sin(a) * R), (cx, gy, cz)))
        # Anflug auf den Altar
        last = path[-1][0]
        vx, vz = cx - gx, cz - gz
        ln = math.hypot(vx, vz)
        if ln < 4:
            vx, vz, ln = math.cos(a0 + math.pi), math.sin(a0 + math.pi), 1.0
        ux, uz = -vx / ln, -vz / ln                             # von der Mitte weg zeigend? -> Kamera auf der Mitte-Seite
        near = (gx - ux * 7.5, gy + 4.0, gz - uz * 7.5)
        N2 = 4 * FPS
        for i in range(N2):
            t = ease(i / (N2 - 1))
            cam = tuple(last[k] + (near[k] - last[k]) * t for k in range(3))
            tgt = tuple((cx, gy, cz)[k] + (alt[k] - (cx, gy, cz)[k]) * t for k in range(3))
            path.append((cam, tgt))
        # langsamer Halbkreis um den Altar
        N3 = 6 * FPS
        b0 = math.atan2(near[2] - gz, near[0] - gx)
        for i in range(N3):
            b = b0 + math.pi * 0.6 * ease(i / (N3 - 1))
            r = 7.5 - 1.5 * i / N3
            path.append(((gx + math.cos(b) * r, gy + 4.0 - 1.0 * i / N3, gz + math.sin(b) * r), alt))
        pre = [((cx + math.cos(a0 + k * math.pi / 2) * R, H0, cz + math.sin(a0 + k * math.pi / 2) * R), (cx, gy, cz)) for k in range(4)]
        pre.append((near, alt))
    say(f"{sid}: Vorladen ...")
    preload(pre)
    tp(path[0][0], path[0][1])
    time.sleep(12)
    record(path)
    encode(sid, *TITLES[sid])

client.kill(); xvfb.kill()
console("stop")
try:
    server.wait(120)
except subprocess.TimeoutExpired:
    server.kill()

# ---------------------------------------------------------------------- 4) Zusammenschneiden
lst = os.path.join(OUT, "list.txt")
open(lst, "w").write("".join(f"file '{os.path.abspath(p)}'\n" for p in segments))
final = os.path.join(OUT, "ArtifactSMP-Strukturen-Rundflug.mp4")
subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", lst, "-c", "copy",
                "-movflags", "+faststart", final], check=False)
# GitHub erlaubt hoechstens 100 MB pro Datei -> falls noetig mit fester Bitrate neu kodieren (Ziel ~88 MB)
if os.path.exists(final) and os.path.getsize(final) > 90 * 1024 * 1024:
    dur = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", final],
                               capture_output=True, text=True).stdout.strip() or "1")
    kbps = int(88 * 8 * 1024 / dur) - 20
    small = final.replace(".mp4", "_k.mp4")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", final, "-c:v", "libx264", "-preset", "slow", "-b:v", f"{kbps}k",
                    "-maxrate", f"{int(kbps * 1.3)}k", "-bufsize", f"{kbps * 2}k", "-pix_fmt", "yuv420p", "-movflags", "+faststart", small], check=False)
    if os.path.exists(small):
        os.replace(small, final)
say(f"Video: {os.path.getsize(final) // (1024 * 1024) if os.path.exists(final) else 0} MB, {len(segments)} Abschnitte")
for p in segments:
    os.remove(p)
open(os.path.join(OUT, "bericht.txt"), "w").write("\n".join(report) + "\n")
