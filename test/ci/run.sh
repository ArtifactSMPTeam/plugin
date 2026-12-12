#!/usr/bin/env bash
# Startet einen Paper-Server mit Plugin + Resourcepack und laesst test.js dagegen laufen.
# Aufruf: tests/ingame/run.sh <plugin.jar> <resourcepack.zip>
set -euo pipefail
JAR=$(readlink -f "$1"); PACK=$(readlink -f "$2")
MC=${MC_VERSION:-1.21.11}
HERE=$(cd "$(dirname "$0")" && pwd)
SRV=$HERE/server
rm -rf "$SRV"; mkdir -p "$SRV/plugins/ArtifactSMP-plugin"
cd "$SRV"

echo "Paper $MC herunterladen ..."
URL=$(curl -fsSL "https://fill.papermc.io/v3/projects/paper/versions/$MC/builds/latest" | python3 -c "import sys,json; print(json.load(sys.stdin)['downloads']['server:default']['url'])" || true)
if [ -z "$URL" ]; then
  B=$(curl -fsSL "https://api.papermc.io/v2/projects/paper/versions/$MC/builds" | python3 -c "import sys,json; b=json.load(sys.stdin)['builds'][-1]; print(b['build'], b['downloads']['application']['name'])")
  set -- $B; URL="https://api.papermc.io/v2/projects/paper/versions/$MC/builds/$1/downloads/$2"
fi
curl -fsSL -o paper.jar "$URL"

cp "$JAR" plugins/
cp "$PACK" plugins/ArtifactSMP-plugin/resourcepack.zip
cat > plugins/ArtifactSMP-plugin/config.yml <<'YML'
resourcepack:
  public_address: 127.0.0.1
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
tail -f console.in | java -Xmx2G -jar paper.jar --nogui > server.log 2>&1 &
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
PACK_ZIP="$PACK" MC_VERSION="$MC" node test.js
RESULT=$?
set -e

echo "stop" >&3
sleep 8; kill $SERVER_PID 2>/dev/null || true

echo "==== Server-Fehler (Plugin) ===="
if grep -nE "ERROR|Exception|SEVERE" "$SRV/server.log" | grep -iE "artifact|de\.artifactsmp" ; then
  echo "FAIL Fehler in der Server-Konsole" | tee -a results.txt
  RESULT=1
else
  echo "OK   keine Plugin-Fehler in der Konsole" | tee -a results.txt
fi
grep -E "ArtifactSMP|Resourcepack|verwaist" "$SRV/server.log" | tail -40 || true
exit $RESULT
