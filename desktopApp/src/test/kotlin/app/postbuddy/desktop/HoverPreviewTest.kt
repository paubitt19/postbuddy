package app.postbuddy.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.dp
import app.postbuddy.data.db.AnalysisState
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.folder.ImageKind
import app.postbuddy.ui.common.HoverPreview
import app.postbuddy.ui.common.LocalAppServices
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

/** Maus über einem Vorschaubild → nach kurzer Zeit erscheint die große Vorschau daneben. */
class HoverPreviewTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun hoverShowsLargePreview() {
        val img = BufferedImage(400, 500, BufferedImage.TYPE_INT_RGB).apply {
            createGraphics().apply { color = java.awt.Color(220, 40, 40); fillRect(0, 0, 400, 500); dispose() }
        }
        val file = tmp.newFile("red.jpg").also { ImageIO.write(img, "jpg", it) }
        val photo = PhotoEntity(
            id = 1, documentUri = file.absolutePath, displayName = "red.jpg", mimeType = "image/jpeg",
            kind = ImageKind.JPEG, sizeBytes = file.length(), lastModified = 0, discoveredAt = 0,
            analysisState = AnalysisState.DONE,
        )
        val services = DesktopServices(dataDir = tmp.newFolder("data"), appVersion = "test")
        fun <T> onMain(block: () -> T): T {
            var r: T? = null
            SwingUtilities.invokeAndWait { r = block() }
            @Suppress("UNCHECKED_CAST") return r as T
        }
        val scene = onMain { ImageComposeScene(width = 1200, height = 900) }
        onMain {
            scene.setContent {
                CompositionLocalProvider(LocalAppServices provides services) {
                    Box(Modifier.fillMaxSize().background(Color.White)) {
                        HoverPreview(photo, Modifier.offset(40.dp, 40.dp).size(110.dp).background(Color.Gray)) {}
                    }
                }
            }
        }
        var t = 0L
        fun frames(n: Int) = repeat(n) { onMain { scene.render(t) }; Thread.sleep(100); t += 100_000_000 }
        frames(2)
        onMain { scene.sendPointerEvent(PointerEventType.Enter, Offset(90f, 90f), type = PointerType.Mouse) }
        onMain { scene.sendPointerEvent(PointerEventType.Move, Offset(95f, 95f), type = PointerType.Mouse) }
        frames(15)
        val image = onMain { scene.render(t) }
        val png = image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        File(System.getProperty("user.dir"), "build/smoke/hover.png").apply { parentFile.mkdirs() }.writeBytes(png)
        val bmp = org.jetbrains.skia.Bitmap.makeFromImage(image)
        // Rechts neben dem Vorschaubild (bei x ≈ 400, y ≈ 300) muss das rote Foto zu sehen sein.
        val c = bmp.getColor(400, 300)
        val r = (c shr 16) and 0xff; val g = (c shr 8) and 0xff
        onMain { scene.close() }
        assertTrue("keine Vorschau: Farbe ${Integer.toHexString(c)}", r > 180 && g < 100)
    }
}
