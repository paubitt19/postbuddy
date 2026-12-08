package app.postbuddy.desktop

import app.postbuddy.ai.AiBackend
import app.postbuddy.ai.VisionModel
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Emoji außerhalb der Basisebene (🍊, 🔥) im Prompt brachten LiteRT-LM zum Absturz; frühere
 * Captions fließen so in die Post-Prompts. VisionModel filtert sie jetzt. Nur mit PB_E2E_MODEL.
 */
class EmojiPromptTest {
    @Test
    fun emojiInPromptDoesNotCrash() {
        val model = System.getenv("PB_E2E_MODEL")?.let(::File)
        assumeTrue(model?.isFile == true)
        VisionModel.load(model!!, File("build/lmcache").apply { mkdirs() }, AiBackend.CPU).use { vm ->
            val (text, _) = vm.generateText(
                app.postbuddy.posts.PostPrompt.SYSTEM,
                "Photos: 1. Fresh citrus 🍊 – morning vibes 🔥 2. Soccer ⚽ match. Write the post texts.",
                app.postbuddy.posts.PostPrompt.SCHEMA,
            )
            assertTrue(text.isNotBlank())
        }
    }
}
