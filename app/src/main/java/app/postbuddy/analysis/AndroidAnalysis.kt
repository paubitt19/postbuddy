package app.postbuddy.analysis

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.platform.DecodedImage
import app.postbuddy.platform.PhotoDecoder
import app.postbuddy.platform.RawPreviewSink
import java.io.ByteArrayOutputStream
import java.io.File

/** Android-Bausteine für den gemeinsamen [PhotoAnalyzer]: ML Kit, MediaPipe, LiteRT, Bitmap. */
fun androidPhotoAnalyzer(context: Context): PhotoAnalyzer = PhotoAnalyzer(
    decoder = AndroidPhotoDecoder(context),
    faces = FaceAnalyzer(),
    embedder = EmbeddingExtractor(context),
    faceEmbedder = FaceEmbedder(context),
    rawPreviews = RawPreviewStore(context),
)

/** Fotos über den ContentResolver laden; [DecodedImage.native] ist eine Bitmap. */
class AndroidPhotoDecoder(context: Context) : PhotoDecoder {
    private val loader = ImageLoader(context.contentResolver)

    override fun load(photo: PhotoEntity, maxSide: Int): DecodedImage {
        val image = loader.load(Uri.parse(photo.documentUri), photo.kind, maxSide)
        return DecodedImage(
            width = image.bitmap.width,
            height = image.bitmap.height,
            originalWidth = image.originalWidth,
            originalHeight = image.originalHeight,
            capturedAt = image.capturedAt,
            fromRawPreview = image.fromRawPreview,
            native = image.bitmap,
        )
    }

    override fun pixels(image: DecodedImage): IntArray {
        val bmp = image.bitmap
        return IntArray(bmp.width * bmp.height).also { bmp.getPixels(it, 0, bmp.width, 0, 0, bmp.width, bmp.height) }
    }

    override fun jpeg(image: DecodedImage, quality: Int): ByteArray =
        ByteArrayOutputStream().also { image.bitmap.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()

    override fun release(image: DecodedImage) = image.bitmap.recycle()
}

/** Die Android-Form eines [DecodedImage]. */
val DecodedImage.bitmap: Bitmap get() = native as Bitmap

/**
 * Android kann RAW-Dateien nicht direkt anzeigen. Deshalb speichern wir die
 * bei der Analyse gewonnene Vorschau als kleines JPEG im App-Speicher – nur
 * für die Galerie, nie im Fotoordner.
 */
class RawPreviewStore(context: Context) : RawPreviewSink {
    private val dir = File(context.filesDir, "raw_previews").apply { mkdirs() }

    fun file(photoId: Long) = File(dir, "$photoId.jpg")

    override fun save(photoId: Long, image: DecodedImage) {
        val bmp = image.bitmap
        val scale = PREVIEW_SIDE.toFloat() / maxOf(bmp.width, bmp.height)
        val small = if (scale < 1f) {
            Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
        } else {
            bmp
        }
        file(photoId).outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        if (small !== bmp) small.recycle()
    }

    private companion object {
        const val PREVIEW_SIDE = 640
    }
}
