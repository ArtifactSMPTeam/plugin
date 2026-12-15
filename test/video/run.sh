#!/usr/bin/env bash
# Rundflug-Video (ein Abschnitt): echter Purpur-Server + echter Minecraft-Client (Fabric + Sodium + Iris + Solas, falls
# fuer die Version verfuegbar), Xvfb in 2560x1440.
# Aufruf: test/video/run.sh <ArtifactSMP-plugin.jar> <resourcepack.zip> <mode: bench|render> [struktur-id] [teil] [teile]
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
JAR=$(readlink -f "$1"); PACK=$(readlink -f "$2"); MODE=$3; SID=${4:-}; PART=${5:-0}; PARTS=${6:-1}
MC=${MC_VERSION:-26.2}
SEED=${SEED:--8645642724333357244}
SRV="$HERE/server"
rm -rf "$SRV"; mkdir -p "$SRV/plugins/ArtifactSMP-plugin/structures"
cd "$SRV"
curl -fsSL --retry 5 --retry-delay 10 --retry-all-errors -o purpur.jar "https://api.purpurmc.org/v2/purpur/$MC/latest/download"
cp "$JAR" plugins/
echo "eula=true" > eula.txt
cat > server.properties <<P
online-mode=false
enforce-secure-profile=false
level-seed=$SEED
view-distance=12
simulation-distance=4
spawn-protection=0
max-players=5
spawn-monsters=false
motd=ArtifactSMP Rundflug
P
cat > plugins/ArtifactSMP-plugin/config.yml <<C
resourcepack:
  enabled: false
language:
  ask_on_first_join: false
C
cat > plugins/ArtifactSMP-plugin/structures/config.yml <<C
world:
  world_size: 7000
  min_area: 2000
  max_area: 6800
generation:
  ms_per_tick: 45
C

# ---- Client: Fabric + Sodium + Iris + Solas (Modrinth), sonst Vanilla
MCDIR="$HOME/.minecraft"; mkdir -p "$MCDIR/mods" "$MCDIR/shaderpacks" "$MCDIR/config" "$MCDIR/resourcepacks"
cp "$PACK" "$MCDIR/resourcepacks/artifactsmp.zip"
VERSION_ARG="$MC"
fetch() {   # $1 = Projekt, $2 = Ziel, $3 = Loader-Filter (leer fuer Shader)
  local q="game_versions=%5B%22$MC%22%5D"
  [ -n "$3" ] && q="$q&loaders=%5B%22$3%22%5D"
  local url
  url=$(curl -fsSL --retry 5 --retry-delay 10 --retry-all-errors "https://api.modrinth.com/v2/project/$1/version?$q" | python3 -c "import sys,json; d=json.load(sys.stdin); print(d[0]['files'][0]['url'] if d else '')" || true)
  if [ -n "$url" ]; then curl -fsSL --retry 5 --retry-delay 10 --retry-all-errors -o "$2/$(basename "$url" | sed 's/%20/ /g')" "$url" && echo "OK $1: $(basename "$url")"; return 0; fi
  echo "FEHLT $1 fuer $MC"; return 1
}
# Iris + genau die Sodium-Version, die zu dieser Iris passt (neuestes Sodium bricht manchmal aeltere Iris)
fetch_pair() {
  python3 - "$MC" "$MCDIR/mods" <<'PY'
import json, sys, urllib.request, urllib.parse
mc, dst = sys.argv[1], sys.argv[2]
import time
def retry(fn, *a):
    for i in range(6):
        try:
            return fn(*a)
        except Exception as e:
            print("Modrinth-Fehler, neuer Versuch:", e); time.sleep(10 + 10 * i)
    return fn(*a)
def get(u):
    return retry(lambda: json.load(urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "artifactsmp-video"}))))
q = "game_versions=" + urllib.parse.quote(json.dumps([mc])) + "&loaders=" + urllib.parse.quote(json.dumps(["fabric"]))
iris = get(f"https://api.modrinth.com/v2/project/iris/version?{q}")
sod = get(f"https://api.modrinth.com/v2/project/sodium/version?{q}")
if not iris or not sod:
    print("FEHLT iris/sodium"); sys.exit(1)
iv = iris[0]
want = [d.get("version_id") for d in iv.get("dependencies", []) if d.get("project_id") == sod[0]["project_id"] and d.get("version_id")]
cands = [v for v in sod if v["id"] in want] or [v for v in sod if v["date_published"] <= iv["date_published"]] or sod
sv = cands[0]
for v in (iv, sv):
    f = v["files"][0]
    retry(urllib.request.urlretrieve, f["url"], f"{dst}/{f['filename']}")
    print("OK", f["filename"])
PY
}
SHADERS=0
if [ "${USE_SHADERS:-1}" = "1" ] && fetch_pair; then
  if fetch solas-shader "$MCDIR/shaderpacks" ""; then
    SP=$(ls "$MCDIR/shaderpacks" | head -1)
    printf 'enableShaders=true\nshaderPack=%s\nmaxShadowRenderDistance=8\n' "$SP" > "$MCDIR/config/iris.properties"
    VERSION_ARG="fabric:$MC"; SHADERS=1
  fi
fi
[ "$SHADERS" = "1" ] || rm -f "$MCDIR/mods/"*.jar
echo "Client-Version: $VERSION_ARG  (Shader: $SHADERS)"
export VERSION_ARG SHADERS
python3 "$HERE/video.py" "$SRV" "$HERE/../../src/main/resources/structures" "$HERE/out" "$MODE" "$SID" "$PART" "$PARTS"
