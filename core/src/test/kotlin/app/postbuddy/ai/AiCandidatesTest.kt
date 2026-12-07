package app.postbuddy.ai

import app.postbuddy.ai.AiCandidates.Row
import org.junit.Assert.assertEquals
import org.junit.Test

class AiCandidatesTest {

    @Test
    fun `Einzelfotos werden immer bewertet, auch technisch schwache`() {
        val sel = AiCandidates.select(
            listOf(Row(1, 1, 0.1f, 100, false), Row(2, 2, 0.9f, 200, false)),
        )
        assertEquals(listOf(2L, 1L), sel.pending) // neueste zuerst
    }

    @Test
    fun `aus Serien nur das technisch beste`() {
        val series = (1L..10L).map { Row(it, 1, it / 10f, it, false) }
        val sel = AiCandidates.select(series)
        assertEquals(listOf(10L), sel.pending)
        assertEquals(1, sel.total)
    }

    @Test
    fun `bereits bewertete zaehlen als erledigt`() {
        val rows = listOf(Row(1, 1, 0.9f, 1, true), Row(2, 2, 0.8f, 2, false), Row(3, 3, 0.5f, 3, true))
        val sel = AiCandidates.select(rows)
        assertEquals(listOf(2L), sel.pending)
        assertEquals(2, sel.done)
        assertEquals(3, sel.total)
    }

    @Test
    fun `in a series the photo with me is rated first`() {
        val rows = listOf(Row(1, 1, 0.80f, 1, false), Row(2, 1, 0.75f, 2, false, hasMe = true))
        assertEquals(listOf(2L), AiCandidates.select(rows).pending)
    }

    @Test
    fun `the photo shown as series best is rated, even on a tie`() {
        val rows = listOf(Row(1, 1, 1f, 5, false), Row(2, 1, 1f, 3, false, isGroupBest = true))
        assertEquals(listOf(2L), AiCandidates.select(rows).pending)
    }

    @Test
    fun `a failed rating hands over to the next photo of the series`() {
        val rows = listOf(
            Row(1, 1, 0.9f, 1, done = true, rated = false, isGroupBest = true),
            Row(2, 1, 0.8f, 2, false),
            Row(3, 1, 0.7f, 3, false),
        )
        val sel = AiCandidates.select(rows)
        assertEquals(listOf(2L), sel.pending)
        assertEquals(0, sel.done)
    }

    @Test
    fun `a series stops after two failed attempts`() {
        val rows = listOf(
            Row(1, 1, 0.9f, 1, done = true, rated = false),
            Row(2, 1, 0.8f, 2, done = true, rated = false),
            Row(3, 1, 0.7f, 3, false),
        )
        val sel = AiCandidates.select(rows)
        assertEquals(emptyList<Long>(), sel.pending)
        assertEquals(1, sel.done)
    }

    @Test
    fun `a rated series is done`() {
        val rows = listOf(Row(1, 1, 0.9f, 1, false, isGroupBest = true), Row(2, 1, 0.8f, 2, true))
        val sel = AiCandidates.select(rows)
        assertEquals(emptyList<Long>(), sel.pending)
        assertEquals(1, sel.done)
    }
}
