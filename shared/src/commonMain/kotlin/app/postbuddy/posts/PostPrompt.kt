package app.postbuddy.posts

import app.postbuddy.ai.AiParseException
import app.postbuddy.ai.CaptionLanguage
import app.postbuddy.learning.CaptionStyle
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Texte eines Posts: drei Caption-Varianten, Hashtags, Musik-Stimmung. */
data class PostTexts(
    val short: String,
    val story: String,
    val funny: String,
    val hashtags: List<String>,
    val music: String,
)

/** Ein Bild des Posts, wie das Sprachmodell es sieht (aus der Einzelbewertung). */
data class PostPhotoInfo(val subject: String, val tags: List<String>, val note: String)

/**
 * Prompt für die Post-Texte. Das Modell sieht nicht die Bilder selbst,
 * sondern ihre Beschreibungen aus der KI-Bewertung – das ist schnell und
 * reicht für gute Captions. Die Regeln entsprechen den Post-Regeln
 * (erste Zeile trägt allein, keine Engagement-Floskeln, 3–5 gezielte Hashtags).
 */
object PostPrompt {

    const val SYSTEM = "You write social media captions for a person's own Instagram photo posts. Sound like a " +
        "real person, not like a brand or an advertisement. Never invent facts such as names, places or dates " +
        "that are not given. Answer only with JSON."

    /** Riesige, nichtssagende Hashtags (Post-Regeln: gezielt statt generisch). */
    private val GENERIC_TAGS = setOf(
        "photooftheday", "picoftheday", "instagood", "instadaily", "instagram", "fyp", "foryou", "foryoupage",
        "love", "photography", "photo", "explore", "explorepage", "viral", "follow", "like4like", "likeforlike",
        "followme", "tbt", "happy", "beautiful", "nofilter", "tiktok", "fy", "foryourpage", "trending",
    )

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
            The Instagram carousel shows these ${photos.size} photos in this order:
            $list

            Write everything in $lang. Return one JSON object with exactly these fields:
            "caption_short": one line, at most 12 words, that works on its own (hook, curiosity, place or moment)
            "caption_story": a first line that works on its own, then 1 to 2 short sentences of context; weave in place, subject or occasion naturally
            "caption_funny": a light, witty version in 1 to 2 lines
            "hashtags": $tags specific hashtags without the # sign, a mix of place, subject or niche, and theme; no generic giant tags like photooftheday, instagood, fyp or love
            "music": a music mood for the post in $lang, 2 to 5 words (for example "calm, lo-fi" or "upbeat summer pop")
            Rules for all captions: no hashtags inside the captions, at most one emoji each, at most one casual question to invite comments, no engagement bait such as "like if" or "tag a friend".
        """.trimIndent() + styleBlock(style)
    }

    /** Gelernter Stil: frühere Captions als Vorbild für Ton und Länge, nie für den Inhalt. */
    fun styleBlock(style: CaptionStyle): String {
        if (style.isEmpty) return ""
        return buildString {
            if (style.examples.isNotEmpty()) {
                append("\n\nCaptions this person posted or wrote before. Match their tone, length, emoji use and wording, ")
                append("but never copy their content:\n")
                style.examples.forEach { append("- ").append(it.replace("\n", " ")).append('\n') }
            }
            style.preferredKind?.let { kind ->
                val name = when (kind) {
                    0 -> "caption_short"
                    1 -> "caption_story"
                    else -> "caption_funny"
                }
                append("\nThey usually pick $name, so make that one especially good.")
            }
        }.trimEnd()
    }

    val SCHEMA: String = """
        {"type":"object","properties":{
        "caption_short":{"type":"string"},
        "caption_story":{"type":"string"},
        "caption_funny":{"type":"string"},
        "hashtags":{"type":"array","items":{"type":"string"}},
        "music":{"type":"string"}},
        "required":["caption_short","caption_story","caption_funny","hashtags","music"]}
    """.trimIndent().replace("\n", "")

    /** Liest die Antwort tolerant; fehlt eine Variante, springt eine andere ein. */
    fun parse(response: String, maxHashtags: Int = PostRules.INSTAGRAM_MAX_HASHTAGS): PostTexts {
        val start = response.indexOf('{')
        val end = response.lastIndexOf('}')
        if (start < 0 || end <= start) throw AiParseException("Kein JSON in der Antwort")
        val obj = try {
            JsonParser.parseString(response.substring(start, end + 1)).asJsonObject
        } catch (e: Exception) {
            throw AiParseException("Ungültiges JSON: ${e.message}")
        }
        val short = obj.text("caption_short")
        val story = obj.text("caption_story")
        val funny = obj.text("caption_funny")
        val any = listOf(short, story, funny).firstOrNull { it.isNotBlank() }
            ?: throw AiParseException("Keine Caption in der Antwort")
        return PostTexts(
            short = short.ifBlank { any }.take(300),
            story = story.ifBlank { any }.take(1000),
            funny = funny.ifBlank { any }.take(500),
            hashtags = cleanHashtags(obj.list("hashtags"), maxHashtags),
            music = obj.text("music").take(80),
        )
    }

    /** Ohne #, ohne Leerzeichen, ohne Riesen-Tags, ohne Doppelte, höchstens 5. */
    fun cleanHashtags(raw: List<String>, max: Int = PostRules.INSTAGRAM_MAX_HASHTAGS): List<String> = raw
        .flatMap { it.split(' ', ',') }
        .map { it.trim().removePrefix("#").filter { c -> c.isLetterOrDigit() || c == '_' } }
        .filter { it.length >= 2 && it.lowercase() !in GENERIC_TAGS }
        .distinctBy { it.lowercase() }
        .take(max.coerceAtMost(PostRules.INSTAGRAM_MAX_HASHTAGS))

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
