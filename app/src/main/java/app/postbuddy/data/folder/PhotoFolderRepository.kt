package app.postbuddy.data.folder

import android.content.Context
import android.content.Intent
import android.net.Uri
import app.postbuddy.platform.EventFolders
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.documentfile.provider.DocumentFile
import app.postbuddy.data.db.inTransaction
import app.postbuddy.data.db.EventEntity
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Ergebnis eines Ordner-Scans. */
data class ScanResult(val found: Int, val added: Int, val changed: Int, val missing: Int)

/** Der Zugriff auf den gewählten Ordner ist (nicht mehr) erlaubt. */
class FolderAccessException(message: String) : Exception(message)

/**
 * Kapselt den gesamten Zugriff auf die Ereignis-Ordner über das Storage
 * Access Framework (SAF).
 *
 * Wichtig: PostBuddy fordert ausschließlich LESE-Rechte an. Damit ist
 * technisch ausgeschlossen, dass Originale verändert oder gelöscht werden.
 */
class PhotoFolderRepository(
    private val context: Context,
    private val settings: SettingsRepository,
    private val database: PostBuddyDatabase,
) : EventFolders {
    private val resolver get() = context.contentResolver
    private val photoDao get() = database.photoDao()

    private val eventDao get() = database.eventDao()

    /**
     * Neues Ereignis aus einem über ACTION_OPEN_DOCUMENT_TREE gewählten
     * Ordner: sichert die Leseberechtigung dauerhaft (über Neustarts hinweg)
     * und legt das Ereignis an. War der Ordner schon ein Ereignis, wird
     * dieses zurückgegeben.
     * @return ID des Ereignisses
     */
    override suspend fun addEvent(folder: String): Long = addEvent(Uri.parse(folder))

    suspend fun addEvent(treeUri: Uri): Long = withContext(Dispatchers.IO) {
        resolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        eventDao.byUri(treeUri.toString())?.let { return@withContext it.id }
        eventDao.insert(
            EventEntity(
                treeUri = treeUri.toString(),
                name = displayNameOf(treeUri) ?: "Ereignis",
                createdAt = System.currentTimeMillis(),
            ),
        )
    }

    /** Ereignis entfernen (Fotos im Ordner bleiben natürlich unangetastet). */
    override suspend fun removeEvent(eventId: Long): Unit = withContext(Dispatchers.IO) {
        val event = eventDao.get(eventId) ?: return@withContext
        eventDao.delete(eventId)
        runCatching {
            resolver.releasePersistableUriPermission(Uri.parse(event.treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Bis Version 0.1.13 gab es einen einzigen Fotoordner (in den
     * Einstellungen). Er wird zum ersten Ereignis; seine Fotos und Analysen
     * bleiben erhalten. Altbestand dort weiterhin nur im eingestellten Zeitraum.
     */
    override suspend fun migrateLegacyFolder(): Unit = withContext(Dispatchers.IO) {
        val current = settings.current()
        val uri = current.folderUri ?: return@withContext
        database.inTransaction {
            val id = eventDao.byUri(uri.toString())?.id ?: eventDao.insert(
                EventEntity(
                    treeUri = uri.toString(),
                    name = current.folderName ?: displayNameOf(Uri.parse(uri)) ?: "Fotos",
                    createdAt = current.lastScanAt ?: System.currentTimeMillis(),
                    lastScanAt = current.lastScanAt,
                    analyzeAll = false,
                ),
            )
            eventDao.adoptOrphanPhotos(id)
        }
        settings.clearLegacyFolder()
    }

    /** Prüft, ob Android uns noch Lesezugriff auf den Ordner gewährt. */
    fun hasAccess(treeUri: Uri): Boolean =
        resolver.persistedUriPermissions.any { it.uri == treeUri && it.isReadPermission }

    private fun displayNameOf(treeUri: Uri): String? =
        runCatching { DocumentFile.fromTreeUri(context, treeUri)?.name }.getOrNull()

    /**
     * Scannt alle Ereignis-Ordner, auf die wir (noch) Zugriff haben.
     * @throws FolderAccessException wenn es kein einziges erreichbares Ereignis gibt
     */
    suspend fun scanAll(onProgress: suspend (found: Int) -> Unit = {}): ScanResult {
        val events = eventDao.all().filter { hasAccess(Uri.parse(it.treeUri)) }
        if (events.isEmpty()) throw FolderAccessException("Kein erreichbarer Ereignis-Ordner")
        var total = ScanResult(0, 0, 0, 0)
        for (e in events) {
            val base = total.found
            val r = scan(e) { onProgress(base + it) }
            total = ScanResult(total.found + r.found, total.added + r.added, total.changed + r.changed, total.missing + r.missing)
        }
        return total
    }

    /**
     * Durchsucht den Ordner eines Ereignisses nach Bildern und gleicht das
     * Ergebnis mit der Datenbank ab:
     *  - neue Dateien → einfügen (Analyse-Status PENDING)
     *  - geänderte Dateien (Größe/Datum) → erneut analysieren lassen
     *  - verschwundene Dateien → als "missing" markieren (nicht löschen)
     * Eine Datei gehört immer nur zu einem Ereignis (dem ersten, das sie fand).
     */
    private suspend fun scan(event: EventEntity, onProgress: suspend (found: Int) -> Unit): ScanResult =
        withContext(Dispatchers.IO) {
            val treeUri = Uri.parse(event.treeUri)
            val files = listImages(treeUri, settings.current().includeSubfolders, onProgress)
            val now = System.currentTimeMillis()
            // Nur beim früheren allgemeinen Fotoordner: erster Scan = Altbestand.
            val isInitialImport = !event.analyzeAll && event.lastScanAt == null

            var added = 0
            var changed = 0
            var missing = 0
            database.inTransaction {
                val index = photoDao.loadIndex().associateBy { it.documentUri }
                val seen = HashSet<String>(files.size)
                val toInsert = ArrayList<PhotoEntity>()
                val reappeared = ArrayList<Long>()

                for (f in files) {
                    seen += f.documentUri
                    val row = index[f.documentUri]
                    when {
                        row == null -> toInsert += PhotoEntity(
                            documentUri = f.documentUri,
                            displayName = f.displayName,
                            mimeType = f.mimeType,
                            kind = f.kind,
                            sizeBytes = f.sizeBytes,
                            lastModified = f.lastModified,
                            discoveredAt = now,
                            initialImport = isInitialImport,
                            eventId = event.id,
                        )
                        row.eventId != event.id -> Unit // gehört zu einem anderen Ereignis
                        row.sizeBytes != f.sizeBytes || row.lastModified != f.lastModified -> {
                            // Bearbeitet (z. B. in der Galerie-App) → neu analysieren.
                            photoDao.markChanged(row.id, f.sizeBytes, f.lastModified)
                            changed++
                        }
                        row.missing -> reappeared += row.id
                    }
                }
                if (toInsert.isNotEmpty()) photoDao.insertAll(toInsert)
                added = toInsert.size
                if (reappeared.isNotEmpty()) photoDao.setMissing(reappeared, missing = false)

                val gone = index.values
                    .filter { it.eventId == event.id && !it.missing && it.documentUri !in seen }
                    .map { it.id }
                gone.chunked(500).forEach { photoDao.setMissing(it, missing = true) }
                missing = gone.size
            }
            eventDao.setLastScanAt(event.id, now)
            ScanResult(found = files.size, added = added, changed = changed, missing = missing)
        }

    private data class FoundFile(
        val documentUri: String,
        val displayName: String,
        val mimeType: String,
        val kind: ImageKind,
        val sizeBytes: Long,
        val lastModified: Long,
    )

    /**
     * Listet Bilder direkt über DocumentsContract-Queries. Das ist um ein
     * Vielfaches schneller als DocumentFile.listFiles(), weil alle Metadaten
     * mit einer einzigen Abfrage pro Ordner kommen.
     */
    private suspend fun listImages(
        treeUri: Uri,
        includeSubfolders: Boolean,
        onProgress: suspend (Int) -> Unit,
    ): List<FoundFile> {
        val result = ArrayList<FoundFile>()
        val pending = ArrayDeque<String>()
        pending += DocumentsContract.getTreeDocumentId(treeUri)
        var visitedFolders = 0

        while (pending.isNotEmpty() && visitedFolders < MAX_FOLDERS) {
            val parentId = pending.removeFirst()
            visitedFolders++
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            val cursor = try {
                resolver.query(childrenUri, PROJECTION, null, null, null)
            } catch (e: SecurityException) {
                throw FolderAccessException(e.message ?: "SecurityException")
            }
            cursor?.use { c ->
                while (c.moveToNext()) {
                    val docId = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2).orEmpty()
                    // Versteckte Dateien/Ordner (.thumbnails, .trashed-…) ignorieren.
                    if (name.startsWith(".")) continue
                    if (mime == Document.MIME_TYPE_DIR) {
                        if (includeSubfolders) pending += docId
                        continue
                    }
                    val kind = ImageKind.detect(name, mime) ?: continue
                    result += FoundFile(
                        documentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId).toString(),
                        displayName = name,
                        mimeType = mime,
                        kind = kind,
                        sizeBytes = if (c.isNull(3)) 0L else c.getLong(3),
                        lastModified = if (c.isNull(4)) 0L else c.getLong(4),
                    )
                    if (result.size % PROGRESS_EVERY == 0) onProgress(result.size)
                }
            }
        }
        onProgress(result.size)
        return result
    }

    private companion object {
        val PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
        const val PROGRESS_EVERY = 50
        /** Schutz gegen versehentlich gewählte Riesen-Ordner (z. B. ganzer Speicher). */
        const val MAX_FOLDERS = 2_000
    }
}
