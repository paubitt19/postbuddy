package app.postbuddy.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Query
import androidx.room.PrimaryKey
import kotlinx.coroutines.flow.Flow

enum class Platform { INSTAGRAM, TIKTOK }

enum class PostStatus { SUGGESTED, POSTED }

/**
 * Ein Post-Vorschlag. Ein Ereignis hat mehrere eigenständige Posts
 * ([slot] 0, 1, 2 …, ohne gemeinsame Fotos) und zu jedem Post Alternativen
 * ([variant] 0 = Vorschlag, 1, 2 = Alternativen).
 */
@Entity(
    tableName = "posts",
    foreignKeys = [
        ForeignKey(entity = EventEntity::class, parentColumns = ["id"], childColumns = ["event_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("event_id")],
)
data class PostEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "event_id") val eventId: Long,
    val platform: Platform,
    val slot: Int,
    val variant: Int,
    val status: PostStatus = PostStatus.SUGGESTED,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "posted_at") val postedAt: Long? = null,
    /** Foto-IDs in Reihenfolge – um Captions beim Neuaufbau wiederzuverwenden. */
    val signature: String,
    // --- Texte (vom Sprachmodell; null = noch nicht erzeugt) --------------
    @ColumnInfo(name = "caption_short") val captionShort: String? = null,
    @ColumnInfo(name = "caption_story") val captionStory: String? = null,
    @ColumnInfo(name = "caption_funny") val captionFunny: String? = null,
    /** Leerzeichen-getrennt, ohne #. */
    val hashtags: String? = null,
    /** Musik-Stimmung, z. B. "ruhig, Lo-Fi". */
    val music: String? = null,
    @ColumnInfo(name = "caption_language") val captionLanguage: String? = null,
    @ColumnInfo(name = "caption_error") val captionError: String? = null,
    /** Gewählte Caption: 0 kurz, 1 erzählend, 2 witzig. */
    @ColumnInfo(name = "chosen_caption", defaultValue = "0") val chosenCaption: Int = 0,
    /**
     * Im Editor geändert: wird beim Neubau der Vorschläge nicht überschrieben,
     * seine Fotos werden nicht anderweitig vorgeschlagen.
     */
    @ColumnInfo(defaultValue = "0") val edited: Boolean = false,
    // --- TikTok-Version (gleiche Fotos, 9:16, eigene Texte) ------------------
    /** Titel des Foto-Posts (höchstens 90 Zeichen, ohne Hashtags). */
    @ColumnInfo(name = "tiktok_title") val tiktokTitle: String? = null,
    /** Längere Beschreibung (Geschichte, Suchbegriffe), ohne Hashtags. */
    @ColumnInfo(name = "tiktok_description") val tiktokDescription: String? = null,
    /** Leerzeichen-getrennt, ohne #. */
    @ColumnInfo(name = "tiktok_hashtags") val tiktokHashtags: String? = null,
    @ColumnInfo(name = "tiktok_language") val tiktokLanguage: String? = null,
    @ColumnInfo(name = "tiktok_error") val tiktokError: String? = null,
    /**
     * Auf TikTok gepostet. Der Post bleibt dann erhalten (wie ein bearbeiteter)
     * und seine Fotos werden nicht anderweitig vorgeschlagen.
     */
    @ColumnInfo(name = "tiktok_posted_at") val tiktokPostedAt: Long? = null,
    // --- Eigene Texte (Etappe 6) ----------------------------------------------
    /** Eigene Fassung der Instagram-Caption (gewählt mit [chosenCaption] = [CUSTOM_CAPTION]). */
    @ColumnInfo(name = "caption_custom") val captionCustom: String? = null,
    /** Zeitpunkt der letzten eigenen Änderung an Caption oder Hashtags (Instagram). */
    @ColumnInfo(name = "caption_edited_at") val captionEditedAt: Long? = null,
    /** Hashtags von dir geändert → werden nicht neu erzeugt. */
    @ColumnInfo(name = "hashtags_edited", defaultValue = "0") val hashtagsEdited: Boolean = false,
    /** TikTok-Texte von dir geändert (Zeitpunkt) → werden nicht neu erzeugt. */
    @ColumnInfo(name = "tiktok_edited_at") val tiktokEditedAt: Long? = null,
) {
    /** Die Caption, die geteilt wird. */
    val chosenCaptionText: String?
        get() = if (chosenCaption == CUSTOM_CAPTION && captionCustom != null) {
            captionCustom
        } else {
            listOf(captionShort, captionStory, captionFunny).getOrNull(chosenCaption) ?: captionShort
        }

    companion object {
        /** [chosenCaption] für die eigene Fassung. */
        const val CUSTOM_CAPTION = 3
    }

    val hasCaptions get() = captionShort != null
    val hasTikTokTexts get() = tiktokTitle != null
    val postedOnTikTok get() = tiktokPostedAt != null
    /** Bleibt beim Neubau der Vorschläge erhalten. */
    val kept get() = edited || postedOnTikTok
}

