package app.postbuddy.learning

import app.postbuddy.ai.CaptionLanguage
import app.postbuddy.posts.PostPhotoInfo
import app.postbuddy.posts.PostPrompt
import app.postbuddy.posts.TikTokPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptionStyleTest {

    private fun row(id: Long, chosen: Int, posted: Boolean = true, custom: String? = null) = StyleRow(
        postId = id,
        captionShort = "kurz $id",
        captionStory = "erzählt $id",
        captionFunny = "witzig $id",
        captionCustom = custom,
        chosenCaption = chosen,
        tiktokTitle = "Titel $id",
        tiktokDescription = "Beschreibung $id",
        posted = posted,
    )

    @Test
    fun instagramUsesSharedVersionAndCustomText() {
        val style = CaptionStyle.instagram(listOf(row(1, 3, custom = "Meine eigene Caption"), row(2, 1), row(3, 0), row(4, 2)))
        assertEquals(listOf("Meine eigene Caption", "erzählt 2", "kurz 3"), style.examples)
    }

    @Test
    fun preferredKindNeedsClearMajority() {
        assertNull(CaptionStyle.preferredKind(listOf(row(1, 1), row(2, 1))))
        assertEquals(1, CaptionStyle.preferredKind(listOf(row(1, 1), row(2, 1), row(3, 0))))
        assertNull(CaptionStyle.preferredKind(listOf(row(1, 1), row(2, 0), row(3, 2), row(4, 1), row(5, 0))))
        // Nur Bearbeitete (nicht gepostet) zählen nicht.
        assertNull(CaptionStyle.preferredKind(listOf(row(1, 1, posted = false), row(2, 1, posted = false), row(3, 1, posted = false))))
    }

    @Test
    fun promptsContainExamplesOnlyWhenLearned() {
        val photos = listOf(PostPhotoInfo("beach", emptyList(), ""))
        assertFalse(PostPrompt.user("X", photos, CaptionLanguage.DE).contains("posted or wrote before"))
        val ig = PostPrompt.user("X", photos, CaptionLanguage.DE, style = CaptionStyle(listOf("Sonne satt"), 1))
        assertTrue(ig.contains("- Sonne satt"))
        assertTrue(ig.contains("usually pick caption_story"))
        val tt = TikTokPrompt.user("X", photos, CaptionLanguage.DE, style = CaptionStyle.tiktok(listOf(row(1, 0))))
        assertTrue(tt.contains("Title: Titel 1\nDescription: Beschreibung 1"))
    }

    @Test
    fun longExamplesAreShortened() {
        val long = "a".repeat(1000)
        val style = CaptionStyle.instagram(listOf(row(1, 3, custom = long)))
        assertEquals(CaptionStyle.MAX_EXAMPLE_CHARS, style.examples.single().length)
    }
}
