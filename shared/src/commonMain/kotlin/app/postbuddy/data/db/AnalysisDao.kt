package app.postbuddy.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import app.postbuddy.ai.AiScoring
import kotlinx.coroutines.flow.Flow

/** Bedingung "Foto soll analysiert werden" – an mehreren Stellen identisch. */
private const val ELIGIBLE = "(p.initial_import = 0 OR p.last_modified >= :cutoff)"

/** Rang zum Sortieren: Gesamtwert plus Bonus, wenn du drauf bist (siehe [AiScoring.rankScore]). */
private const val RANK = "(a.final_score + a.has_me * ${AiScoring.ME_BONUS})"

private const val SUMMARY_COLUMNS =
    "a.photo_id AS a_photo_id, a.captured_at AS a_captured_at, a.technical_score AS a_technical_score, " +
        "a.final_score AS a_final_score, a.has_me AS a_has_me, " +
        // NULL statt 0 ohne Analyse, sonst würde Room ein leeres AnalysisSummary bauen.
        "CASE WHEN a.photo_id IS NULL THEN NULL ELSE " +
        "EXISTS(SELECT 1 FROM photo_ai r WHERE r.photo_id = a.photo_id AND r.ok = 1) END AS a_rated, " +
        "a.flags AS a_flags, a.group_id AS a_group_id, a.is_group_best AS a_is_group_best, " +
        "a.group_size AS a_group_size"

@Dao
interface AnalysisDao {

    // --- Warteschlange --------------------------------------------------------

    @Query(
        "SELECT p.* FROM photos p WHERE p.missing = 0 AND p.analysis_state = 'PENDING' AND $ELIGIBLE " +
            "ORDER BY p.last_modified DESC LIMIT :limit",
    )
    suspend fun nextPending(cutoff: Long, limit: Int): List<PhotoEntity>

    @Query("SELECT COUNT(*) FROM photos p WHERE p.missing = 0 AND p.analysis_state = 'PENDING' AND $ELIGIBLE")
    suspend fun countPending(cutoff: Long): Int

    @Query(
        "SELECT " +
            "COUNT(CASE WHEN p.analysis_state = 'DONE' THEN 1 END) AS analyzed, " +
            "COUNT(CASE WHEN p.analysis_state = 'PENDING' AND $ELIGIBLE THEN 1 END) AS pending, " +
            "COUNT(CASE WHEN p.analysis_state = 'FAILED' THEN 1 END) AS failed, " +
            "COUNT(CASE WHEN p.analysis_state = 'SKIPPED' THEN 1 END) AS skipped, " +
            "(SELECT COUNT(*) FROM photo_analysis a JOIN photos q ON q.id = a.photo_id " +
            " WHERE a.is_group_best = 0 AND q.missing = 0) AS hidden_in_series " +
            "FROM photos p WHERE p.missing = 0",
    )
    fun observeCounts(cutoff: Long): Flow<AnalysisCounts>

    // --- Ergebnisse schreiben -------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(analysis: PhotoAnalysisEntity)

    @Query("UPDATE photos SET analysis_state = :state, analysis_error = :error WHERE id = :photoId")
    suspend fun setState(photoId: Long, state: AnalysisState, error: String?)

    @Query("UPDATE photos SET analysis_state = 'PENDING', analysis_error = NULL WHERE analysis_state = 'FAILED'")
    suspend fun retryFailed(): Int

    /**
     * Mit älterer Pipeline analysierte Fotos erneut einreihen. Die alte
     * Analyse bleibt bis zur Neu-Analyse sichtbar.
     */
    @Query(
        "UPDATE photos SET analysis_state = 'PENDING' WHERE analysis_state = 'DONE' AND id IN " +
            "(SELECT photo_id FROM photo_analysis WHERE analyzer_version < :version)",
    )
    suspend fun requeueOutdated(version: Int): Int

    // --- Neu-Bewertung bei geänderten Regeln ----------------------------------

    @Query("SELECT COUNT(*) FROM photo_analysis WHERE scoring_version < :version")
    suspend fun countOutdatedScores(version: Int): Int

