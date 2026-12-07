package app.postbuddy.analysis

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import app.postbuddy.data.folder.ImageKind
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.roundToInt

/** Ein für die Analyse verkleinert geladenes Bild. */
class LoadedImage(
    /** ARGB_8888, längste Kante ≤ maxSide, korrekt gedreht. */
    val bitmap: Bitmap,
    val originalWidth: Int,
    val originalHeight: Int,
    /** Aufnahmezeit laut EXIF (epoch millis) oder null. */
    val capturedAt: Long?,
    /** true = bei RAW wurde die eingebettete JPEG-Vorschau verwendet. */
    val fromRawPreview: Boolean,
)


/**
 * Lädt Fotos nur lesend und direkt in kleiner Auflösung (spart Zeit und RAM).
 * Das Original wird nie verändert.
 */
class ImageLoader(private val resolver: ContentResolver) {

    fun load(uri: Uri, kind: ImageKind, maxSide: Int): LoadedImage {
        val exif = readExif(uri)
        val capturedAt = exif?.let(::captureTime)

        // 1. Versuch: ImageDecoder. Kann JPEG, HEIC und (über Skia) auch viele
        //    RAW-Formate – bei RAW nutzt er dann selbst die eingebettete Vorschau.
        val decoded = runCatching { decode(uri, maxSide) }
        decoded.getOrNull()?.let { (bmp, w, h) ->
            return LoadedImage(bmp, w, h, capturedAt, fromRawPreview = kind == ImageKind.RAW)
        }
        if (kind != ImageKind.RAW) throw decoded.exceptionOrNull()!!

        // 2. Versuch (nur RAW): EXIF-Vorschaubild, sofern groß genug.
        val thumb = exif?.thumbnailBitmap
            ?: throw UnsupportedImageException("RAW ohne eingebettete Vorschau")
        if (max(thumb.width, thumb.height) < MIN_RAW_PREVIEW_SIDE) {
            throw UnsupportedImageException("RAW-Vorschau zu klein (${thumb.width}×${thumb.height})")
        }
        val rotated = applyOrientation(thumb, exif)
        val w = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, rotated.width)
        val h = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, rotated.height)
        return LoadedImage(scaleDown(rotated.toArgb8888(), maxSide), w, h, capturedAt, fromRawPreview = true)
    }

    private fun decode(uri: Uri, maxSide: Int): Triple<Bitmap, Int, Int> {
        var w = 0
        var h = 0
        val source = ImageDecoder.createSource(resolver, uri)
        val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            w = info.size.width
            h = info.size.height
            val scale = maxSide.toFloat() / max(w, h)
            if (scale < 1f) {
                decoder.setTargetSize(max(1, (w * scale).roundToInt()), max(1, (h * scale).roundToInt()))
            }
            // Software-Bitmap, damit wir die Pixel lesen können. EXIF-Drehung
            // wendet ImageDecoder automatisch an.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return Triple(bmp.toArgb8888(), w, h)
    }

    private fun readExif(uri: Uri): ExifInterface? = runCatching {
        resolver.openFileDescriptor(uri, "r")?.use { ExifInterface(it.fileDescriptor) }
    }.getOrNull()

    /** EXIF DateTimeOriginal ("yyyy:MM:dd HH:mm:ss"), mit Zeitzone falls vorhanden. */
    private fun captureTime(exif: ExifInterface): Long? {
        val raw = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
            ?: return null
        val offset = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
        return runCatching {
            val fmt = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
            fmt.timeZone = if (offset != null) TimeZone.getTimeZone("GMT$offset") else TimeZone.getDefault()
            fmt.parse(raw.trim())?.time
        }.getOrNull()?.takeIf { it > 0 }
    }

    private fun applyOrientation(bmp: Bitmap, exif: ExifInterface): Bitmap {
        val degrees = exif.rotationDegrees
        val flipped = exif.isFlipped
        if (degrees == 0 && !flipped) return bmp
        val m = Matrix()
        if (flipped) m.postScale(-1f, 1f)
        m.postRotate(degrees.toFloat())
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    private fun scaleDown(bmp: Bitmap, maxSide: Int): Bitmap {
        val scale = maxSide.toFloat() / max(bmp.width, bmp.height)
        if (scale >= 1f) return bmp
        return Bitmap.createScaledBitmap(bmp, (bmp.width * scale).roundToInt(), (bmp.height * scale).roundToInt(), true)
    }

    private fun Bitmap.toArgb8888(): Bitmap =
        if (config == Bitmap.Config.ARGB_8888) this else copy(Bitmap.Config.ARGB_8888, false)

    private companion object {
        /** Kleinere RAW-Vorschauen (oft 160×120) sind für eine Bewertung wertlos. */
        const val MIN_RAW_PREVIEW_SIDE = 640
    }
}
