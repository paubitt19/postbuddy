package app.postbuddy

import android.app.LocaleManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.text.format.DateUtils
import android.text.format.Formatter
import android.widget.Toast
import app.postbuddy.analysis.RawPreviewStore
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.db.PostPhotoWithPhoto
import app.postbuddy.data.folder.ImageKind
import app.postbuddy.data.folder.PhotoFolderRepository
import app.postbuddy.posts.PostExporter
import app.postbuddy.posts.SmartCrop
import app.postbuddy.ui.platform.PlatformUi
import app.postbuddy.ui.platform.PostSharing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android-Teile der gemeinsamen Oberfläche (vorher direkt in den Screens). */
class AndroidPlatformUi(
    private val context: Context,
    private val folders: PhotoFolderRepository,
    exporter: PostExporter,
) : PlatformUi {
    private val rawPreviews = RawPreviewStore(context)

    override fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    override fun hasFolderAccess(folder: String): Boolean = folders.hasAccess(Uri.parse(folder))

    /** Bei RAW die bei der Analyse gespeicherte Vorschau (falls vorhanden), sonst das Original per Content-URI. */
    override fun imageModel(photo: PhotoEntity): Any =
        if (photo.kind == ImageKind.RAW) {
            rawPreviews.file(photo.id).takeIf { it.exists() } ?: photo.documentUri
        } else {
            photo.documentUri
        }

    override fun formatFileSize(bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

    override fun formatRelativeTime(time: Long): String =
        DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

    override fun formatDateTime(time: Long): String = DateUtils.formatDateTime(
        context, time,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
    )

    override suspend fun readText(handle: String): String = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(Uri.parse(handle))!!.use { it.readBytes().decodeToString() }
    }

    override suspend fun writeText(handle: String, text: String) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(Uri.parse(handle), "wt")!!.use { it.write(text.toByteArray()) }
    }

    override val languageSwitchSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    override fun currentLanguage(): String {
        if (!languageSwitchSupported) return ""
        val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
        return if (locales.isEmpty) "" else locales[0].language
    }

    override fun setLanguage(tag: String) {
        if (!languageSwitchSupported) return
        context.getSystemService(LocaleManager::class.java).applicationLocales =
            if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    }

    override val appVersion: String get() = BuildConfig.VERSION_NAME

    override val supportsChargingOnly: Boolean get() = true

    override val sharing: PostSharing = AndroidPostSharing(context, exporter)
}

/** Teilen per Intent an Instagram/TikTok (oder die System-Auswahl), Caption in die Zwischenablage. */
private class AndroidPostSharing(private val context: Context, private val exporter: PostExporter) : PostSharing {
    override suspend fun export(postId: Long, photos: List<PostPhotoWithPhoto>): List<String> =
        exporter.export(postId, photos).map { it.toString() }

    override suspend fun exportTikTok(postId: Long, photos: List<PostPhotoWithPhoto>, frames: List<SmartCrop.Rect>): List<String> =
        exporter.exportTikTok(postId, photos, frames).map { it.toString() }

    override fun copyText(text: String, label: String) = PostExporter.copyCaption(context, text, label)

    override val instagramInstalled: Boolean get() = PostExporter.isInstagramInstalled(context)

    override val tiktokInstalled: Boolean get() = PostExporter.tiktokPackage(context) != null

    override fun share(files: List<String>, caption: String): Boolean = start(
        PostExporter.shareIntent(context, files.map(Uri::parse), caption),
    )

    override fun shareTikTok(files: List<String>): Boolean = start(PostExporter.tiktokShareIntent(context, files.map(Uri::parse)))

    private fun start(intent: android.content.Intent): Boolean = try {
        // Aus dem App-Kontext gestartet (vorher aus der Activity): eigene Aufgabe nötig.
        context.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    }
}
