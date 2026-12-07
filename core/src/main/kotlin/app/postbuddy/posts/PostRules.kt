package app.postbuddy.posts

/**
 * Feste Instagram-Vorgaben. Was du einstellen kannst, steht in
 * [PostRulesConfig] (gespeichert als post_rules.json).
 */
object PostRules {
    /** Format 4:5 (Breite / Höhe), exportiert als 1080 × 1350. */
    const val ASPECT = 4f / 5f
    const val EXPORT_WIDTH = 1080
    const val EXPORT_HEIGHT = 1350

    /** Instagram: höchstens 20 Bilder pro Karussell, höchstens 5 Hashtags. */
    const val INSTAGRAM_MAX_PHOTOS = 20
    const val INSTAGRAM_MAX_HASHTAGS = 5

    /** Instagram kürzt die Caption im Feed nach etwa so vielen Zeichen ("… mehr"). */
    const val FEED_PREVIEW_CHARS = 125

    /** Bilder darüber gelten als "fast gleich" (Embedding-Kosinus). */
    const val SIMILAR = 0.75f

    /** Bei Änderungen an der Planung erhöhen → Vorschläge werden neu gebaut. */
    const val VERSION = 2
}
