package app.postbuddy.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoDao {

    /** Alle sichtbaren Fotos, neueste zuerst. */
    @Query("SELECT * FROM photos WHERE missing = 0 ORDER BY last_modified DESC")
    fun observeVisible(): Flow<List<PhotoEntity>>

    @Query("SELECT kind, COUNT(*) AS count FROM photos WHERE missing = 0 GROUP BY kind")
    fun observeKindCounts(): Flow<List<KindCount>>

    /** Alle bekannten Dateien (ordnerübergreifend: eine Datei gehört nur zu einem Ereignis). */
    @Query("SELECT id, document_uri, size_bytes, last_modified, missing, event_id FROM photos")
    suspend fun loadIndex(): List<PhotoIndexRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(photos: List<PhotoEntity>)

    /** Datei hat sich geändert → Metadaten aktualisieren und neu analysieren lassen. */
    @Query(
        "UPDATE photos SET size_bytes = :size, last_modified = :lastModified, " +
            "missing = 0, analysis_state = 'PENDING' WHERE id = :id",
    )
    suspend fun markChanged(id: Long, size: Long, lastModified: Long)

    @Query("UPDATE photos SET missing = :missing WHERE id IN (:ids)")
    suspend fun setMissing(ids: List<Long>, missing: Boolean)
}
