# Rundflug-Video – Feedback (14.12.2026) für den nächsten Durchlauf

Stand nach Video 49336074856: Shader, Titel, Weg Eingang → Altar, 2 s Halt, 1440p, kein HUD = passt.

Offen:
1. **Zuschauermodus ist erlaubt** – die Kamera darf durch Blöcke, soll aber Berge/Felsen/Wände meiden und ruhig (smooth) wirken.
   - umgesetzt in video.py: `gamemode spectator`, Kollisions-Shulker der Altare werden vorher weggeräumt,
     Kamera hält Abstand zu Wänden (Abstoßung im Umkreis 3), Weg und Blickrichtung werden geglättet.
2. **Immer noch zu schnell** – umgesetzt: 3,5–7 Blöcke/s statt 5,5–26, Altar-Schwenk über die letzten 25 %.
   Folge: deutlich mehr Bilder → für ~4 s/Bild mehr Teile (`parts`) pro Struktur nötig.
3. **Viel zu viele Partikel über den Altaren** (großes Problem).
   Im Spiel spawnt der Altar nur 3–4 Partikel alle 5 Ticks (AltarManager.ambient). Die Wolken im Video entstehen
   sehr wahrscheinlich durch die Aufnahme (`/tick freeze` + `tick step`: Partikel altern auf dem Client nicht richtig
   und stauen sich). Vor dem nächsten Video mit einem kurzen Bench-Lauf an einem Altar prüfen und beheben
   (z. B. Partikel nur zwischen den Bildern zulassen oder Altar-Partikel für die Aufnahme abschalten).
