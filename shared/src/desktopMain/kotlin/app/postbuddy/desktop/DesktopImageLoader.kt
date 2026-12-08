package app.postbuddy.desktop

import app.postbuddy.analysis.PhotoAnalyzer
import app.postbuddy.data.db.PhotoEntity
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toOkioPath

/** HEIC- oder RAW-Foto, für das noch keine JPEG-Vorschau existiert (vor der Analyse). */
data class PendingPreview(val photo: PhotoEntity)

/**
 * Erzeugt die Vorschau beim ersten Anzeigen über macOS (`sips`), damit HEIC- und RAW-Fotos schon
 * vor der Analyse in der Galerie erscheinen. Danach liegt sie im Vorschau-Ordner.
 */
class PreviewFetcher(
    private val data: PendingPreview,
    private val previews: PreviewStore,
    private val decoder: DesktopPhotoDecoder,
) : Fetcher {
    override suspend fun fetch(): FetchResult = withContext(Dispatchers.IO) {
        val file = previews.file(data.photo.id)
        if (!file.isFile) {
            // Höchstens zwei sips-Aufrufe gleichzeitig, damit eine volle Galerie den Mac nicht ausbremst.
            limit.withPermit {
                if (!file.isFile) {
                    val image = decoder.load(data.photo, PhotoAnalyzer.ANALYSIS_SIDE)
                    decoder.release(image)
                }
            }
        }
        check(file.isFile) { "Keine Vorschau für ${data.photo.displayName}" }
        SourceFetchResult(
            source = ImageSource(file.toOkioPath(), FileSystem.SYSTEM),
            mimeType = "image/jpeg",
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val previews: PreviewStore) : Fetcher.Factory<PendingPreview> {
        private val decoder = DesktopPhotoDecoder(previews)
        override fun create(data: PendingPreview, options: Options, imageLoader: ImageLoader): Fetcher =
            PreviewFetcher(data, previews, decoder)
    }

    object Key : Keyer<PendingPreview> {
        override fun key(data: PendingPreview, options: Options) = "preview:${data.photo.id}:${data.photo.lastModified}"
    }

    private companion object {
        val limit = Semaphore(2)
    }
}

/** Coil für den Mac: kann zusätzlich HEIC/RAW-Vorschauen erzeugen. */
fun desktopImageLoader(context: PlatformContext, previews: PreviewStore): ImageLoader =
    ImageLoader.Builder(context)
        .components {
            add(PreviewFetcher.Key)
            add(PreviewFetcher.Factory(previews))
        }
        .build()
