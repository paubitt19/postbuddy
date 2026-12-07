package app.postbuddy.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * Urteil des lokalen Bild-Sprachmodells über ein Foto (Etappe 3).
 * Eigene Tabelle, damit eine technische Neu-Analyse das (teure) KI-Urteil
 * nicht verwirft.
 */
@Entity(
    tableName = "photo_ai",
    foreignKeys = [
        ForeignKey(
            entity = PhotoEntity::class,
            parentColumns = ["id"],
            childColumns = ["photo_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class PhotoAiEntity(
    @PrimaryKey @ColumnInfo(name = "photo_id") val photoId: Long,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    /** [app.postbuddy.ai.AiPrompt.VERSION] zum Zeitpunkt der Bewertung. */
    @ColumnInfo(name = "ai_version") val aiVersion: Int,
    val model: String,
    /** "GPU" oder "CPU". */
    val backend: String,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    /** false = Bewertung gescheitert (Fehler in [error]); wird nicht endlos wiederholt. */
    val ok: Boolean,
    val error: String? = null,
    // Noten 1..10 (0 bei Fehlern)
    val aesthetic: Float = 0f,
    val composition: Float = 0f,
    val light: Float = 0f,
    val moment: Float = 0f,
    val hook: Float = 0f,
    @ColumnInfo(name = "flaws_intentional") val flawsIntentional: Boolean = false,
    val subject: String = "",
    /** Komma-getrennt. */
    val tags: String = "",
    val caption: String = "",
    /** Leerzeichen-getrennt, ohne #. */
    val hashtags: String = "",
    val reason: String = "",
    /** Sprachcode der Texte ("de"/"en"). */
    val language: String = "",
    /** Gekürzte Rohantwort des Modells (Fehlersuche). */
    @ColumnInfo(name = "raw_response") val rawResponse: String? = null,
)

/** Projektion für die Auswahl der KI-Kandidaten. */
data class AiCandidateRow(
    @ColumnInfo(name = "photo_id") val photoId: Long,
    @ColumnInfo(name = "group_id") val groupId: Long,
    @ColumnInfo(name = "technical_score") val technicalScore: Float,
    @ColumnInfo(name = "captured_at") val capturedAt: Long,
    @ColumnInfo(name = "has_me") val hasMe: Boolean,
    @ColumnInfo(name = "is_group_best") val isGroupBest: Boolean,
    /** Mit aktueller Prompt-Version bewertet oder dabei gescheitert. */
    val done: Boolean,
    /** Mit aktueller Prompt-Version erfolgreich bewertet. */
    val rated: Boolean,
)
