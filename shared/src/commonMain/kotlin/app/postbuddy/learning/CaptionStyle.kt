package app.postbuddy.learning

import app.postbuddy.data.db.PostEntity

/**
 * Dein Caption-Stil für eine Plattform: Beispiele, die du gepostet oder
 * selbst geschrieben hast, und (Instagram) die Caption-Art, die du meist
 * wählst. Fließt in die Prompts für neue Texte ein.
 */
data class CaptionStyle(
    /** Neueste zuerst, gekürzt. */
    val examples: List<String>,
    /** 0 kurz, 1 erzählend, 2 witzig; null = keine klare Vorliebe. */
    val preferredKind: Int? = null,
) {
    val isEmpty: Boolean get() = examples.isEmpty() && preferredKind == null

    companion object {
        val NONE = CaptionStyle(emptyList())
        const val MAX_EXAMPLES = 3
        const val MAX_EXAMPLE_CHARS = 280
        /** Ab so vielen geposteten Posts zählt eine Vorliebe für eine Caption-Art. */
        const val MIN_POSTS_FOR_KIND = 3

        /** Instagram: gepostete Captions (in der geteilten Fassung) und eigene Fassungen. */
        fun instagram(rows: List<StyleRow>): CaptionStyle {
            val examples = rows.mapNotNull { r ->
                val text = if (r.chosenCaption == PostEntity.CUSTOM_CAPTION && r.captionCustom != null) {
                    r.captionCustom
                } else {
                    listOf(r.captionShort, r.captionStory, r.captionFunny).getOrNull(r.chosenCaption)
                }
                text?.trim()?.takeIf { it.isNotBlank() }?.let(::shorten)
            }.distinct().take(MAX_EXAMPLES)
            return CaptionStyle(examples, preferredKind(rows))
        }

        /** TikTok: Titel und Beschreibung gepostet oder selbst geschrieben. */
        fun tiktok(rows: List<StyleRow>): CaptionStyle = CaptionStyle(
            rows.mapNotNull { r ->
                val title = r.tiktokTitle?.trim().orEmpty()
                val description = r.tiktokDescription?.trim().orEmpty()
                if (title.isBlank() && description.isBlank()) null else shorten("Title: $title\nDescription: $description")
            }.distinct().take(MAX_EXAMPLES),
        )

        /** Die meistgewählte KI-Variante bei geposteten Posts, wenn sie klar vorne liegt. */
        fun preferredKind(rows: List<StyleRow>): Int? {
            val kinds = rows.filter { it.posted && it.chosenCaption in 0..2 }.map { it.chosenCaption }
            if (kinds.size < MIN_POSTS_FOR_KIND) return null
            val (kind, count) = kinds.groupingBy { it }.eachCount().maxBy { it.value }
            return kind.takeIf { count * 2 > kinds.size }
        }

        private fun shorten(text: String): String =
            if (text.length <= MAX_EXAMPLE_CHARS) text else text.take(MAX_EXAMPLE_CHARS - 1).trimEnd() + "…"
    }
}
