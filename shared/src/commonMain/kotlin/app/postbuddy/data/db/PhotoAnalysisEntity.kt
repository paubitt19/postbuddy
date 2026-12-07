package app.postbuddy.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Ergebnis der technischen Analyse eines Fotos (Etappe 2).
 *
 * Rohmesswerte UND daraus berechnete Scores werden gespeichert: Ändern sich
 * die Bewertungsregeln (scoring_version), werden nur die Scores neu berechnet.
 */
@Entity(
    tableName = "photo_analysis",
    foreignKeys = [
        ForeignKey(
            entity = PhotoEntity::class,
            parentColumns = ["id"],
            childColumns = ["photo_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("group_id"), Index("captured_at")],
)
data class PhotoAnalysisEntity(
    @PrimaryKey @ColumnInfo(name = "photo_id") val photoId: Long,
    @ColumnInfo(name = "analyzed_at") val analyzedAt: Long,
    /** Version der Bild-Pipeline (Dekodierung, Modelle). */
    @ColumnInfo(name = "analyzer_version") val analyzerVersion: Int,
    @ColumnInfo(name = "scoring_version") val scoringVersion: Int,
    /** Aufnahmezeit laut EXIF, sonst Dateidatum. */
    @ColumnInfo(name = "captured_at") val capturedAt: Long,
    /** Originalgröße in Pixeln (soweit bekannt). */
    val width: Int,
    val height: Int,

    // --- Rohmesswerte ------------------------------------------------------
    /** Kantenschärfe (siehe RawMetrics.edgeRatio); −1 = nicht gemessen (vor Version 2). */
    @ColumnInfo(name = "edge_ratio", defaultValue = "-1") val edgeRatio: Float,
    @ColumnInfo(name = "sharpness_raw") val sharpnessRaw: Float,
    @ColumnInfo(name = "sharpness_global_raw") val sharpnessGlobalRaw: Float,
    @ColumnInfo(name = "highlights_clipped") val highlightsClipped: Float,
    @ColumnInfo(name = "shadows_crushed") val shadowsCrushed: Float,
    @ColumnInfo(name = "mean_luma") val meanLuma: Float,
    @ColumnInfo(name = "noise_sigma") val noiseSigma: Float,
    @ColumnInfo(name = "mean_r") val meanR: Float,
    @ColumnInfo(name = "mean_g") val meanG: Float,
    @ColumnInfo(name = "mean_b") val meanB: Float,
    @ColumnInfo(name = "mean_saturation") val meanSaturation: Float,
    @ColumnInfo(name = "face_count") val faceCount: Int,
    @ColumnInfo(name = "closed_eyes_count") val closedEyesCount: Int,
    @ColumnInfo(name = "max_smile") val maxSmile: Float?,
    @ColumnInfo(name = "largest_face_area") val largestFaceArea: Float,
    @ColumnInfo(name = "from_raw_preview") val fromRawPreview: Boolean,
    @ColumnInfo(name = "face_highlights_clipped") val faceHighlightsClipped: Float? = null,
    @ColumnInfo(name = "face_mean_luma") val faceMeanLuma: Float? = null,
    /** Diagnose der Augen-Erkennung: kleinste Augen-offen-Wahrscheinlichkeit … */
    @ColumnInfo(name = "eye_open_min") val eyeOpenMin: Float? = null,
    /** … und die Kopfneigung dieses Gesichts in Grad (negativ = nach unten). */
    @ColumnInfo(name = "head_pitch") val headPitch: Float? = null,

    // --- Scores 0..1 -------------------------------------------------------
    @ColumnInfo(name = "sharpness_score") val sharpnessScore: Float,
    @ColumnInfo(name = "exposure_score") val exposureScore: Float,
    @ColumnInfo(name = "noise_score") val noiseScore: Float,
    @ColumnInfo(name = "technical_score") val technicalScore: Float,
    /** Bitmaske aus [app.postbuddy.analysis.TechFlags]. */
    val flags: Int,
    /**
     * Gesamtwert 0..1: Technik + KI-Urteil (siehe AiScoring); ohne KI-Urteil
     * gleich dem technischen Score. Galerie und Serien sortieren danach.
     */
    @ColumnInfo(name = "final_score", defaultValue = "-1") val finalScore: Float = -1f,
    /** Du bist auf dem Foto ("Das bin ich") → Bonus beim Sortieren, siehe AiScoring.rankScore. */
    @ColumnInfo(name = "has_me", defaultValue = "0") val hasMe: Boolean = false,

    /** Bild-Embedding (float32, L2-normalisiert) für Serien und später das Lernen. */
    val embedding: ByteArray,

    // --- Serien/Duplikate --------------------------------------------------
    /** ID des besten Fotos der Serie (bei Einzelbildern die eigene ID). */
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "is_group_best") val isGroupBest: Boolean = true,
    @ColumnInfo(name = "group_size") val groupSize: Int = 1,
)

/** Foto + (optionale) Analyse, für Galerie und Detailansicht. */
data class PhotoWithAnalysis(
    @Embedded val photo: PhotoEntity,
    @Embedded(prefix = "a_") val analysis: AnalysisSummary?,
)

/** Die für Listen nötigen Analysefelder (ohne Embedding). */
data class AnalysisSummary(
    @ColumnInfo(name = "photo_id") val photoId: Long,
    @ColumnInfo(name = "captured_at") val capturedAt: Long,
    @ColumnInfo(name = "technical_score") val technicalScore: Float,
    @ColumnInfo(name = "final_score") val finalScore: Float,
    @ColumnInfo(name = "has_me") val hasMe: Boolean,
    /** Hat ein gültiges KI-Urteil; sonst ist [finalScore] nur die Technik-Note. */
    val rated: Boolean,
    val flags: Int,
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "is_group_best") val isGroupBest: Boolean,
    @ColumnInfo(name = "group_size") val groupSize: Int,
)

/** Projektion für die Serien-Gruppierung. */
data class GroupingRow(
    @ColumnInfo(name = "photo_id") val photoId: Long,
    @ColumnInfo(name = "captured_at") val capturedAt: Long,
    @ColumnInfo(name = "final_score") val finalScore: Float,
    @ColumnInfo(name = "has_me") val hasMe: Boolean,
    val embedding: ByteArray,
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "is_group_best") val isGroupBest: Boolean,
    @ColumnInfo(name = "group_size") val groupSize: Int,
    /** Hat ein gültiges KI-Urteil. */
    val rated: Boolean,
)

/** Zähler für die Startseite. */
data class AnalysisCounts(
    val analyzed: Int,
    val pending: Int,
    val failed: Int,
    val skipped: Int,
    /** Fotos, die als schwächere Serienbilder ausgeblendet sind. */
    @ColumnInfo(name = "hidden_in_series") val hiddenInSeries: Int,
)
