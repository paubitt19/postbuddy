package app.postbuddy.analysis

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder
import app.postbuddy.platform.DecodedImage
import app.postbuddy.platform.ImageEmbedder as ImageEmbedderPort

/**
 * Berechnet ein Bild-Embedding mit MediaPipe (MobileNet V3 Large, in der APK).
 * Ein Embedding ist ein Zahlenvektor, der den Bildinhalt beschreibt: Ähnliche
 * Bilder haben ähnliche Vektoren. Verwendet für Serien/Duplikate und ab
 * Etappe 6 für das persönliche Geschmacksmodell.
 */
class EmbeddingExtractor(context: Context) : ImageEmbedderPort {

    private val embedder: ImageEmbedder = ImageEmbedder.createFromOptions(
        context,
        ImageEmbedder.ImageEmbedderOptions.builder()
            .setBaseOptions(
                BaseOptions.builder()
                    .setModelAssetPath(MODEL_ASSET)
                    .setDelegate(Delegate.CPU) // klein genug; GPU lohnt den Start-Overhead nicht
                    .build(),
            )
            .setRunningMode(RunningMode.IMAGE)
            .setL2Normalize(true) // → Skalarprodukt = Kosinus-Ähnlichkeit
            .setQuantize(false)
            .build(),
    )

    override fun embed(image: DecodedImage): FloatArray = embed(image.bitmap)

    fun embed(bitmap: Bitmap): FloatArray {
        val result = embedder.embed(BitmapImageBuilder(bitmap).build())
        return result.embeddingResult().embeddings().first().floatEmbedding()
    }

    override fun close() = embedder.close()

    companion object {
        const val MODEL_ASSET = "models/mobilenet_v3_large_embedder.tflite"
    }
}
