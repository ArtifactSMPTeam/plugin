# ArtifactSMP-plugin

Plugin für Purpur/Paper 1.21.4+ (getestet mit Purpur 26.2): Fähigkeiten, Tooltips und Resourcepack für die ArtifactSMP-Waffen,
Altäre und die acht Strukturen für die Waffenaltäre – alles in **einem** Plugin (ab Version 2.0.0).
Zusammenarbeit: siehe [COWORK.md](COWORK.md).

## Installation (Server)
1. Neuestes [Release](../../releases/latest) laden: `ArtifactSMP-plugin-*.jar` (Waffen, Altäre und Strukturen) und `resourcepack.zip`.
   Eine alte `ArtifactSMP-Structures-*.jar` aus `plugins/` löschen – Standorte und Config werden automatisch übernommen.
2. `ArtifactSMP-plugin-*.jar` nach `plugins/`, Server einmal starten.
   Es entsteht `plugins/ArtifactSMP-plugin/` mit `config.yml` und einer Config pro Waffe.
3. `resourcepack.zip` in `plugins/ArtifactSMP-plugin/` legen.
4. In `config.yml` bei `resourcepack.public_address` die öffentliche IP/Domain eintragen
   und den Port (Standard `8163`, TCP) freigeben. Alternativ `mode: url` mit eigenem Link.
5. `/a load` – ab jetzt bekommt jeder Spieler das Pack beim Beitritt.

