package app.postbuddy.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Ein Gesicht auf einem Foto, für "Das bin ich": wo es ist, ein Embedding
 * (wer es ist) und ein kleines, ausgerichtetes Vorschaubild für die Auswahl.
 * Bleibt ausschließlich auf dem Gerät.
 */
@Entity(
    tableName = "photo_face",
    foreignKeys = [
        ForeignKey(
            entity = PhotoEntity::class,
            parentColumns = ["id"],
            childColumns = ["photo_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("photo_id")],
)
data class PhotoFaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "photo_id") val photoId: Long,
    /** Gesichtsrechteck im Analysebild (≈1024 px lange Seite). */
    @ColumnInfo(name = "box_left") val boxLeft: Int,
    @ColumnInfo(name = "box_top") val boxTop: Int,
    @ColumnInfo(name = "box_right") val boxRight: Int,
    @ColumnInfo(name = "box_bottom") val boxBottom: Int,
    /** MobileFaceNet-Embedding (128 × float32, L2-normalisiert). */
    val embedding: ByteArray,
    /** Vorschaubild: gerader, quadratischer Ausschnitt um das Gesicht (JPEG, 160 px). */
    val thumbnail: ByteArray,
) {
    val sizePx: Int get() = boxRight - boxLeft
}

/** Gesicht ohne Vorschaubild – zum Gruppieren und Abgleichen. */
data class FaceEmbeddingRow(
    val id: Long,
    @ColumnInfo(name = "photo_id") val photoId: Long,
    @ColumnInfo(name = "size_px") val sizePx: Int,
    val embedding: ByteArray,
)

data class FaceThumbnailRow(
    val id: Long,
    val thumbnail: ByteArray,
)
