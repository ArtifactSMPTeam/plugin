#!/usr/bin/env bash
# Rundflug-Video: echter Purpur-Server (normale Weltgenerierung, KEINE World Border), ArtifactSMP baut alle
# Strukturen per /astructure place auto, setzt die Altaere, ein echter Minecraft-Client fliegt alles ab.
# Aufruf: test/video/run.sh <ArtifactSMP-plugin.jar> <resourcepack.zip>
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
JAR=$(readlink -f "$1"); PACK=$(readlink -f "$2")
MC=${MC_VERSION:-26.2}
SEED=${SEED:-380490239244}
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
# Resourcepack bekommt der Client lokal (kein Abfrage-Dialog); der Server schickt keins
cat > plugins/ArtifactSMP-plugin/config.yml <<C
resourcepack:
  enabled: false
language:
  ask_on_first_join: false
C
cat > plugins/ArtifactSMP-plugin/structures/config.yml <<C
world:
  world_size: 8000
  min_area: 2000
  max_area: 7500
generation:
  ms_per_tick: 45
C
python3 "$HERE/video.py" "$SRV" "$HERE/../../src/main/resources/structures/structures.json" "$HERE/out" "$SEED" "$PACK"