    @Query("SELECT * FROM photo_analysis WHERE scoring_version < :version LIMIT :limit")
    suspend fun outdatedScores(version: Int, limit: Int): List<PhotoAnalysisEntity>

    @Query(
        "UPDATE photo_analysis SET sharpness_score = :sharp, exposure_score = :exposure, " +
            "noise_score = :noise, technical_score = :total, flags = :flags, scoring_version = :version, " +
            "final_score = :final WHERE photo_id = :photoId",
    )
    suspend fun updateScores(
        photoId: Long, sharp: Float, exposure: Float, noise: Float, total: Float, flags: Int, version: Int, final: Float,
    )

    @Query("UPDATE photo_analysis SET final_score = :final WHERE photo_id = :photoId")
    suspend fun setFinalScore(photoId: Long, final: Float)

    @Query("SELECT technical_score FROM photo_analysis WHERE photo_id = :photoId")
    suspend fun technicalScore(photoId: Long): Float?

    // --- Serien -----------------------------------------------------------------

    @Query(
        "SELECT a.photo_id, a.captured_at, a.final_score, a.has_me, a.embedding, a.group_id, a.is_group_best, " +
            "a.group_size, (ai.photo_id IS NOT NULL AND ai.ok = 1) AS rated " +
            "FROM photo_analysis a JOIN photos p ON p.id = a.photo_id " +
            "LEFT JOIN photo_ai ai ON ai.photo_id = a.photo_id WHERE p.missing = 0",
    )
    suspend fun groupingRows(): List<GroupingRow>

    @Query(
        "UPDATE photo_analysis SET group_id = :groupId, is_group_best = :isBest, group_size = :size " +
            "WHERE photo_id = :photoId",
    )
    suspend fun setGroup(photoId: Long, groupId: Long, isBest: Boolean, size: Int)

    // --- Anzeige ----------------------------------------------------------------

    /**
     * Galerie: pro Serie nur das beste Bild; noch nicht analysierte Fotos
     * erscheinen einzeln. [sortByScore] = beste zuerst, sonst neueste zuerst.
     */
    @Query(
        "SELECT p.*, $SUMMARY_COLUMNS FROM photos p LEFT JOIN photo_analysis a ON a.photo_id = p.id " +
            "WHERE p.missing = 0 AND (a.photo_id IS NULL OR a.is_group_best = 1) " +
            "ORDER BY CASE WHEN :sortByScore THEN COALESCE($RANK, -1) END DESC, " +
            "COALESCE(a.captured_at, p.last_modified) DESC",
    )
    fun observeGallery(sortByScore: Boolean): Flow<List<PhotoWithAnalysis>>

    @Query("SELECT * FROM photos WHERE id = :photoId")
    fun observePhoto(photoId: Long): Flow<PhotoEntity?>

    @Query("SELECT * FROM photo_analysis WHERE photo_id = :photoId")
    fun observeAnalysis(photoId: Long): Flow<PhotoAnalysisEntity?>

    /** Alle Bilder einer Serie, bestes zuerst. */
    @Query(
        "SELECT p.*, $SUMMARY_COLUMNS FROM photo_analysis a JOIN photos p ON p.id = a.photo_id " +
            "WHERE a.group_id = :groupId AND p.missing = 0 ORDER BY a.is_group_best DESC, $RANK DESC",
    )
    fun observeSeries(groupId: Long): Flow<List<PhotoWithAnalysis>>

    // --- KI-Bewertung (Etappe 3) ------------------------------------------------

    /**
     * Grundlage der KI-Kandidatenwahl: alle analysierten, sichtbaren Fotos im
     * Analyse-Zeitraum, mit Kennzeichen, ob sie schon bewertet sind.
     */
    @Query(
        "SELECT a.photo_id, a.group_id, a.technical_score, a.captured_at, a.has_me, a.is_group_best, " +
            "(ai.photo_id IS NOT NULL AND ai.ai_version >= :aiVersion) AS done, " +
            "(ai.photo_id IS NOT NULL AND ai.ai_version >= :aiVersion AND ai.ok = 1) AS rated " +
            "FROM photo_analysis a JOIN photos p ON p.id = a.photo_id " +
            "LEFT JOIN photo_ai ai ON ai.photo_id = a.photo_id " +
            "WHERE p.missing = 0 AND p.analysis_state IN ('DONE', 'PENDING') AND $ELIGIBLE",
    )
    suspend fun aiCandidateRows(cutoff: Long, aiVersion: Int): List<AiCandidateRow>

