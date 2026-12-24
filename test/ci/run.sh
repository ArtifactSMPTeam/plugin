#!/usr/bin/env bash
# Startet einen Paper-Server mit Plugin + Resourcepack und laesst test.js dagegen laufen.
# Aufruf: tests/ingame/run.sh <plugin.jar> <resourcepack.zip>
set -euo pipefail
JAR=$(readlink -f "$1"); PACK=$(readlink -f "$2")
MC=${MC_VERSION:-26.2}            # wie auf dem echten Server (Purpur 26.2)
HERE=$(cd "$(dirname "$0")" && pwd)
SRV=$HERE/server
rm -rf "$SRV"; mkdir -p "$SRV/plugins/ArtifactSMP-plugin"
cd "$SRV"

SERVER=${SERVER:-purpur}
echo "$SERVER $MC herunterladen ..."
if [ "$SERVER" = purpur ]; then
  curl -fsSL -o paper.jar "https://api.purpurmc.org/v2/purpur/$MC/latest/download"
else
  URL=$(curl -fsSL "https://fill.papermc.io/v3/projects/paper/versions/$MC/builds/latest" | python3 -c "import sys,json; print(json.load(sys.stdin)['downloads']['server:default']['url'])" || true)
  if [ -z "$URL" ]; then
    B=$(curl -fsSL "https://api.papermc.io/v2/projects/paper/versions/$MC/builds" | python3 -c "import sys,json; b=json.load(sys.stdin)['builds'][-1]; print(b['build'], b['downloads']['application']['name'])")
    set -- $B; URL="https://api.papermc.io/v2/projects/paper/versions/$MC/builds/$1/downloads/$2"
  fi
  curl -fsSL -o paper.jar "$URL"
fi
ls -la paper.jar

# Test-Bot (mineflayer) kann ggf. nur eine aeltere Version -> ViaVersion/ViaBackwards auf dem Testserver
if [ -n "${BOT_VERSION:-}" ] && [ "$BOT_VERSION" != "$MC" ]; then
  for P in ViaVersion ViaBackwards; do
    V=$(curl -fsSL "https://hangar.papermc.io/api/v1/projects/$P/latestrelease" || true)
    if [ -n "$V" ] && curl -fsSL -o "plugins/$P.jar" "https://hangar.papermc.io/api/v1/projects/$P/versions/$V/PAPER/download"; then
      echo "$P $V (Hangar)"
    else
      U=$(curl -fsSL "https://api.github.com/repos/ViaVersion/$P/releases/latest" | python3 -c "import sys,json; print([a['browser_download_url'] for a in json.load(sys.stdin)['assets'] if a['name'].endswith('.jar')][0])")
      curl -fsSL -o "plugins/$P.jar" "$U"; echo "$P (GitHub) $U"
    fi
  done
fi

# WorldEdit fuer den Schematic-Test (wenn fuer diese Version verfuegbar)
WE=$(curl -fsSL "https://api.modrinth.com/v2/project/worldedit/version?loaders=%5B%22paper%22%5D&game_versions=%5B%22$MC%22%5D" \
  | python3 -c "import sys,json; v=json.load(sys.stdin); print(v[0]['files'][0]['url'] if v else '')" || true)
if [ -n "$WE" ]; then
  curl -fsSL -o plugins/WorldEdit.jar "$WE" && echo "WorldEdit: $WE"
  mkdir -p plugins/WorldEdit/schematics && cp -v "$HERE/../../structures/"*.schem plugins/WorldEdit/schematics/; ls -la plugins/WorldEdit/schematics
else
  echo "WorldEdit fuer $MC nicht gefunden - Schematic-Test wird uebersprungen"
fi

cp "$JAR" plugins/
# Fundorte aus einer frueheren Welt: einmal ohne Welt-Kennung (vor 2.0.43), einmal mit fremder - beide duerfen nie angezeigt werden
mkdir -p plugins/ArtifactSMP-plugin
cat > plugins/ArtifactSMP-plugin/weapon-tracking.yml <<'YML'
weapons:
  poseidons_trident: {kind: LOST, holder: '', world: world, x: 9999.5, y: 70.0, z: 9999.5, time: 1700000000000, detail: lava}
  bergspalter: {kind: CONTAINER, holder: '', world: world, world_id: 00000000-0000-4000-8000-000000000001, x: 9999.5, y: 70.0, z: 9999.5, time: 1700000000000, detail: chest}
