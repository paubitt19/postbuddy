package app.postbuddy.posts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PostRulesConfigTest {

    @Test
    fun `json round trip`() {
        val c = PostRulesConfig(minPhotos = 4, maxPhotos = 10, maxPosts = 2, alternatives = 1, minScore = 0.6f, hookFirst = false)
        assertEquals(c, PostRulesConfig.fromJson(c.toJson()))
    }

    @Test
    fun `missing fields get defaults, wrong values are clamped`() {
        val c = PostRulesConfig.fromJson("""{"max_photos": 50, "min_photos": 0, "max_hashtags": 30, "calm_ending": false}""")
        assertEquals(1, c.minPhotos)
        assertEquals(PostRules.INSTAGRAM_MAX_PHOTOS, c.maxPhotos)
        assertEquals(PostRules.INSTAGRAM_MAX_HASHTAGS, c.maxHashtags)
        assertEquals(PostRulesConfig().maxPosts, c.maxPosts)
        assertFalse(c.calmEnding)
    }

    @Test
    fun `max is never below min`() {
        val c = PostRulesConfig(minPhotos = 8, maxPhotos = 3, minHashtags = 5, maxHashtags = 2).sanitized()
        assertEquals(8, c.maxPhotos)
        assertEquals(5, c.maxHashtags)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `broken file is rejected`() {
        PostRulesConfig.fromJson("not json")
    }
}
