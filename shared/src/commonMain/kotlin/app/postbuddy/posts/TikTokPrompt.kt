package app.postbuddy.posts

import app.postbuddy.ai.AiParseException
import app.postbuddy.ai.CaptionLanguage
import app.postbuddy.learning.CaptionStyle
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Texte der TikTok-Version: Titel, längere Beschreibung, Hashtags. */
data class TikTokTexts(val title: String, val description: String, val hashtags: List<String>)

/**
 * Prompt für die TikTok-Version eines Posts (Foto-Modus).
 *
 * Nach TikToks Empfehlungen für Foto-Posts: Der Titel (höchstens 90 Zeichen)
 * ist der Hook, der zum Wischen bringt. Die Beschreibung ist länger und
 * erzählt die Geschichte; TikTok wird oft wie eine Suchmaschine genutzt,
 * deshalb gehören Ort, Anlass und Motiv in natürlichen Worten gleich in den
 * ersten Satz. Dazu 3–5 gezielte Hashtags.
 */
object TikTokPrompt {

    const val SYSTEM = "You write texts for a person's own TikTok photo posts (a swipeable photo carousel). Sound " +
        "like a real person talking to friends, casual and direct, not like a brand or an advertisement. Never " +
        "invent facts such as names, places or dates that are not given. Answer only with JSON."

    fun user(
        eventName: String,
        photos: List<PostPhotoInfo>,
        language: CaptionLanguage,
        rules: PostRulesConfig = PostRulesConfig(),
        style: CaptionStyle = CaptionStyle.NONE,
    ): String {
        val tags = if (rules.minHashtags == rules.maxHashtags) "${rules.maxHashtags}" else "${rules.minHashtags} to ${rules.maxHashtags}"
        val lang = language.promptName
        val list = photos.mapIndexed { i, p ->
            buildString {
                append("${i + 1}. ").append(p.subject.ifBlank { "photo" })
                if (p.tags.isNotEmpty()) append(" (").append(p.tags.joinToString(", ")).append(")")
                if (p.note.isNotBlank()) append(" – ").append(p.note)
            }
        }.joinToString("\n")
        return """
            The person collected the photos of one event in a folder named "$eventName". Use this name only if it describes the occasion or place (e.g. "Lisa's birthday", "Lisbon"); ignore it if it is technical (dates, "Camera", "Folder").
            The TikTok photo post shows these ${photos.size} photos in this order:
            $list

            Write everything in $lang. Return one JSON object with exactly these fields:
            "title": the hook shown on the post, ideally under 60 characters and never more than 90; it should make people stop scrolling and swipe through the photos (curiosity, a feeling or a bold statement); no hashtags, at most one emoji
            "description": 2 to 4 short sentences (about 150 to 400 characters) that tell the story behind the photos; name the place, activity or subject in the first sentence with the plain words people would type into TikTok search; no hashtags, at most one emoji, at most one casual question
            "hashtags": $tags specific hashtags without the # sign, a mix of place, subject or niche, and theme; no generic giant tags like fyp, foryou, viral or photooftheday
            Never use engagement bait such as "like if", "follow for more" or "tag a friend".
        """.trimIndent() + styleBlock(style)
    }

    /** Gelernter Stil: frühere TikTok-Texte als Vorbild für Ton und Länge, nie für den Inhalt. */
    fun styleBlock(style: CaptionStyle): String {
        if (style.examples.isEmpty()) return ""
        return buildString {
            append("\n\nTikTok texts this person posted or wrote before. Match their tone, length, emoji use and wording, ")
            append("but never copy their content:\n")
            style.examples.forEach { append("---\n").append(it).append('\n') }
        }.trimEnd()
    }

    val SCHEMA: String = """
        {"type":"object","properties":{
        "title":{"type":"string"},
        "description":{"type":"string"},
        "hashtags":{"type":"array","items":{"type":"string"}}},
        "required":["title","description","hashtags"]}
    """.trimIndent().replace("\n", "")

    /** Liest die Antwort tolerant; fehlt Titel oder Beschreibung, springt das andere ein. */
    fun parse(response: String, maxHashtags: Int = PostRules.INSTAGRAM_MAX_HASHTAGS): TikTokTexts {
        val start = response.indexOf('{')
        val end = response.lastIndexOf('}')
        if (start < 0 || end <= start) throw AiParseException("Kein JSON in der Antwort")
        val obj = try {
            JsonParser.parseString(response.substring(start, end + 1)).asJsonObject
        } catch (e: Exception) {
            throw AiParseException("Ungültiges JSON: ${e.message}")
        }
        val title = obj.text("title").withoutHashtags()
        val description = obj.text("description").withoutHashtags()
        if (title.isBlank() && description.isBlank()) throw AiParseException("Kein Text in der Antwort")
        val firstSentence = description.split(Regex("(?<=[.!?])\\s+")).first()
        return TikTokTexts(
            title = TikTokFrame.shortenTitle(title.ifBlank { firstSentence }),
            description = description.ifBlank { title }.take(DESCRIPTION_MAX_CHARS),
            hashtags = PostPrompt.cleanHashtags(obj.list("hashtags"), maxHashtags),
        )
    }

    private const val DESCRIPTION_MAX_CHARS = 2000

    /** Hashtags gehören in die eigene Liste, nicht in den Text. */
    private fun String.withoutHashtags(): String =
        replace(Regex("(^|\\s)#[\\p{L}\\p{N}_]+"), " ").replace(Regex("[ \\t]+"), " ").trim()

    private fun JsonObject.text(key: String): String {
        val e = get(key) ?: return ""
        return if (e.isJsonPrimitive) e.asString.trim() else ""
    }

    private fun JsonObject.list(key: String): List<String> {
        val e = get(key) ?: return emptyList()
        return when {
            e.isJsonArray -> e.asJsonArray.mapNotNull { runCatching { it.asString }.getOrNull() }
            e.isJsonPrimitive -> listOf(e.asString)
            else -> emptyList()
        }
    }
}