/** Ein Bild eines Posts samt Zuschnitt (normiert 0..1 im gedrehten Originalbild). */
@Entity(
    tableName = "post_photos",
    primaryKeys = ["post_id", "position"],
    foreignKeys = [
        ForeignKey(entity = PostEntity::class, parentColumns = ["id"], childColumns = ["post_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = PhotoEntity::class, parentColumns = ["id"], childColumns = ["photo_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("photo_id")],
)
data class PostPhotoEntity(
    @ColumnInfo(name = "post_id") val postId: Long,
    val position: Int,
    @ColumnInfo(name = "photo_id") val photoId: Long,
    @ColumnInfo(name = "crop_left") val cropLeft: Float,
    @ColumnInfo(name = "crop_top") val cropTop: Float,
    @ColumnInfo(name = "crop_right") val cropRight: Float,
    @ColumnInfo(name = "crop_bottom") val cropBottom: Float,
    /**
     * Eigener 9:16-Ausschnitt für TikTok (null = automatisch). Darf über das
     * Bild hinausreichen; dort zeigt TikTok einen unscharfen Hintergrund.
     */
    @ColumnInfo(name = "tt_left") val ttLeft: Float? = null,
    @ColumnInfo(name = "tt_top") val ttTop: Float? = null,
    @ColumnInfo(name = "tt_right") val ttRight: Float? = null,
    @ColumnInfo(name = "tt_bottom") val ttBottom: Float? = null,
)

/** Bild eines Posts mit Foto-Daten für die Anzeige. */
data class PostPhotoWithPhoto(
    @ColumnInfo(name = "post_id") val postId: Long,
    val position: Int,
    @ColumnInfo(name = "crop_left") val cropLeft: Float,
    @ColumnInfo(name = "crop_top") val cropTop: Float,
    @ColumnInfo(name = "crop_right") val cropRight: Float,
    @ColumnInfo(name = "crop_bottom") val cropBottom: Float,
    @ColumnInfo(name = "tt_left") val ttLeft: Float? = null,
    @ColumnInfo(name = "tt_top") val ttTop: Float? = null,
    @ColumnInfo(name = "tt_right") val ttRight: Float? = null,
    @ColumnInfo(name = "tt_bottom") val ttBottom: Float? = null,
    @androidx.room.Embedded(prefix = "p_") val photo: PhotoEntity,
)

/** Grundlage der Post-Planung: alle analysierten Fotos eines Ereignisses. */
data class PlanRow(
    @ColumnInfo(name = "photo_id") val photoId: Long,
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "captured_at") val capturedAt: Long,
    val width: Int,
    val height: Int,
    @ColumnInfo(name = "final_score") val finalScore: Float,
    @ColumnInfo(name = "has_me") val hasMe: Boolean,
    @ColumnInfo(name = "is_group_best") val isGroupBest: Boolean,
    @ColumnInfo(name = "face_count") val faceCount: Int,
    @ColumnInfo(name = "largest_face_area") val largestFaceArea: Float,
    @ColumnInfo(name = "mean_r") val meanR: Float,
    @ColumnInfo(name = "mean_g") val meanG: Float,
    @ColumnInfo(name = "mean_b") val meanB: Float,
    @ColumnInfo(name = "mean_saturation") val meanSaturation: Float,
    val embedding: ByteArray,
    // KI-Urteil (null ohne gültiges Urteil)
    val hook: Float?,
    val aesthetic: Float?,
    val subject: String?,
    val caption: String?,
    val tags: String?,
    /** Schon auf Instagram gepostet oder in einem bearbeiteten Post verwendet. */
    val posted: Boolean,
)

/** Ein analysiertes Foto eines Ereignisses für Editor, Foto-Auswahl und Post-Check. */
data class EventPhotoRow(
    @androidx.room.Embedded(prefix = "p_") val photo: PhotoEntity,
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "group_size") val groupSize: Int,
    @ColumnInfo(name = "is_group_best") val isGroupBest: Boolean,
    val width: Int,
    val height: Int,
    @ColumnInfo(name = "final_score") val finalScore: Float,
    @ColumnInfo(name = "has_me") val hasMe: Boolean,
    @ColumnInfo(name = "face_count") val faceCount: Int,
    @ColumnInfo(name = "mean_r") val meanR: Float,
    @ColumnInfo(name = "mean_g") val meanG: Float,
    @ColumnInfo(name = "mean_b") val meanB: Float,
    @ColumnInfo(name = "mean_saturation") val meanSaturation: Float,
    val embedding: ByteArray,
    /** KI-Noten 1..10 (null ohne gültiges Urteil). */
    val hook: Float?,
    val aesthetic: Float?,
)

