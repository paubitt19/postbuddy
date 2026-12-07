package app.postbuddy.posts

import app.postbuddy.ai.AiParseException
import app.postbuddy.ai.CaptionLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TikTokPromptTest {

    @Test
    fun parsesTitleDescriptionAndHashtags() {
        val t = TikTokPrompt.parse(
            """Klar: {"title":"Dieser Sonnenuntergang 🌅","description":"Abends am Strand von Lissabon. Wir sind einfach sitzen geblieben.","hashtags":["#lissabon","fyp","sunset","strand"]}""",
        )
        assertEquals("Dieser Sonnenuntergang 🌅", t.title)
        assertTrue(t.description.startsWith("Abends am Strand von Lissabon"))
        assertEquals(listOf("lissabon", "sunset", "strand"), t.hashtags)
    }

    @Test
    fun hashtagsInsideTextsAreRemovedAndTitleIsShortened() {
        val longTitle = "x".repeat(40) + " " + "y".repeat(40) + " " + "z".repeat(40) + " #urlaub"
        val t = TikTokPrompt.parse("""{"title":"$longTitle","description":"Ein Tag am Meer #meer #sommer","hashtags":[]}""")
        assertTrue(t.title.length <= TikTokFrame.TITLE_MAX_CHARS)
        assertFalse(t.title.contains("#"))
        assertEquals("Ein Tag am Meer", t.description)
    }

    @Test
    fun missingTitleFallsBackToFirstSentence() {
        val t = TikTokPrompt.parse("""{"description":"Erster Satz. Zweiter Satz.","hashtags":["a1"]}""")
        assertEquals("Erster Satz.", t.title)
    }

    @Test(expected = AiParseException::class)
    fun emptyAnswerFails() {
        TikTokPrompt.parse("""{"title":"","description":""}""")
    }

    @Test
    fun promptMentionsLimitsAndLanguage() {
        val p = TikTokPrompt.user("Lissabon", listOf(PostPhotoInfo("beach", listOf("sunset"), "")), CaptionLanguage.DE)
        assertTrue(p.contains("German"))
        assertTrue(p.contains("never more than 90"))
        assertTrue(p.contains("1. beach (sunset)"))
    }
}
