# DonoAlert

Minecraft-Mod für **1.21.11 (Fabric)**. Zeigt eingehende Zahlungen (`/pay`) oben rechts als Alert an. Bei großen Beträgen gibt es zusätzlich Animationen in der Bildschirmmitte.

## Download

**[DonoAlert-1.0.0.jar herunterladen](https://github.com/tyraysrewart2008-oss/DonoAlert/raw/main/DonoAlert-1.0.0.jar)**

## Installation

1. Fabric Loader für 1.21.11 installieren: https://fabricmc.net/use
2. [Fabric API](https://modrinth.com/mod/fabric-api) für 1.21.11 in den `mods`-Ordner legen.
3. `DonoAlert-1.0.0.jar` in den `mods`-Ordner legen (Windows: `Win + R`, dann `%appdata%\.minecraft\mods`).

## Stufen

| Betrag | Effekt |
|---|---|
| unter 10.000 | Alert oben rechts mit Kopf, Name und Betrag, dazu ein Sound |
| ab 10.000 | Goldener, leuchtender Alert mit Level-up-Sound |
| ab 100.000 | „GROSSE SPENDE!“: Bildschirmblitz, riesiger Betrag, Münz-Explosion |
| ab 1.000.000 | „MEGA SPENDE!!!“: Regenbogen, Konfetti, Totem-Animation, Feuerwerk |

## Befehle

- `/donoalert demo`: zeigt alle Stufen nacheinander
- `/donoalert test 100k`: testet einen Betrag
- `/donoalert debug`: zeigt Server-Nachrichten an, um das Zahlungsformat zu finden
- `/donoalert reload`: lädt `config/donoalert.json` neu
- `/donoalert reset`: setzt die Session-Summe zurück

## Selbst bauen

```
./gradlew build
```

Die fertige Datei liegt danach in `build/libs/`.
