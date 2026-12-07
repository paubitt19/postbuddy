package app.postbuddy.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import app.postbuddy.data.folder.ImageKind

/** Verarbeitungsstand eines Fotos in der Analyse-Pipeline (ab Etappe 2 genutzt). */
enum class AnalysisState { PENDING, DONE, FAILED, SKIPPED }

/**
 * Ein im Fotoordner gefundenes Bild. Wir speichern nur Verweise und
 * Metadaten – niemals das Original selbst.
 */
@Entity(
    tableName = "photos",
    foreignKeys = [
        ForeignKey(
            entity = EventEntity::class,
            parentColumns = ["id"],
            childColumns = ["event_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["document_uri"], unique = true), Index("event_id")],
)
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** SAF-Dokument-URI (content://…), stabil solange die Datei existiert. */
    @ColumnInfo(name = "document_uri") val documentUri: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "kind") val kind: ImageKind,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    /** Änderungszeitpunkt der Datei laut Provider (epoch millis). */
    @ColumnInfo(name = "last_modified") val lastModified: Long,
    /** Wann PostBuddy die Datei zum ersten Mal gesehen hat. */
    @ColumnInfo(name = "discovered_at") val discoveredAt: Long,
    @ColumnInfo(name = "analysis_state") val analysisState: AnalysisState = AnalysisState.PENDING,
    /**
     * true, wenn die Datei beim letzten Scan nicht mehr gefunden wurde.
     * Wir löschen solche Einträge nicht, damit Lern- und Post-Historie
     * (spätere Etappen) erhalten bleiben.
     */
    @ColumnInfo(name = "missing") val missing: Boolean = false,
    /**
     * true = beim ersten Scan nach der Ordnerwahl gefunden (Altbestand).
     * Altbestand wird nur im eingestellten Zeitraum analysiert, neue Fotos immer.
     * Der SQL-Standardwert 1 gilt nur für die Migration: Alle vor Etappe 2
     * gefundenen Fotos sind Altbestand.
     */
    @ColumnInfo(name = "initial_import", defaultValue = "1") val initialImport: Boolean = false,
    /** Fehlermeldung der letzten fehlgeschlagenen Analyse (zur Diagnose). */
    @ColumnInfo(name = "analysis_error") val analysisError: String? = null,
    /** Zu welchem Ereignis (Ordner) das Foto gehört. */
    @ColumnInfo(name = "event_id") val eventId: Long? = null,
)

/** Schlanke Projektion für den Abgleich beim Scan. */
data class PhotoIndexRow(
    val id: Long,
    @ColumnInfo(name = "document_uri") val documentUri: String,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "last_modified") val lastModified: Long,
    val missing: Boolean,
    @ColumnInfo(name = "event_id") val eventId: Long?,
)

data class KindCount(val kind: ImageKind, val count: Int)
