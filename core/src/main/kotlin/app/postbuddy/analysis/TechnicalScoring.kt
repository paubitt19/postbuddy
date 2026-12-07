package app.postbuddy.analysis

import kotlin.math.log10

/** Ergebnis der Gesichtserkennung, nur "prominente" Gesichter zählen. */
data class FaceStats(
    val faceCount: Int,
    /** Gesichter mit sicher geschlossenen Augen (frontal, Blick nicht gesenkt). */
    val closedEyesCount: Int,
    /** Höchste Lächel-Wahrscheinlichkeit 0..1, oder null ohne Gesicht. */
    val maxSmile: Float?,
    /** Flächenanteil des größten Gesichts am Bild, 0..1. */
    val largestFaceArea: Float,
    /** Kleinste Augen-offen-Wahrscheinlichkeit (Mittel beider Augen), zur Diagnose. */
    val minEyeOpen: Float? = null,
    /** Kopfneigung (Grad, negativ = nach unten) des Gesichts mit [minEyeOpen]. */
    val headPitch: Float? = null,
    /** Gesichtsrechtecke für die Belichtungsmessung im Gesicht. */
    val boxes: List<Box> = emptyList(),
) {
    companion object {
        val NONE = FaceStats(0, 0, null, 0f)
    }
}

/** Kennzeichen für Auffälligkeiten (Bitmaske, in der Datenbank als Int gespeichert). */
object TechFlags {
    const val BLURRY = 1
    const val OVEREXPOSED = 2
    const val UNDEREXPOSED = 4
    const val NOISY = 8
    const val EYES_CLOSED = 16
    /** Bei RAW wurde die eingebettete Vorschau analysiert. */
    const val RAW_PREVIEW = 32

    fun has(flags: Int, flag: Int) = flags and flag != 0
}

data class TechnicalScore(
    val sharpness: Float,
    val exposure: Float,
    val noise: Float,
    /** Gesamtwert 0..1. */
    val total: Float,
    val flags: Int,
)

/**
 * Macht aus Rohmesswerten Scores von 0..1.
 *
 * Alle Schwellen gelten für Bilder mit ca. 1024 px Kantenlänge (ungefähr die
 * Auflösung, in der Instagram/TikTok Fotos zeigen). Wird hier etwas geändert,
 * [VERSION] erhöhen: Dann werden alle gespeicherten Scores aus den Rohwerten
 * neu berechnet, ohne die Bilder erneut zu laden.
 *
 * Versionen:
 *  1 – Erstversion (Laplace-Varianz, strenge Lichter-Regel)
 *  2 – Kantenschärfe statt Laplace-Varianz; ausgefressene Flächen milder,
 *      Gesichtsbelichtung zählt (kalibriert an echten S24+-Fotos)
 */
object TechnicalScoring {
    const val VERSION = 2

    // Schärfe: Kantenschärfe (edgeRatio) linear zwischen diesen Werten auf 0..1.
    // Kalibrierung: scharfe Fotos 3,2–3,7; leicht weiche Nahaufnahme 1,5;
    // Gauß-Weichzeichner σ=1 px ≈ 0,8, σ=2 px ≈ 0,45.
    private const val EDGE_LOW = 0.6f
    private const val EDGE_HIGH = 2.2f
    private const val BLURRY_BELOW = 0.3f
    /** Bilder ohne messbare Kanten (Nebel, Minimalismus): neutral, kein Abzug. */
    private const val SHARP_UNKNOWN = 0.6f

    // Rauschen: Sigma in Helligkeitsstufen
    private const val NOISE_LOW = 2.5f
    private const val NOISE_HIGH = 10f
    private const val NOISY_ABOVE = 7f

    // Gewichtung des Gesamtwerts
    private const val W_SHARP = 0.45f
    private const val W_EXPOSURE = 0.35f
    private const val W_NOISE = 0.20f
    /** Faktor bei sicher geschlossenen Augen: deutlicher Abzug, kein Totalausschluss. */
    private const val EYES_CLOSED_FACTOR = 0.5f

    fun score(m: RawMetrics, faces: FaceStats, fromRawPreview: Boolean): TechnicalScore {
        var flags = 0

        // --- Schärfe ---------------------------------------------------------
        val sharp = if (m.edgeRatio < 0f) {
            SHARP_UNKNOWN
        } else {
            ((m.edgeRatio - EDGE_LOW) / (EDGE_HIGH - EDGE_LOW)).coerceIn(0f, 1f)
        }
        if (m.edgeRatio >= 0f && sharp < BLURRY_BELOW) flags = flags or TechFlags.BLURRY

        // --- Belichtung --------------------------------------------------------
        // Ausgefressene Flächen sind oft strukturlos (weiße Wand, Himmel) und
        // nur mäßig störend → gedeckelter Abzug. Ist ein Gesicht im Bild und
        // selbst gut belichtet, halbiert sich dieser Abzug noch einmal.
        val faceClipped = m.faceHighlightsClipped
        val faceMean = m.faceMeanLuma
        var highlightPenalty = 0.6f * smoothstep(0.05f, 0.40f, m.highlightsClipped)
        if (faceClipped != null && faceClipped < 0.03f) highlightPenalty *= 0.5f
        val shadowPenalty = 0.8f * smoothstep(0.05f, 0.35f, m.shadowsCrushed)
        val meanPenalty = when {
            m.meanLuma < 50f -> (50f - m.meanLuma) / 50f * 0.6f
            m.meanLuma > 210f -> (m.meanLuma - 210f) / 45f * 0.6f
            else -> 0f
        }
        // Gesicht selbst ausgefressen oder (Gegenlicht) zu dunkel → echter Fehler.
        val facePenalty = when {
            faceClipped != null && faceClipped > 0.10f -> 0.7f * smoothstep(0.10f, 0.35f, faceClipped)
            faceMean != null && faceMean < 70f -> (70f - faceMean) / 70f * 0.6f
            else -> 0f
        }
        val exposure = (1f - (highlightPenalty + shadowPenalty + meanPenalty + facePenalty)).coerceIn(0f, 1f)
        if (highlightPenalty > 0.35f || m.meanLuma > 210f || (faceClipped ?: 0f) > 0.15f) {
            flags = flags or TechFlags.OVEREXPOSED
        }
        if (shadowPenalty > 0.4f || m.meanLuma < 50f || (faceMean ?: 255f) < 60f) {
            flags = flags or TechFlags.UNDEREXPOSED
        }

        // --- Rauschen ----------------------------------------------------------
        val noise = 1f - smoothstep(NOISE_LOW, NOISE_HIGH, m.noiseSigma)
        if (m.noiseSigma > NOISY_ABOVE) flags = flags or TechFlags.NOISY

        var total = W_SHARP * sharp + W_EXPOSURE * exposure + W_NOISE * noise
        if (faces.closedEyesCount > 0) {
            total *= EYES_CLOSED_FACTOR
            flags = flags or TechFlags.EYES_CLOSED
        }
        if (fromRawPreview) flags = flags or TechFlags.RAW_PREVIEW

        return TechnicalScore(sharp, exposure, noise, total.coerceIn(0f, 1f), flags)
    }

    /** Weicher Übergang von 0 (x ≤ a) nach 1 (x ≥ b). */
    internal fun smoothstep(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
