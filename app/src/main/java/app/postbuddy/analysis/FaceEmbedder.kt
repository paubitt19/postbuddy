package app.postbuddy.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import org.tensorflow.lite.Interpreter
import java.io.ByteArrayOutputStream
import app.postbuddy.platform.DecodedImage
import app.postbuddy.platform.FaceEmbedding
import app.postbuddy.platform.IdentityFace
import app.postbuddy.platform.FaceEmbedder as FaceEmbedderPort
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Gesichts-Embeddings mit MobileFaceNet (LiteRT, ~4 MB, in der APK,
 * Apache 2.0). Jedes Gesicht wird anhand von Augen und Mundwinkeln auf
 * 112×112 Pixel ausgerichtet; das Modell liefert dann 128 Zahlen, die die
 * Person beschreiben (nicht das Foto).
 *
 * Das Modell nimmt zwei Gesichter pro Aufruf (Eingänge img1/img2,
 * NCHW, RGB 0..1) und gibt zwei Embeddings zurück.
 */
class FaceEmbedder(context: Context) : FaceEmbedderPort {

    private val interpreter: Interpreter = Interpreter(
        loadModel(context),
        Interpreter.Options().setNumThreads(2),
    )
    private val inputs = Array(2) {
        ByteBuffer.allocateDirect(4 * 3 * SIDE * SIDE).order(ByteOrder.nativeOrder())
    }
    private val output = Array(2) { FloatArray(EMBEDDING_SIZE) }
    private val pixels = IntArray(SIDE * SIDE)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    override fun embed(image: DecodedImage, faces: List<IdentityFace>): List<FaceEmbedding> = embed(image.bitmap, faces)

    fun embed(source: Bitmap, faces: List<IdentityFace>): List<FaceEmbedding> {
        if (faces.isEmpty()) return emptyList()
        val aligned = faces.map { align(source, FaceIdentity.orderLandmarks(it.landmarks)) }
        try {
            val results = ArrayList<FaceEmbedding>(aligned.size)
            for (start in aligned.indices step 2) {
                val a = aligned[start]
                val b = aligned.getOrElse(start + 1) { a }
                fill(inputs[0], a)
                fill(inputs[1], b)
                interpreter.runForMultipleInputsOutputs(
                    arrayOf<Any>(inputs[0], inputs[1]),
                    mapOf(0 to output),
                )
                results += FaceEmbedding(FaceIdentity.normalize(output[0]), thumbnail(source, faces[start].box))
                if (start + 1 < aligned.size) {
                    results += FaceEmbedding(FaceIdentity.normalize(output[1]), thumbnail(source, faces[start + 1].box))
                }
            }
            return results
        } finally {
            aligned.forEach { it.recycle() }
        }
    }

    private fun align(source: Bitmap, points: FloatArray): Bitmap {
        val (a, b, tx, ty) = FaceIdentity.similarity(points, FaceIdentity.REFERENCE).toList()
        val m = Matrix().apply { setValues(floatArrayOf(a, -b, tx, b, a, ty, 0f, 0f, 1f)) }
        val out = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.BLACK)
            drawBitmap(source, m, paint)
        }
        return out
    }

    /** RGB 0..1, Kanäle nacheinander (NCHW); Normalisierung macht das Modell selbst. */
    private fun fill(buffer: ByteBuffer, face: Bitmap) {
        face.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
        buffer.rewind()
        val fb = buffer.asFloatBuffer()
        val plane = SIDE * SIDE
        for (i in 0 until plane) {
            val p = pixels[i]
            fb.put(i, ((p shr 16) and 0xFF) / 255f)
            fb.put(plane + i, ((p shr 8) and 0xFF) / 255f)
            fb.put(2 * plane + i, (p and 0xFF) / 255f)
        }
        buffer.rewind()
    }

    /**
     * Vorschaubild für die Auswahl "Das bin ich": ein gerader, quadratischer
     * Ausschnitt um das Gesicht mit etwas Haar und Hals – so erkennt man sich
     * selbst viel leichter als im (gedrehten, gepolsterten) Modell-Eingabebild.
     */
    private fun thumbnail(source: Bitmap, box: Box): ByteArray {
        val w = box.right - box.left
        val h = box.bottom - box.top
        val side = (maxOf(w, h) * THUMB_CONTEXT).toInt()
            .coerceAtMost(minOf(source.width, source.height))
            .coerceAtLeast(1)
        val cx = (box.left + box.right) / 2
        val cy = (box.top + box.bottom) / 2 - h / 10 // etwas nach oben: Haare statt Hals
        val x = (cx - side / 2).coerceIn(0, source.width - side)
        val y = (cy - side / 2).coerceIn(0, source.height - side)
        val crop = Bitmap.createBitmap(source, x, y, side, side)
        val scaled = if (side > THUMB_SIDE) Bitmap.createScaledBitmap(crop, THUMB_SIDE, THUMB_SIDE, true) else crop
        try {
            return ByteArrayOutputStream(8_000).use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it); it.toByteArray() }
        } finally {
            if (scaled !== crop) scaled.recycle()
            if (crop !== source) crop.recycle()
        }
    }

    override fun close() = interpreter.close()

    companion object {
        const val MODEL_ASSET = "models/mobile_facenet.tflite"
        const val EMBEDDING_SIZE = 128
        private const val THUMB_SIDE = 160
        /** Ausschnitt = Gesichtsrechteck × diesem Faktor. */
        private const val THUMB_CONTEXT = 1.6f
        private const val SIDE = FaceIdentity.ALIGNED_SIDE

        private fun loadModel(context: Context): ByteBuffer =
            context.assets.openFd(MODEL_ASSET).use { fd ->
                FileInputStream(fd.fileDescriptor).channel.use { ch ->
                    ch.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                }
            }
    }
}
