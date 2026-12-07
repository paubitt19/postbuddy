package app.postbuddy.ai

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Sprache für Bildbeschreibung, Caption und Hashtags. */
enum class CaptionLanguage(val code: String, val promptName: String) {
    DE("de", "German"),
    EN("en", "English"),
    ;

    companion object {
        fun fromCode(code: String?): CaptionLanguage? = entries.firstOrNull { it.code == code }
    }
}

/** Ausgewertete Antwort des Modells. Alle Noten 1..10. */
data class AiOutput(
    val aesthetic: Float,
    val composition: Float,
    val light: Float,
    val moment: Float,
    /** Wie stark das Bild als erstes Bild eines Posts beim Scrollen stoppt. */
    val hook: Float,
    /** Technische Mängel (Unschärfe, Körnung, Lichter) wirken gewollt/künstlerisch. */
    val flawsIntentional: Boolean,
    val subject: String,
    val tags: List<String>,
    val caption: String,
    val hashtags: List<String>,
    val reason: String,
)

class AiParseException(message: String) : Exception(message)

/**
 * Prompt und Antwort-Format. Das Modell soll reines JSON liefern; wo die
 * Laufzeit es kann, wird die Ausgabe zusätzlich per JSON-Schema erzwungen.
 */
object AiPrompt {
    /** Erhöhen, wenn sich Prompt oder Auswertung ändern → Fotos werden neu bewertet. */
    const val VERSION = 1

    /** Instagram und TikTok empfehlen 3–5 passende Hashtags statt vieler. */
    const val MAX_HASHTAGS = 5

    const val SYSTEM = "You are an experienced photo editor and social media expert. You help a person choose " +
        "photos from their own camera roll to post on Instagram and TikTok. Judge honestly and use the full " +
        "1-10 scale: 5 is an average phone snapshot, 7 is good, 8 is clearly worth posting, 10 is exceptional. " +
        "Do not give every photo the same score. Answer only with JSON."

    fun user(language: CaptionLanguage): String {
        val lang = language.promptName
        return """
            Rate this photo for posting. Return one JSON object with exactly these fields:
            "aesthetic": overall visual appeal, 1-10
            "composition": framing, subject placement, balance, clean background, 1-10
            "light": quality and mood of light and colour, 1-10
            "moment": emotion, expression, story or uniqueness of the moment, 1-10
            "hook": how likely this image makes someone stop scrolling within half a second as the first image of a post, 1-10
            "flaws_intentional": true if visible blur, grain, very dark or blown-out areas look like a deliberate artistic choice (motion blur, silhouette, high-key, film look), otherwise false
            "subject": what the photo shows, at most 12 words, in $lang
            "tags": 3 to 8 short lowercase keywords in English (scene, mood, subjects)
            "caption": an Instagram caption in $lang, 1 to 2 short sentences, natural and personal, no hashtags, at most one emoji
            "hashtags": 3 to 5 relevant hashtags without the # sign, a mix of one popular and several specific ones
            "reason": one short sentence in $lang naming the main strength or weakness for posting
        """.trimIndent()
    }

    /** JSON-Schema für die erzwungene Ausgabe. */
    val SCHEMA: String = """
        {"type":"object","properties":{
        "aesthetic":{"type":"integer","minimum":1,"maximum":10},
        "composition":{"type":"integer","minimum":1,"maximum":10},
        "light":{"type":"integer","minimum":1,"maximum":10},
        "moment":{"type":"integer","minimum":1,"maximum":10},
        "hook":{"type":"integer","minimum":1,"maximum":10},
        "flaws_intentional":{"type":"boolean"},
        "subject":{"type":"string"},
        "tags":{"type":"array","items":{"type":"string"}},
        "caption":{"type":"string"},
        "hashtags":{"type":"array","items":{"type":"string"}},
        "reason":{"type":"string"}},
        "required":["aesthetic","composition","light","moment","hook","flaws_intentional","subject","tags","caption","hashtags","reason"]}
    """.trimIndent().replace("\n", "")

    /**
     * Liest die Antwort tolerant: Text um das JSON herum (z. B. ```json-Blöcke)
     * wird ignoriert, Noten werden auf 1..10 begrenzt, fehlende Texte leer.
     * Fehlen die Noten ganz, ist die Antwort unbrauchbar → [AiParseException].
     */
    fun parse(response: String): AiOutput {
        val start = response.indexOf('{')
        val end = response.lastIndexOf('}')
        if (start < 0 || end <= start) throw AiParseException("Kein JSON in der Antwort")
        val obj = try {
            JsonParser.parseString(response.substring(start, end + 1)).asJsonObject
        } catch (e: Exception) {
            throw AiParseException("Ungültiges JSON: ${e.message}")
        }
        val scores = listOf("aesthetic", "composition", "light", "moment", "hook").map { obj.score(it) }
        if (scores.count { it != null } < 3) throw AiParseException("Noten fehlen")
        val fallback = scores.filterNotNull().average().toFloat()
        val (aesthetic, composition, light, moment, hook) = scores.map { it ?: fallback }
        return AiOutput(
            aesthetic = aesthetic,
            composition = composition,
            light = light,
            moment = moment,
            hook = hook,
            flawsIntentional = obj.bool("flaws_intentional"),
            subject = obj.text("subject").take(200),
            tags = obj.list("tags").map { it.lowercase() }.distinct().take(8),
            caption = obj.text("caption").take(600),
            hashtags = obj.list("hashtags")
                .map { it.trim().removePrefix("#").replace(" ", "") }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .take(MAX_HASHTAGS),
            reason = obj.text("reason").take(300),
        )
    }

    private fun JsonObject.score(key: String): Float? {
        val e = get(key) ?: return null
        val v = runCatching { e.asString.trim().replace(',', '.').substringBefore('/').toFloat() }.getOrNull()
            ?: return null
        return v.coerceIn(1f, 10f)
    }

    private fun JsonObject.bool(key: String): Boolean {
        val e = get(key) ?: return false
        return runCatching { e.asBoolean }.getOrNull() ?: (e.isString() && e.asString.trim().lowercase() in setOf("true", "yes", "ja"))
    }

    private fun JsonObject.text(key: String): String {
        val e = get(key) ?: return ""
        return if (e.isJsonPrimitive) e.asString.trim() else ""
    }

    private fun JsonObject.list(key: String): List<String> {
        val e = get(key) ?: return emptyList()
        return when {
            e.isJsonArray -> e.asJsonArray.mapNotNull { if (it.isJsonPrimitive) it.asString.trim() else null }
            e.isJsonPrimitive -> e.asString.split(',', ' ', '\n')
            else -> emptyList()
        }.map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun JsonElement.isString() = isJsonPrimitive && asJsonPrimitive.isString
}
