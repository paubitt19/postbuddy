package app.postbuddy.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiScoringTest {

    private fun ai(v: Float, intentional: Boolean = false) = AiScoring.AiScores(v, v, v, v, intentional)

    @Test
    fun `ohne KI-Urteil gilt der technische Score`() {
        assertEquals(0.62f, AiScoring.finalScore(0.62f, null), 0f)
    }

    @Test
    fun `Notenskala 1 bis 10 wird auf 0 bis 1 abgebildet`() {
        assertEquals(0f, AiScoring.quality(1f, 1f, 1f, 1f), 1e-6f)
        assertEquals(1f, AiScoring.quality(10f, 10f, 10f, 10f), 1e-6f)
    }

    /** Wunsch: technisch nicht perfekte, aber starke Fotos dürfen nicht untergehen. */
    @Test
    fun `starkes unscharfes Foto schlaegt technisch sauberes langweiliges`() {
        val strongButSoft = AiScoring.finalScore(technical = 0.35f, ai = ai(9f))
        val cleanButBoring = AiScoring.finalScore(technical = 0.95f, ai = ai(5f))
        assertTrue("$strongButSoft > $cleanButBoring", strongButSoft > cleanButBoring)
    }

    @Test
    fun `gewollte Maengel zaehlen fast nicht`() {
        val normal = AiScoring.finalScore(0.2f, ai(8f))
        val intentional = AiScoring.finalScore(0.2f, ai(8f, intentional = true))
        assertTrue(intentional > normal)
        assertEquals(0.1f * 0.2f + 0.9f * AiScoring.quality(8f, 8f, 8f, 8f), intentional, 1e-6f)
    }

    @Test
    fun `photo with me ranks clearly higher, but an outstanding one without me still wins`() {
        val good = AiScoring.rankScore(0.70f, hasMe = true)
        val sameWithoutMe = AiScoring.rankScore(0.70f, hasMe = false)
        val outstandingWithoutMe = AiScoring.rankScore(0.90f, hasMe = false)
        org.junit.Assert.assertTrue(good > sameWithoutMe + 0.1f)
        org.junit.Assert.assertTrue(outstandingWithoutMe > good)
    }
}