### Neuere Minecraft-Versionen
Spieler können auch mit neueren Versionen als der des Servers beitreten (z. B. 26.3 und 26.4.1 auf einem 26.2-Server).
Das übersetzt [ViaVersion](https://hangar.papermc.io/ViaVersion/ViaVersion): Fehlt es, lädt das Plugin beim Start einmal die neueste
Version nach `plugins/ViaVersion.jar` (SHA-256 geprüft), danach den **Server einmal neu starten**. Eine vorhandene ViaVersion wird nicht verändert.
Für ein späteres Minecraft `plugins/ViaVersion.jar` löschen und zweimal neu starten. Abschalten: `newer_clients.install_viaversion: false`.

## Strukturen
Acht große Strukturen (eine pro Waffe, je mit Goldblock für den Altar). Sie werden **nie automatisch** gebaut:
entweder von Hand mit `/astructure place <id> [x z]` oder alle zusammen mit `/astructure place auto`.
Einstellungen (Weltgröße, Bereich, Beutepools, Schutzradius): `plugins/ArtifactSMP-plugin/structures/config.yml`.
Gerechnet wird im Hintergrund; der Server setzt nur die Blöcke, die sich ändern, höchstens `generation.ms_per_tick` Millisekunden pro Tick
(kommt er nicht nach, automatisch weniger). `generation.parallel_chunks` = so viele Chunks werden gleichzeitig geladen.
Gebaute Strukturen lassen sich nicht sprengen (TNT, Creeper, Endkristalle, Betten, Seelenanker, Feuerbälle, Wither) –
im ganzen Grundriss, in jeder Höhe. Auch der Meteor der Dragon's Crossbow lässt sie in Ruhe.
Von Hand abbauen darf man überall in der Struktur – außer in **7 Blöcken Umkreis um den Goldblock/Altar** (`protection.radius`).
Nach dem Bau werden herumliegende Items entfernt und schwebende Gelände-Reste (Blätter, Erde, Stein) weggeräumt.
Jede Struktur hat mindestens 4 Beutetruhen mit eigenem, passendem Beutepool (Frost: Eis/Schnee, Vulkan: Feuer/Armbrust,
Akropolis: Meer wie Ozeanruinen, Engulfed City: wie eine Uralte Stadt, ...). Jede Truhe ist zu mindestens 18 von 27 Plätzen
belegt: Stapel werden wie in Vanilla aufgeteilt und mit Gold (Nuggets, Barren, selten Goldblöcke) aufgefüllt.
Höchstens 2 Goldäpfel pro Truhe und 8 pro Struktur (verzauberte mitgezählt). Nie in Truhen: Rüstung, Enderperlen, Totems,
Speere, Streitkolben, Endkristalle, Elytren, Netherit. Tränke nur schwach (Tempo, Feuerresistenz, Wasseratmung,
Nachtsicht, Sprungkraft, Sanfter Fall), Verzauberungen höchstens Stufe 3 und kein Schutz/Mending.
In der Engulfed City (Shadow Blade, 79 Truhen) enthalten genau 4 zufällige Truhen je 2 verzauberte Goldäpfel, alle anderen keine
(`loot_pools.shadow_blade.guaranteed`). Beute neu auswürfeln: `/astructure reroll <id>`.
Die Versunkene Akropolis (Poseidons Dreizack) ist an Zoras Reich angelehnt: zwei Etagen um den offenen Altarplatz,
vier Tore mit Wegen zur Mitte, vier überdachte Brücken mit Tortürmen, Thron-Apsis oben (120 x 120 Blöcke).
Am Drachenvulkan stehen Kisten an den Rastplätzen am Weg und am Hort neben dem Drachenskelett.
`/astructure loottest <pool> [anzahl]` füllt Test-Truhen (nicht in der Welt) und listet, was im Schnitt drin war.
Quellen der Bauten: `tools/structures/gen` (Python), Ergebnis in `src/main/resources/structures/`.

## Befehle
| Befehl | Recht |
|---|---|
| `/a waffe give <waffe> [spieler]` | `artifactsmp.admin` (OP) |
| `/a waffe list` | `artifactsmp.admin` |
| `/a waffe wo [waffe]` – wo ist jede Waffe gerade (Spieler, Endertruhe, Kiste, Boden, Rahmen) oder ging sie verloren (Lava, Void …); Koordinaten anklickbar zum Hinteleportieren | `artifactsmp.admin` |
| `/a menu` – Admin-Menü: alle Waffen mit Schmiede-Zähler, Ort und Altären; Linksklick = zur Waffe, Rechtsklick = zum Altar, Shift + Rechtsklick (2×) = Zähler zurücksetzen | `artifactsmp.admin` |
| `/a item give <item> [spieler] [anzahl]` – Zwischen-Items (`/a item list`) | `artifactsmp.admin` |
| `/rezepte` (`/recipes`) – Menü mit den Werkbank-Rezepten der Zwischen-Items und welche Waffen noch geschmiedet werden können | – |
| `/a waffe tracker <waffe>` – Leitstein-Kompass, der auf die Waffe zeigt. Ist sie noch nicht gecraftet, zeigt er auf ihren Altar. Ist der Träger offline, zeigt er auf seinen Logout-Ort. Dimension und Koordinaten stehen in der Beschreibung (Maus darüber). Er wandert mit, aber nur im Inventar eines Admins | `artifactsmp.admin` |
| `/a waffe pack [spieler]` – Resourcepack erneut senden | `artifactsmp.admin` |
| `/a waffe resetcd [spieler]` – alle Abklingzeiten zurücksetzen | `artifactsmp.admin` |
| `/a cooldown show [spieler]` – Bossbar für jede laufende Abklingzeit an/aus (bleibt gespeichert) | `artifactsmp.admin` |
| `/a cooldown aus [spieler\|all]` – Fähigkeiten ohne Abklingzeit (auch Armbrust-Überhitzung); `an` stellt es zurück, `status` zeigt, für wen es aus ist. Bleibt nach Neustart erhalten (`cooldowns.yml`) | `artifactsmp.admin` |
| `/a rules aus` – **alle Beschränkungen aus**: keine Bans (Speere, Lunge, Gift-/Schadenstränke, Netherit-Aufwertung), kein Kristall-Limit, keine Streitkolben-Regeln (Limit, Nummern, Abklingzeit, Verzauber-Sperre), kein Kampfmodus. `an` stellt alles wieder her, `status` zeigt den Stand. Bleibt nach Neustart (`rules_enabled` in der `config.yml`) | `artifactsmp.admin` |
| Apostel (Plugin **Artifact-Apostel**) – für sie sind dieselben Beschränkungen immer aus, solange sie Apostel sind: OP-Gapple- und Kristall-Limit, Bans, Streitkolben-Regeln, Kampfmodus. Für alle anderen ändert sich nichts | – |
| `/a tracker [kills\|tode\|zeit]` – schreibt alle Spieler mit Kills (nur Spieler), Toden und Spielzeit als `.txt` nach `plugins/ArtifactSMP-plugin/tracker/`, sortiert nach Kills (Standard), Toden oder Spielzeit. Werte aus den Minecraft-Statistiken, also auch rückwirkend und für Offline-Spieler | `artifactsmp.admin` |
| `/a tracker reset` – setzt die Spielzeit aller Spieler im Tracker zurück, mit `reset alles` auch Kills und Tode. Erst `/a tracker confirm` (innerhalb von 60 Sekunden, gleicher Admin) führt es aus; die alte Liste wird vorher als `.txt` gesichert, die Minecraft-Statistiken bleiben unverändert | `artifactsmp.admin` |
| `/a achievement` – zeigt, wer „Master of the Artifacts“ hat; `/a achievement reset` nimmt es ihm weg und gibt es wieder frei | `artifactsmp.admin` |
| `/language <en\|de>` (Alias `/sprache`) – Sprache der Waffen-Texte | – |
| `/trust <spieler>` – Trust-Anfrage (der andere nimmt per Klick an), `/trust list` | – |
| `/untrust <spieler>` – Trust sofort für beide beenden | – |
| `/astructure place <id> [x z]` – Struktur an der eigenen Position (oder x z) bauen | `artifactsmp.structures.admin` (OP) |
| `/astructure place auto` – alle noch nicht gebauten Strukturen bekommen automatisch einen Platz im passenden Biom und werden gebaut | `artifactsmp.structures.admin` |
| `/astructure list\|status\|tp <id>\|remove <id>\|relocate <id>\|check\|reload` – Strukturen verwalten; `remove` stellt das natürliche Gelände wieder her (nur in den Chunks, die der Bau verändert hat) | `artifactsmp.structures.admin` |
| `/a struktur rotate <id> <90\|180\|270\|-90>` (auch `/astructure rotate`) – dreht eine Struktur am selben Ort im Uhrzeigersinn. Inhalt der Beutetruhen und Altar am Goldblock kommen mit. Eigene Bauten gehen in den Chunks verloren, die die Struktur verändert hat; bei Strukturen, die mit 2.0.36 oder älter gebaut wurden, beim ersten Mal im ganzen Umkreis (bis etwa 85 Blöcke) | `artifactsmp.structures.admin` |
| `/a load` – Configs, Waffen, Altäre und Resourcepack ohne Neustart neu laden (spielt auch neue Plugin-Jars ein) | `artifactsmp.admin` |

Alle Waffen-Texte gibt es auf Englisch und Deutsch. Beim ersten Beitritt wird jeder Spieler
gefragt (anklickbar), bis dahin gilt `language.default` aus der `config.yml`. Waffen im Inventar
passen sich automatisch an die Sprache ihres Besitzers an.

Waffen-IDs: `bergspalter`, `blutmond_katana`, `chronos_zepter`, `frost_scythe`, `donnerhammer`, `shadow_blade`, `dragons_crossbow`, `poseidons_trident`.
Fähigkeiten benutzen: `artifactsmp.use` (Standard: alle).

## Updates ohne Neustart
Neue `ArtifactSMP-plugin-*.jar` einfach zusätzlich in `plugins/` legen (die alte darf liegen bleiben), neue
`resourcepack.zip` nach `plugins/ArtifactSMP-plugin/`, dann **`/a load`**. Das Plugin erkennt die neuere Jar, entlädt
die alte Version, verschiebt die alte Jar nach `plugins/ArtifactSMP-plugin/old-jars/` und startet die neue -
inklusive neuem Resourcepack für alle Online-Spieler. Geht nur ab Version 1.15.0 (einmal neu starten, um sie zu installieren).

## Steuerung
| Waffe | Rechtsklick | Schleichen + Rechtsklick | F | Passiv |
|---|---|---|---|---|
| Bergspalter | Damage Immunity | Stun-Slam | Yeet | Zweihänder |
| Blutmond-Katana | Parade | Iaido-Schnitt | Blutmond-Rausch | Blutung I–V (Blutritual mit Schleichen + F, je Stufe +1 Angriffsschaden) |
| Chronos-Zepter | Zeitstopp (Zeitlupen-Zone, 85 % langsamer) | Zeitfessel (Gegner 2,5 s einfrieren) | Zeitkette (Teleport zu bis zu 3 Gegnern) | Déjà-vu (2,5 %) |
| Frost-Scythe | Frost-Nova | Scythe-Throw | – | Cyclone-Spin |
| Donnerhammer | Blitzschlag | Statische Ladung | – | Schockwelle, Donnerschlag |
| Shadow-Blade | Dagger Slash | Shadow Leap | Schattenschritt | Backstab ×2 (gegen alle Lebewesen) |
| Drachen-Armbrust | Feuerpfeil (2 Herzen, durch Rüstung) – nach 5 Schüssen 10 s überhitzt | normal laden | Meteor (Explosion 3 Blöcke, 4 Herzen, Boden wird zu Magma/Lava/Obsidian/Netherrack + Feuer) | Höllenfeuer: alle Pfeile brennen 3 s, auch durch Feuerresistenz |
| Poseidons Dreizack | Flutwelle (im Wasser: Riptide IV) | normal werfen (Loyalty V) | Mahlstrom (Strudel am Ziel) | Gezeitengriff (Treffer verlangsamen), Gezeitenwechsel (im Wasser Riptide IV statt Loyalty V) |

Drachen-Armbrust: Ist der Feuerpfeil bereit, schießt Rechtsklick ihn sofort. Während er abklingt
(oder mit Schleichen + Rechtsklick) lädt und schießt die Armbrust ganz normal.
Poseidons Dreizack genauso: Ist die Flutwelle bereit, schickt Rechtsklick sie, sonst wird normal geworfen.
Geworfen sieht er wie ein normaler Dreizack aus (das Wurf-Modell lässt sich per Resourcepack nicht pro Item ändern).

Tasten, Abklingzeiten, Schaden, Texte, Verzauberungen und Werte stehen in der jeweiligen
Waffen-Config und lassen sich mit `/a load` live übernehmen. Ändert ein Plugin-Update eine
Waffen-Config, wird die alte Datei automatisch in `plugins/ArtifactSMP-plugin/backups/` gesichert.
ArtifactSMP-Waffen lassen sich nicht im Zaubertisch oder Amboss verändern (`custom_items_enchantable`).
Schaden von Fähigkeiten ignoriert Rüstung und Schutz-Verzauberungen: der Schaden im Tooltip kommt
genau so beim Gegner an (`ability_damage_pierces_armor`).

## Altäre (Waffen schmieden)
`/a altar place <waffe>` setzt einen Altar (3×3 Blöcke, Vorderseite zu dir, Rezept steht darüber), `/a altar remove` entfernt den nächsten
(`/a altar remove <waffe>` alle Altäre dieser Waffe, `/a altar remove all` alle),
`/a altar list` zeigt alle, `/a altar reset <waffe|all>` setzt den Schmiede-Zähler zurück (z. B. wenn eine Waffe verloren ging).
Altäre sind fest: ein unsichtbarer, vergrößerter Shulker sorgt dafür, dass man nicht hindurchlaufen kann (abschaltbar mit `solid: false` in `altars.yml`).
Jeder Altar hat einen Leuchtstrahl in seiner Farbe, der aus der Ferne den Weg zeigt und innerhalb von 24 Blöcken ausgeblendet wird (`beam.enabled`, `beam.hide_radius`, `beam.start_height`, `beam.view_range` in `altars.yml`).
Rechtsklick auf den Altar zieht die Zutaten aus dem Inventar und schmiedet die Waffe (leere Eimer gibt es zurück),
Schleichen + Rechtsklick zeigt das Rezept mit ✔/✘. Jede Waffe gibt es nur **einmal pro Server** (`max_crafts` in `altars.yml`).
Die Rezepte sind einstellbar: `config.yml` unter `weapon_recipes`, eine Zeile pro Zutat (`- ITEM: Anzahl`, Custom-Items mit `custom:` davor), danach `/a load`.
Bei einem Tippfehler gilt für diese Waffe das Standardrezept, und `/a load` nennt den falschen Eintrag.
Artefakte zählen nie als normale Zutat. Modelle: `python3 tools/models/altars.py`.

| Waffe | Zutaten |
|---|---|
| Donnerhammer | Storm Core, 3 Spielerköpfe, 2 Netherite, 64 Erfahrungsfläschchen, 2 verzauberte Goldäpfel, 2 Ominous Trial Keys, 1 Heavy Core |
| Blutmond-Katana | 3 Blood Infused Netherite, 2 verzauberte Goldäpfel, 16 Redstone-Blöcke, 8 Eisenblöcke, 1 Netherstern |
| Shadow Blade | 3 Spielerköpfe, Shadow Essence, 16 Echo Shards, 2 Silence Armor Trims |
| Poseidons Dreizack | Tidal Heart, 4 Conduits, 32 Seelaternen, 64 Dark Prismarine, 2 Wassereimer, Dreizack, 3 Spielerköpfe |
| Drachen-Armbrust | 4 Netherite, 4 Spielerköpfe, 4 Lavaeimer, 16 Lohenruten, Molten Core |
| Bergspalter | 2 Molten Netherite, 3 Spielerköpfe, 64 Stein, 4 Lavaeimer, 32 Lohenruten |
| Chronos-Zepter | Essence of Time, 3 Spielerköpfe, 32 Echo Shards, 32 Goldäpfel, Musikplatte „Creator“ |
| Frost-Sense | Northstar, 64 Blaueis, 16 Diamantblöcke, 32 Lapislazuli, 3 Spielerköpfe |

Zwischen-Items (Werkbank, oben/Mitte/unten; im Rezeptbuch). Sie basieren auf Speeren, sind aber vom Speer-Bann
ausgenommen und keine Waffen. Modelle: `python3 tools/models/ingredients.py`.

| Item | Form |
|---|---|
| Blood Infused Netherite | Mitte: Kopf · Netherite · Kopf |
| Shadow Essence | Ecken Netherite-Schrott, oben/unten Bergungskompass, links/rechts Verzauberter Goldapfel, Mitte Phantomhaut |
| Molten Core | Ecken Trial Keys, oben/unten Lavaeimer, links/rechts Netherite-Schrott, Mitte Heavy Core |
| Molten Netherite | Ecken Lavaeimer, oben/unten Rib Armor Trim, links/rechts Netherite, Mitte Netherstern |
| Essence of Time | Ecken Bergungskompass, oben/unten verzauberter Goldapfel, links/rechts Netherite, Mitte Uhr |
| Northstar | Ecken Blaueis, oben/unten Netherite, links/rechts Tide Trim, Mitte Netherstern |
| Storm Core | Ecken Kupferblöcke, oben/unten Ominous Trial Key, links/rechts Netherite, Mitte Heavy Core |
| Tidal Heart | Ecken Nautilusschalen, oben/unten Wassereimer, links/rechts Netherite, Mitte Herz des Meeres |

## Achievement „Master of the Artifacts“
Bekommt der **erste** Spieler, der alle 8 Waffen gleichzeitig im Inventar hat (Haupt-Inventar, Hotbar oder Zweithand; nicht im Kreativmodus).
Danach bekommt es niemand mehr. Es steht für alle sichtbar im Tab „ArtifactSMP“ im Achievement-Menü (Taste L), der Gewinner in `achievements.yml`.

## Namensschild beim Schleichen
Wer schleicht, hat kein Namensschild mehr über dem Kopf (Vanilla macht es nur blasser). Abschalten:
`sneak_hides_nametag: false` in der `config.yml`. Technisch kommt der Spieler beim Schleichen kurz in das
Scoreboard-Team `asmp_sneak`; ein vorheriges Team bekommt er danach zurück.

## Trust
Spieler, die sich per `/trust` gegenseitig vertrauen, sind gegen die Fähigkeiten der Spezialwaffen des
anderen immun: kein Schaden, keine Betäubung, Blindheit, Zeitlupe, kein Rückstoß und keine Treffer-Boni
(Backstab, Bleeding ...). Normaler Nahkampf bleibt möglich. Gespeichert in `trust.yml`.

## Eigene Resourcepacks für einzelne Spieler
Unter `resourcepack.player_packs` in der `config.yml` kann ein Spieler ein eigenes Pack bekommen (statt `resourcepack.zip`).
Voreingestellt: **ConNite** bekommt `ArtifactSMP-ConNite.zip` (gehört nach `plugins/ArtifactSMP-plugin/`).
**Die ConNite-Zip ist nicht in den Releases**; sie wird bei Bedarf lokal aus `resourcepack/` + `resourcepack-connite/`
gebaut und direkt weitergegeben. `resourcepack-connite/` und `tools/models/connite_blade.py` bitte nicht mehr anfassen.
Das Pack ist das normale Pack plus `resourcepack-connite/`: Das Blutmond-Katana wird zur weißen Riesenklinge mit Rot,
und im Tooltip erscheinen versteckte Zeilen (`hidden_lore` in `blutmond_katana.yml`), die ohne dieses Pack leer bleiben.
Spieler unter `worthy_players` in `blutmond_katana.yml` bekommen rot-weiße Katana-Partikel und automatisch das Pack aus `resourcepack.worthy_pack`.
Modell neu erzeugen: `python3 tools/models/connite_blade.py`.

## Im Kampf
Wer einen Spieler trifft oder von einem Spieler getroffen wird, ist 20 s **im Kampf** (eine Bossbar mit Restzeit,
auch bei mehreren Gegnern). Stirbt oder geht der letzte Gegner, ist man sofort aus dem Kampf.
Im Kampf gehen keine **Enderperlen** und keine **Elytra**. Wer sich im Kampf **ausloggt**, lässt alle
Items fallen; beim nächsten Beitritt ist das Inventar leer und er landet an seinem Spawn
(Spawnpunkt/Bett, sonst Welt-Spawn). Server-Stopps und Kicks zählen nicht. Einstellungen unter `combat:` in der `config.yml`.
TNT-Loren dürfen im Kampf nicht in der Hotbar oder Zweithand liegen: Beim Kampfbeginn fallen sie heraus,
danach lassen sie sich bis Kampfende nicht dorthin legen.
**Ausloggen im Kampf** zählt als Tod durch den letzten Gegner: Items fallen, die Todesnachricht kommt und
Artifact-PlayerHeads lässt den Kopf fallen (`combat.combat_log_kill`).

## Endkristalle
Endkristalle lassen sich **nur auf Grundgestein** setzen (nicht mehr auf Obsidian, `end_crystals.bedrock_only`).
Nach dem Setzen eines Endkristalls gibt es **5 Sekunden Abklingzeit**, und man kann **höchstens 8** im Inventar tragen
(Inventar, Zweithand, Maus und Bündel zählen; Shulkerkisten nicht). Überzählige landen in der gerade offenen Kiste
oder fallen vor die Füße. Einstellbar in der `config.yml` unter `end_crystals` (gilt nicht im Kreativ-Modus).

## Meteor-Krater
Der Meteor der Dragon's Crossbow verwandelt den Boden für **30 Sekunden** in Magma, Netherrack, Obsidian und Lava,
danach ist alles wieder wie vorher (`crater_seconds` in `dragons_crossbow.yml`). Kraterblöcke droppen nichts,
Lava fließt nicht, Feuer breitet sich nicht aus. Goldblöcke und Strukturen bleiben unberührt; offene Krater werden
auch nach einem Absturz/Neustart zurückgesetzt (`temp-blocks.yml`).

## Gebannt
- **Speere** (ab 1.21.11): nicht craftbar, nicht im Loot, Mobs spawnen ohne Speer, aus Inventaren entfernt, Angriffe mit Speer zählen nicht.
- **Lunge:** aus Truhen-Loot, Handel, Angeln, Mob-Drops und Zaubertisch entfernt. Stattdessen gibt es
  **Blutung I–V** als eigene Verzauberung, aber nur auf dem Blutmond-Katana.
- **Gift- und Schadenspfeile von Dorfbewohnern:** Pfeilmacher bieten sie nicht mehr an, auch nicht, wenn sie den Handel schon hatten.
- **Netherit-Aufwertung:** Diamant-Ausrüstung lässt sich am Schmiedetisch nicht zu Netherit aufwerten. Die Schmiedevorlagen gibt es weiter,
  auch das Kopieren an der Werkbank und Rüstungsbesätze gehen. Schon vorhandenes Netherit bleibt.

Abschaltbar unter `bans:` in der `config.yml`.

## Vanilla-Streitkolben (Mace)
Einstellbar unter `mace:` in der `config.yml` (der Donnerhammer ist ausgenommen):
- **Cooldown:** nach einem Smash-Treffer 60 s, bis der nächste Smash-Treffer zählt.
- **Craft-Limit:** serverweit 3 Stück (Zähler in `data.yml`), jeder Klick craftet genau einen (auch Shift-Klick).
- Jeder Streitkolben trägt seine Nummer (1–3). **Streitkolben ohne Nummer werden entfernt** (Inventar, Behälter, Boden).
- **Verzauberungen** stehen für jeden Streitkolben einzeln unter `mace.enchantments.mace_1`, `mace_2` und `mace_3`:
  `0` = nicht drauf, `1` = Level 1, `2` = Level 2 … Zur Auswahl stehen alle, die in Vanilla auf einen Streitkolben gehen
  (`density`, `breach`, `wind_burst`, `smite`, `bane_of_arthropods`, `fire_aspect`, `unbreaking`, `mending`, `vanishing_curse`).
  Nach dem Ändern `/a load`: fertige Streitkolben passen sich an, sobald sie im Inventar eines Spielers sind.
- Standard: **Nr. 1** Dichte V, Windstoß I, Verbrennung II, Haltbarkeit III, Reparatur; **Nr. 2 und 3** Haltbarkeit III, Reparatur, Bresche I.
- Den Smash-Schaden gegen Spieler legt `mace.smash_tuning` fest: Nr. 1 und jeder Streitkolben mit Dichte zählen als „verzaubert“.
- Streitkolben lassen sich **nicht verzaubern** (Zaubertisch; am Amboss steht „Zu teuer!“); Reparieren/Umbenennen geht.
- Während der Abklingzeit macht der Streitkolben **keinen Schaden** und löst keinen Windstoß aus.

## Entwicklung
- Bauen: Java 21 + Maven, `mvn package` → `target/ArtifactSMP-plugin-*.jar`.
- Resourcepack-Quelle: `resourcepack/` (CI baut daraus `resourcepack.zip`).
- Andere Serverversion: `<purpur.version>` in der `pom.xml` anpassen.

### Automatischer Test
`test/` enthält einen lokalen Testlauf (Windows): Purpur-Server nur auf `127.0.0.1` und zwei
headless Bots (mineflayer), die alle Fähigkeiten auslösen und prüfen.
1. Release-Jar und `resourcepack.zip` in den Ordner `test/` legen.
2. `TEST-STARTEN.bat` ausführen (akzeptiert die Minecraft-EULA, lädt bei Bedarf Java 21 und Node.js portabel).
3. Ergebnis: `test/ergebnisse/test-bericht.txt`.
