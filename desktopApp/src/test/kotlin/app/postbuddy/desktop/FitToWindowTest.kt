package app.postbuddy.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import app.postbuddy.ui.common.fitToWindowHeight
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.swing.SwingUtilities

/** Im großen Fenster (Vollbild) muss ein 4:5-Post-Bild ganz auf den Bildschirm passen. */
class FitToWindowTest {
    @Test
    fun postPhotoFitsWideWindow() {
        var size = IntSize.Zero
        SwingUtilities.invokeAndWait {
            val scene = ImageComposeScene(width = 2400, height = 1500)
            scene.setContent {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Box(Modifier.fitToWindowHeight(0.8f).fillMaxWidth().aspectRatio(0.8f).onGloballyPositioned { size = it.size })
                }
            }
            scene.render()
            scene.close()
        }
        println("Bildgröße im Fenster 2400x1500: $size")
        assertTrue("zu hoch: $size", size.height in 1..(1500 * 0.7f + 2).toInt())
    }
}
