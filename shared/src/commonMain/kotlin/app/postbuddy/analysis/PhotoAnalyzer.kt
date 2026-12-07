package app.postbuddy.analysis

import app.postbuddy.data.db.PhotoAnalysisEntity
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.db.PhotoFaceEntity
import app.postbuddy.platform.FaceDetector
import app.postbuddy.platform.FaceEmbedder
import app.postbuddy.platform.ImageEmbedder
import app.postbuddy.platform.PhotoDecoder
import app.postbuddy.platform.RawPreviewSink
import java.io.Closeable

/** Das Format wird nicht unterstützt (z. B. RAW ohne eingebettete Vorschau). */
class UnsupportedImageException(message: String) : Exception(message)

/**
 * Technische Analyse eines Fotos, komplett auf dem Gerät: laden, Gesichter,
 * Messwerte, Score, Bild- und Gesichts-Embeddings. Die Plattform liefert nur
 * die Bausteine (Laden, Gesichtserkennung, Embedder).
 */
class PhotoAnalyzer(
    private val decoder: PhotoDecoder,
    private val faces: FaceDetector,
    private val embedder: ImageEmbedder,
    private val faceEmbedder: FaceEmbedder,
    private val rawPreviews: RawPreviewSink,
) : Closeable {

    class Result(val analysis: PhotoAnalysisEntity, val faces: List<PhotoFaceEntity>)

    suspend fun analyze(photo: PhotoEntity): Result {
        val image = decoder.load(photo, ANALYSIS_SIDE)
        try {
            val pixels = decoder.pixels(image)

            // Gesichter zuerst: ihre Position fließt in die Belichtungsmessung ein.
            val faceResult = faces.analyze(image)
            val faceStats = faceResult.stats
            val metrics = TechnicalMetrics.compute(pixels, image.width, image.height, faceStats.boxes)
            val embedding = embedder.embed(image)
            val score = TechnicalScoring.score(metrics, faceStats, image.fromRawPreview)

            if (image.fromRawPreview) rawPreviews.save(photo.id, image)

            val identityFaces = faceResult.identityFaces
            val faceEmbeddings = faceEmbedder.embed(image, identityFaces)
            val faceEntities = identityFaces.zip(faceEmbeddings) { f, e ->
                PhotoFaceEntity(
                    photoId = photo.id,
                    boxLeft = f.box.left,
                    boxTop = f.box.top,
                    boxRight = f.box.right,
                    boxBottom = f.box.bottom,
                    embedding = EmbeddingCodec.encode(e.embedding),
                    thumbnail = e.thumbnailJpeg,
                )
            }

            val analysis = PhotoAnalysisEntity(
                photoId = photo.id,
                analyzedAt = System.currentTimeMillis(),
                analyzerVersion = ANALYZER_VERSION,
                scoringVersion = TechnicalScoring.VERSION,
                capturedAt = image.capturedAt ?: photo.lastModified,
                width = image.originalWidth,
                height = image.originalHeight,
                edgeRatio = metrics.edgeRatio,
                sharpnessRaw = metrics.sharpness,
                sharpnessGlobalRaw = metrics.sharpnessGlobal,
                highlightsClipped = metrics.highlightsClipped,
                shadowsCrushed = metrics.shadowsCrushed,
                meanLuma = metrics.meanLuma,
                noiseSigma = metrics.noiseSigma,
                meanR = metrics.meanR,
                meanG = metrics.meanG,
                meanB = metrics.meanB,
                meanSaturation = metrics.meanSaturation,
                faceCount = faceStats.faceCount,
                closedEyesCount = faceStats.closedEyesCount,
                maxSmile = faceStats.maxSmile,
                largestFaceArea = faceStats.largestFaceArea,
                fromRawPreview = image.fromRawPreview,
                faceHighlightsClipped = metrics.faceHighlightsClipped,
                faceMeanLuma = metrics.faceMeanLuma,
                eyeOpenMin = faceStats.minEyeOpen,
                headPitch = faceStats.headPitch,
                sharpnessScore = score.sharpness,
                exposureScore = score.exposure,
                noiseScore = score.noise,
                technicalScore = score.total,
                flags = score.flags,
                embedding = EmbeddingCodec.encode(embedding),
                groupId = photo.id,
            )
            return Result(analysis, faceEntities)
        } finally {
            decoder.release(image)
        }
    }

    override fun close() {
        faces.close()
        embedder.close()
        faceEmbedder.close()
    }

    companion object {
        /** Erhöhen, wenn sich die Messung ändert → betroffene Fotos werden neu analysiert. */
        const val ANALYZER_VERSION = 4

        /** Lange Bildseite für die Analyse. */
        const val ANALYSIS_SIDE = 1024
    }
}
