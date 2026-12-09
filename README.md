# PostBuddy für Mac

Mac-App (Apple Silicon), die die Fotos eines Ereignisses (ein Ordner pro Ereignis) analysiert,
die besten Bilder auswählt und daraus fertige Posts für Instagram und TikTok zusammenstellt:
Bildauswahl, Reihenfolge, Zuschnitt, Caption und Hashtags. Komplett offline mit lokaler KI auf der
Mac-GPU. Mit der Zeit lernt PostBuddy deinen Geschmack und deinen Caption-Stil.

Dieses Repository ist ein Fork von [hann3stw/PostBuddy](https://github.com/hann3stw/PostBuddy)
(Android-App) und macht daraus eine echte Mac-Version: dieselben Screens und dieselbe Logik, auf
dem Mac mit Apple Vision, Metal und macOS-Bildformaten. Die Android-App wird hier weiter mitgebaut,
Mac- und Handy-Daten sind aber unabhängig voneinander.

Voraussetzung: Mac mit Apple Silicon (M1 oder neuer), macOS 13 oder neuer, mindestens 8 GB RAM,
ca. 3 GB freier Speicher für das KI-Modell.

## Installieren (Mac)

1. Die neueste `PostBuddy.dmg` unter [Releases](../../releases) laden (Test-Builds heißen
   `mac-dev-…`).
2. Öffnen und PostBuddy in den Programme-Ordner ziehen.
3. Die App ist nicht signiert: Beim ersten Start blockiert macOS sie einmal. Unter
   Systemeinstellungen → Datenschutz & Sicherheit → „Trotzdem öffnen“ freigeben.
4. In den Einstellungen das KI-Modell laden (≈ 2,6 GB) oder eine `.litertlm`-Datei importieren.

## Was auf dem Mac anders ist

- **Fotos:** Ereignis-Ordner auswählen; JPEG, PNG, HEIC und RAW (über das in macOS eingebaute
  `sips`). Die Originale werden nur gelesen.
- **KI:** dasselbe Gemma-4-E2B-Modell über LiteRT-LM, auf der Mac-GPU (Metal), sonst auf der CPU.
  Daten liegen in `~/Library/Application Support/PostBuddy`.
- **Gesichter und Augen:** Apple Vision statt ML Kit (`desktopApp/native/VisionHelper.swift`).
  Die beiden kleinen Modelle (Bild-Embeddings, Gesichts-Vektoren) laufen mit ONNX Runtime in
  einem Hilfsprozess der App.
- **Teilen:** Instagram und TikTok haben keine Mac-App. „Teilen“ legt die fertigen Bilder in
  `Bilder/PostBuddy/…` ab, öffnet den Ordner im Finder und kopiert die Texte in die
  Zwischenablage.
- **Bedienung:** Maus über einem Foto zeigt es groß (bei Serien mit allen Bildern), Esc oder ⌘[ geht zurück, das Fenster merkt sich Größe und Vollbild.
- **Augen-Test:** `bash desktopApp/tools/augen-test.sh <Ordner>` misst mit Apple Vision, wie weit
  die Augen auf eigenen Fotos offen sind (zum Kalibrieren; die Fotos bleiben auf dem Mac).

## Stand

| # | Etappe | Status |
|---|---|---|
| 1–6 | Android-App: Analyse, KI-Bewertung, Posts, Editor, TikTok, Lernen (aus dem Original) | ✅ |
| M1 | Gemeinsamer Code (Kotlin Multiplatform): Datenbank, Analyse, KI, alle Screens | ✅ |
| M2 | Mac-App mit Apple Vision, ONNX Runtime, HEIC/RAW, `.dmg` per GitHub Actions | ✅ |
| M3 | Augen-Erkennung kalibriert, App-Icon, HEIC/RAW-Vorschau vor der Analyse, Vollbild, Hover-Vorschau, Esc = zurück | ✅ |
| M4 | Instagram-Stratege: Account auswerten, Vorschläge was und wann posten | geplant |

Die CI (`.github/workflows/mac-app.yml`) baut die `.dmg` auf einem Mac, testet sie Ende-zu-Ende
(Ordner → Analyse → Gemma → Posts) und veröffentlicht sie als Test-Release.

## Android-App

Die ursprüngliche Android-App (Zielgerät Samsung Galaxy S24+, Android 12 oder neuer) liegt weiter
in `app/` und nutzt denselben gemeinsamen Code. APKs gibt es im
[Original-Repository](https://github.com/hann3stw/PostBuddy/releases).

## Architektur

Kotlin, Compose Multiplatform (Material 3), MVVM, Room (KMP), DataStore, Coil.

Vier Module: `core` enthält die plattformunabhängige Logik als reines Kotlin/JVM (Messwerte,
Scoring, Serien, „Das bin ich“, Geschmacksmodell, Post-Zusammenstellung, Post-Check, Zuschnitt,
TikTok-Rahmen, KI-Prompt und -Auswertung) samt Tests. `shared` (Kotlin Multiplatform) enthält
Datenbank, Analyse, KI-Anbindung und alle Screens; `desktopMain` und `androidMain` die
Plattform-Teile. `desktopApp` ist die Mac-App (Fenster, `.dmg`), `app` die Android-App.
Die Abschnitte unten beschreiben die Logik, die auf beiden Plattformen gleich ist; wo Android
etwas anderes nutzt als der Mac, steht es dabei.

```
core/        reine Logik (Kotlin/JVM): ai/, analysis/, learning/, posts/, data/folder/
shared/      Kotlin Multiplatform
├── commonMain/   Datenbank (Room), Einstellungen, Analyse, KI, Posts, Lernen, alle Compose-Screens
├── desktopMain/  Mac: Bilder (ImageIO/sips), Apple Vision, ONNX Runtime, Ordner, Teilen
└── androidMain/  Android-Teile
desktopApp/  Mac-App: Fenster, .dmg, Vision-Hilfsprogramm (native/), Augen-Test (tools/)
app/         Android-App (ML Kit, WorkManager, Storage Access Framework)
```

**Neue Fotos erkennen:** Auf dem Mac scannt die App den Ordner beim Öffnen. Auf Android startet ein WorkManager-Job mit Content-URI-Trigger auf den MediaStore startet
einen Scan, sobald Android ein neues Bild meldet. Dazu kommen ein stündlicher Sicherheits-Scan
und ein Scan bei jedem Öffnen der App. Der Scan liest nur Metadaten. Die Originale sind
technisch geschützt, weil die App nur Leserechte auf den Ordner anfordert.

**Technische Bewertung (Etappe 2):** Jedes Foto wird auf ca. 1024 px verkleinert geladen und
komplett auf dem Gerät analysiert:

| Merkmal | Verfahren |
|---|---|
| Schärfe | Kantenschärfe: Verhältnis aus 99.-Perzentil des Laplace-Betrags und des Gradienten pro Kachel eines 8×8-Rasters, die 3 schärfsten Kacheln zählen. Misst, wie steil Kanten sind, nicht wie viel Struktur es gibt: Glatte Haut oder Himmel zählen nicht als unscharf, Porträts mit Bokeh-Hintergrund werden nicht abgewertet |
| Belichtung | Histogramm: ausgefressene Lichter (≥ 250), abgesoffene Tiefen (≤ 5), mittlere Helligkeit. Mit Gesicht zählt vor allem dessen Belichtung: Eine helle Wand hinter einem gut belichteten Gesicht kostet wenig, ein ausgefressenes oder zu dunkles Gesicht viel |
| Rauschen | Schätzung nach Immerkær, starke Kanten ausgeklammert |
| Augen | Mac: Apple Vision, Android: ML Kit Face Detection (offline); geschlossene Augen halbieren den Score. Als geschlossen gilt nur ein Gesicht, das zur Kamera schaut (nicht stark gedreht, nicht nach unten blickend), denn ein gesenkter Blick sieht für das Modell wie geschlossene Augen aus |
| Serien/Duplikate | MediaPipe Image Embedder (MobileNet V3 Large); Fotos ≤ 3 min auseinander und mit Kosinus-Ähnlichkeit ≥ 0,88 bilden eine Serie, das beste Bild repräsentiert sie |

Rohmesswerte und Scores werden getrennt gespeichert. Ändern sich die Schwellen in
`TechnicalScoring` (dabei `VERSION` erhöhen), berechnet die App alle Scores aus den Rohwerten neu,
ohne die Bilder erneut zu laden. Ändert sich die Messung selbst (`PhotoAnalyzer.ANALYZER_VERSION`),
werden betroffene Fotos beim nächsten App-Start neu in die Warteschlange gestellt. Die Analyse läuft standardmäßig nur beim Laden oder auf Knopfdruck.
Vom Altbestand werden nur die letzten 30 Tage analysiert (einstellbar); neue Fotos immer.

**KI-Bewertung (Etappe 3):** [Gemma 4 E2B](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm)
(Google, Apache 2.0) läuft über [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) komplett auf
dem Gerät, bevorzugt auf der GPU, sonst auf der CPU. Die Modelldatei (≈ 2,6 GB) ist nicht in der App:
Die App lädt sie auf Wunsch einmalig im WLAN (fortsetzbar, Prüfung per SHA-256) oder übernimmt
eine ausgewählte `.litertlm`-Datei.

- **Was das Modell liefert:** Noten von 1 bis 10 für Ästhetik, Komposition, Licht, Moment und Hook
  (stoppt das Bild beim Scrollen?), außerdem ob technische Mängel gewollt wirken, eine kurze
  Beschreibung, eine Caption, Hashtags und englische Schlagwörter. Die Ausgabe ist per JSON-Schema
  erzwungen.
- **Welche Fotos bewertet werden:** jedes Einzelfoto, auch technisch schwache, und aus jeder Serie
  das technisch beste (mit „Das bin ich“-Bonus). So fällt kein ästhetisch starkes Foto vorher heraus;
  bewertete Bilder gehen bei der Wahl des besten Serienbilds vor.
- **Gesamtwert:** 70 % KI-Urteil und 30 % Technik. Wirken die Mängel gewollt (Bewegungsunschärfe,
  Silhouette), zählt die Technik nur noch 10 %. Nach dem Gesamtwert sortieren Galerie und Serien.
  Der Hook geht nicht in den Gesamtwert ein; er bestimmt ab Etappe 4 das erste Bild eines Posts.
- **Hashtags:** 3 bis 5 pro Bild.
- **Absicherung:** Stürzt die GPU ab, merkt die App das beim nächsten Start und rechnet nur noch
  auf der CPU. In den Einstellungen lässt sich das zurücksetzen.

**„Das bin ich“:** Bei der Analyse findet Apple Vision (Android: ML Kit) Gesichter samt Augen und Mundwinkeln. Jedes
Gesicht (ab 48 px, höchstens 6 pro Foto, nicht stärker als 40° seitlich gedreht) wird daran auf 112 × 112 px ausgerichtet; MobileFaceNet
(4 MB; Mac: ONNX Runtime, Android: LiteRT) macht daraus einen 128-Zahlen-Vektor. In den Einstellungen zeigt die App
die häufigsten Gesichter, nach Person gruppiert (Kosinus ≥ 0,38 zum Gruppenmittel). Du tippst die
Gruppen an, die du bist; der Mittelwert dieser Gesichter ist dein Profil. Fotos mit einem Gesicht
mit Kosinus ≥ 0,33 zu deinem Profil gelten als „mit dir“ und bekommen beim Sortieren +1,5 Punkte
(`AiScoring.ME_BONUS`). Der angezeigte Wert bleibt die reine Bildqualität. Gesichter und Profil
verlassen nie das Gerät.


**Ereignisse und Posts (Etappe 4a):** Für jedes Ereignis legst du einen Ordner mit allen Fotos an
und fügst ihn auf der Startseite hinzu („Neues Ereignis“). Alle Fotos eines Ereignisses werden
analysiert (kein Zeitraum). Ist ein Ereignis fertig analysiert, baut `PostBuilder` daraus die Posts:

- **Wie viele Posts:** aus den Serienbesten mit Gesamtwert ≥ 4,5 (sonst die besten 3); bis 8 Fotos
  ein Post, bis 14 zwei, darüber drei. Kein Foto steht in zwei Posts. Post 1 sind die Highlights,
  weitere Posts bauen sich um ein eigenes starkes Startbild und bevorzugen dazu ähnliche Motive.
- **Auswahl im Post (3–7 Bilder):** Startbild = starker Hook, der farblich zum Ereignis passt. Dann
  kommt jeweils das Foto mit dem größten Beitrag dazu: Gesamtwert, minus Strafe für fast gleiche
  Bilder (Embedding-Kosinus über 0,75) und für abweichende Farbstimmung. Weitere Bilder nur, solange
  sie genug beitragen.
- **Alternativen:** zu jedem Post bis zu zwei Versionen mit anderem Startbild und teils anderen Fotos.
- **Reihenfolge:** stärkster Hook zuerst, als Bild 2 der zweitstärkste Hook, der anders aussieht, am
  Ende ein ruhiger Abschluss (schön, wenig Hook), dazwischen abwechselnd mit und ohne Menschen.
- **Zuschnitt 4:5 (1080 × 1350):** größtmöglicher Ausschnitt ohne Zoom (`SmartCrop`). Gesichter
  bleiben vollständig im Bild, ohne Gesichter wird mittig geschnitten.
- **Texte:** Das Sprachmodell bekommt die Beschreibungen der Bilder (nicht die Bilder selbst) und den
  Ereignisnamen und schreibt drei Captions (kurz, erzählend, witzig), 3–5 gezielte Hashtags ohne
  Riesen-Tags und eine Musik-Stimmung. Regeln: erste Zeile trägt allein, höchstens eine lockere
  Frage, keine Engagement-Floskeln.
- **Teilen:** Die Bilder werden als JPEG exportiert und per `ACTION_SEND_MULTIPLE` direkt an
  Instagram übergeben (ohne Instagram: normale Teilen-Auswahl). Die Caption samt Hashtags landet in
  der Zwischenablage. Als „gepostet“ markierte Posts bleiben erhalten; ihre Fotos werden nicht noch
  einmal vorgeschlagen.
- **Neu gebaut** wird nur, wenn sich die Grundlage ändert (neue Fotos, Bewertungen, „Das bin ich“,
  Umbenennen, „Neue Vorschläge“). Captions unveränderter Posts bleiben erhalten.

Der frühere einzelne Fotoordner wird beim Update automatisch zum ersten Ereignis; nur für ihn gilt
weiter der Analyse-Zeitraum für ältere Fotos.

**Editor, Post-Check und Post-Regeln (Etappe 4b):**

- **Editor:** Reihenfolge per Ziehen (lange drücken), Foto tauschen, hinzufügen oder entfernen und
  den Ausschnitt wie bei Instagram anpassen (fester 4:5-Rahmen, Bild mit zwei Fingern zoomen und
  mit einem verschieben). Beim Tauschen stehen passende
  Alternativen oben (gleiche Serie oder ähnliches Motiv); Fotos aus anderen Posts sind markiert.
  Ein bearbeiteter Post wird beim Neubau der Vorschläge nicht überschrieben, seine Fotos werden
  nicht anderweitig vorgeschlagen. Ändert sich die Foto-Auswahl, schreibt die KI die Texte neu.
- **Post-Check** (`PostCheck`): Anzahl Bilder, Bild 1 = stärkster Hook, Bild 2 anders als Bild 1,
  keine fast gleichen Nachbarn, Farbstimmung, angeschnittene Gesichter, Gesichter auf Bild 1 im
  3:4-Profilraster, Auflösung des Ausschnitts (≥ 1080 px), Länge der ersten Caption-Zeile
  (Feed-Vorschau ≈ 125 Zeichen), Anzahl Hashtags, Engagement-Floskeln, höchstens eine Frage.
- **Post-Regeln** (Einstellungen → Post-Regeln, gespeichert als `post_rules.json`, export- und
  importierbar): Bilder pro Post, Posts pro Ereignis, Alternativen, Mindestwert, Caption-Sprache,
  Hashtags sowie
  Schalter für „stärkstes Bild zuerst“, „ruhiger Abschluss“, „keine fast gleichen Bilder“ und
  „einheitliche Farbstimmung“. Bearbeitete und gepostete Posts bleiben bei Änderungen erhalten.
- **App-Sprache** (Einstellungen → Sprache): System, Deutsch oder Englisch, unabhängig von der
  Caption-Sprache.

**TikTok-Version (Etappe 5):** Jeder Post hat einen Umschalter Instagram / TikTok. Die TikTok-Version
nutzt dieselben Fotos in derselben Reihenfolge als Foto-Slideshow (1080×1920, höchstens 35 Bilder):

- **9:16-Bild** (`TikTokFrame`): Automatisch füllt Hochformat das Bild (innerhalb des
  Instagram-Ausschnitts, Gesichter bleiben im Bild); Querformat und fast quadratische Fotos bleiben
  ganz sichtbar, der Rand wird mit einer abgedunkelten, unscharfen Version des Fotos gefüllt.
  Unter „TikTok-Version bearbeiten“ lässt sich der 9:16-Ausschnitt getrennt von Instagram zoomen und
  verschieben – ganz herausgezoomt ist immer das ganze Foto sichtbar (Datenbank v9).
- **Texte** (`TikTokPrompt`, nach TikToks Empfehlungen für Foto-Posts): ein kurzer Titel als Hook
  (höchstens 90 Zeichen), eine längere Beschreibung (2–4 Sätze), die Ort, Anlass und Motiv gleich im
  ersten Satz mit suchbaren Worten nennt, und 3–5 gezielte Hashtags. Sie entstehen nach den
  Instagram-Texten im selben Hintergrund-Job.
- **Teilen:** Die Bilder gehen direkt an TikTok (Foto-Modus oder Video und Musik wählst du dort).
  Titel und Beschreibung werden nacheinander kopiert und stehen im Zwischenablage-Verlauf der Tastatur.
  „Auf TikTok gepostet“ hält den Post fest; seine Fotos werden nicht erneut vorgeschlagen, für
  Instagram bleibt er erhalten.

**Lernen (Etappe 6):** PostBuddy lernt aus deinen Entscheidungen – nur auf dem Gerät, ohne Cloud
(Datenbank v10, Tabelle `photo_feedback`):

- **Fotoauswahl** (`TasteModel`): Gepostete, hinzugefügte und eingetauschte Fotos zählen positiv,
  ersetzte und entfernte negativ. Für jedes Kandidatenfoto wird über die Bild-Embeddings
  (MobileNet V3) die Ähnlichkeit zu diesen Beispielen bestimmt; ähnliche Fotos bekommen einen
  kleinen Bonus oder Malus (höchstens ±0,08 auf den Rang-Score, voll erst ab ca. 20 Entscheidungen).
  Die Vorschläge werden neu geplant, sobald genug Neues gelernt ist.
- **Caption-Stil** (`CaptionStyle`), getrennt für Instagram und TikTok: Gepostete oder selbst
  geschriebene Texte gehen als Stil-Beispiele (Ton, Länge, Emojis – nie der Inhalt) in den Prompt;
  die meist gewählte Caption-Art wird vorausgewählt.
- **Eigene Texte:** Caption, Hashtags sowie TikTok-Titel und -Beschreibung lassen sich bearbeiten
  oder ganz selbst schreiben – auch ohne KI-Modell. Bearbeitete Texte werden nicht überschrieben.
- **Einstellungen → „Was PostBuddy gelernt hat“:** Zähler, meist gewählte Caption-Art,
  Beispiele, getrennte Schalter und „Gelerntes zurücksetzen“.

## Selbst bauen

```bash
./gradlew :desktopApp:run                  # Mac-App starten (auf einem Mac)
./gradlew :desktopApp:packageDmg           # .dmg bauen (nur auf einem Mac)
./gradlew :core:test :shared:desktopTest testDebugUnitTest   # Unit-Tests (Kern, gemeinsamer Code, Android)
./gradlew assembleDebug                    # Android-Debug-APK
```

Zum Kalibrieren an eigenen Fotos (nur lokal, Fotos nie ins Repository): Bilder als PPM in einen
Ordner legen und `PB_CALIB_DIR=/pfad ./gradlew :core:test --tests '*CalibrationTest*' -i`
ausführen. Die Ausgabe zeigt Messwerte und Scores je Bild.

Signierte Android-Release-Builds entstehen in GitHub Actions (`.github/workflows/build-apk.yml`).
Den Signing-Key richtest du nach [docs/SIGNING.md](docs/SIGNING.md) ein.