    @Query(
        "SELECT a.photo_id, a.group_id, a.technical_score, a.captured_at, a.has_me, a.is_group_best, " +
            "(ai.photo_id IS NOT NULL AND ai.ai_version >= :aiVersion) AS done, " +
            "(ai.photo_id IS NOT NULL AND ai.ai_version >= :aiVersion AND ai.ok = 1) AS rated " +
            "FROM photo_analysis a JOIN photos p ON p.id = a.photo_id " +
            "LEFT JOIN photo_ai ai ON ai.photo_id = a.photo_id " +
            "WHERE p.missing = 0 AND p.analysis_state IN ('DONE', 'PENDING') AND $ELIGIBLE",
    )
    fun observeAiCandidateRows(cutoff: Long, aiVersion: Int): Flow<List<AiCandidateRow>>

    @Query("SELECT * FROM photos WHERE id = :photoId")
    suspend fun photo(photoId: Long): PhotoEntity?

    @Query(
        "SELECT p.* FROM photos p JOIN photo_analysis a ON a.photo_id = p.id " +
            "WHERE p.missing = 0 ORDER BY $RANK DESC LIMIT 1",
    )
    suspend fun bestPhoto(): PhotoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAi(ai: PhotoAiEntity)

    @Query("SELECT * FROM photo_ai WHERE photo_id = :photoId")
    suspend fun ai(photoId: Long): PhotoAiEntity?

    @Query("SELECT * FROM photo_ai WHERE photo_id IN (:photoIds)")
    suspend fun aiFor(photoIds: List<Long>): List<PhotoAiEntity>

    @Query("SELECT * FROM photo_ai WHERE photo_id = :photoId")
    fun observeAi(photoId: Long): Flow<PhotoAiEntity?>

    /** Gescheiterte KI-Bewertungen verwerfen → werden erneut versucht. */
    @Query("DELETE FROM photo_ai WHERE ok = 0")
    suspend fun deleteFailedAi(): Int

    @Query("SELECT COUNT(*) FROM photo_ai WHERE ok = 0")
    fun observeFailedAiCount(): Flow<Int>

    // --- Gesichter ("Das bin ich") ---------------------------------------------

    @Insert
    suspend fun insertFaces(faces: List<PhotoFaceEntity>)

    @Query("DELETE FROM photo_face WHERE photo_id = :photoId")
    suspend fun deleteFaces(photoId: Long)

    @Query(
        "SELECT f.id, f.photo_id, (f.box_right - f.box_left) AS size_px, f.embedding " +
            "FROM photo_face f JOIN photos p ON p.id = f.photo_id WHERE p.missing = 0",
    )
    suspend fun faceEmbeddings(): List<FaceEmbeddingRow>

    @Query("SELECT id, thumbnail FROM photo_face WHERE id IN (:ids)")
    suspend fun faceThumbnails(ids: List<Long>): List<FaceThumbnailRow>

    @Query("SELECT COUNT(*) FROM photo_face")
    fun observeFaceCount(): Flow<Int>

    @Query("UPDATE photo_analysis SET has_me = :hasMe WHERE photo_id = :photoId")
    suspend fun setHasMe(photoId: Long, hasMe: Boolean)

    @Query("UPDATE photo_analysis SET has_me = 0 WHERE has_me = 1")
    suspend fun clearHasMe(): Int

    @Query("SELECT COUNT(*) FROM photo_analysis a JOIN photos p ON p.id = a.photo_id WHERE a.has_me = 1 AND p.missing = 0")
    fun observeMeCount(): Flow<Int>

    // --- Ereignisse --------------------------------------------------------------

    @Query(
        "SELECT COUNT(*) FROM photos p WHERE p.event_id = :eventId AND p.missing = 0 " +
            "AND p.analysis_state = 'PENDING' AND $ELIGIBLE",
    )
    suspend fun countPendingForEvent(eventId: Long, cutoff: Long): Int
}
