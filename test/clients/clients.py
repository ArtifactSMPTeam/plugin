"""Client-Versions-Test: Purpur-Server (26.2) nur mit unserem Plugin starten, das Plugin installiert ViaVersion, Neustart,
dann treten echte Minecraft-Clients mehrerer Versionen bei (Xvfb), laden das Resourcepack und benutzen alle Waffen.
Aufruf: clients.py <plugin.jar> <resourcepack.zip> <out-dir> <version> [version ...]   (erste Version = Vergleich)"""
import os, re, shutil, struct, subprocess, sys, time, urllib.request

JAR, PACK, OUT = map(os.path.abspath, sys.argv[1:4])
VERSIONS = sys.argv[4:]
HERE = os.path.dirname(os.path.abspath(__file__))
SRV = os.path.join(HERE, "server")
LOG = os.path.join(SRV, "server.log")
WEAPONS = ["bergspalter", "blutmond_katana", "chronos_zepter", "frost_scythe", "donnerhammer", "shadow_blade", "dragons_crossbow", "poseidons_trident"]
report, failed = [], 0
os.makedirs(OUT, exist_ok=True)


def say(m):
    print(m, flush=True); report.append(m)


def ok(name, cond, info=""):
    global failed
    failed += not cond
    say(("OK   " if cond else "FAIL ") + name + (f" - {info}" if info else ""))


def log(start=0):
    try:
        return open(LOG, encoding="utf-8", errors="replace").read()[start:]
    except FileNotFoundError:
        return ""


def wait(pat, timeout, start=0):
    end = time.time() + timeout
    while time.time() < end:
        m = re.search(pat, log(start))
        if m:
            return m
        time.sleep(1)


server = None


def con(cmd, t=0.3):
    server.stdin.write((cmd + "\n").encode()); server.stdin.flush(); time.sleep(t)


def start():
    global server
    server = subprocess.Popen(["java", "-Xmx3G", "-jar", "purpur.jar", "--nogui"], cwd=SRV, stdin=subprocess.PIPE,
                              stdout=open(LOG, "w"), stderr=subprocess.STDOUT)
    if not wait(r"Done \(", 600):
        print(log()[-4000:]); sys.exit("Server startet nicht")


def stop():
    con("stop")
    try:
        server.wait(120)
    except subprocess.TimeoutExpired:
        server.kill()


shutil.rmtree(SRV, ignore_errors=True)
data = os.path.join(SRV, "plugins", "ArtifactSMP-plugin")
os.makedirs(data)
req = urllib.request.Request("https://api.purpurmc.org/v2/purpur/26.2/latest/download", headers={"User-Agent": "artifactsmp-test"})
open(os.path.join(SRV, "purpur.jar"), "wb").write(urllib.request.urlopen(req).read())
shutil.copy(JAR, os.path.join(SRV, "plugins")); shutil.copy(PACK, os.path.join(data, "resourcepack.zip"))
open(os.path.join(SRV, "eula.txt"), "w").write("eula=true\n")
open(os.path.join(SRV, "server.properties"), "w").write("online-mode=false\nenforce-secure-profile=false\nlevel-type=minecraft\\:flat\nspawn-protection=0\n"
    "difficulty=normal\nview-distance=5\nsimulation-distance=4\ngenerate-structures=false\nspawn-monsters=false\nmax-players=5\n")
open(os.path.join(data, "config.yml"), "w").write("resourcepack:\n  public_address: 127.0.0.1\nlanguage:\n  ask_on_first_join: false\n"
    "join_hint:\n  enabled: false\ndebug:\n  faehigkeiten: true\n")

# 1) Erster Start: Plugin installiert ViaVersion selbst
start()
m = wait(r"ViaVersion (\S+) wurde installiert|ViaVersion konnte nicht geladen werden.*", 120)
ok("ViaVersion wird automatisch installiert", bool(m and m.group(1)) and os.path.isfile(os.path.join(SRV, "plugins", "ViaVersion.jar")), m.group(0) if m else "keine Meldung")
stop()
# 2) Neustart: ViaVersion aktiv
start()
m = wait(r"ViaVersion (\S+) ist installiert", 30)
ok("ViaVersion laeuft nach dem Neustart", bool(m), m.group(0) if m else "")

