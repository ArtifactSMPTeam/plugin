#!/usr/bin/env bash
# Welt-Test: echter Purpur-Server mit NORMALER Weltgenerierung + Strukturen-Plugin (automatischer Modus),
# danach fotografiert ein echter Minecraft-Client (Software-Rendering unter Xvfb) jede Struktur.
# Aufruf: test/world/run.sh <ArtifactSMP-plugin.jar>
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
JAR=$(readlink -f "$1")
MC=${MC_VERSION:-26.2}
SEED=${SEED:-20261213}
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
motd=ArtifactSMP Welt-Test
P
cat > plugins/ArtifactSMP-plugin/config.yml <<C
resourcepack:
  enabled: false
newer_clients:
  install_viaversion: false
language:
  ask_on_first_join: false
C
cat > plugins/ArtifactSMP-plugin/structures/config.yml <<C
# groesserer Bereich als auf dem echten Server, damit sich ein Seed mit allen seltenen Biomen (Pilzinsel, Mesa, ...) findet
world:
  world_size: 8000
  min_area: 2000
  max_area: 7500
generation:
  ms_per_tick: 40
C
# photos.py startet den Server selbst, sucht einen Seed, in dem alle 8 Biome im Bereich vorkommen, baut und fotografiert
python3 "$HERE/photos.py" "$SRV" "$HERE/../../src/main/resources/structures/structures.json" "$HERE/out" "$SEED"
