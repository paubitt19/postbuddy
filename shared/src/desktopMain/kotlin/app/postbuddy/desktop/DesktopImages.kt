package app.postbuddy.desktop

import app.postbuddy.analysis.UnsupportedImageException
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.folder.ImageKind
import app.postbuddy.platform.DecodedImage
import app.postbuddy.platform.PhotoDecoder
import app.postbuddy.platform.RawPreviewSink
import com.drew.imaging.ImageMetadataReader
import com.drew.metadata.exif.ExifIFD0Directory
import com.drew.metadata.exif.ExifSubIFDDirectory
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.AffineTransformOp
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.max
import kotlin.math.roundToInt

/** Die Mac-Form eines [DecodedImage]. */
val DecodedImage.image: BufferedImage get() = native as BufferedImage

/**
 * Fotos auf dem Mac laden. JPEG und PNG liest Java selbst; HEIC, RAW und alles
 * andere wandelt macOS' eingebautes `sips` (Apple ImageIO) vorher in JPEG um.
 * Drehung und Aufnahmezeit kommen aus den EXIF-Daten des Originals.
 */
class DesktopPhotoDecoder(private val previews: PreviewStore) : PhotoDecoder {

    override fun load(photo: PhotoEntity, maxSide: Int): DecodedImage {
        val file = File(photo.documentUri)
        if (!file.isFile) throw SecurityException("Datei nicht erreichbar: ${file.path}")
        val meta = runCatching { ImageMetadataReader.readMetadata(file) }.getOrNull()
        val orientation = meta?.getFirstDirectoryOfType(ExifIFD0Directory::class.java)
            ?.takeIf { it.containsTag(ExifIFD0Directory.TAG_ORIENTATION) }
            ?.getInt(ExifIFD0Directory.TAG_ORIENTATION) ?: 1
        val capturedAt = meta?.getFirstDirectoryOfType(ExifSubIFDDirectory::class.java)
            ?.getDateOriginal(TimeZone.getDefault())?.time

        val javaReadable = photo.kind == ImageKind.JPEG || file.extension.lowercase() in setOf("jpg", "jpeg", "png")
        val raw = if (javaReadable) ImageIO.read(file) else viaSips(file, max(maxSide, PreviewStore.SIDE))
        raw ?: throw UnsupportedImageException("Format nicht lesbar: ${file.name}")
        val originalW = if (javaReadable) raw.width else meta.dimension(true) ?: raw.width
        val originalH = if (javaReadable) raw.height else meta.dimension(false) ?: raw.height

        val upright = applyOrientation(toRgb(raw), orientation)
        val scaled = downscale(upright, maxSide)
        if (photo.kind == ImageKind.HEIC || photo.kind == ImageKind.RAW) {
            // Skia (Galerie) kann HEIC und RAW nicht anzeigen → JPEG-Vorschau ablegen (einmal, groß genug
            // für Post-Ansicht und Hover-Vorschau).
            if (!previews.file(photo.id).isFile) runCatching { previews.save(photo.id, upright) }
        }
        val swap = orientation in 5..8
        return DecodedImage(
            width = scaled.width,
            height = scaled.height,
            originalWidth = if (swap) originalH else originalW,
            originalHeight = if (swap) originalW else originalH,
            capturedAt = capturedAt,
            fromRawPreview = photo.kind == ImageKind.RAW,
            native = scaled,
        )
    }

    override fun pixels(image: DecodedImage): IntArray {
        val img = image.image
        return img.getRGB(0, 0, img.width, img.height, null, 0, img.width)
    }

    override fun jpeg(image: DecodedImage, quality: Int): ByteArray = encodeJpeg(image.image, quality)

    override fun release(image: DecodedImage) = image.image.flush()

