package app.postbuddy.desktop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.compose.ui.ImageComposeScene
import app.postbuddy.ui.PostBuddyRoot
import app.postbuddy.ui.common.LocalAppServices
import app.postbuddy.ui.theme.PostBuddyTheme
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.swing.SwingUtilities

/** Zeichnet die Startseite der Mac-App ohne Bildschirm (prüft, dass die gemeinsamen Screens laufen). */
class RenderSmokeTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun homeScreenRenders() {
        val services = DesktopServices(dataDir = tmp.newFolder("data"), appVersion = "test")
        // Wie in der echten App: Komposition und Zeichnen auf dem Swing-Hauptthread.
        fun <T> onMain(block: () -> T): T {
            var result: T? = null
            SwingUtilities.invokeAndWait { result = block() }
            @Suppress("UNCHECKED_CAST")
            return result as T
        }
        val scene = onMain { ImageComposeScene(width = 520, height = 920) }
        onMain {
            scene.setContent {
                val owner = remember {
                    object : ViewModelStoreOwner, LifecycleOwner {
                        override val viewModelStore = ViewModelStore()
                        override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
                    }
                }
                CompositionLocalProvider(
                    LocalAppServices provides services,
                    LocalViewModelStoreOwner provides owner,
                    LocalLifecycleOwner provides owner,
                ) {
                    PostBuddyTheme { PostBuddyRoot() }
                }
            }
        }
        // Daten (Datenbank, Texte) laden asynchron: mehrere Bilder mit echter Wartezeit.
        var t = 0L
        repeat(20) {
            onMain { scene.render(t) }
            Thread.sleep(200)
            t += 200_000_000
        }
        val png = onMain { scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes.also { scene.close() } }
        val out = File(System.getProperty("user.dir"), "build/smoke/home.png").apply { parentFile.mkdirs() }
        out.writeBytes(png)
        assertTrue(png.size > 5_000)
    }
}
