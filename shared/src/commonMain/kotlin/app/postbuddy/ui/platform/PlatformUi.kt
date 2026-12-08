package app.postbuddy.ui.platform

import androidx.compose.runtime.Composable
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.db.PostPhotoWithPhoto
import app.postbuddy.posts.SmartCrop

/** Plattform-Teile der Oberfläche. Dateien und Ordner werden als URI (Android) bzw. Pfad (Mac) übergeben. */
interface PlatformUi {
    fun toast(message: String)

    /** Haben wir (noch) Lesezugriff auf den Ereignis-Ordner? */
    fun hasFolderAccess(folder: String): Boolean

    /** Was Coil für dieses Foto laden soll (Android: Content-URI oder RAW-Vorschau, Mac: Datei). */
    fun imageModel(photo: PhotoEntity): Any

    fun formatFileSize(bytes: Long): String

    /** "vor 5 Minuten", "gestern" … */
    fun formatRelativeTime(time: Long): String

    /** Datum mit Uhrzeit und Jahr. */
    fun formatDateTime(time: Long): String

    suspend fun readText(handle: String): String

    suspend fun writeText(handle: String, text: String)

    /** App-Sprache unabhängig vom System wählbar? */
    val languageSwitchSupported: Boolean

    /** "" = Systemsprache. */
    fun currentLanguage(): String

    fun setLanguage(tag: String)

    val sharing: PostSharing

    /** Gibt es die Einstellung "nur beim Laden" (Android)? */
    val supportsChargingOnly: Boolean get() = false

    /** Versionsname der App (Einstellungen). */
    val appVersion: String
}

/** Exportieren und Teilen der fertigen Post-Bilder. */
interface PostSharing {
    suspend fun export(postId: Long, photos: List<PostPhotoWithPhoto>): List<String>

    suspend fun exportTikTok(postId: Long, photos: List<PostPhotoWithPhoto>, frames: List<SmartCrop.Rect>): List<String>

    fun copyText(text: String, label: String = "Caption")

    /** Ist die Instagram- bzw. TikTok-App da (direktes Teilen)? Mac: nein. */
    val instagramInstalled: Boolean
    val tiktokInstalled: Boolean

    /** Teilen an Instagram (oder allgemein); false = keine passende App. */
    fun share(files: List<String>, caption: String): Boolean

    /** Teilen an TikTok; false = keine passende App. */
    fun shareTikTok(files: List<String>): Boolean
}

/** Ordnerauswahl (Android: System-Dialog, Mac: Finder-Dialog). Rückgabe öffnet den Dialog. */
@Composable
expect fun rememberFolderPicker(onPicked: (String) -> Unit): () -> Unit

/** Datei öffnen. [persistAccess] = Leserecht über das Schließen der App hinaus behalten (Android). */
@Composable
expect fun rememberOpenDocument(
    mimeTypes: List<String>,
    persistAccess: Boolean = false,
    onPicked: (String) -> Unit,
): () -> Unit

/** Datei anlegen; die Rückgabe bekommt den vorgeschlagenen Dateinamen. */
@Composable
expect fun rememberCreateDocument(mimeType: String, onPicked: (String) -> Unit): (String) -> Unit

/** Vor einer langen Analyse um Benachrichtigungen bitten (nur Android 13+); [onDone] läuft danach immer. */
@Composable
expect fun rememberNotificationPermission(onDone: () -> Unit): () -> Unit

@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)

/** Mac: Esc/⌘[ geht im Navigationsverlauf zurück (auf Android macht das die Zurück-Geste). */
expect val keyboardBack: Boolean

/** Kurze Meldung aus einer Text-Ressource. */
fun PlatformUi.toast(message: StringResource) = toast(runBlocking { getString(message) })
