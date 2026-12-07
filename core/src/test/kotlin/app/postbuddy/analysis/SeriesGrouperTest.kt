package app.postbuddy.analysis

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt
import kotlin.random.Random

class SeriesGrouperTest {

    private fun normalize(v: FloatArray): FloatArray {
        val n = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
        return FloatArray(v.size) { v[it] / n }
    }

    private fun randomVec(seed: Int) = normalize(FloatArray(64) { Random(seed).let { r -> repeat(it) { r.nextFloat() }; r.nextFloat() - 0.5f } })

    /** Leicht veränderte Variante (Ähnlichkeit ~0.95+). */
    private fun variant(base: FloatArray, seed: Int, amount: Float = 0.05f): FloatArray {
        val r = Random(seed)
        return normalize(FloatArray(base.size) { base[it] + (r.nextFloat() - 0.5f) * amount })
    }

    private fun input(id: Long, t: Long, e: FloatArray, score: Float = 0.5f) = SeriesGrouper.Input(id, t, e, score)

    @Test
    fun `Serie innerhalb weniger Sekunden wird eine Gruppe mit bestem Bild`() {
        val base = randomVec(1)
        val result = SeriesGrouper.group(
            listOf(
                input(1, 0, variant(base, 11), 0.6f),
                input(2, 2_000, variant(base, 12), 0.9f),
                input(3, 4_000, variant(base, 13), 0.4f),
            ),
        )
        assertEquals(setOf(2L), result.values.map { it.groupId }.toSet())
        assertTrue(result.getValue(2).isBest)
        assertEquals(3, result.getValue(1).groupSize)
    }

    @Test
    fun `aehnliche Bilder mit grossem Zeitabstand bleiben getrennt`() {
        val base = randomVec(2)
        val result = SeriesGrouper.group(
            listOf(input(1, 0, variant(base, 21)), input(2, 3_600_000, variant(base, 22))),
        )
        assertNotEquals(result.getValue(1).groupId, result.getValue(2).groupId)
        assertTrue(result.values.all { it.isBest && it.groupSize == 1 })
    }

    @Test
    fun `verschiedene Motive zur gleichen Zeit bleiben getrennt`() {
        val result = SeriesGrouper.group(listOf(input(1, 0, randomVec(3)), input(2, 1_000, randomVec(4))))
        assertNotEquals(result.getValue(1).groupId, result.getValue(2).groupId)
    }

    @Test
    fun `Gruppierung ist transitiv ueber eine laengere Serie`() {
        val base = randomVec(5)
        // Jedes Foto 2 Minuten nach dem vorherigen: A~B, B~C, aber A-C > Fenster.
        val items = (0 until 4).map { input(it.toLong(), it * 120_000L, variant(base, 50 + it)) }
        val groups = SeriesGrouper.group(items).values.map { it.groupId }.toSet()
        assertEquals(1, groups.size)
    }

    @Test
    fun `Embedding-Codec ist verlustfrei`() {
        val v = floatArrayOf(0.1f, -2.5f, 3.75f, 0f)
        assertArrayEquals(v, EmbeddingCodec.decode(EmbeddingCodec.encode(v)), 0f)
    }
}