YML
# Platzhalter fuer Artifact-Apostel (fuer Apostel gelten die Regeln nicht); das echte Plugin liegt nicht in diesem Repo
java -Dpaperclip.patchonly=true -jar paper.jar > /dev/null
mkdir -p stub && javac -nowarn -proc:none -d stub -cp "$(find libraries -name '*.jar' | paste -sd:)" "$HERE/apostel-stub/ApostelStub.java"
cp "$HERE/apostel-stub/plugin.yml" stub/ && jar cf plugins/Artifact-Apostel.jar -C stub .
# Strukturen (im Plugin enthalten): schneller bauen im Test
mkdir -p plugins/ArtifactSMP-plugin/structures
printf 'generation:\n  ms_per_tick: 30\n' > plugins/ArtifactSMP-plugin/structures/config.yml
cp "$PACK" plugins/ArtifactSMP-plugin/resourcepack.zip
cat > plugins/ArtifactSMP-plugin/config.yml <<'YML'
resourcepack:
  public_address: 127.0.0.1
newer_clients:
  install_viaversion: false
debug:
  schaden: true
  faehigkeiten: true
YML
echo "eula=true" > eula.txt
cat > server.properties <<'PROPS'
online-mode=false
level-type=minecraft\:flat
spawn-protection=0
difficulty=normal
view-distance=4
simulation-distance=4
generate-structures=false
spawn-monsters=false
spawn-npcs=false
spawn-animals=false
max-players=10
enable-command-block=true
PROPS
python3 - <<'PY'
import json, uuid, hashlib
def off(n):
    h = bytearray(hashlib.md5(("OfflinePlayer:" + n).encode()).digest()); h[6] = h[6] & 0x0f | 0x30; h[8] = h[8] & 0x3f | 0x80
    return str(uuid.UUID(bytes=bytes(h)))
json.dump([{"uuid": off("TestBot"), "name": "TestBot", "level": 4, "bypassesPlayerLimit": False}], open("ops.json", "w"))
PY

mkfifo console.in
# Server liest Konsolen-Befehle direkt aus der FIFO; fd 3 haelt sie offen (sonst EOF)
java -Xmx3G -jar paper.jar --nogui < console.in > server.log 2>&1 &
SERVER_PID=$!
exec 3> console.in
for i in $(seq 1 180); do
  grep -q 'Done (' server.log && break
  sleep 1
done
grep -q 'Done (' server.log || { tail -80 server.log; echo "Server startet nicht"; exit 1; }
echo "Server laeuft."

cd "$HERE"
[ -d node_modules ] || npm install --silent --no-audit --no-fund
set +e
PACK_ZIP="$PACK" MC_VERSION="${BOT_VERSION:-$MC}" CONSOLE="$SRV/console.in" SERVER_LOG="$SRV/server.log" node "${TEST_FILE:-test.js}"
RESULT=$?
set -e

echo "stop" >&3
sleep 8; kill $SERVER_PID 2>/dev/null || true

echo "==== Strukturen-Warnungen ===="
grep -E "nicht erkannt|ArtifactSMP-Structures.*(WARN|SEVERE)|(WARN|ERROR).*ArtifactSMP-Structures" "$SRV/server.log" | head -20 || true
echo "==== Server-Fehler (Plugin) ===="
if grep -nE "ERROR|Exception|SEVERE" "$SRV/server.log" | grep -iE "artifact|de\.artifactsmp" | grep -v "Disconnected\|lost connection\|config.yml ist fehlerhaft" ; then
  echo "FAIL Fehler in der Server-Konsole" | tee -a results.txt
  RESULT=1
else
  echo "OK   keine Plugin-Fehler in der Konsole" | tee -a results.txt
fi
grep -E "ArtifactSMP|Resourcepack|verwaist|Pack-Debug|TestBot3|Mace|Zeitlupe|Exception" "$SRV/server.log" | tail -80 || true
exit $RESULT
