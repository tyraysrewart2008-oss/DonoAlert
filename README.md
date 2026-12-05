# DonoAlert

Minecraft-Mod für **1.21.11 (Fabric)**. Zeigt eingehende Zahlungen (`/pay`) oben rechts als Alert an. Bei großen Beträgen gibt es zusätzlich Animationen in der Bildschirmmitte.

## Download

**[DonoAlert-1.1.0.jar herunterladen](https://github.com/tyraysrewart2008-oss/DonoAlert/raw/main/DonoAlert-1.1.0.jar)**

## Installation

1. Fabric Loader für 1.21.11 installieren: https://fabricmc.net/use
2. [Fabric API](https://modrinth.com/mod/fabric-api) für 1.21.11 in den `mods`-Ordner legen.
3. `DonoAlert-1.1.0.jar` in den `mods`-Ordner legen (Windows: `Win + R`, dann `%appdata%\.minecraft\mods`).

## Einstellungs-Menü

Drück **K** (änderbar unter Optionen › Steuerung › Tastenbelegung › DonoAlert) oder gib `/donoalert menu` ein.

- **Stufen & Farben:** Für jede Stufe stellst du ein, ab welchem Betrag sie kommt, welche Farbe sie hat (`#RRGGBB` oder `rainbow`, mit ◆ durch die Palette klicken) und welcher Titel erscheint. Jede Zeile hat einen **Test**-Knopf.
- **Allgemein:** Sounds, Lautstärke, Anzeigedauer, Animationsgröße, Position links oder rechts, Bildschirm-Blitz, Totem-Animation, Session-Summe, Währung und Debug-Modus.

## Stufen (Standard)

| Betrag | Effekt |
|---|---|
| ab 1 | Alert mit Kopf, Name und Betrag, dazu ein Sound |
| ab 10.000 | Leuchtender goldener Alert mit Level-up-Sound |
| ab 100.000 | „GROSSE SPENDE!“: Bildschirmblitz, riesiger Betrag, Münz-Explosion |
| ab 1.000.000 | „MEGA SPENDE!!!“: Regenbogen, Konfetti, Totem, Feuerwerk |
| ab 5.000.000 | „ULTRA SPENDE!!!“: Gewitter-Blitze, dunkler Bildschirm, rotierende Goldstrahlen, Schockwellen, Münzfontänen, Buchstaben fallen einzeln herein |
| ab 10.000.000 | „LEGENDÄRE SPENDE!!!“: Herzschlag-Aufbau im Dunkeln, gewaltige Explosion, Regenbogen-Strahlen, mehrere Schockwellen, Krone, 16 Feuerwerke, Drachen-Brüllen, doppeltes Totem |

## Befehle

- `/donoalert` oder `/donoalert menu`: öffnet das Einstellungs-Menü
- `/donoalert demo`: zeigt alle 6 Stufen nacheinander
- `/donoalert test 5m`: testet einen Betrag
- `/donoalert debug`: zeigt Server-Nachrichten an, um das Zahlungsformat zu finden
- `/donoalert reload`: lädt `config/donoalert.json` neu
- `/donoalert reset`: setzt die Session-Summe zurück

## Selbst bauen

```
./gradlew build
```

Die fertige Datei liegt danach in `build/libs/`.
