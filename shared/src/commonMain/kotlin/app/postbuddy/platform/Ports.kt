package app.postbuddy.platform

import app.postbuddy.analysis.Box
import app.postbuddy.analysis.FaceStats
import app.postbuddy.data.db.PhotoEntity
import java.io.Closeable

/*
 * Plattform-Bausteine. Gemeinsamer Code (Analyse, KI, Posts) kennt nur diese
 * Schnittstellen; Android (ML Kit, MediaPipe, Bitmap) und Mac (Apple Vision,
 * ONNX Runtime, ImageIO) liefern je eine Umsetzung.
 */

/** Ein dekodiertes, auf [width]×[height] verkleinertes Foto. [native] ist die Plattform-Form (Android: Bitmap). */
class DecodedImage(
    val width: Int,
    val height: Int,
    val originalWidth: Int,
    val originalHeight: Int,
    /** Aufnahmezeit aus EXIF, sonst null. */
    val capturedAt: Long?,
    /** RAW-Datei, analysiert wurde ihre eingebettete Vorschau. */
    val fromRawPreview: Boolean,
    val native: Any,
)

/** Fotos laden (verkleinert, gedreht nach EXIF) und in Pixel oder JPEG umwandeln. */
interface PhotoDecoder {
    fun load(photo: PhotoEntity, maxSide: Int): DecodedImage
    /** ARGB-Pixel, zeilenweise. */
    fun pixels(image: DecodedImage): IntArray
    fun jpeg(image: DecodedImage, quality: Int): ByteArray
    /** Speicher freigeben (Android: Bitmap.recycle). */
    fun release(image: DecodedImage)
}

/** Ein Gesicht für die Wiedererkennung: Rahmen und vier Landmarken (Augen, Mundwinkel) als x,y-Paare. */
class IdentityFace(val box: Box, val landmarks: FloatArray)

class FaceDetection(val stats: FaceStats, val identityFaces: List<IdentityFace>)

interface FaceDetector : Closeable {
    suspend fun analyze(image: DecodedImage): FaceDetection
}

/** Bild-Embedding für Serien und ähnliche Motive. */
interface ImageEmbedder : Closeable {
    fun embed(image: DecodedImage): FloatArray
}

class FaceEmbedding(val embedding: FloatArray, val thumbnailJpeg: ByteArray)

/** Gesichts-Embedding ("Das bin ich"). */
interface FaceEmbedder : Closeable {
    fun embed(image: DecodedImage, faces: List<IdentityFace>): List<FaceEmbedding>
}

/** Vorschaubilder von RAW-Fotos ablegen (die Galerie zeigt sie statt der RAW-Datei). */
interface RawPreviewSink {
    fun save(photoId: Long, image: DecodedImage)
}

/** Hintergrund-Arbeit anstoßen (Android: WorkManager, Mac: Job-Warteschlange der App). */
interface BackgroundJobs {
    suspend fun requestAnalysis(manual: Boolean)
    suspend fun requestScan()
    fun ensureBackgroundWatching()
}

/** Ereignis-Ordner verwalten (Android: Storage Access Framework, Mac: normale Ordner). [folder] ist URI bzw. Pfad. */
interface EventFolders {
    suspend fun addEvent(folder: String): Long
    suspend fun removeEvent(eventId: Long)
    /** Früheren einzelnen Fotoordner in ein Ereignis umwandeln (nur Android, ab 0.1.13). */
    suspend fun migrateLegacyFolder()
}
