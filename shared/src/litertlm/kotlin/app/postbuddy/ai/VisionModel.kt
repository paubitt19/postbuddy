package app.postbuddy.ai

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.ResponseFormat
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File



/**
 * Dünne Hülle um LiteRT-LM. Laden dauert einige Sekunden und belegt
 * 1–3 GB RAM → pro Analyse-Lauf einmal öffnen, am Ende schließen.
 * Nie auf dem Main-Thread aufrufen.
 */
class VisionModel private constructor(
    private val engine: Engine,
    override val backend: AiBackend,
) : VisionEngine {

    /** Wird abgeschaltet, falls die Laufzeit die erzwungene JSON-Ausgabe nicht kann. */
    private var useResponseFormat = true

    override fun evaluate(jpeg: ByteArray, language: CaptionLanguage): AiEvaluation {
        val start = System.currentTimeMillis()
        val raw = try {
            ask(jpeg, language, useResponseFormat)
        } catch (e: Exception) {
            if (!useResponseFormat) throw e
            // Ältere/abweichende Laufzeiten: ohne Schema erneut versuchen.
            useResponseFormat = false
            ask(jpeg, language, false)
        }
        val output = try {
            AiPrompt.parse(raw)
        } catch (first: AiParseException) {
            // Die erzwungene JSON-Ausgabe verliert sich manchmal in Leerzeilen und
            // bricht am Token-Limit ab. Ein zweiter Versuch ohne Schema (das Modell
            // schreibt dann kompaktes JSON) klappt fast immer.
            if (!useResponseFormat) throw parseError(first, raw)
            val retry = ask(jpeg, language, false)
            try {
                return AiEvaluation(AiPrompt.parse(retry), retry, System.currentTimeMillis() - start)
            } catch (second: AiParseException) {
                throw parseError(second, retry)
            }
        }
        return AiEvaluation(output, raw, System.currentTimeMillis() - start)
    }

    /** Fehlertext mit Anfang und Ende der Antwort (das Ende zeigt, wo sie abbrach). */
    private fun parseError(e: AiParseException, raw: String): AiParseException {
        val compact = raw.replace(Regex("\\s+"), " ").trim()
        val excerpt = if (compact.length <= 240) compact else compact.take(160) + " … " + compact.takeLast(80)
        return AiParseException("${e.message} (${raw.length} Zeichen): $excerpt")
    }

    private fun ask(jpeg: ByteArray, language: CaptionLanguage, withSchema: Boolean): String {
        val config = ConversationConfig(
            systemInstruction = Contents.of(forModel(AiPrompt.SYSTEM)),
            // Niedrige Temperatur: stabile Noten; feste Seed: reproduzierbar.
            samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.4, seed = 42),
            maxOutputToken = MAX_OUTPUT_TOKENS,
            thinkingConfig = ThinkingConfig(false),
            enableResponseFormat = withSchema,
        )
        engine.createConversation(config).use { conversation ->
            val contents = Contents.of(Content.ImageBytes(jpeg), Content.Text(forModel(AiPrompt.user(language))))
            val reply = if (withSchema) {
                conversation.sendMessage(contents, responseFormat = ResponseFormat.json(AiPrompt.SCHEMA))
            } else {
                conversation.sendMessage(contents)
            }
            return reply.text()
        }
    }

    /**
     * Reine Textanfrage (ohne Bild), z. B. Post-Captions aus den
     * Bildbeschreibungen. Etwas höhere Temperatur: Texte sollen lebendig sein.
     */
    override fun generateText(system: String, prompt: String, schema: String, noSchema: Boolean): Pair<String, Long> {
        val start = System.currentTimeMillis()
        fun run(withSchema: Boolean): String {
            val config = ConversationConfig(
                systemInstruction = Contents.of(forModel(system)),
                samplerConfig = SamplerConfig(topK = 40, topP = 0.95, temperature = 0.8, seed = 7),
                maxOutputToken = MAX_TEXT_OUTPUT_TOKENS,
                thinkingConfig = ThinkingConfig(false),
                enableResponseFormat = withSchema,
            )
            engine.createConversation(config).use { conversation ->
                val contents = Contents.of(Content.Text(forModel(prompt)))
                val reply = if (withSchema) {
                    conversation.sendMessage(contents, responseFormat = ResponseFormat.json(schema))
                } else {
                    conversation.sendMessage(contents)
                }
                return reply.text()
            }
        }
        val withSchema = useResponseFormat && !noSchema
        val raw = try {
            run(withSchema)
        } catch (e: Exception) {
            if (!withSchema) throw e
            useResponseFormat = false
            run(false)
        }
        return raw to System.currentTimeMillis() - start
    }

    override fun close() = engine.close()

    /**
     * Zeichen außerhalb der Basisebene (viele Emoji wie 🍊 oder 🔥) bringen LiteRT-LM zum
     * Absturz (Abbruch des Prozesses in nativeSendMessage, gesehen mit 0.19.1). Sie stecken in
     * früheren Captions, die in die Post-Prompts einfließen, und tragen dort nichts bei.
     */
    private fun forModel(text: String): String =
        if (text.none(Char::isSurrogate)) text else text.filterNot(Char::isSurrogate)

    /** Lädt über LiteRT-LM (Android: litertlm-android, Mac: litertlm-jvm; gleiche API). */
    companion object Loader : VisionEngineLoader {
        override fun open(modelFile: File, cacheDir: File, backend: AiBackend): VisionEngine = load(modelFile, cacheDir, backend)

        const val MAX_OUTPUT_TOKENS = 800
        const val MAX_TEXT_OUTPUT_TOKENS = 700
        private const val MAX_TOKENS = 2048

        /** Lädt das Modell auf dem gewünschten Rechenwerk (wirft bei Fehlern). */
        fun load(modelFile: File, cacheDir: File, backend: AiBackend): VisionModel {
            val b = when (backend) {
                AiBackend.GPU -> Backend.GPU()
                AiBackend.CPU -> Backend.CPU()
            }
            val engine = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = b,
                    visionBackend = b,
                    maxNumTokens = MAX_TOKENS,
                    maxNumImages = 1,
                    cacheDir = cacheDir.absolutePath,
                ),
            )
            try {
                engine.initialize()
            } catch (e: Throwable) {
                runCatching { engine.close() }
                throw e
            }
            return VisionModel(engine, backend)
        }

        private fun Message.text(): String =
            contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
    }
}
