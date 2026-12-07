package app.postbuddy.learning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class TasteModelTest {

    private fun vec(vararg v: Float): FloatArray {
        val n = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
        return FloatArray(v.size) { v[it] / n }
    }

    private val beach = vec(1f, 0.1f, 0f)
    private val beach2 = vec(0.95f, 0.15f, 0.05f)
    private val food = vec(0f, 1f, 0.1f)
    private val food2 = vec(0.05f, 0.95f, 0.15f)
    private val city = vec(0f, 0f, 1f)

    @Test
    fun emptyModelIsNeutral() {
        assertEquals(0f, TasteModel.EMPTY.boost(beach), 0f)
        assertEquals(0f, TasteModel.EMPTY.confidence, 0f)
    }

    @Test
    fun similarToPreferredGetsBonusSimilarToRejectedGetsPenalty() {
        val examples = (1..20L).map { TasteModel.Example(it, beach, 1f) } +
            (21..40L).map { TasteModel.Example(it, food, -1f) }
        val m = TasteModel(examples)
        assertEquals(1f, m.confidence, 0f)
        assertTrue(m.boost(beach2) > 0.05f)
        assertTrue(m.boost(food2) < -0.05f)
        assertEquals(0f, m.boost(city), 1e-6f)
        assertTrue(m.boost(beach2) <= TasteModel.MAX_BOOST)
    }

    @Test
    fun fewExamplesActOnlyWeakly() {
        val m = TasteModel(listOf(TasteModel.Example(1, beach, 1f)))
        val b = m.boost(beach2)
        assertTrue(b > 0f)
        assertTrue(b <= TasteModel.MAX_BOOST / TasteModel.FULL_CONFIDENCE_AT + 1e-6f)
    }

    @Test
    fun ownExampleIsExcludedAndConflictingSignalsAverage() {
        val m = TasteModel(listOf(TasteModel.Example(1, beach, 1f), TasteModel.Example(1, beach, -1f)))
        assertEquals(0, m.size)
        val m2 = TasteModel(listOf(TasteModel.Example(7, beach, 1f)))
        assertEquals(0f, m2.preference(beach, excludePhotoId = 7), 0f)
    }
}
