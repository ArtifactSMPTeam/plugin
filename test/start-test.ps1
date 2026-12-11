# ArtifactSMP Plugin-Test: lokaler Purpur-Server (nur 127.0.0.1) + zwei headless Test-Bots (mineflayer)
param([switch]$AcceptEula)
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$base = $PSScriptRoot
$srv  = Join-Path $base 'server'
$rt   = Join-Path $base 'runtime'
$bot  = Join-Path $base 'bot'
$res  = Join-Path $base 'ergebnisse'
New-Item -ItemType Directory -Force -Path $srv, $rt, $bot, $res, (Join-Path $srv 'plugins\ArtifactSMP-plugin') | Out-Null
Remove-Item -Force -ErrorAction SilentlyContinue (Join-Path $res '*')
Start-Transcript -Path (Join-Path $res 'ablauf.txt') | Out-Null
function Step($t) { Write-Host ""; Write-Host "==> $t" -ForegroundColor Cyan }

if (-not $AcceptEula) { Write-Host "Abbruch: Die Minecraft-EULA muss akzeptiert werden (-AcceptEula)." -ForegroundColor Red; exit 1 }

# ---------- Java 21 ----------
Step 'Java 21 suchen'
$java = $null
try {
  $v = (& java -version 2>&1 | Out-String)
  if ($v -match 'version "(\d+)') { if ([int]$Matches[1] -ge 21) { $java = 'java' } }
} catch {}
if (-not $java) {
  $jdir = Join-Path $rt 'java'
  $jexe = Get-ChildItem -Path $jdir -Recurse -Filter java.exe -ErrorAction SilentlyContinue | Select-Object -First 1
  if (-not $jexe) {
    Step 'Java 21 (Temurin JRE, portabel) herunterladen'
    $zip = Join-Path $rt 'java.zip'
    Invoke-WebRequest -UseBasicParsing -Uri 'https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jre/hotspot/normal/eclipse' -OutFile $zip
    Expand-Archive -Force -Path $zip -DestinationPath $jdir
    Remove-Item $zip
    $jexe = Get-ChildItem -Path $jdir -Recurse -Filter java.exe | Select-Object -First 1
  }
  $java = $jexe.FullName
}
Write-Host "Java: $java"

# ---------- Node.js ----------
Step 'Node.js suchen'
$node = $null; $npm = $null
try { $nv = (& node -v 2>$null); if ($nv -match '^v(\d+)' -and [int]$Matches[1] -ge 18) { $node = 'node'; $npm = 'npm.cmd' } } catch {}
if (-not $node) {
  $ndir = Join-Path $rt 'node'
  $nexe = Get-ChildItem -Path $ndir -Recurse -Filter node.exe -ErrorAction SilentlyContinue | Select-Object -First 1
  if (-not $nexe) {
    Step 'Node.js 22 (portabel) herunterladen'
    $zip = Join-Path $rt 'node.zip'
    Invoke-WebRequest -UseBasicParsing -Uri 'https://nodejs.org/dist/v22.12.0/node-v22.12.0-win-x64.zip' -OutFile $zip
    Expand-Archive -Force -Path $zip -DestinationPath $ndir
    Remove-Item $zip
    $nexe = Get-ChildItem -Path $ndir -Recurse -Filter node.exe | Select-Object -First 1
  }
  $node = $nexe.FullName
  $npm = Join-Path $nexe.DirectoryName 'npm.cmd'
  $env:Path = $nexe.DirectoryName + ';' + $env:Path
}
Write-Host "Node: $node"

# ---------- Test-Bot ----------
Step 'Test-Bot (mineflayer) installieren'
Copy-Item -Force (Join-Path $base 'test-bot.js') $bot
Push-Location $bot
if (-not (Test-Path (Join-Path $bot 'node_modules\mineflayer'))) {
  if (-not (Test-Path (Join-Path $bot 'package.json'))) { '{"name":"artifactsmp-testbot","private":true}' | Set-Content -Encoding ascii (Join-Path $bot 'package.json') }
  & $npm install mineflayer@4 --no-audit --no-fund --loglevel=error
}
Pop-Location

