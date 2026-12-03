# DAF – Delayed Auditory Feedback

Eine Android-App für Delayed Auditory Feedback (DAF): Sie verzögert das Mikrofonsignal minimal und spielt es über die Kopfhörer/Lautsprecher zurück. Das wird u. a. beim Stottertraining und in der Sprachtherapie eingesetzt.

## Funktionen

- Einstellbare Verzögerung (ms)
- Separate Regler für Eingangs- und Ausgangslautstärke
- Läuft als Foreground-Service im Hintergrund weiter
- Unterstützt Bluetooth-Headset-Mikrofone (SCO)
- Mehrsprachig: Deutsch, Englisch, Türkisch

## Installation

### Vorgefertigte APK (empfohlen)

Lade die neueste APK von der [Releases-Seite](../../releases) herunter und installiere sie (ggf. "Installation aus unbekannten Quellen" erlauben).

### Aus dem Quellcode

```bash
git clone https://github.com/yusufcambudak/delayed-auditory-feedback.git
cd delayes-auditory-feedback
./gradlew assembleDebug
```
Die APK liegt danach unter `app/build/outputs/apk/debug/app-debug.apk`.

## Berechtigungen

Die App benötigt Mikrofon-Zugriff (`RECORD_AUDIO`) und läuft als Foreground-Service, um die Verzögerung dauerhaft im Hintergrund anzuwenden.

## Lizenz

Dieses Projekt steht unter der [GNU General Public License v3.0](LICENSE).
