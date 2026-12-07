package app.postbuddy.posts

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Einstellbare Post-Regeln (Einstellungen → Post-Regeln), gespeichert als
 * post_rules.json. Reine Kotlin-Logik, daher unit-testbar.
 */
data class PostRulesConfig(
    /** Bilder pro Karussell. */
    val minPhotos: Int = 3,
    val maxPhotos: Int = 7,
    /** Höchstens so viele eigenständige Posts pro Ereignis. */
    val maxPosts: Int = 3,
    /** Alternativen pro Post (zusätzlich zum Vorschlag). */
    val alternatives: Int = 2,
    /** Fotos darunter (Gesamtwert 0..1) kommen nur in einen Post, wenn es sonst zu wenige gibt. */
    val minScore: Float = 0.45f,
    /** Hashtags pro Post. */
    val minHashtags: Int = 3,
    val maxHashtags: Int = 5,
    /** Bild 1 = stärkster Hook (sonst das beste Bild). */
    val hookFirst: Boolean = true,
    /** Letztes Bild = ruhiger Abschluss. */
    val calmEnding: Boolean = true,
    /** Keine fast gleichen Bilder im selben Post. */
    val avoidSimilar: Boolean = true,
    /** Einheitliche Farbstimmung bevorzugen. */
    val consistentColors: Boolean = true,
) {
    /** Werte in erlaubte Bereiche bringen (z. B. nach dem Import einer Datei). */
    fun sanitized(): PostRulesConfig {
        val min = minPhotos.coerceIn(1, PostRules.INSTAGRAM_MAX_PHOTOS)
        val max = maxPhotos.coerceIn(min, PostRules.INSTAGRAM_MAX_PHOTOS)
        val minTags = minHashtags.coerceIn(0, PostRules.INSTAGRAM_MAX_HASHTAGS)
        return copy(
            minPhotos = min,
            maxPhotos = max,
            maxPosts = maxPosts.coerceIn(1, MAX_POSTS_LIMIT),
            alternatives = alternatives.coerceIn(0, MAX_ALTERNATIVES),
            minScore = minScore.coerceIn(0f, 1f),
            minHashtags = minTags,
            maxHashtags = maxHashtags.coerceIn(maxOf(1, minTags), PostRules.INSTAGRAM_MAX_HASHTAGS),
        )
    }

    fun toJson(): String = GSON.toJson(toJsonObject())

    private fun toJsonObject() = JsonObject().apply {
        addProperty("version", FILE_VERSION)
        addProperty("min_photos", minPhotos)
        addProperty("max_photos", maxPhotos)
        addProperty("max_posts", maxPosts)
        addProperty("alternatives", alternatives)
        addProperty("min_score", minScore)
        addProperty("min_hashtags", minHashtags)
        addProperty("max_hashtags", maxHashtags)
        addProperty("hook_first", hookFirst)
        addProperty("calm_ending", calmEnding)
        addProperty("avoid_similar", avoidSimilar)
        addProperty("consistent_colors", consistentColors)
    }

    companion object {
        const val FILE_VERSION = 1
        const val MAX_POSTS_LIMIT = 5
        const val MAX_ALTERNATIVES = 2

        private val GSON = GsonBuilder().setPrettyPrinting().create()

        /**
         * Liest eine post_rules.json tolerant: Fehlende Felder bekommen den
         * Standardwert, Werte außerhalb der Grenzen werden begrenzt.
         * @throws IllegalArgumentException wenn es kein JSON-Objekt ist
         */
        fun fromJson(json: String): PostRulesConfig {
            val obj = try {
                JsonParser.parseString(json).asJsonObject
            } catch (e: Exception) {
                throw IllegalArgumentException("Keine gültige post_rules.json: ${e.message}", e)
            }
            val d = PostRulesConfig()
            fun int(key: String, def: Int) = runCatching { obj.get(key)?.asInt }.getOrNull() ?: def
            fun float(key: String, def: Float) = runCatching { obj.get(key)?.asFloat }.getOrNull() ?: def
            fun bool(key: String, def: Boolean) = runCatching { obj.get(key)?.asBoolean }.getOrNull() ?: def
            return PostRulesConfig(
                minPhotos = int("min_photos", d.minPhotos),
                maxPhotos = int("max_photos", d.maxPhotos),
                maxPosts = int("max_posts", d.maxPosts),
                alternatives = int("alternatives", d.alternatives),
                minScore = float("min_score", d.minScore),
                minHashtags = int("min_hashtags", d.minHashtags),
                maxHashtags = int("max_hashtags", d.maxHashtags),
                hookFirst = bool("hook_first", d.hookFirst),
                calmEnding = bool("calm_ending", d.calmEnding),
                avoidSimilar = bool("avoid_similar", d.avoidSimilar),
                consistentColors = bool("consistent_colors", d.consistentColors),
            ).sanitized()
        }
    }
}