/** Bildgröße (nach EXIF-Drehung). */
data class PhotoSize(val width: Int, val height: Int)

/** Gesichtsrechteck (Analysebild-Pixel) für den Zuschnitt. */
data class FaceBoxRow(
    @ColumnInfo(name = "photo_id") val photoId: Long,
    @ColumnInfo(name = "box_left") val left: Int,
    @ColumnInfo(name = "box_top") val top: Int,
    @ColumnInfo(name = "box_right") val right: Int,
    @ColumnInfo(name = "box_bottom") val bottom: Int,
)

@Dao
interface PostDao {
    @Insert
    suspend fun insertPost(post: PostEntity): Long

    @Insert
    suspend fun insertPhotos(photos: List<PostPhotoEntity>)

    @Query("SELECT * FROM posts WHERE event_id = :eventId AND platform = :platform AND status = 'SUGGESTED'")
    suspend fun suggested(eventId: Long, platform: Platform): List<PostEntity>

    @Query("DELETE FROM posts WHERE event_id = :eventId AND platform = :platform AND status = 'SUGGESTED' AND edited = 0 AND tiktok_posted_at IS NULL")
    suspend fun deleteSuggested(eventId: Long, platform: Platform)

    @Query("SELECT * FROM posts WHERE event_id = :eventId ORDER BY status DESC, slot, variant")
    fun observeForEvent(eventId: Long): Flow<List<PostEntity>>

    @Query("SELECT * FROM posts WHERE id = :id")
    fun observe(id: Long): Flow<PostEntity?>

    @Query("SELECT * FROM posts WHERE id = :id")
    suspend fun get(id: Long): PostEntity?

    @Query(
        "SELECT pp.post_id, pp.position, pp.crop_left, pp.crop_top, pp.crop_right, pp.crop_bottom, " +
            "pp.tt_left, pp.tt_top, pp.tt_right, pp.tt_bottom, " +
            "p.id AS p_id, p.document_uri AS p_document_uri, p.display_name AS p_display_name, " +
            "p.mime_type AS p_mime_type, p.kind AS p_kind, p.size_bytes AS p_size_bytes, " +
            "p.last_modified AS p_last_modified, p.discovered_at AS p_discovered_at, " +
            "p.analysis_state AS p_analysis_state, p.missing AS p_missing, " +
            "p.initial_import AS p_initial_import, p.analysis_error AS p_analysis_error, p.event_id AS p_event_id " +
            "FROM post_photos pp JOIN photos p ON p.id = pp.photo_id " +
            "WHERE pp.post_id IN (SELECT id FROM posts WHERE event_id = :eventId) ORDER BY pp.post_id, pp.position",
    )
    fun observePhotosForEvent(eventId: Long): Flow<List<PostPhotoWithPhoto>>

