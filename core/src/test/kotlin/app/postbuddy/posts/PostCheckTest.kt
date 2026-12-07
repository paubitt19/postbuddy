package app.postbuddy.posts

import app.postbuddy.posts.PostCheck.Kind
import app.postbuddy.posts.PostCheck.Level
import org.junit.Assert.assertEquals
import org.junit.Test

class PostCheckTest {

    private fun emb(vararg v: Float): FloatArray {
        val n = kotlin.math.sqrt(v.sumOf { (it * it).toDouble() }).toFloat()
        return FloatArray(v.size) { v[it] / n }
    }

    private val full = SmartCrop.Rect(0f, 0f, 1f, 1f)
    private val grey = floatArrayOf(0.5f, 0.5f, 0.5f, 0.3f)

    private fun photo(
        hook: Float? = 6f,
        embedding: FloatArray = emb(1f, 0f, 0f, 0f),
        color: FloatArray = grey,
        crop: SmartCrop.Rect = full,
        faces: List<SmartCrop.Rect> = emptyList(),
        width: Int = 4000,
    ) = PostCheck.Photo(hook, embedding, color, crop, faces, width)

    private fun distinct() = listOf(
        photo(hook = 9f, embedding = emb(1f, 0f, 0f, 0f)),
        photo(hook = 7f, embedding = emb(0f, 1f, 0f, 0f)),
        photo(hook = 5f, embedding = emb(0f, 0f, 1f, 0f)),
        photo(hook = 4f, embedding = emb(0f, 0f, 0f, 1f)),
    )

    private fun List<PostCheck.Item>.of(kind: Kind) = first { it.kind == kind }

    @Test
    fun `a good post passes all checks`() {
        val items = PostCheck.check(distinct(), "Golden hour am See", listOf("a", "b", "c"), PostRulesConfig())
        assertEquals(emptyList<PostCheck.Item>(), items.filter { it.level != Level.OK })
    }

    @Test
    fun `stronger hook later is flagged`() {
        val photos = distinct().toMutableList()
        photos[0] = photos[0].copy(hook = 5f)
        photos[2] = photos[2].copy(hook = 9f)
        val item = PostCheck.check(photos, null, null, PostRulesConfig()).of(Kind.HOOK_FIRST)
        assertEquals(Level.WARN, item.level)
        assertEquals(listOf(2), item.positions)
    }

    @Test
    fun `near identical neighbours are flagged`() {
        val photos = distinct().toMutableList()
        photos[3] = photos[3].copy(embedding = photos[2].embedding.copyOf())
        val item = PostCheck.check(photos, null, null, PostRulesConfig()).of(Kind.SIMILAR_NEIGHBOURS)
        assertEquals(listOf(3), item.positions)
    }

    @Test
    fun `colour outlier is a hint`() {
        val photos = distinct().toMutableList()
        photos[1] = photos[1].copy(color = floatArrayOf(0.9f, 0.1f, 0.1f, 0.9f))
        val item = PostCheck.check(photos, null, null, PostRulesConfig()).of(Kind.COLORS)
        assertEquals(Level.HINT, item.level)
        assertEquals(listOf(1), item.positions)
    }

    @Test
    fun `face cut by the crop is a warning, face fully inside is fine`() {
        val crop = SmartCrop.Rect(0.2f, 0f, 0.8f, 1f)
        val cut = photo(crop = crop, faces = listOf(SmartCrop.Rect(0.7f, 0.2f, 0.9f, 0.4f)))
        val inside = photo(crop = crop, faces = listOf(SmartCrop.Rect(0.4f, 0.2f, 0.6f, 0.4f)))
        val rules = PostRulesConfig()
        assertEquals(Level.WARN, PostCheck.check(listOf(cut), null, null, rules).of(Kind.FACES_CUT).level)
        assertEquals(Level.OK, PostCheck.check(listOf(inside), null, null, rules).of(Kind.FACES_CUT).level)
    }

    @Test
    fun `face at the edge of the first image leaves the 3-4 grid`() {
        val crop = SmartCrop.Rect(0f, 0f, 1f, 1f)
        val edge = photo(crop = crop, faces = listOf(SmartCrop.Rect(0.0f, 0.2f, 0.1f, 0.3f)))
        assertEquals(Level.HINT, PostCheck.check(listOf(edge), null, null, PostRulesConfig()).of(Kind.GRID_SAFE).level)
    }

    @Test
    fun `small crop needs upscaling`() {
        val small = photo(crop = SmartCrop.Rect(0f, 0f, 0.2f, 0.25f), width = 3000) // 600 px breit
        assertEquals(Level.HINT, PostCheck.check(listOf(small), null, null, PostRulesConfig()).of(Kind.RESOLUTION).level)
    }

    @Test
    fun `caption rules`() {
        val long = "x".repeat(130)
        val items = PostCheck.check(distinct(), "$long\nTag a friend! Wer war dabei? Und du?", listOf("a"), PostRulesConfig())
        assertEquals(Level.HINT, items.of(Kind.CAPTION_FIRST_LINE).level)
        assertEquals(Level.WARN, items.of(Kind.ENGAGEMENT_BAIT).level)
        assertEquals(Level.HINT, items.of(Kind.QUESTIONS).level)
        assertEquals(Level.HINT, items.of(Kind.HASHTAGS).level)
    }

    @Test
    fun `too many photos for instagram`() {
        val many = List(21) { photo(embedding = emb(1f, it.toFloat(), 0f, 0f)) }
        assertEquals(Level.WARN, PostCheck.check(many, null, null, PostRulesConfig()).of(Kind.COUNT).level)
    }
}
