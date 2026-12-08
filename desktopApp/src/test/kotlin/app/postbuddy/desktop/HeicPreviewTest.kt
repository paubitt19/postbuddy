package app.postbuddy.desktop

import app.postbuddy.data.db.AnalysisState
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.folder.ImageKind
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.imageio.ImageIO

/** HEIC-Fotos erscheinen schon vor der Analyse in der Galerie (Vorschau über sips). Nur auf dem Mac. */
class HeicPreviewTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun heicGetsPreviewBeforeAnalysis() {
        val heic = System.getenv("PB_E2E_PHOTOS")?.let { File(it) }?.listFiles()
            ?.firstOrNull { it.extension.equals("heic", true) }
        assumeTrue("nur auf dem Mac mit HEIC-Testfoto", File("/usr/bin/sips").canExecute() && heic != null)
        val photo = PhotoEntity(
            id = 7, documentUri = heic!!.absolutePath, displayName = heic.name, mimeType = "image/heic",
            kind = ImageKind.HEIC, sizeBytes = heic.length(), lastModified = heic.lastModified(), discoveredAt = 0,
            analysisState = AnalysisState.PENDING,
        )
        val previews = PreviewStore(tmp.newFolder("data"))
        val loader = ImageLoader(PlatformContext.INSTANCE)
        val result = runBlocking {
            PreviewFetcher.Factory(previews).create(PendingPreview(photo), Options(PlatformContext.INSTANCE), loader).fetch()
        }
        assertTrue(result is SourceFetchResult)
        val img = ImageIO.read(previews.file(photo.id))
        println("HEIC-Vorschau: ${img.width}x${img.height}")
        assertTrue(maxOf(img.width, img.height) in 100..PreviewStore.SIDE)
    }
}
