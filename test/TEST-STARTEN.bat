@echo off
title ArtifactSMP Plugin-Test
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start-test.ps1" -AcceptEula
echo.
echo Test beendet. Ergebnisse im Ordner "ergebnisse". Dieses Fenster kann geschlossen werden.
pause
