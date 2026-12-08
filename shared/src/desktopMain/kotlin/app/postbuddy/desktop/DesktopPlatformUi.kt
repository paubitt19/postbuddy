package app.postbuddy.desktop

import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.db.PostPhotoWithPhoto
import app.postbuddy.data.folder.ImageKind
import app.postbuddy.data.settings.systemLanguage
import app.postbuddy.posts.PostRules
import app.postbuddy.posts.SmartCrop
import app.postbuddy.posts.TikTokFrame
import app.postbuddy.ui.platform.PlatformUi
import app.postbuddy.ui.platform.PostSharing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.awt.Color
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.image.BufferedImage
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.prefs.Preferences
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** Mac-Teile der gemeinsamen Oberfläche. Dateien und Ordner sind Pfade. */
class DesktopPlatformUi(
    private val folders: DesktopEventFolders,
    private val previews: PreviewStore,
    override val appVersion: String,
) : PlatformUi {
    private val _messages = MutableStateFlow<String?>(null)

    /** Kurzmeldungen; das Fenster zeigt sie als Snackbar an. */
    val messages: StateFlow<String?> = _messages

    fun messageShown() {
        _messages.value = null
    }

    override fun toast(message: String) {
        _messages.value = message
    }

    override fun hasFolderAccess(folder: String): Boolean = folders.hasAccess(folder)

    /** HEIC und RAW kann die Galerie (Skia) nicht lesen → JPEG-Vorschau aus der Analyse. */
    override fun imageModel(photo: PhotoEntity): Any {
        if (photo.kind == ImageKind.HEIC || photo.kind == ImageKind.RAW) {
            // Vorschau gibt es erst nach der Analyse; bis dahin erzeugt sie PreviewFetcher beim Anzeigen.
            return previews.file(photo.id).takeIf { it.isFile } ?: PendingPreview(photo)
        }
        return File(photo.documentUri)
    }

    override fun formatFileSize(bytes: Long): String {
        val units = listOf("B", "KB", "MB", "GB")
        var v = bytes.toDouble()
        var i = 0
        while (v >= 1000 && i < units.lastIndex) {
            v /= 1000
            i++
        }
        return if (i == 0) "$bytes B" else String.format(Locale.getDefault(), "%.1f %s", v, units[i])
    }

    override fun formatRelativeTime(time: Long): String {
        val de = language() == "de"
        val minutes = abs(System.currentTimeMillis() - time) / 60_000
        return when {
            minutes < 1 -> if (de) "gerade eben" else "just now"
            minutes < 60 -> if (de) "vor $minutes Min." else "$minutes min ago"
            minutes < 60 * 24 -> (minutes / 60).let { if (de) "vor $it Std." else "$it h ago" }
            minutes < 60 * 24 * 7 -> (minutes / (60 * 24)).let { if (de) "vor $it Tag${if (it == 1L) "" else "en"}" else "$it day${if (it == 1L) "" else "s"} ago" }
            else -> DateFormat.getDateInstance(DateFormat.MEDIUM, locale()).format(Date(time))
        }
    }

    override fun formatDateTime(time: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale()).format(Date(time))

    override suspend fun readText(handle: String): String = withContext(Dispatchers.IO) { File(handle).readText() }

    override suspend fun writeText(handle: String, text: String) = withContext(Dispatchers.IO) { File(handle).writeText(text) }

    override val languageSwitchSupported: Boolean get() = true

    override fun currentLanguage(): String = prefs.get(KEY_LANGUAGE, "")

    /** Wirkt ab dem nächsten Start (Locale wird beim Start gesetzt, siehe [applyStoredLanguage]). */
    override fun setLanguage(tag: String) {
        prefs.put(KEY_LANGUAGE, tag)
        toast(if (language() == "de") "Sprache gilt ab dem nächsten Start" else "Language applies after restart")
    }

    override val sharing: PostSharing = DesktopPostSharing(previews)

    private fun language(): String = currentLanguage().ifEmpty { systemLanguage() }

    private fun locale(): Locale = Locale.forLanguageTag(language())

    companion object {
        private val prefs: Preferences = Preferences.userRoot().node("app/postbuddy")
        private const val KEY_LANGUAGE = "language"

        /** Beim Start aufrufen, bevor die Oberfläche Texte lädt. */
        fun applyStoredLanguage() {
            val tag = prefs.get(KEY_LANGUAGE, "")
            if (tag.isNotEmpty()) Locale.setDefault(Locale.forLanguageTag(tag))
        }
    }
}

/**
 * Teilen auf dem Mac: Instagram und TikTok haben keine Mac-App. Die fertigen Bilder
 * landen in Bilder/PostBuddy/…, der Ordner öffnet sich im Finder; Texte in die Zwischenablage.
 */
private class DesktopPostSharing(private val previews: PreviewStore) : PostSharing {
    private val root = File(System.getProperty("user.home"), "Pictures/PostBuddy")
    private val decoder = DesktopPhotoDecoder(previews)

    override suspend fun export(postId: Long, photos: List<PostPhotoWithPhoto>): List<String> = withContext(Dispatchers.IO) {
        val dir = File(root, "Post $postId").apply { deleteRecursively(); mkdirs() }
        photos.sortedBy { it.position }.map { item ->
            val crop = SmartCrop.Rect(item.cropLeft, item.cropTop, item.cropRight, item.cropBottom)
            val img = render(item, crop, PostRules.EXPORT_WIDTH, PostRules.EXPORT_HEIGHT)
            File(dir, "postbuddy_${postId}_${item.position + 1}.jpg").apply { writeBytes(DesktopPhotoDecoder.encodeJpeg(img, 95)) }.path
        }
    }

