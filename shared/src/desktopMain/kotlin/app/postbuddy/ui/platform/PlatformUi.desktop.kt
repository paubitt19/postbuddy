package app.postbuddy.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

/** Finder-Dialog; auf dem Mac wählt FileDialog mit dieser Eigenschaft Ordner statt Dateien. */
private fun chooseWithDialog(title: String, mode: Int, directories: Boolean, suggestedName: String? = null): File? {
    val key = "apple.awt.fileDialogForDirectories"
    val previous = System.getProperty(key)
    System.setProperty(key, directories.toString())
    try {
        val dialog = FileDialog(null as Frame?, title, mode)
        if (suggestedName != null) dialog.file = suggestedName
        dialog.isVisible = true
        val dir = dialog.directory ?: return null
        val name = dialog.file ?: return null
        return File(dir, name)
    } finally {
        if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
    }
}

@Composable
actual fun rememberFolderPicker(onPicked: (String) -> Unit): () -> Unit {
    val callback = rememberUpdatedState(onPicked)
    return { chooseWithDialog("Ordner wählen", FileDialog.LOAD, directories = true)?.let { callback.value(it.absolutePath) } }
}

@Composable
actual fun rememberOpenDocument(mimeTypes: List<String>, persistAccess: Boolean, onPicked: (String) -> Unit): () -> Unit {
    val callback = rememberUpdatedState(onPicked)
    return { chooseWithDialog("Datei öffnen", FileDialog.LOAD, directories = false)?.let { callback.value(it.absolutePath) } }
}

@Composable
actual fun rememberCreateDocument(mimeType: String, onPicked: (String) -> Unit): (String) -> Unit {
    val callback = rememberUpdatedState(onPicked)
    return { name ->
        chooseWithDialog("Speichern unter", FileDialog.SAVE, directories = false, suggestedName = name)
            ?.let { callback.value(it.absolutePath) }
    }
}

/** Mac: Fortschritt steht im Fenster, keine Erlaubnis nötig. */
@Composable
actual fun rememberNotificationPermission(onDone: () -> Unit): () -> Unit {
    val callback = rememberUpdatedState(onDone)
    return { callback.value() }
}

/** Mac: Zurück mit Esc oder ⌘[ (siehe [DesktopBack]); die jüngste aktive Stelle gewinnt. */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    val current = rememberUpdatedState(onBack)
    val entry = androidx.compose.runtime.remember { DesktopBack.Entry { current.value() } }
    entry.enabled = enabled
    androidx.compose.runtime.DisposableEffect(entry) {
        DesktopBack.add(entry)
        onDispose { DesktopBack.remove(entry) }
    }
}

actual val keyboardBack: Boolean = true

/** Zurück-Stapel für die Tastatur (das Fenster ruft [dispatch] bei Esc oder ⌘[ auf). */
object DesktopBack {
    class Entry(val onBack: () -> Unit) {
        var enabled = true
    }

    private val entries = mutableListOf<Entry>()

    fun add(entry: Entry) {
        entries += entry
    }

    fun remove(entry: Entry) {
        entries -= entry
    }

    /** @return true, wenn eine Stelle zurückgegangen ist. */
    fun dispatch(): Boolean {
        val top = entries.lastOrNull { it.enabled } ?: return false
        top.onBack()
        return true
    }
}
