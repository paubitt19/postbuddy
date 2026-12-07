package app.postbuddy.posts

import app.postbuddy.posts.PostBuilder.Candidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt
import kotlin.random.Random

class PostBuilderTest {

    private val rnd = Random(3)

    private fun unit(v: FloatArray): FloatArray {
        val n = sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
        return FloatArray(v.size) { v[it] / n }
    }

    private fun randomEmbedding() = unit(FloatArray(32) { rnd.nextFloat() - 0.5f })

    private fun cand(
        id: Long,
        score: Float = 0.7f,
        hook: Float = score,
        embedding: FloatArray = randomEmbedding(),
        color: FloatArray = floatArrayOf(0.5f, 0.5f, 0.5f, 0.3f),
        faces: Boolean = false,
    ) = Candidate(id, score, hook, score, faces, embedding, color)

    @Test
    fun `many photos give several posts without shared photos`() {
        val photos = (1L..20L).map { cand(it, score = 0.5f + it / 50f) }
        val plan = PostBuilder.plan(photos)
        val mains = plan.filter { it.variant == 0 }
        assertEquals(3, mains.size)
        val all = mains.flatMap { it.photoIds }
        assertEquals("kein Foto in zwei Posts", all.size, all.toSet().size)
        for (p in mains) assertTrue(p.photoIds.size in PostRulesConfig().minPhotos..PostRulesConfig().maxPhotos)
    }

    @Test
    fun `few photos give one post`() {
        val plan = PostBuilder.plan((1L..5L).map { cand(it) })
        assertEquals(setOf(0), plan.map { it.slot }.toSet())
    }

    @Test
    fun `strongest hook comes first, second is different`() {
        val e = randomEmbedding()
        val photos = listOf(
            cand(1, hook = 0.9f, embedding = e),
            cand(2, hook = 0.85f, embedding = e.copyOf()), // fast gleich wie 1
            cand(3, hook = 0.6f),
            cand(4, hook = 0.5f),
            cand(5, hook = 0.4f),
        )
        val ordered = PostBuilder.order(photos).map { it.photoId }
        assertEquals(1L, ordered[0])
        assertEquals(3L, ordered[1])
        assertNotEquals("fast gleiche Bilder nicht nebeneinander", 2L, ordered[1])
    }

    @Test
    fun `near duplicates are not combined when there are enough others`() {
        val e = randomEmbedding()
        val photos = listOf(cand(1, 0.9f, embedding = e), cand(2, 0.88f, embedding = e.copyOf())) +
            (3L..8L).map { cand(it, 0.7f) }
        val main = PostBuilder.plan(photos).first { it.slot == 0 && it.variant == 0 }
        assertFalse(main.photoIds.containsAll(listOf(1L, 2L)))
    }

    @Test
    fun `color outliers are left out`() {
        val warm = floatArrayOf(0.7f, 0.5f, 0.3f, 0.4f)
        val photos = (1L..6L).map { cand(it, 0.7f, color = warm) } +
            cand(99, 0.72f, color = floatArrayOf(0.1f, 0.2f, 0.9f, 0.9f))
        val main = PostBuilder.plan(photos).first { it.variant == 0 }
        assertFalse(99L in main.photoIds)
    }

    @Test
    fun `alternatives differ from the suggestion`() {
        val photos = (1L..8L).map { cand(it, score = 0.5f + it / 30f, hook = 0.3f + it / 20f) }
        val variants = PostBuilder.plan(photos).filter { it.slot == 0 }
        assertTrue(variants.size >= 2)
        val main = variants[0]
        for (alt in variants.drop(1)) {
            assertTrue(alt.photoIds.first() != main.photoIds.first() || alt.photoIds.toSet() != main.photoIds.toSet())
        }
    }

    @Test
    fun `weak photos only fill up when needed`() {
        val photos = (1L..6L).map { cand(it, 0.8f) } + (7L..9L).map { cand(it, 0.2f) }
        val main = PostBuilder.plan(photos).first { it.variant == 0 }
        assertTrue(main.photoIds.none { it >= 7 })
        // Nur schwache Fotos: trotzdem ein Vorschlag.
        assertTrue(PostBuilder.plan((1L..3L).map { cand(it, 0.2f) }).isNotEmpty())
    }

    @Test
    fun `new suggestions differ`() {
        val photos = (1L..12L).map { cand(it, score = 0.6f + (it % 4) / 20f) }
        val a = PostBuilder.plan(photos, seed = 0).filter { it.variant == 0 }.map { it.photoIds }
        val b = PostBuilder.plan(photos, seed = 1).filter { it.variant == 0 }.map { it.photoIds }
        assertNotEquals(a, b)
    }

    @Test
    fun `rules limit photos per post and alternatives`() {
        val photos = (1L..30L).map { cand(it, score = 0.5f + it / 100f) }
        val rules = PostRulesConfig(minPhotos = 2, maxPhotos = 4, maxPosts = 2, alternatives = 0)
        val plan = PostBuilder.plan(photos, rules = rules)
        assertEquals(2, plan.size)
        assertTrue(plan.all { it.variant == 0 && it.photoIds.size in 2..4 })
    }

    @Test
    fun `without hook first the best photo leads`() {
        val photos = listOf(cand(1, score = 0.9f, hook = 0.2f), cand(2, score = 0.5f, hook = 0.95f), cand(3, score = 0.6f))
        val ordered = PostBuilder.order(photos, PostRulesConfig(hookFirst = false)).map { it.photoId }
        assertEquals(1L, ordered[0])
    }
}

