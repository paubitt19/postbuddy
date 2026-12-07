package app.postbuddy.learning

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import app.postbuddy.data.db.PhotoEntity
import kotlinx.coroutines.flow.Flow

/** Warum ein Foto bevorzugt oder aussortiert wurde. */
enum class FeedbackSource(val signal: Float) {
    /** Im Editor hinzugefügt. */
    ADDED(1f),
    /** Beim Tauschen gewählt. */
    SWAPPED_IN(1f),
    /** Beim Tauschen ersetzt. */
    SWAPPED_OUT(-0.7f),
    /** Aus einem Post entfernt (oft nur, um ihn zu kürzen → schwächer). */
    REMOVED(-0.5f),
}

/**
 * Eine Entscheidung im Editor über ein Foto. Gepostete Fotos zählen
 * zusätzlich als bevorzugt; sie stehen schon in den Posts und werden nicht
 * hier gespeichert (so wirkt "Doch nicht gepostet" sofort).
 */
@Entity(
    tableName = "photo_feedback",
    foreignKeys = [
        ForeignKey(entity = PhotoEntity::class, parentColumns = ["id"], childColumns = ["photo_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("photo_id")],
)
data class PhotoFeedbackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "photo_id") val photoId: Long,
    val source: FeedbackSource,
    @ColumnInfo(name = "created_at") val createdAt: Long,
)

/** Ein Beispiel fürs Geschmacksmodell. */
data class TasteRow(
    @ColumnInfo(name = "photo_id") val photoId: Long,
    val signal: Float,
    val embedding: ByteArray,
)

/** Ein Text, den die Person gepostet oder selbst geschrieben hat. */
data class StyleRow(
    @ColumnInfo(name = "id") val postId: Long,
    @ColumnInfo(name = "caption_short") val captionShort: String?,
    @ColumnInfo(name = "caption_story") val captionStory: String?,
    @ColumnInfo(name = "caption_funny") val captionFunny: String?,
    @ColumnInfo(name = "caption_custom") val captionCustom: String?,
    @ColumnInfo(name = "chosen_caption") val chosenCaption: Int,
    @ColumnInfo(name = "tiktok_title") val tiktokTitle: String?,
    @ColumnInfo(name = "tiktok_description") val tiktokDescription: String?,
    /** Gepostet (nicht nur bearbeitet). */
    val posted: Boolean,
)

/** Zahlen für die Karte "Was PostBuddy gelernt hat". */
data class FeedbackCounts(
    val posted: Int,
    val preferred: Int,
    val rejected: Int,
)

@Dao
interface FeedbackDao {
    @Insert
    suspend fun insert(items: List<PhotoFeedbackEntity>)

    @Query("DELETE FROM photo_feedback")
    suspend fun clear()

    /**
     * Beispiele seit [since]: Entscheidungen im Editor und gepostete Fotos
     * (Instagram oder TikTok, Signal +1).
     */
    @Query(
        "SELECT f.photo_id, CASE f.source WHEN 'ADDED' THEN 1.0 WHEN 'SWAPPED_IN' THEN 1.0 " +
            " WHEN 'SWAPPED_OUT' THEN -0.7 ELSE -0.5 END AS signal, a.embedding " +
            "FROM photo_feedback f JOIN photo_analysis a ON a.photo_id = f.photo_id WHERE f.created_at > :since " +
            "UNION ALL " +
            "SELECT DISTINCT pp.photo_id, 1.0 AS signal, a.embedding FROM post_photos pp " +
            "JOIN posts s ON s.id = pp.post_id JOIN photo_analysis a ON a.photo_id = pp.photo_id " +
            "WHERE (s.status = 'POSTED' AND s.posted_at > :since) OR s.tiktok_posted_at > :since",
    )
    suspend fun tasteRows(since: Long): List<TasteRow>

    @Query(
        "SELECT " +
            "(SELECT COUNT(DISTINCT pp.photo_id) FROM post_photos pp JOIN posts s ON s.id = pp.post_id " +
            "  WHERE (s.status = 'POSTED' AND s.posted_at > :since) OR s.tiktok_posted_at > :since) AS posted, " +
            "(SELECT COUNT(*) FROM photo_feedback WHERE created_at > :since AND source IN ('ADDED', 'SWAPPED_IN')) AS preferred, " +
            "(SELECT COUNT(*) FROM photo_feedback WHERE created_at > :since AND source IN ('SWAPPED_OUT', 'REMOVED')) AS rejected",
    )
    fun observeCounts(since: Long): Flow<FeedbackCounts>

    /** Instagram: gepostete Posts und eigene Fassungen, neueste zuerst. */
    @Query(
        "SELECT id, caption_short, caption_story, caption_funny, caption_custom, chosen_caption, " +
            "tiktok_title, tiktok_description, (status = 'POSTED') AS posted FROM posts " +
            "WHERE caption_short IS NOT NULL AND ((status = 'POSTED' AND posted_at > :since) OR " +
            " (caption_custom IS NOT NULL AND caption_edited_at > :since)) " +
            "ORDER BY MAX(COALESCE(posted_at, 0), COALESCE(caption_edited_at, 0)) DESC LIMIT :limit",
    )
    suspend fun instagramStyle(since: Long, limit: Int): List<StyleRow>

    @Query(
        "SELECT id, caption_short, caption_story, caption_funny, caption_custom, chosen_caption, " +
            "tiktok_title, tiktok_description, (tiktok_posted_at IS NOT NULL) AS posted FROM posts " +
            "WHERE tiktok_title IS NOT NULL AND (tiktok_posted_at > :since OR " +
            " (tiktok_edited_at IS NOT NULL AND tiktok_edited_at > :since)) " +
            "ORDER BY MAX(COALESCE(tiktok_posted_at, 0), COALESCE(tiktok_edited_at, 0)) DESC LIMIT :limit",
    )
    suspend fun tiktokStyle(since: Long, limit: Int): List<StyleRow>

    @Query(
        "SELECT id, caption_short, caption_story, caption_funny, caption_custom, chosen_caption, " +
            "tiktok_title, tiktok_description, (status = 'POSTED') AS posted FROM posts " +
            "WHERE caption_short IS NOT NULL AND ((status = 'POSTED' AND posted_at > :since) OR " +
            " (caption_custom IS NOT NULL AND caption_edited_at > :since)) " +
            "ORDER BY MAX(COALESCE(posted_at, 0), COALESCE(caption_edited_at, 0)) DESC",
    )
    fun observeInstagramStyle(since: Long): Flow<List<StyleRow>>

    @Query(
        "SELECT id, caption_short, caption_story, caption_funny, caption_custom, chosen_caption, " +
            "tiktok_title, tiktok_description, (tiktok_posted_at IS NOT NULL) AS posted FROM posts " +
            "WHERE tiktok_title IS NOT NULL AND (tiktok_posted_at > :since OR " +
            " (tiktok_edited_at IS NOT NULL AND tiktok_edited_at > :since)) " +
            "ORDER BY MAX(COALESCE(tiktok_posted_at, 0), COALESCE(tiktok_edited_at, 0)) DESC",
    )
    fun observeTikTokStyle(since: Long): Flow<List<StyleRow>>
}
