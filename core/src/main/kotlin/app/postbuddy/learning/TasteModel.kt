package app.postbuddy.learning

import kotlin.math.min

/**
 * Persönlicher Geschmack bei der Fotoauswahl, gelernt aus deinen
 * Entscheidungen: gepostete, hinzugefügte und eingetauschte Fotos zählen
 * als bevorzugt, ersetzte und entfernte als weniger gewollt.
 *
 * Ein Foto bekommt einen Bonus (oder Abzug), wenn es den Beispielen ähnelt
 * (Bild-Embedding, Kosinus-Ähnlichkeit, gewichtete nächste Nachbarn). Mit
 * wenigen Beispielen wirkt das nur schwach; die Wirkung wächst bis
 * [FULL_CONFIDENCE_AT] Beispiele. Der Bonus ist klein gegenüber der
 * Bildqualität (Werte 0..1), er verschiebt eher die Reihenfolge ähnlich
 * guter Fotos.
 */
class TasteModel(examples: List<Example>) {

    /** @param signal +1 bevorzugt … −1 aussortiert */
    class Example(val photoId: Long, val embedding: FloatArray, val signal: Float)

    /** Pro Foto zählt nur die jüngste/stärkste Aussage nicht doppelt: Signale werden gemittelt. */
    private val examples: List<Example> = examples
        .filter { it.embedding.isNotEmpty() }
        .groupBy { it.photoId }
        .map { (id, list) -> Example(id, list.first().embedding, list.map { it.signal }.average().toFloat()) }
        .filter { it.signal != 0f }

    val size: Int get() = examples.size

    /** 0..1: wie stark das Gelernte schon wirkt. */
    val confidence: Float get() = min(1f, examples.size.toFloat() / FULL_CONFIDENCE_AT)

    /** −1..1: Neigung zu diesem Foto (0 ohne ähnliche Beispiele). */
    fun preference(embedding: FloatArray, excludePhotoId: Long? = null): Float {
        if (examples.isEmpty() || embedding.isEmpty()) return 0f
        val near = examples.asSequence()
            .filter { it.photoId != excludePhotoId && it.embedding.size == embedding.size }
            .map { it to dot(it.embedding, embedding) }
            .filter { it.second > MIN_SIMILARITY }
            .sortedByDescending { it.second }
            .take(NEIGHBOURS)
            .toList()
        if (near.isEmpty()) return 0f
        var sum = 0f
        var weights = 0f
        for ((ex, sim) in near) {
            val w = sim - MIN_SIMILARITY
            sum += w * ex.signal
            weights += w
        }
        return if (weights <= 0f) 0f else (sum / weights).coerceIn(-1f, 1f)
    }

    /** Auf den Rang-Wert eines Fotos addieren. */
    fun boost(embedding: FloatArray, excludePhotoId: Long? = null): Float =
        MAX_BOOST * confidence * preference(embedding, excludePhotoId)

    /** Ändert sich das, werden die Vorschläge neu gebaut (nicht bei jeder Entscheidung). */
    val version: Int get() = examples.size / VERSION_STEP

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var d = 0f
        for (i in a.indices) d += a[i] * b[i]
        return d
    }

    companion object {
        /** Größter Bonus/Abzug auf den Rang-Wert (0..1). */
        const val MAX_BOOST = 0.08f
        const val FULL_CONFIDENCE_AT = 20
        /** Unterhalb dieser Ähnlichkeit sagt ein Beispiel nichts über ein Foto. */
        const val MIN_SIMILARITY = 0.55f
        const val NEIGHBOURS = 7
        const val VERSION_STEP = 5

        val EMPTY = TasteModel(emptyList())
    }
}
