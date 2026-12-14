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
curl -fsSL -o purpur.jar "https://api.purpurmc.org/v2/purpur/$MC/latest/download"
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
  url=$(curl -fsSL "https://api.modrinth.com/v2/project/$1/version?$q" | python3 -c "import sys,json; d=json.load(sys.stdin); print(d[0]['files'][0]['url'] if d else '')" || true)
  if [ -n "$url" ]; then curl -fsSL -o "$2/$(basename "$url" | sed 's/%20/ /g')" "$url" && echo "OK $1: $(basename "$url")"; return 0; fi
  echo "FEHLT $1 fuer $MC"; return 1
}
SHADERS=0
if [ "${USE_SHADERS:-1}" = "1" ] && fetch sodium "$MCDIR/mods" fabric && fetch iris "$MCDIR/mods" fabric; then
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
