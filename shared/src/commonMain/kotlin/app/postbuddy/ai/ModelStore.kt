package app.postbuddy.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Ablage des Modells im privaten App-Speicher. Die Datei kommt per Download
 * (WLAN) oder wird vom Nutzer ausgewählt und hierher kopiert – LiteRT-LM
 * braucht einen echten Dateipfad.
 */
class ModelStore(private val dir: File) {

    val modelFile: File get() = File(dir, ModelSpec.FILE_NAME)
    /** Unfertiger Download/Import; wird beim Fortsetzen weiterverwendet. */
    val partFile: File get() = File(dir, ModelSpec.FILE_NAME + ".part")

    private val _installed = MutableStateFlow(modelFile.isFile)
    /** Ändert sich nach Download, Import und Löschen. */
    val installed: StateFlow<Boolean> = _installed.asStateFlow()

    fun isInstalled(): Boolean = modelFile.isFile

    fun installedSize(): Long = if (modelFile.isFile) modelFile.length() else 0L

    fun ensureDir() {
        dir.mkdirs()
    }

    /** Fertige .part-Datei an ihren Platz verschieben. */
    fun commitPart() {
        modelFile.delete()
        if (!partFile.renameTo(modelFile)) throw java.io.IOException("Modelldatei konnte nicht gespeichert werden")
        refresh()
    }

    fun delete() {
        modelFile.delete()
        partFile.delete()
        refresh()
    }

    fun refresh() {
        _installed.value = modelFile.isFile
    }

    companion object {
        fun sha256(file: File, onProgress: (Long) -> Unit = {}): String =
            file.inputStream().use { sha256(it, onProgress) }

        fun sha256(input: InputStream, onProgress: (Long) -> Unit = {}): String {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1 shl 20)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                total += n
                onProgress(total)
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
