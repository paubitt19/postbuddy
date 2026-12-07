package app.postbuddy.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPromptTest {

    private val complete = """
        {"aesthetic": 8, "composition": 7, "light": 9, "moment": 6, "hook": 8,
         "flaws_intentional": false, "subject": "Frau vor Seeufer bei Sonnenuntergang",
         "tags": ["See", "sonnenuntergang", "porträt"], "caption": "Goldene Stunde am See ✨",
         "hashtags": ["#goldenhour", "seeliebe", "Sonnenuntergang", "goldenhour"],
         "reason": "Warmes Licht und klare Bildaufteilung."}
    """.trimIndent()

    @Test
    fun `vollstaendige Antwort wird gelesen`() {
        val o = AiPrompt.parse(complete)
        assertEquals(8f, o.aesthetic)
        assertEquals(6f, o.moment)
        assertFalse(o.flawsIntentional)
        assertEquals(listOf("see", "sonnenuntergang", "porträt"), o.tags)
        assertEquals("Goldene Stunde am See ✨", o.caption)
        // # entfernt, Dubletten (ohne Groß/klein) entfernt
        assertEquals(listOf("goldenhour", "seeliebe", "Sonnenuntergang"), o.hashtags)
    }

    @Test
    fun `Text und Codeblock um das JSON werden ignoriert`() {
        val o = AiPrompt.parse("Here is my rating:\n```json\n$complete\n```")
        assertEquals(9f, o.light)
    }

    @Test
    fun `Noten werden begrenzt und als Text akzeptiert`() {
        val o = AiPrompt.parse(
            """{"aesthetic": "7/10", "composition": 12, "light": 0, "moment": "6,5", "hook": 3,
               "flaws_intentional": "true", "subject": "x", "tags": "a, b", "caption": "", "hashtags": "x y", "reason": ""}""",
        )
        assertEquals(7f, o.aesthetic)
        assertEquals(10f, o.composition)
        assertEquals(1f, o.light)
        assertEquals(6.5f, o.moment)
        assertTrue(o.flawsIntentional)
        assertEquals(listOf("a", "b"), o.tags)
        assertEquals(listOf("x", "y"), o.hashtags)
    }

    @Test
    fun `fehlende einzelne Noten bekommen den Durchschnitt`() {
        val o = AiPrompt.parse("""{"aesthetic": 8, "composition": 6, "light": 7}""")
        assertEquals(7f, o.moment)
        assertEquals(7f, o.hook)
        assertEquals("", o.caption)
    }

    @Test(expected = AiParseException::class)
    fun `Antwort ohne JSON ist ein Fehler`() {
        AiPrompt.parse("I cannot rate this image.")
    }

    @Test(expected = AiParseException::class)
    fun `Antwort ohne Noten ist ein Fehler`() {
        AiPrompt.parse("""{"caption": "hallo"}""")
    }

    @Test
    fun `Prompt nennt die Sprache`() {
        assertTrue(AiPrompt.user(CaptionLanguage.DE).contains("in German"))
        assertTrue(AiPrompt.user(CaptionLanguage.EN).contains("in English"))
    }
}