    override suspend fun exportTikTok(postId: Long, photos: List<PostPhotoWithPhoto>, frames: List<SmartCrop.Rect>): List<String> =
        withContext(Dispatchers.IO) {
            val dir = File(root, "TikTok $postId").apply { deleteRecursively(); mkdirs() }
            photos.sortedBy { it.position }.mapIndexed { i, item ->
                val frame = frames.getOrElse(i) { FULL }
                val img = if (TikTokFrame.needsBackdrop(frame)) {
                    renderOnBackdrop(item, frame)
                } else {
                    render(item, frame, TikTokFrame.EXPORT_WIDTH, TikTokFrame.EXPORT_HEIGHT)
                }
                File(dir, "postbuddy_tiktok_${postId}_${item.position + 1}.jpg").apply { writeBytes(DesktopPhotoDecoder.encodeJpeg(img, 95)) }.path
            }
        }

    override fun copyText(text: String, label: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }

    override val instagramInstalled: Boolean get() = false
    override val tiktokInstalled: Boolean get() = false

    override fun share(files: List<String>, caption: String): Boolean = reveal(files)

    override fun shareTikTok(files: List<String>): Boolean = reveal(files)

    private fun reveal(files: List<String>): Boolean {
        val dir = files.firstOrNull()?.let { File(it).parentFile } ?: return false
        return runCatching { ProcessBuilder("/usr/bin/open", dir.absolutePath).start() }.isSuccess
    }

    /** Ausschnitt [crop] (0..1) des Fotos in [outW]×[outH]. */
    private fun render(item: PostPhotoWithPhoto, crop: SmartCrop.Rect, outW: Int, outH: Int, maxSide: Int = MAX_FULL_SIDE): BufferedImage {
        val full = decoder.load(item.photo, maxSide).native as BufferedImage
        val x = (crop.left * full.width).roundToInt().coerceIn(0, full.width - 1)
        val y = (crop.top * full.height).roundToInt().coerceIn(0, full.height - 1)
        val w = ((crop.right - crop.left) * full.width).roundToInt().coerceIn(1, full.width - x)
        val h = ((crop.bottom - crop.top) * full.height).roundToInt().coerceIn(1, full.height - y)
        val cropped = full.getSubimage(x, y, w, h)
        return if (outW <= 0 || outH <= 0) cropped else DesktopPhotoDecoder.scale(cropped, outW, outH)
    }

    /** Quer- und fast quadratische Fotos: ganzes Foto vor abgedunkeltem, unscharfem Hintergrund (wie Android). */
    private fun renderOnBackdrop(item: PostPhotoWithPhoto, frame: SmartCrop.Rect): BufferedImage {
        val outW = TikTokFrame.EXPORT_WIDTH
        val outH = TikTokFrame.EXPORT_HEIGHT
        val fw = (frame.right - frame.left).coerceAtLeast(1e-4f)
        val fh = (frame.bottom - frame.top).coerceAtLeast(1e-4f)
        val vis = TikTokFrame.visible(frame)
        val dl = ((vis.left - frame.left) / fw * outW).roundToInt()
        val dt = ((vis.top - frame.top) / fh * outH).roundToInt()
        val dr = ((vis.right - frame.left) / fw * outW).roundToInt()
        val db = ((vis.bottom - frame.top) / fh * outH).roundToInt()

        val out = BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        val full = render(item, FULL, 0, 0, BACKDROP_SOURCE_SIDE)
        val bgW = BLUR_WIDTH
        val bgH = (BLUR_WIDTH / TikTokFrame.ASPECT).roundToInt()
        val coverScale = max(bgW.toFloat() / full.width, bgH.toFloat() / full.height)
        val srcW = (bgW / coverScale).roundToInt().coerceIn(1, full.width)
        val srcH = (bgH / coverScale).roundToInt().coerceIn(1, full.height)
        val small = DesktopPhotoDecoder.scale(full.getSubimage((full.width - srcW) / 2, (full.height - srcH) / 2, srcW, srcH), bgW, bgH)
        val px = small.getRGB(0, 0, bgW, bgH, null, 0, bgW)
        small.setRGB(0, 0, bgW, bgH, TikTokFrame.blur(px, bgW, bgH, BLUR_RADIUS), 0, bgW)
        g.drawImage(small, 0, 0, outW, outH, null)
        g.color = Color(0, 0, 0, BACKDROP_DIM)
        g.fillRect(0, 0, outW, outH)
        if (dr > dl && db > dt && vis.right > vis.left && vis.bottom > vis.top) {
            g.drawImage(render(item, vis, dr - dl, db - dt), dl, dt, null)
        }
        g.dispose()
        return out
    }

    private companion object {
        val FULL = SmartCrop.Rect(0f, 0f, 1f, 1f)
        const val MAX_FULL_SIDE = 4096
        const val BACKDROP_SOURCE_SIDE = 640
        const val BLUR_WIDTH = 108
        const val BLUR_RADIUS = 6
        const val BACKDROP_DIM = 70
    }
}
