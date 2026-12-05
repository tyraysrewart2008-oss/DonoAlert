# SchokoBube's Payment Mod (DonoAlert)

<img src="src/main/resources/assets/donoalert/icon.png" width="160">

[Twitch](https://www.twitch.tv/schokobubbe) · [TikTok](https://www.tiktok.com/@schokobube)

Minecraft-Mod für **1.21.11 (Fabric)**. Zeigt eingehende Zahlungen (`/pay`) oben rechts als Alert an. Bei großen Beträgen gibt es zusätzlich Animationen in der Bildschirmmitte.

## Download

**[DonoAlert-1.7.0.jar herunterladen](https://github.com/tyraysrewart2008-oss/DonoAlert/raw/main/DonoAlert-1.7.0.jar)**

## Installation

1. Fabric Loader für 1.21.11 installieren: https://fabricmc.net/use
2. [Fabric API](https://modrinth.com/mod/fabric-api) für 1.21.11 in den `mods`-Ordner legen.
3. `DonoAlert-1.7.0.jar` in den `mods`-Ordner legen (Windows: `Win + R`, dann `%appdata%\.minecraft\mods`).

## Einstellungs-Menü

Drück **K** (die aktuelle Taste steht oben im Menü; änderbar unter Optionen › Steuerung › Tastenbelegung › DonoAlert), gib `/donoalert` ein oder öffne es über **Mod Menu**. Dort klickst du bei der Mod auf das Zahnrad.

- **Mod an/aus:** Unten links im Menü schaltet „Mod: AN / AUS“ die ganze Mod ein oder aus. Das geht auch mit `/donoalert an` und `/donoalert aus`.
- **Stufen & Animationen:** beliebig viele Stufen mit **+ Neue Stufe** anlegen und mit ✕ löschen. Für jede Stufe stellst du den Betrag, die Farbe, den Titel und die **Animation** ein. Mit ▶ testest du die Stufe.
- **Farbwähler:** ein Farbfeld (oben links weiß, oben rechts die volle Farbe, unten schwarz) mit Farbton-Leiste, Hex-Eingabe, Palette und Regenbogen-Schalter.
- **Pro Stufe außerdem:** an/aus-Schalter (✔/✕), **Dauer** in Sekunden (leer = automatisch) und ein **eigener Sound** (♪).
- **Eigene Sounds:** Klick auf ♪ und zieh eine `.mp3`, `.ogg` oder `.wav` Datei ins Minecraft-Fenster. Die Dateien liegen danach in `config/donoalert/sounds`. Mit „Standard-Sounds dazu“ laufen die eingebauten Sounds zusätzlich.
- **Templates:** Alle 12 Animationen als Karten. Mit **▶ Vorschau** siehst du die Animation direkt über dem Menü, mit **+ Stufe** übernimmst du sie als neue Stufe.
- **Vorschau abbrechen:** Während eine Vorschau läuft, wird ihr Knopf zu **■ Stopp**. Links erscheint außerdem **■ Abbrechen**, und ESC bricht die Vorschau auch ab (erst ein zweites ESC schließt das Menü).
- **Top-Liste:** Zeigt, wer insgesamt am meisten gespendet hat: Podest für Platz 1 bis 3, darunter alle anderen mit Anzahl und größter Spende. Einzelne Spieler entfernst du mit ✕, die ganze Liste mit „Liste leeren“ (zweimal klicken). Die Liste bleibt nach einem Neustart erhalten (`config/donoalert/leaderboard.json`).
  - **HUD:** Oben in der Ecke (gegenüber den Alerts) steht dauerhaft der aktuelle **Top-Spender** mit Kopf, Name und Gesamtbetrag.
  - **Ansage:** Überholt jemand den bisherigen Top-Spender, kommt eine große Ansage „NEUER TOP-SPENDER!“ mit Krone, Name, Gesamtbetrag und wen er überholt hat.
  - **Tests:** Normalerweise zählen nur echte Zahlungen. Stellst du „Tests“ auf AN, zählt auch `/donoalert test <betrag> <name>`, zum Ausprobieren.
- **Socials:** Twitch und TikTok von SchokoBube.
- **Allgemein:** Sounds, Lautstärke, Anzeigedauer, Animationsgröße, Position, Blitz, Totem, Session-Summe, Währung und Debug-Modus.

## Animationen

| Animation | Was passiert |
|---|---|
| Nur Alert | Alert oben in der Ecke mit Sound |
| Leuchtend | Pulsierender, leuchtender Alert |
| Explosion | Blitz, riesiger Betrag, Münz-Explosion |
| Konfetti-Party | Konfetti, Totem, Feuerwerk |
| **Jackpot** (ab 5 Mio) | Ein Spielautomat fällt herunter, der Hebel wird gezogen, die Walzen rattern und stoppen einzeln. Dann JACKPOT mit Glühbirnen, Goldstrahlen und Münzfontänen |
| **Legendär** (ab 10 Mio) | Herzschlag im Dunkeln, der Bildschirm bekommt Risse, ein Lichtstrahl kommt vom Himmel und eine Krone schlägt ein. Dazu Explosion, Schockwellen, Feuerwerk und kreisende Edelsteine |
| **Raketenstart** (neu) | Countdown, eine Rakete startet mit Rauchspur und explodiert oben in einem riesigen Feuerwerk |
| **Geldregen** (neu) | Hunderte Geldscheine flattern herab und stapeln sich unten, der Betrag steht auf einem goldenen Banner |
| **Gewitter** (neu) | Sturmwolken, Regen und Blitze, die in den Betrag einschlagen |
| **Inferno** (neu) | Eine Flammenwand steigt vom Boden auf, dazu Glut, Hitzeflimmern und brennender Text |
| **Schoko-Explosion** (neu) | Schokolade tropft vom Bildschirmrand und SchokoBube mit Sonnenbrille hüpft ins Bild |
| **Galaxie** (ab 20 Mio) | Hyperraum-Sprung, ein schwarzes Loch saugt alles ein, dann eine SUPERNOVA mit Regenbogen-Ringen, Glitch-Text „GOTT-MODUS“ und kreisenden Planeten |

Jede Animation kann jeder Stufe zugewiesen werden.

## Befehle

- `/donoalert` oder `/donoalert menu`: öffnet das Einstellungs-Menü
- `/donoalert demo`: zeigt alle Stufen nacheinander
- `/donoalert top`: zeigt die Top 10 im Chat
- `/donoalert test 5m [name]`: testet einen Betrag
- `/donoalert debug`: zeigt Server-Nachrichten an, um das Zahlungsformat zu finden
- `/donoalert reload`: lädt `config/donoalert.json` neu
- `/donoalert reset`: setzt die Session-Summe zurück

## Selbst bauen

```
./gradlew build
```

Die fertige Datei liegt danach in `build/libs/`.
