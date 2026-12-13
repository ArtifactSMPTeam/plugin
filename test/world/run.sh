#!/usr/bin/env bash
# Welt-Test: echter Purpur-Server mit NORMALER Weltgenerierung + Strukturen-Plugin (automatischer Modus),
# danach fotografiert ein echter Minecraft-Client (Software-Rendering unter Xvfb) jede Struktur.
# Aufruf: test/world/run.sh <structures.jar>
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
JAR=$(readlink -f "$1")
MC=${MC_VERSION:-26.2}
SEED=${SEED:-20261213}
SRV="$HERE/server"
rm -rf "$SRV"; mkdir -p "$SRV/plugins/ArtifactSMP-Structures"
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
motd=ArtifactSMP Welt-Test
P
cat > plugins/ArtifactSMP-Structures/config.yml <<C
generation:
  auto: true
  ms_per_tick: 40
C
rm -f console.in; mkfifo console.in
( exec 3<>console.in; java -Xmx5G -jar purpur.jar --nogui < console.in > server.log 2>&1; echo "Server beendet" ) &
exec 3>console.in
echo "Server startet (Seed $SEED) ..."
python3 "$HERE/photos.py" "$SRV" "$HERE/../../structures-plugin/src/main/resources/structures/structures.json" "$HERE/out"
echo stop >&3
sleep 20
