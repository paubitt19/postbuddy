package app.postbuddy.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Ein Ereignis = ein Ordner mit allen Fotos eines Anlasses (Geburtstag,
 * Ausflug …). PostBuddy stellt daraus mehrere Post-Vorschläge zusammen.
 */
@Entity(tableName = "events", indices = [Index(value = ["tree_uri"], unique = true)])
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** SAF-Tree-URI des Ordners (dauerhafte Leseberechtigung). */
    @ColumnInfo(name = "tree_uri") val treeUri: String,
    /** Anzeigename (anfangs der Ordnername, umbenennbar); fließt in die Captions ein. */
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "last_scan_at") val lastScanAt: Long? = null,
    /**
     * true = alle Fotos des Ordners analysieren. false nur beim früheren
     * allgemeinen Fotoordner (Altbestand nur im eingestellten Zeitraum).
     */
    @ColumnInfo(name = "analyze_all", defaultValue = "1") val analyzeAll: Boolean = true,
    /** Stand, aus dem die aktuellen Vorschläge gebaut wurden (siehe PostPlanner). */
    @ColumnInfo(name = "plan_signature") val planSignature: String? = null,
    /** Wird bei "Neue Vorschläge" erhöht → andere Auswahl. */
    @ColumnInfo(name = "plan_seed", defaultValue = "0") val planSeed: Int = 0,
)

/** Ereignis mit Kennzahlen für die Liste. */
data class EventSummary(
    val id: Long,
    @ColumnInfo(name = "tree_uri") val treeUri: String,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "last_scan_at") val lastScanAt: Long?,
    @ColumnInfo(name = "photo_count") val photoCount: Int,
    /** Fotos, die noch technisch analysiert werden (beim früheren Fotoordner nur neue). */
    @ColumnInfo(name = "pending_count") val pendingCount: Int,
    @ColumnInfo(name = "post_count") val postCount: Int,
    @ColumnInfo(name = "posted_count") val postedCount: Int,
    /** Bestes Foto des Ereignisses (Titelbild der Liste). */
    @ColumnInfo(name = "cover_id") val coverId: Long?,
)

@Dao
interface EventDao {
    @Insert
    suspend fun insert(event: EventEntity): Long

    @Query("SELECT * FROM events ORDER BY created_at DESC")
    suspend fun all(): List<EventEntity>

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun get(id: Long): EventEntity?

    @Query("SELECT * FROM events WHERE id = :id")
    fun observe(id: Long): Flow<EventEntity?>

    @Query("SELECT * FROM events WHERE tree_uri = :treeUri")
    suspend fun byUri(treeUri: String): EventEntity?

    @Query("SELECT COUNT(*) FROM events")
    suspend fun count(): Int

    @Query(
        "SELECT e.id, e.tree_uri, e.name, e.created_at, e.last_scan_at, " +
            "(SELECT COUNT(*) FROM photos p WHERE p.event_id = e.id AND p.missing = 0) AS photo_count, " +
            "(SELECT COUNT(*) FROM photos p WHERE p.event_id = e.id AND p.missing = 0 " +
            " AND p.analysis_state = 'PENDING' AND (p.initial_import = 0 OR e.analyze_all = 1)) AS pending_count, " +
            "((SELECT COUNT(DISTINCT slot) FROM posts s WHERE s.event_id = e.id AND s.status = 'SUGGESTED' AND s.edited = 0 AND s.tiktok_posted_at IS NULL) + " +
            " (SELECT COUNT(*) FROM posts s WHERE s.event_id = e.id AND s.status = 'SUGGESTED' AND (s.edited = 1 OR s.tiktok_posted_at IS NOT NULL))) AS post_count, " +
            "(SELECT COUNT(*) FROM posts s WHERE s.event_id = e.id AND s.status = 'POSTED') AS posted_count, " +
            "(SELECT a.photo_id FROM photo_analysis a JOIN photos p ON p.id = a.photo_id " +
            " WHERE p.event_id = e.id AND p.missing = 0 ORDER BY a.final_score + a.has_me * 0.15 DESC LIMIT 1) AS cover_id " +
            "FROM events e ORDER BY e.created_at DESC",
    )
    fun observeSummaries(): Flow<List<EventSummary>>

    /** Gibt es noch den früheren allgemeinen Fotoordner (mit Analyse-Zeitraum)? */
    @Query("SELECT EXISTS(SELECT 1 FROM events WHERE analyze_all = 0)")
    fun observeHasLegacy(): Flow<Boolean>

    @Query("SELECT * FROM photos WHERE id IN (:ids)")
    suspend fun photos(ids: List<Long>): List<PhotoEntity>

    @Query("UPDATE events SET last_scan_at = :at WHERE id = :id")
    suspend fun setLastScanAt(id: Long, at: Long)

    @Query("UPDATE events SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE events SET plan_signature = :signature WHERE id = :id")
    suspend fun setPlanSignature(id: Long, signature: String?)

    /** "Neue Vorschläge": andere Auswahl erzwingen. */
    @Query("UPDATE events SET plan_seed = plan_seed + 1, plan_signature = NULL WHERE id = :id")
    suspend fun bumpSeed(id: Long)

    @Query("DELETE FROM events WHERE id = :id")
    suspend fun delete(id: Long)

    /** Fotos ohne Ereignis (vor Version 6 gefunden) dem Ereignis zuordnen. */
    @Query("UPDATE photos SET event_id = :eventId WHERE event_id IS NULL")
    suspend fun adoptOrphanPhotos(eventId: Long)
}