mc = os.path.expanduser("~/.minecraft")
os.makedirs(mc, exist_ok=True)


def nbt(s):
    b = s.encode(); return struct.pack(">H", len(b)) + b


def servers_dat():   # Resourcepack ohne Nachfrage annehmen
    entries = b""
    ips = ["127.0.0.1", "127.0.0.1:25565"]
    for ip in ips:
        entries += b"\x08" + nbt("name") + nbt("Test") + b"\x08" + nbt("ip") + nbt(ip) + b"\x01" + nbt("acceptTextures") + b"\x01" + b"\x00"
    open(os.path.join(mc, "servers.dat"), "wb").write(b"\x0a" + nbt("") + b"\x09" + nbt("servers") + b"\x0a" + struct.pack(">i", len(ips)) + entries + b"\x00")


env = dict(os.environ, DISPLAY=":99", LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", MESA_GL_VERSION_OVERRIDE="4.5")
xvfb = subprocess.Popen(["Xvfb", ":99", "-screen", "0", "1280x720x24", "-nolisten", "tcp", "+extension", "GLX", "+render"])
time.sleep(3)
subprocess.run("glxinfo -B | head -20; glxinfo | grep -A12 'GLX Visuals' ; glxinfo | grep -c ' r  y  ' ; glxinfo | grep -i 'srgb\\|glx extensions' | head", shell=True, env=env)


def x(*a):
    subprocess.run(["xdotool", *a], env=env, check=False)


def shot(name):
    p = os.path.join(OUT, name + ".png")
    subprocess.run(["import", "-display", ":99", "-window", "root", p], check=False)
    return p


# Ohne Grafikkarte: verschiedene Wege zum Software-Rendering (26.4 nimmt nicht jeden)
GRAPHICS = [("glx", {}), ("egl", {"SDL_VIDEO_FORCE_EGL": "1"}), ("egl_x11", {"SDL_VIDEO_X11_FORCE_EGL": "1", "SDL_VIDEO_FORCE_EGL": "1", "EGL_PLATFORM": "x11"}),
            ("glx_pur", {"MESA_GL_VERSION_OVERRIDE": "4.6", "MESA_GLSL_VERSION_OVERRIDE": "460"})]
used = {}
for v in VERSIONS:
    name = "Client" + v.replace(".", "_")
    servers_dat()
    open(os.path.join(mc, "options.txt"), "w").write("\n".join([
        "renderDistance:5", "simulationDistance:5", "guiScale:2", "maxFps:30", "enableVsync:false", "onboardAccessibility:false",
        "skipMultiplayerWarning:true", "tutorialStep:none", "joinedFirstServer:true", "pauseOnLostFocus:false", "narrator:0",
        "soundCategory_master:0.0", "toggleCrouch:false"]) + "\n")
    n0 = len(log())
    clog = os.path.join(OUT, f"client_{v}.log")
    joined = None
    for gname, genv in GRAPHICS:
        client = subprocess.Popen(["portablemc", "start", v, "-u", name, "--join-server", "127.0.0.1", "--resolution", "1280x720", "--jvm-arg=-Xmx2G"],
                                  env=dict(env, **genv), stdout=open(clog, "w"), stderr=subprocess.STDOUT, start_new_session=True)
        end = time.time() + 420
        while time.time() < end and not joined and client.poll() is None:
            joined = re.search(name + r" joined the game", log(n0))
            c = open(clog, errors="replace").read()
            if "Failed to create window for OpenGL" in c or "No supported graphics" in c:
                break
            time.sleep(1)
        if joined:
            say(f"     {v}: Grafik {gname}")
            break
        say(f"     {v}: Grafik {gname} geht auf diesem Rechner nicht: " + " | ".join(
            l[-160:] for l in open(clog, errors="replace").read().splitlines() if "BackendCreation" in l or "Skipping" in l))
        time.sleep(2); shot(f"{v}_kein_beitritt_{gname}")
        try: os.killpg(client.pid, 9)
        except ProcessLookupError: pass
        time.sleep(2)
    if not joined:
        ok(f"{v}: Beitritt", False); continue
    m = wait(rf"Status von {name}: (SUCCESSFULLY_LOADED|FAILED\w*|DECLINED|INVALID_URL|DISCARDED)", 120, n0)
    proto = re.search(rf"Sende an {name} \(Client-Protokoll ([^,)]+)", log(n0))
    ok(f"{v}: Beitritt", True, f"Protokoll {proto.group(1) if proto else '?'}")
    ok(f"{v}: Resourcepack geladen", bool(m) and m.group(1) == "SUCCESSFULLY_LOADED", m.group(1) if m else "keine Antwort")
    for c in (f"op {name}", f"gamemode survival {name}", "time set 6000", f"clear {name}", "fill -3 -61 -3 12 -61 20 stone",
              "kill @e[type=iron_golem]"):
        con(c)
    for w in WEAPONS:
        con(f"a waffe give {w} {name}", 0.6)
    con(f"tp {name} 0 -60 0 0 10")
    con("summon iron_golem 0 -60 4 {NoAI:1b,PersistenceRequired:1b,attributes:[{id:\"minecraft:max_health\",base:1000}],Health:1000f}")
    time.sleep(8)
    x("mousemove", "640", "360")
    crops = []
    for i, w in enumerate(WEAPONS, 1):
        x("key", str(i)); time.sleep(1.5)
        crops.append(shot(f"{v}_{i}_{w}"))
    subprocess.run(["montage", *crops, "-tile", "4x2", "-geometry", "640x360+2+2", os.path.join(OUT, f"{v}_alle.jpg")], check=False)
    n1 = len(log())
    for i, w in enumerate(WEAPONS, 1):
        for sneak, act in ((0, "R"), (1, "R"), (0, "F"), (1, "F")):
            con(f"a waffe resetcd {name}", 0.1); con(f"tp {name} 0 -60 0 0 10", 0.1); con(f"effect give {name} instant_health 1 10 true", 0.1)
            con(f"kill @e[type=lightning_bolt]", 0.4)
            x("key", str(i)); time.sleep(0.4)
            if sneak: x("keydown", "shift"); time.sleep(0.4)
            if act == "R": x("click", "3")
            else: x("key", "f")
            time.sleep(0.8)
            if sneak: x("keyup", "shift")
            time.sleep(1.5)
        if i == 4: shot(f"{v}_x_kampf")
    time.sleep(2)
    used[v] = set(re.findall(rf"{name} nutzt (\S+)", log(n1)))
    say(f"     {v}: Faehigkeiten: {', '.join(sorted(used[v]))}")
    ok(f"{v}: Faehigkeiten loesen aus", len(used[v]) >= 8, f"{len(used[v])}")
    if v != VERSIONS[0] and VERSIONS[0] in used:
        miss = used[VERSIONS[0]] - used[v]
        ok(f"{v}: gleiche Faehigkeiten wie mit {VERSIONS[0]}", not miss, "fehlt: " + ", ".join(sorted(miss)) if miss else "")
    lost = re.search(rf"{name} (lost connection.*|left the game)", log(n0))
    ok(f"{v}: bleibt verbunden", not lost, lost.group(0) if lost else "")
    warn = [l for l in open(clog, errors="replace").read().splitlines() if "smp:" in l and re.search("WARN|ERROR|Missing|Unable|Failed", l)]
    ok(f"{v}: keine Fehler im Resourcepack", not warn, f"{len(warn)}: " + " | ".join(warn[:4]) if warn else "")
    con(f"clear {name}")
    os.killpg(client.pid, 9)
    wait(name + r" left the game", 40, n0); time.sleep(3)

err = [l for l in log().splitlines() if re.search("ERROR|SEVERE|Exception", l) and re.search("artifact|viaversion", l, re.I)]
ok("keine Fehler in der Server-Konsole", not err, " | ".join(err[:5]))
stop(); xvfb.kill()
shutil.copy(LOG, os.path.join(OUT, "server.log"))
say(f"ERGEBNIS: {failed} Fehler")
open(os.path.join(OUT, "bericht.txt"), "w").write("\n".join(report) + "\n")
sys.exit(1 if failed else 0)
