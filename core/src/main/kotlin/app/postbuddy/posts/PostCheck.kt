package app.postbuddy.posts

import kotlin.math.sqrt

/**
 * Post-Check: prüft einen Post gegen die Post-Regeln und Instagram-Vorgaben
 * (reine Logik, ohne Android). Jede Prüfung liefert einen Eintrag – erfüllt
 * oder mit Hinweis –, damit die Oberfläche eine Checkliste zeigen kann.
 */
object PostCheck {

    enum class Level { OK, HINT, WARN }

    enum class Kind {
        /** Anzahl Bilder im Rahmen der Regeln (und ≤ 20). */
        COUNT,
        /** Bild 1 hat den stärksten Hook. */
        HOOK_FIRST,
        /** Bild 2 sieht anders aus als Bild 1. */
        SECOND_DIFFERENT,
        /** Keine fast gleichen Bilder nebeneinander. */
        SIMILAR_NEIGHBOURS,
        /** Einheitliche Farbstimmung. */
        COLORS,
        /** Kein Gesicht vom Zuschnitt abgeschnitten. */
        FACES_CUT,
        /** Gesichter auf Bild 1 bleiben im 3:4-Profilraster sichtbar. */
        GRID_SAFE,
        /** Ausschnitt groß genug für 1080 px Breite. */
        RESOLUTION,
        /** Erste Caption-Zeile passt in die Feed-Vorschau. */
        CAPTION_FIRST_LINE,
        /** Anzahl Hashtags im Rahmen der Regeln. */
        HASHTAGS,
        /** Keine Engagement-Floskeln ("like if", "markiere einen Freund" …). */
        ENGAGEMENT_BAIT,
        /** Höchstens eine Frage. */
        QUESTIONS,
    }

    /**
     * @param positions betroffene Bilder (0-basiert)
     * @param value Zusatzwert für den Text (z. B. Anzahl)
     */
    data class Item(val kind: Kind, val level: Level, val positions: List<Int> = emptyList(), val value: Int = 0)

    data class Photo(
        /** Hook 1..10 (KI), null ohne Urteil. */
        val hook: Float?,
        /** L2-normalisiertes Bild-Embedding. */
        val embedding: FloatArray,
        /** Mittleres R, G, B und Sättigung, je 0..1. */
        val color: FloatArray,
        /** Zuschnitt, normiert 0..1. */
        val crop: SmartCrop.Rect,
        /** Gesichter, normiert 0..1 im ganzen Bild. */
        val faces: List<SmartCrop.Rect>,
        /** Bildbreite in Pixeln (nach Drehung). */
        val widthPx: Int,
    )

    /** Hook-Abstand (Noten), ab dem ein anderes Bild klar stärker ist. */
    private const val HOOK_MARGIN = 1f
    /** Farbabstand (R, G, B, Sättigung) zum Mittel, ab dem ein Bild herausfällt. */
    private const val COLOR_OUTLIER = 0.3f
    /** Anteil eines Gesichts, der fehlen darf, bevor es als abgeschnitten gilt. */
    private const val FACE_TOLERANCE = 0.1f
    /** Das 3:4-Profilraster zeigt von einem 4:5-Bild die mittleren 93,75 % der Breite. */
    private const val GRID_WIDTH = (3f / 4f) / PostRules.ASPECT

    private val BAIT = listOf(
        "like if", "likes if", "tag a friend", "tag someone", "tag your", "follow for", "follow me",
        "comment below", "double tap", "link in bio", "markiere", "verlinke", "like wenn", "folge mir",
        "folgt mir", "kommentiere", "doppeltipp",
    )