    @Query(
        "SELECT pp.post_id, pp.position, pp.crop_left, pp.crop_top, pp.crop_right, pp.crop_bottom, " +
            "pp.tt_left, pp.tt_top, pp.tt_right, pp.tt_bottom, " +
            "p.id AS p_id, p.document_uri AS p_document_uri, p.display_name AS p_display_name, " +
            "p.mime_type AS p_mime_type, p.kind AS p_kind, p.size_bytes AS p_size_bytes, " +
            "p.last_modified AS p_last_modified, p.discovered_at AS p_discovered_at, " +
            "p.analysis_state AS p_analysis_state, p.missing AS p_missing, " +
            "p.initial_import AS p_initial_import, p.analysis_error AS p_analysis_error, p.event_id AS p_event_id " +
            "FROM post_photos pp JOIN photos p ON p.id = pp.photo_id WHERE pp.post_id = :postId ORDER BY pp.position",
    )
    suspend fun photosOf(postId: Long): List<PostPhotoWithPhoto>

    @Query(
        "SELECT pp.post_id, pp.position, pp.crop_left, pp.crop_top, pp.crop_right, pp.crop_bottom, " +
            "pp.tt_left, pp.tt_top, pp.tt_right, pp.tt_bottom, " +
            "p.id AS p_id, p.document_uri AS p_document_uri, p.display_name AS p_display_name, " +
            "p.mime_type AS p_mime_type, p.kind AS p_kind, p.size_bytes AS p_size_bytes, " +
            "p.last_modified AS p_last_modified, p.discovered_at AS p_discovered_at, " +
            "p.analysis_state AS p_analysis_state, p.missing AS p_missing, " +
            "p.initial_import AS p_initial_import, p.analysis_error AS p_analysis_error, p.event_id AS p_event_id " +
            "FROM post_photos pp JOIN photos p ON p.id = pp.photo_id WHERE pp.post_id = :postId ORDER BY pp.position",
    )
    fun observePhotosOf(postId: Long): Flow<List<PostPhotoWithPhoto>>

    @Query("SELECT * FROM posts WHERE status = 'SUGGESTED' AND caption_short IS NULL AND caption_error IS NULL ORDER BY variant, slot, id")
    suspend fun withoutCaptions(): List<PostEntity>

    @Query("SELECT COUNT(*) FROM posts WHERE status = 'SUGGESTED' AND caption_short IS NULL AND caption_error IS NULL")
    suspend fun countWithoutCaptions(): Int

    @Query(
        "UPDATE posts SET caption_short = :short, caption_story = :story, caption_funny = :funny, " +
            "hashtags = CASE WHEN hashtags_edited = 1 THEN hashtags ELSE :hashtags END, music = :music, " +
            "caption_language = :language, caption_error = NULL WHERE id = :id",
    )
    suspend fun setCaptions(id: Long, short: String, story: String, funny: String, hashtags: String, music: String, language: String)

    @Query("UPDATE posts SET caption_error = :error WHERE id = :id")
    suspend fun setCaptionError(id: Long, error: String)

    /** Captions neu erzeugen lassen (z. B. nach Sprachwechsel). */
    @Query(
        "UPDATE posts SET caption_short = NULL, caption_story = NULL, caption_funny = NULL, " +
            "hashtags = CASE WHEN hashtags_edited = 1 THEN hashtags END, music = NULL, caption_error = NULL WHERE id = :id",
    )
    suspend fun clearCaptions(id: Long)

