package app.postbuddy.desktop

import app.postbuddy.data.db.EventEntity
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.folder.FolderAccessException
import app.postbuddy.data.folder.FolderSync
import app.postbuddy.data.folder.FoundFile
import app.postbuddy.data.folder.ImageKind
import app.postbuddy.data.folder.ScanResult
import app.postbuddy.data.settings.SettingsRepository
import app.postbuddy.platform.EventFolders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files

/** Ereignis-Ordner auf dem Mac: normale Ordner, nur lesend. */
class DesktopEventFolders(
    private val database: PostBuddyDatabase,
    private val settings: SettingsRepository,
) : EventFolders {
    private val eventDao get() = database.eventDao()

    override suspend fun addEvent(folder: String): Long = withContext(Dispatchers.IO) {
        val dir = File(folder).absoluteFile
        eventDao.byUri(dir.path)?.let { return@withContext it.id }
        eventDao.insert(EventEntity(treeUri = dir.path, name = dir.name.ifBlank { "Ereignis" }, createdAt = System.currentTimeMillis()))
    }

    override suspend fun removeEvent(eventId: Long) {
        withContext(Dispatchers.IO) { eventDao.delete(eventId) }
    }

    /** Gibt es auf dem Mac nicht (der frühere einzelne Fotoordner war nur Android). */
    override suspend fun migrateLegacyFolder() = Unit

    fun hasAccess(folder: String): Boolean = File(folder).let { it.isDirectory && it.canRead() }

    suspend fun scanAll(onProgress: suspend (found: Int) -> Unit = {}): ScanResult {
        val events = eventDao.all().filter { hasAccess(it.treeUri) }
        if (events.isEmpty()) throw FolderAccessException("Kein erreichbarer Ereignis-Ordner")
        val subfolders = settings.current().includeSubfolders
        var total = ScanResult(0, 0, 0, 0)
        for (e in events) {
            val files = withContext(Dispatchers.IO) { list(File(e.treeUri), subfolders) }
            onProgress(total.found + files.size)
            val r = FolderSync.reconcile(database, e, files)
            eventDao.setLastScanAt(e.id, System.currentTimeMillis())
            total = ScanResult(total.found + r.found, total.added + r.added, total.changed + r.changed, total.missing + r.missing)
        }
        return total
    }

    private fun list(root: File, subfolders: Boolean): List<FoundFile> {
        val walk = if (subfolders) root.walkTopDown() else root.listFiles()?.asSequence() ?: emptySequence()
        return walk
            .filter { it.isFile && !it.name.startsWith(".") }
            .mapNotNull { f ->
                val mime = runCatching { Files.probeContentType(f.toPath()) }.getOrNull()
                val kind = ImageKind.detect(f.name, mime) ?: return@mapNotNull null
                FoundFile(f.absolutePath, f.name, mime ?: "image/*", kind, f.length(), f.lastModified())
            }
            .toList()
    }
}