    fun check(photos: List<Photo>, caption: String?, hashtags: List<String>?, rules: PostRulesConfig): List<Item> {
        val items = ArrayList<Item>()
        val n = photos.size

        // Anzahl
        items += when {
            n > PostRules.INSTAGRAM_MAX_PHOTOS -> Item(Kind.COUNT, Level.WARN, value = n)
            n < rules.minPhotos || n > rules.maxPhotos -> Item(Kind.COUNT, Level.HINT, value = n)
            else -> Item(Kind.COUNT, Level.OK, value = n)
        }

        // Bild 1 = stärkster Hook
        val hooks = photos.mapIndexedNotNull { i, p -> p.hook?.let { i to it } }
        if (rules.hookFirst && n >= 2 && hooks.size >= 2 && photos[0].hook != null) {
            val (best, bestHook) = hooks.maxBy { it.second }
            items += if (bestHook - photos[0].hook!! >= HOOK_MARGIN) {
                Item(Kind.HOOK_FIRST, Level.WARN, listOf(best))
            } else {
                Item(Kind.HOOK_FIRST, Level.OK)
            }
        }

        // Bild 2 anders als Bild 1
        if (n >= 2) {
            items += if (cosine(photos[0].embedding, photos[1].embedding) >= PostRules.SIMILAR) {
                Item(Kind.SECOND_DIFFERENT, Level.WARN, listOf(1))
            } else {
                Item(Kind.SECOND_DIFFERENT, Level.OK)
            }
        }

        // Fast gleiche Bilder nebeneinander (Paar 1/2 deckt die Prüfung oben ab)
        if (n >= 3) {
            val similar = (2 until n).filter { cosine(photos[it - 1].embedding, photos[it].embedding) >= PostRules.SIMILAR }
            items += if (similar.isEmpty()) {
                Item(Kind.SIMILAR_NEIGHBOURS, Level.OK)
            } else {
                Item(Kind.SIMILAR_NEIGHBOURS, Level.WARN, similar)
            }
        }

        // Farbstimmung
        if (n >= 3) {
            val mean = FloatArray(4) { k -> photos.sumOf { it.color[k].toDouble() }.toFloat() / n }
            val outliers = photos.indices.filter { distance(photos[it].color, mean) >= COLOR_OUTLIER }
            items += if (outliers.isEmpty()) Item(Kind.COLORS, Level.OK) else Item(Kind.COLORS, Level.HINT, outliers)
        }

        // Gesichter abgeschnitten
        val cut = photos.indices.filter { i -> photos[i].faces.any { isCut(it, photos[i].crop) } }
        if (photos.any { it.faces.isNotEmpty() }) {
            items += if (cut.isEmpty()) Item(Kind.FACES_CUT, Level.OK) else Item(Kind.FACES_CUT, Level.WARN, cut)
        }

        // Profilraster: Gesichter auf Bild 1 im mittleren 3:4-Bereich
        photos.firstOrNull()?.takeIf { it.faces.isNotEmpty() }?.let { p ->
            val c = p.crop
            val margin = (c.right - c.left) * (1f - GRID_WIDTH) / 2f
            val grid = SmartCrop.Rect(c.left + margin, c.top, c.right - margin, c.bottom)
            val visible = p.faces.filter { !isCut(it, c) }
            items += if (visible.any { isCut(it, grid) }) Item(Kind.GRID_SAFE, Level.HINT, listOf(0)) else Item(Kind.GRID_SAFE, Level.OK)
        }

        // Auflösung
        val small = photos.indices.filter { photos[it].widthPx > 0 && (photos[it].crop.right - photos[it].crop.left) * photos[it].widthPx < PostRules.EXPORT_WIDTH - 1 }
        items += if (small.isEmpty()) Item(Kind.RESOLUTION, Level.OK) else Item(Kind.RESOLUTION, Level.HINT, small)

        // Texte
        if (!caption.isNullOrBlank()) {
            val firstLine = caption.trim().lineSequence().first().trim()
            items += if (firstLine.length <= PostRules.FEED_PREVIEW_CHARS) {
                Item(Kind.CAPTION_FIRST_LINE, Level.OK, value = firstLine.length)
            } else {
                Item(Kind.CAPTION_FIRST_LINE, Level.HINT, value = firstLine.length)
            }
            val lower = caption.lowercase()
            items += if (BAIT.any { it in lower }) Item(Kind.ENGAGEMENT_BAIT, Level.WARN) else Item(Kind.ENGAGEMENT_BAIT, Level.OK)
            val questions = caption.count { it == '?' }
            items += if (questions > 1) Item(Kind.QUESTIONS, Level.HINT, value = questions) else Item(Kind.QUESTIONS, Level.OK, value = questions)
        }
        if (hashtags != null) {
            val count = hashtags.size
            items += when {
                count > PostRules.INSTAGRAM_MAX_HASHTAGS -> Item(Kind.HASHTAGS, Level.WARN, value = count)
                count < rules.minHashtags || count > rules.maxHashtags -> Item(Kind.HASHTAGS, Level.HINT, value = count)
                else -> Item(Kind.HASHTAGS, Level.OK, value = count)
            }
        }
        return items
    }

    /** Ragt das Gesicht nennenswert aus dem Ausschnitt heraus? (Komplett außerhalb zählt nicht.) */
    private fun isCut(face: SmartCrop.Rect, crop: SmartCrop.Rect): Boolean {
        val fw = face.right - face.left
        val fh = face.bottom - face.top
        if (fw <= 0f || fh <= 0f) return false
        val iw = (minOf(face.right, crop.right) - maxOf(face.left, crop.left)).coerceAtLeast(0f)
        val ih = (minOf(face.bottom, crop.bottom) - maxOf(face.top, crop.top)).coerceAtLeast(0f)
        val inside = iw * ih / (fw * fh)
        return inside > 0f && inside < 1f - FACE_TOLERANCE
    }

    private fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size) return 0f
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    private fun distance(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += (a[i] - b[i]) * (a[i] - b[i])
        return sqrt(s)
    }
}
