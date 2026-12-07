# Mac-Spike (Etappe 0 der Mac-Version)

Wegwerf-Test, bevor das Projekt umgebaut wird: Laufen die KI-Teile von PostBuddy auf einem Mac?

| Teil | Android heute | Test hier |
|---|---|---|
| Gemma 4 E2B | `litertlm-android` | `litertlm-jvm` mit den unveränderten App-Dateien `VisionModel.kt` und `AiOutput.kt`, CPU und GPU (Metal) |
| Serien-Embedder, MobileFaceNet | MediaPipe / LiteRT (`.tflite`) | einmalig nach ONNX umgewandelt, ONNX Runtime Java mit CPU und Core ML |
| Gesichter, Augen, Kopfwinkel | ML Kit | Apple Vision (`vision/FaceProbe.swift`) |
| HEIC/EXIF | `BitmapFactory`, `ExifInterface` | Apple ImageIO (ebenfalls `FaceProbe.swift`) |

Die Umwandlung `.tflite` → `.onnx` ist mit `models/compare_tflite_onnx.py` geprüft
(je 20 Eingaben, Kosinus-Ähnlichkeit ≥ 0,9999998, siehe `models/conversion-report.json`).
Die Schwellen der App (Serien 0,88, Gesichter 0,38/0,33) bleiben damit gültig.

Der Workflow `.github/workflows/mac-spike.yml` läuft auf `macos-15` (Apple Silicon, 7 GB RAM,
also ähnlich knapp wie ein MacBook Air mit 8 GB) und schreibt den Bericht nach `results/report.md`.

Lokal (Linux/Mac): `./gradlew -p spike/mac installDist`, dann
`spike/mac/build/install/postbuddy-mac-spike/bin/postbuddy-mac-spike onnx spike/mac/models`.