    @Query(
        "UPDATE posts SET caption_short = NULL, caption_story = NULL, caption_funny = NULL, hashtags = NULL, " +
            "music = NULL, caption_error = NULL WHERE status = 'SUGGESTED' AND caption_language IS NOT NULL " +
            "AND caption_language != :language AND caption_custom IS NULL AND hashtags_edited = 0",
    )
    suspend fun clearCaptionsNotIn(language: String)

    // --- TikTok-Texte ------------------------------------------------------------

    /** Erst wenn die Instagram-Texte stehen; Vorschläge vor Geposteten. */
    @Query(
        "SELECT * FROM posts WHERE tiktok_title IS NULL AND tiktok_error IS NULL AND tiktok_posted_at IS NULL " +
            "ORDER BY status DESC, variant, slot, id",
    )
    suspend fun withoutTikTokTexts(): List<PostEntity>

    @Query("SELECT COUNT(*) FROM posts WHERE tiktok_title IS NULL AND tiktok_error IS NULL AND tiktok_posted_at IS NULL")
    suspend fun countWithoutTikTokTexts(): Int

    @Query(
        "UPDATE posts SET tiktok_title = :title, tiktok_description = :description, tiktok_hashtags = :hashtags, " +
            "tiktok_language = :language, tiktok_error = NULL WHERE id = :id",
    )
    suspend fun setTikTokTexts(id: Long, title: String, description: String, hashtags: String, language: String)

    @Query("UPDATE posts SET tiktok_error = :error WHERE id = :id")
    suspend fun setTikTokError(id: Long, error: String)

    @Query(
        "UPDATE posts SET tiktok_title = NULL, tiktok_description = NULL, tiktok_hashtags = NULL, tiktok_error = NULL, " +
            "tiktok_edited_at = NULL WHERE id = :id",
    )
    suspend fun clearTikTokTexts(id: Long)

    @Query(
        "UPDATE posts SET tiktok_title = NULL, tiktok_description = NULL, tiktok_hashtags = NULL, tiktok_error = NULL " +
            "WHERE tiktok_posted_at IS NULL AND tiktok_edited_at IS NULL AND tiktok_language IS NOT NULL " +
            "AND tiktok_language != :language",
    )
    suspend fun clearTikTokTextsNotIn(language: String)

    @Query("UPDATE posts SET tiktok_posted_at = :at WHERE id = :id")
    suspend fun setTikTokPosted(id: Long, at: Long?)

    // --- Eigene Texte ----------------------------------------------------------

    @Query("UPDATE posts SET caption_custom = :text, chosen_caption = 3, caption_edited_at = :at WHERE id = :id")
    suspend fun setCustomCaption(id: Long, text: String, at: Long)

    /** Eigene Fassung löschen und zur ersten Variante zurück. */
    @Query("UPDATE posts SET caption_custom = NULL, caption_edited_at = NULL, chosen_caption = 0 WHERE id = :id")
    suspend fun clearCustomCaption(id: Long)

    @Query("UPDATE posts SET hashtags = :hashtags, hashtags_edited = 1, caption_edited_at = :at WHERE id = :id")
    suspend fun setHashtags(id: Long, hashtags: String, at: Long)

    @Query(
        "UPDATE posts SET tiktok_title = :title, tiktok_description = :description, tiktok_hashtags = :hashtags, " +
            "tiktok_error = NULL, tiktok_edited_at = :at WHERE id = :id",
    )
    suspend fun setTikTokTextsEdited(id: Long, title: String, description: String, hashtags: String, at: Long)

    @Query("UPDATE posts SET chosen_caption = :index WHERE id = :id")
    suspend fun chooseCaption(id: Long, index: Int)

    @Query("UPDATE posts SET status = :status, posted_at = :at WHERE id = :id")
    suspend fun setStatus(id: Long, status: PostStatus, at: Long?)

    @Query("UPDATE posts SET edited = :edited WHERE id = :id")
    suspend fun setEdited(id: Long, edited: Boolean)

