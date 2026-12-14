# Zusammenarbeit

Das Minimum, damit mehrere Leute gleichzeitig an diesem Repo arbeiten können.
Wie du codest, strukturierst oder benennst, ist deine Sache.

## Pushen
- Es wird direkt auf `main` gearbeitet, PRs sind optional.
- Vor jedem Push `git pull --rebase`. Kein Force-Push auf `main`, keine fremden Commits umschreiben.
- `main` muss bauen. Nach dem Push kurz in *Actions* schauen. Ist der Build durch deinen Commit rot: fixen oder revertieren, bevor du etwas anderes machst.
- Commit-Nachrichten sagen in einem Satz, was sich ändert.

## Dinge, die andere oder Server kaputt machen können
- **IDs nicht umbenennen oder löschen:** Waffen-IDs (`bergspalter`, `shadow_blade` ...) und Modell-IDs (`smp:...`) stecken in den Items der Spieler. Neue IDs sind okay; alte bleiben als Alias erhalten.
- **Waffen-Configs** (`src/main/resources/<waffe>.yml`): Wenn du Fähigkeiten hinzufügst, entfernst oder Keys umbenennst, zähl `config_version` in der Datei hoch. Nur dann bekommen bestehende Server die neue Datei (die alte wird in `backups/` gesichert).
- **Resourcepack:** Quelle ist der Ordner `resourcepack/`. Keine gebauten `.zip` committen, die baut CI.
- **ConNite-Pack:** `resourcepack-connite/` und `tools/models/connite_blade.py` nur nach Absprache ändern; die `ArtifactSMP-ConNite.zip` wird nicht über GitHub veröffentlicht, sondern lokal gebaut und direkt weitergegeben.
- **Keine** Server-Ordner, Welten, Logs, Passwörter, Tokens oder Server-IPs committen.

## Größere Umbauten
Wer etwas umbaut, das viele Dateien anfasst (Paketstruktur, Umbenennungen, Build-System), sagt vorher kurz im Team Bescheid, damit niemand parallel an denselben Dateien sitzt.

## Releases
- Jeder Push auf `main` wird automatisch als Release veröffentlicht (Plugin-Jar + `resourcepack.zip`, Version `2.X.Y`: jeder Push erhöht die letzte Stelle, für ein größeres Update die Version in der `pom.xml` hochsetzen, z. B. `2.1.0`).
- Ändert sich für Server-Betreiber etwas Wesentliches, setzt `<version>` in der `pom.xml` hoch.

## Sprache
Texte, die Spieler sehen, gibt es auf Englisch und Deutsch: Waffen-Texte in den Waffen-Configs
(`en:` / `de:`), Meldungen in `Messages.java`. Neue Texte bitte in beiden Sprachen anlegen.
- Die Strukturen sind seit 2.0.0 Teil des Haupt-Plugins (Paket `de.artifactsmp.structures`); es gibt nur noch eine Jar pro Release.
