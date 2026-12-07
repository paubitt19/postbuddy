package app.postbuddy.ai

import java.io.Closeable
import java.io.File

/** Womit das Modell rechnet. */
enum class AiBackend { GPU, CPU }

/** Ergebnis einer Bewertung inkl. Rohantwort (zur Fehlersuche). */
data class AiEvaluation(val output: AiOutput, val raw: String, val durationMs: Long)

/** Ein geladenes Bild-Sprachmodell (Android und Mac: LiteRT-LM mit Gemma). */
interface VisionEngine : Closeable {
    val backend: AiBackend

    fun evaluate(jpeg: ByteArray, language: CaptionLanguage): AiEvaluation

    /** Reine Textanfrage; liefert Antwort und Dauer in ms. */
    fun generateText(system: String, prompt: String, schema: String, noSchema: Boolean = false): Pair<String, Long>
}

/** Lädt das Modell auf dem gewünschten Rechenwerk (wirft bei Fehlern). */
fun interface VisionEngineLoader {
    fun open(modelFile: File, cacheDir: File, backend: AiBackend): VisionEngine
}