    @Query("UPDATE posts SET signature = :signature WHERE id = :id")
    suspend fun setSignature(id: Long, signature: String)

    @Query("DELETE FROM post_photos WHERE post_id = :postId")
    suspend fun deletePhotos(postId: Long)

    /** Bilder eines Posts komplett ersetzen (Reihenfolge, Tausch, Zuschnitt). */
    @androidx.room.Transaction
    suspend fun replacePhotos(postId: Long, photos: List<PostPhotoEntity>) {
        deletePhotos(postId)
        insertPhotos(photos)
    }

    @Query("SELECT * FROM post_photos WHERE post_id = :postId ORDER BY position")
    suspend fun rawPhotos(postId: Long): List<PostPhotoEntity>

    // --- Planung -----------------------------------------------------------------

    @Query(
        "SELECT a.photo_id, a.group_id, a.captured_at, a.width, a.height, a.final_score, a.has_me, a.is_group_best, " +
            "a.face_count, a.largest_face_area, a.mean_r, a.mean_g, a.mean_b, a.mean_saturation, a.embedding, " +
            "CASE WHEN ai.ok = 1 THEN ai.hook END AS hook, CASE WHEN ai.ok = 1 THEN ai.aesthetic END AS aesthetic, " +
            "CASE WHEN ai.ok = 1 THEN ai.subject END AS subject, CASE WHEN ai.ok = 1 THEN ai.caption END AS caption, " +
            "CASE WHEN ai.ok = 1 THEN ai.tags END AS tags, " +
            "EXISTS(SELECT 1 FROM post_photos pp JOIN posts s ON s.id = pp.post_id " +
            " WHERE pp.photo_id = a.photo_id AND (s.status = 'POSTED' OR s.edited = 1 OR s.tiktok_posted_at IS NOT NULL) AND s.platform = :platform) AS posted " +
            "FROM photo_analysis a JOIN photos p ON p.id = a.photo_id LEFT JOIN photo_ai ai ON ai.photo_id = a.photo_id " +
            "WHERE p.event_id = :eventId AND p.missing = 0 AND p.analysis_state = 'DONE'",
    )
    suspend fun planRows(eventId: Long, platform: Platform): List<PlanRow>

    @Query(
        "SELECT p.id AS p_id, p.document_uri AS p_document_uri, p.display_name AS p_display_name, " +
            "p.mime_type AS p_mime_type, p.kind AS p_kind, p.size_bytes AS p_size_bytes, " +
            "p.last_modified AS p_last_modified, p.discovered_at AS p_discovered_at, " +
            "p.analysis_state AS p_analysis_state, p.missing AS p_missing, " +
            "p.initial_import AS p_initial_import, p.analysis_error AS p_analysis_error, p.event_id AS p_event_id, " +
            "a.group_id, a.group_size, a.is_group_best, a.width, a.height, a.final_score, a.has_me, a.face_count, " +
            "a.mean_r, a.mean_g, a.mean_b, a.mean_saturation, a.embedding, " +
            "CASE WHEN ai.ok = 1 THEN ai.hook END AS hook, CASE WHEN ai.ok = 1 THEN ai.aesthetic END AS aesthetic " +
            "FROM photos p JOIN photo_analysis a ON a.photo_id = p.id LEFT JOIN photo_ai ai ON ai.photo_id = p.id " +
            "WHERE p.event_id = :eventId AND p.missing = 0 AND p.analysis_state = 'DONE' " +
            "ORDER BY a.final_score + a.has_me * 0.15 DESC",
    )
    fun observeEventPhotos(eventId: Long): Flow<List<EventPhotoRow>>

    @Query("SELECT width, height FROM photo_analysis WHERE photo_id = :photoId")
    suspend fun photoSize(photoId: Long): PhotoSize?

    @Query("SELECT f.photo_id, f.box_left, f.box_top, f.box_right, f.box_bottom FROM photo_face f WHERE f.photo_id IN (:photoIds)")
    suspend fun faceBoxes(photoIds: List<Long>): List<FaceBoxRow>
}
