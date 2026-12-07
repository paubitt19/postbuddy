package app.postbuddy.analysis

/**
 * Fasst Serienbilder und Duplikate zu Gruppen zusammen.
 *
 * Zwei Fotos gehören zusammen, wenn sie
 *  1. zeitlich nah beieinander aufgenommen wurden ([WINDOW_MS]) UND
 *  2. sich inhaltlich sehr ähneln (Kosinus-Ähnlichkeit der Bild-Embeddings
 *     ≥ [SIMILARITY_THRESHOLD]).
 *
 * Die Gruppierung ist transitiv: A~B und B~C → A, B, C bilden eine Gruppe.
 * Kopien und bearbeitete Versionen haben dieselbe EXIF-Aufnahmezeit und
 * landen deshalb ebenfalls zusammen.
 */
object SeriesGrouper {
    /** Maximaler Zeitabstand zweier direkt verbundener Fotos. */
    const val WINDOW_MS = 3 * 60 * 1000L
    /** Ab dieser Ähnlichkeit gelten zwei Fotos als "fast gleich". */
    const val SIMILARITY_THRESHOLD = 0.88f

    data class Input(
        val photoId: Long,
        val capturedAt: Long,
        /** L2-normalisiertes Embedding (Skalarprodukt = Kosinus-Ähnlichkeit). */
        val embedding: FloatArray,
        /** Qualität für die Wahl des besten Bildes der Gruppe. */
        val score: Float,
        /**
         * Von der KI bewertet. Bewertete Bilder gehen vor: Ihr Gesamtwert ist
         * mit dem rein technischen Score unbewerteter Bilder nicht vergleichbar.
         */
        val rated: Boolean = false,
    )

    data class Assignment(
        /** ID des besten Fotos der Gruppe (dient als Gruppen-ID). */
        val groupId: Long,
        val isBest: Boolean,
        val groupSize: Int,
    )

    fun group(items: List<Input>): Map<Long, Assignment> {
        if (items.isEmpty()) return emptyMap()
        val sorted = items.sortedBy { it.capturedAt }
        val parent = IntArray(sorted.size) { it }

        fun find(i: Int): Int {
            var r = i
            while (parent[r] != r) r = parent[r]
            var c = i
            while (parent[c] != r) { val next = parent[c]; parent[c] = r; c = next }
            return r
        }

        for (i in sorted.indices) {
            var j = i + 1
            while (j < sorted.size && sorted[j].capturedAt - sorted[i].capturedAt <= WINDOW_MS) {
                if (cosine(sorted[i].embedding, sorted[j].embedding) >= SIMILARITY_THRESHOLD) {
                    val a = find(i)
                    val b = find(j)
                    if (a != b) parent[b] = a
                }
                j++
            }
        }

        val groups = sorted.indices.groupBy(::find)
        val result = HashMap<Long, Assignment>(sorted.size)
        for (members in groups.values) {
            // Bestes Bild: KI-bewertet vor unbewertet, dann höchster Score;
            // bei Gleichstand das frühere (stabil).
            val best = members.maxWith(
                compareBy<Int> { sorted[it].rated }
                    .thenBy { sorted[it].score }
                    .thenByDescending { sorted[it].capturedAt },
            )
            val bestId = sorted[best].photoId
            for (m in members) {
                result[sorted[m].photoId] = Assignment(bestId, m == best, members.size)
            }
        }
        return result
    }

    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size) return 0f
        var dot = 0f
        for (k in a.indices) dot += a[k] * b[k]
        return dot
    }
}

/** Speichert Embeddings kompakt als Bytes (float32, little endian) in Room. */
object EmbeddingCodec {
    fun encode(v: FloatArray): ByteArray {
        val buf = java.nio.ByteBuffer.allocate(v.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.asFloatBuffer().put(v)
        return buf.array()
    }

    fun decode(bytes: ByteArray): FloatArray {
        val fb = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(fb.remaining()).also { fb.get(it) }
    }
}