# ---------- Server ----------
Step 'Purpur 1.21.4 vorbereiten'
$pj = Join-Path $srv 'purpur.jar'
if (-not (Test-Path $pj)) { Invoke-WebRequest -UseBasicParsing -Uri 'https://api.purpurmc.org/v2/purpur/1.21.4/latest/download' -OutFile $pj }
Copy-Item -Force (Join-Path $base 'server.properties') $srv
Copy-Item -Force (Join-Path $base 'ops.json') $srv
'eula=true' | Set-Content -Encoding ascii (Join-Path $srv 'eula.txt')
Get-ChildItem (Join-Path $srv 'plugins') -Filter 'ArtifactSMP-plugin-*.jar' | Remove-Item -Force
Copy-Item -Force (Get-ChildItem $base -Filter 'ArtifactSMP-plugin-*.jar' | Select-Object -First 1).FullName (Join-Path $srv 'plugins')
# Waffen-Configs neu erzeugen lassen, eigene Test-config.yml (Resourcepack auf 127.0.0.1)
Get-ChildItem (Join-Path $srv 'plugins\ArtifactSMP-plugin') -File -ErrorAction SilentlyContinue | Remove-Item -Force
Copy-Item -Force (Join-Path $base 'plugin-config.yml') (Join-Path $srv 'plugins\ArtifactSMP-plugin\config.yml')
Copy-Item -Force (Join-Path $base 'resourcepack.zip') (Join-Path $srv 'plugins\ArtifactSMP-plugin\resourcepack.zip')
if (Test-Path (Join-Path $srv 'testwelt')) { Remove-Item -Recurse -Force (Join-Path $srv 'testwelt*') }

Step 'Server starten (erster Start laedt Minecraft-Dateien, kann 1-3 Minuten dauern)'
$log = Join-Path $res 'server-konsole.txt'
$p = Start-Process -FilePath $java -ArgumentList '-Xms1G','-Xmx2G','-jar','purpur.jar','--nogui' -WorkingDirectory $srv `
     -RedirectStandardOutput $log -RedirectStandardError (Join-Path $res 'server-fehler.txt') -PassThru -WindowStyle Hidden
$ok = $false
for ($i = 0; $i -lt 360; $i++) {
  Start-Sleep -Seconds 1
  if ($p.HasExited) { break }
  if ((Test-Path $log) -and (Select-String -Path $log -Pattern 'Done \(' -Quiet)) { $ok = $true; break }
}
if (-not $ok) {
  Write-Host 'Server ist nicht gestartet - siehe ergebnisse\server-konsole.txt' -ForegroundColor Red
  if (-not $p.HasExited) { Stop-Process -Id $p.Id -Force }
  Stop-Transcript | Out-Null; exit 2
}
Write-Host 'Server laeuft.'

Step 'Bots testen alle Waffen (ca. 3-4 Minuten)'
Push-Location $bot
& $node test-bot.js $srv $res
Pop-Location

Step 'Server stoppen'
if (-not $p.WaitForExit(60000)) { Stop-Process -Id $p.Id -Force }
Copy-Item -Force (Join-Path $srv 'logs\latest.log') (Join-Path $res 'server-latest.log') -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force -Path (Join-Path $res 'plugin-ordner') | Out-Null
Get-ChildItem (Join-Path $srv 'plugins\ArtifactSMP-plugin') -File | Where-Object { $_.Extension -ne '.zip' } |
  Copy-Item -Destination (Join-Path $res 'plugin-ordner') -Force
'fertig' | Set-Content -Encoding ascii (Join-Path $res 'FERTIG.txt')
Step 'Fertig'
Get-Content (Join-Path $res 'test-bericht.txt') -ErrorAction SilentlyContinue
Stop-Transcript | Out-Null
