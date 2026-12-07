package app.postbuddy.data.folder

import app.postbuddy.data.db.EventEntity
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.db.inTransaction

data class ScanResult(val found: Int, val added: Int, val changed: Int, val missing: Int)

class FolderAccessException(message: String) : Exception(message)

/** Ein gefundenes Foto im Ereignis-Ordner. [documentUri] ist die Content-URI (Android) bzw. der Pfad (Mac). */
data class FoundFile(
    val documentUri: String,
    val displayName: String,
    val mimeType: String,
    val kind: ImageKind,
    val sizeBytes: Long,
    val lastModified: Long,
)

/**
 * Gleicht die gefundenen Dateien eines Ereignisses mit der Datenbank ab: neue
 * Fotos anlegen, geänderte neu analysieren lassen, verschwundene markieren.
 * Gemeinsam für Android und Mac; nur das Auflisten ist plattformabhängig.
 */
object FolderSync {
    suspend fun reconcile(database: PostBuddyDatabase, event: EventEntity, files: List<FoundFile>): ScanResult {
        val photoDao = database.photoDao()
        val eventDao = database.eventDao()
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
        return ScanResult(found = files.size, added = added, changed = changed, missing = missing)
    }
}
