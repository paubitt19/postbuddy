package app.postbuddy.ai

import app.postbuddy.data.db.PhotoAiEntity
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import app.postbuddy.platform.Log
import app.postbuddy.platform.PhotoDecoder
import java.io.Closeable
import java.io.File

/** Das Modell ließ sich weder auf GPU noch CPU laden – betrifft alle Fotos. */
class ModelLoadException(cause: Throwable) : Exception("${cause::class.simpleName}: ${cause.message}", cause)

/**
 * Bewertet Fotos mit dem lokalen Bild-Sprachmodell.
 *
 * GPU zuerst, CPU als Rückfall. Weil ein GPU-Treiberfehler die ganze App
 * abstürzen lassen kann (nicht abfangbar), wird vor dem ersten GPU-Versuch
 * ein Merker gesetzt und erst nach der ersten erfolgreichen Bewertung
 * gelöscht. Steht er beim nächsten Start noch, nutzt die App nur noch die CPU.
 */
class AiService(
    private val settings: SettingsRepository,
    val store: ModelStore,
    private val decoder: PhotoDecoder,
    private val engines: VisionEngineLoader,
    /** Zwischenspeicher von LiteRT-LM (Android: cacheDir). */
    private val cacheDir: File,
) {
    /** Nur ein geladenes Modell gleichzeitig (Analyse-Job oder Test, je 1–3 GB RAM). */
    val gate = Mutex()

    /**
     * GPU ließ sich in diesem Prozess nicht starten → bis zum Neustart nur CPU. Ein zweiter
     * gescheiterter GPU-Start im selben Prozess kann die Laufzeit instabil machen.
     */
    @Volatile
    private var gpuUnavailable = false


    /** Eine Sitzung = Modell einmal laden, viele Fotos bewerten, schließen. */
    inner class Session : Closeable {
        private var model: VisionEngine? = null
        private var gpuConfirmed = false

        val backend: AiBackend? get() = model?.backend

        suspend fun evaluate(photo: PhotoEntity, language: CaptionLanguage): PhotoAiEntity {
            val jpeg = prepareImage(photo)
            val m = model ?: try {
                open().also { model = it }
            } catch (e: Throwable) {
                throw ModelLoadException(e)
            }
            val result = try {
                withContext(Dispatchers.Default) { m.evaluate(jpeg, language) }
            } catch (e: AiParseException) {
                throw e
            } catch (e: Exception) {
                if (m.backend != AiBackend.GPU) throw e
                // GPU liefert Fehler → künftig CPU, und dieses Foto gleich nochmal.
                Log.w(TAG, "GPU-Bewertung fehlgeschlagen, wechsle auf CPU", e)
                settings.setAiAvoidGpu(true)
                settings.setAiGpuAttemptPending(false)
                close()
                val cpu = open().also { model = it }
                withContext(Dispatchers.Default) { cpu.evaluate(jpeg, language) }
            }
            if (model?.backend == AiBackend.GPU && !gpuConfirmed) {
                gpuConfirmed = true
                settings.setAiGpuAttemptPending(false)
            }
            val out = result.output
            return PhotoAiEntity(
                photoId = photo.id,
                createdAt = System.currentTimeMillis(),
                aiVersion = AiPrompt.VERSION,
                model = ModelSpec.DISPLAY_NAME,
                backend = model?.backend?.name ?: "?",
                durationMs = result.durationMs,
                ok = true,
                aesthetic = out.aesthetic,
                composition = out.composition,
                light = out.light,
                moment = out.moment,
                hook = out.hook,
                flawsIntentional = out.flawsIntentional,
                subject = out.subject,
                tags = out.tags.joinToString(","),
                caption = out.caption,
                hashtags = out.hashtags.joinToString(" "),
                reason = out.reason,
                language = language.code,
                rawResponse = result.raw.take(4000),
            )
        }

        /**
         * Reine Textanfrage (Post-Captions). Gleiches GPU→CPU-Verhalten wie
         * bei der Bildbewertung.
         * @return Rohantwort des Modells
         */
        suspend fun generateText(system: String, prompt: String, schema: String, noSchema: Boolean = false): String {
            val m = model ?: try {
                open().also { model = it }
            } catch (e: Throwable) {
                throw ModelLoadException(e)
            }
            val raw = try {
                withContext(Dispatchers.Default) { m.generateText(system, prompt, schema, noSchema).first }
            } catch (e: Exception) {
                if (m.backend != AiBackend.GPU) throw e
                Log.w(TAG, "GPU-Text fehlgeschlagen, wechsle auf CPU", e)
                settings.setAiAvoidGpu(true)
                settings.setAiGpuAttemptPending(false)
                close()
                val cpu = open().also { model = it }
                withContext(Dispatchers.Default) { cpu.generateText(system, prompt, schema, noSchema).first }
            }
            if (model?.backend == AiBackend.GPU && !gpuConfirmed) {
                gpuConfirmed = true
                settings.setAiGpuAttemptPending(false)
            }
            return raw
        }

        override fun close() {
            model?.close()
            model = null
        }

        private suspend fun open(): VisionEngine = withContext(Dispatchers.Default) {
            if (!store.isInstalled()) throw IllegalStateException("Modell nicht installiert")
            var s = settings.current()
            if (s.aiGpuAttemptPending) {
                // Letzter GPU-Versuch endete ohne Rückmeldung → vermutlich Absturz.
                Log.w(TAG, "Letzter GPU-Versuch nicht abgeschlossen → nur noch CPU")
                settings.setAiAvoidGpu(true)
                settings.setAiGpuAttemptPending(false)
                s = settings.current()
            }
            if (!s.aiAvoidGpu && !gpuUnavailable) {
                settings.setAiGpuAttemptPending(true)
                try {
                    return@withContext engines.open(store.modelFile, cacheDir, AiBackend.GPU)
                } catch (e: Throwable) {
                    Log.w(TAG, "GPU nicht nutzbar, nehme CPU", e)
                    gpuUnavailable = true
                    settings.setAiGpuAttemptPending(false)
                }
            }
            engines.open(store.modelFile, cacheDir, AiBackend.CPU)
        }
    }

    /** Fehlerfall als Datensatz, damit das Foto nicht endlos wiederholt wird. */
    fun failure(photo: PhotoEntity, error: Throwable, backend: AiBackend?) = PhotoAiEntity(
        photoId = photo.id,
        createdAt = System.currentTimeMillis(),
        aiVersion = AiPrompt.VERSION,
        model = ModelSpec.DISPLAY_NAME,
        backend = backend?.name ?: "?",
        durationMs = 0,
        ok = false,
        error = "${error::class.simpleName}: ${error.message}".take(500),
    )

    /** Foto verkleinert laden (längste Kante [IMAGE_SIDE]) und als JPEG übergeben. */
    private suspend fun prepareImage(photo: PhotoEntity): ByteArray = withContext(Dispatchers.IO) {
        val image = decoder.load(photo, IMAGE_SIDE)
        try {
            decoder.jpeg(image, 90)
        } finally {
            decoder.release(image)
        }
    }

    companion object {
        private const val TAG = "AiService"
        /** Mehr Auflösung bringt dem Bild-Encoder (max. 768 px) nichts. */
        const val IMAGE_SIDE = 768
    }
}