    private fun viaSips(file: File, maxSide: Int): BufferedImage? {
        val out = File.createTempFile("pb-", ".jpg")
        try {
            val process = ProcessBuilder(
                "/usr/bin/sips", "-s", "format", "jpeg", "-s", "formatOptions", "90",
                "-Z", maxSide.toString(), file.absolutePath, "--out", out.absolutePath,
            ).redirectErrorStream(true).start()
            process.inputStream.readAllBytes()
            if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0 || out.length() == 0L) return null
            return ImageIO.read(out)
        } finally {
            out.delete()
        }
    }

    private fun com.drew.metadata.Metadata?.dimension(width: Boolean): Int? {
        val dir = this?.getFirstDirectoryOfType(ExifSubIFDDirectory::class.java) ?: return null
        val tag = if (width) ExifSubIFDDirectory.TAG_EXIF_IMAGE_WIDTH else ExifSubIFDDirectory.TAG_EXIF_IMAGE_HEIGHT
        return if (dir.containsTag(tag)) dir.getInt(tag) else null
    }

    companion object {
        fun toRgb(src: BufferedImage): BufferedImage {
            if (src.type == BufferedImage.TYPE_INT_RGB) return src
            val out = BufferedImage(src.width, src.height, BufferedImage.TYPE_INT_RGB)
            out.createGraphics().apply { drawImage(src, 0, 0, null); dispose() }
            return out
        }

        /** EXIF-Orientierung 1–8 anwenden. */
        fun applyOrientation(src: BufferedImage, orientation: Int): BufferedImage {
            if (orientation <= 1 || orientation > 8) return src
            val w = src.width.toDouble()
            val h = src.height.toDouble()
            val t = AffineTransform()
            when (orientation) {
                2 -> { t.scale(-1.0, 1.0); t.translate(-w, 0.0) }
                3 -> { t.translate(w, h); t.rotate(Math.PI) }
                4 -> { t.scale(1.0, -1.0); t.translate(0.0, -h) }
                5 -> { t.rotate(-Math.PI / 2); t.scale(-1.0, 1.0) }
                6 -> { t.translate(h, 0.0); t.rotate(Math.PI / 2) }
                7 -> { t.scale(-1.0, 1.0); t.translate(-h, 0.0); t.translate(0.0, w); t.rotate(3 * Math.PI / 2) }
                8 -> { t.translate(0.0, w); t.rotate(3 * Math.PI / 2) }
            }
            val swap = orientation in 5..8
            val out = BufferedImage(if (swap) src.height else src.width, if (swap) src.width else src.height, BufferedImage.TYPE_INT_RGB)
            out.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                drawImage(src, AffineTransformOp(t, AffineTransformOp.TYPE_BILINEAR), 0, 0)
                dispose()
            }
            return out
        }

        /** Auf höchstens [maxSide] verkleinern, in Halbierungsschritten (wie Androids inSampleSize + Skalierung). */
        fun downscale(src: BufferedImage, maxSide: Int): BufferedImage {
            var img = src
            val target = maxSide.toDouble() / max(src.width, src.height)
            if (target >= 1.0) return src
            val tw = (src.width * target).roundToInt().coerceAtLeast(1)
            val th = (src.height * target).roundToInt().coerceAtLeast(1)
            while (img.width / 2 >= tw && img.height / 2 >= th) img = scale(img, img.width / 2, img.height / 2)
            return if (img.width == tw && img.height == th) img else scale(img, tw, th)
        }

        fun scale(src: BufferedImage, w: Int, h: Int): BufferedImage {
            val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
            out.createGraphics().apply {
                setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
                drawImage(src, 0, 0, w, h, null)
                dispose()
            }
            return out
        }

        fun encodeJpeg(img: BufferedImage, quality: Int): ByteArray {
            val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
            val out = ByteArrayOutputStream()
            ImageIO.createImageOutputStream(out).use { ios ->
                writer.output = ios
                val param = writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = quality / 100f
                }
                writer.write(null, IIOImage(toRgb(img), null, null), param)
            }
            writer.dispose()
            return out.toByteArray()
        }
    }
}

/** JPEG-Vorschauen für HEIC und RAW (Galerie, Posts); liegen im App-Datenordner. */
class PreviewStore(dataDir: File) : RawPreviewSink {
    private val dir = File(dataDir, "previews").apply { mkdirs() }

    fun file(photoId: Long) = File(dir, "$photoId.jpg")

    override fun save(photoId: Long, image: DecodedImage) = save(photoId, image.image)

    fun save(photoId: Long, img: BufferedImage) {
        val small = DesktopPhotoDecoder.downscale(img, SIDE)
        val target = file(photoId)
        val tmp = File(dir, "$photoId.tmp")
        tmp.writeBytes(DesktopPhotoDecoder.encodeJpeg(small, 85))
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    companion object {
        /** Lange Seite: scharf genug für die große Post-Ansicht und die Hover-Vorschau. */
        const val SIDE = 1600
    }
}
