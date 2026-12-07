package app.postbuddy.desktop

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import app.postbuddy.analysis.Box
import app.postbuddy.analysis.FaceIdentity
import app.postbuddy.platform.DecodedImage
import app.postbuddy.platform.FaceEmbedder
import app.postbuddy.platform.FaceEmbedding
import app.postbuddy.platform.IdentityFace
import app.postbuddy.platform.ImageEmbedder
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.nio.FloatBuffer
import kotlin.math.sqrt

/*
 * Dieselben Modelle wie auf Android (.tflite), einmalig nach ONNX umgewandelt und
 * geprüft (Kosinus ≥ 0,9999998, siehe spike/mac). ONNX Runtime nutzt auf dem Mac Core ML.
 */

private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }

private fun session(resource: String): OrtSession {
    val bytes = DesktopImageEmbedder::class.java.getResourceAsStream(resource)?.use { it.readBytes() }
        ?: error("Modell fehlt: $resource")
    val options = OrtSession.SessionOptions()
    runCatching { options.addCoreML() } // nur auf dem Mac verfügbar; sonst CPU
    return env.createSession(bytes, options)
}

/** Bild-Embedding (MobileNet V3, 1280 Werte, L2-normiert) wie MediaPipe ImageEmbedder. */
class DesktopImageEmbedder : ImageEmbedder {
    private val session = session("/models/mobilenet_v3_large_embedder.onnx")
    private val inputName = session.inputNames.first()

    override fun embed(image: DecodedImage): FloatArray {
        val img = DesktopPhotoDecoder.scale(image.image, SIDE, SIDE)
        val data = FloatArray(SIDE * SIDE * 3)
        val px = img.getRGB(0, 0, SIDE, SIDE, null, 0, SIDE)
        for (i in px.indices) {
            val p = px[i]
            data[3 * i] = ((p shr 16) and 0xFF) / 255f
            data[3 * i + 1] = ((p shr 8) and 0xFF) / 255f
            data[3 * i + 2] = (p and 0xFF) / 255f
        }
        OnnxTensor.createTensor(env, FloatBuffer.wrap(data), longArrayOf(1, SIDE.toLong(), SIDE.toLong(), 3)).use { t ->
            session.run(mapOf(inputName to t)).use { res ->
                @Suppress("UNCHECKED_CAST")
                val v = (res[0].value as Array<FloatArray>)[0]
                var n = 0.0
                for (x in v) n += x * x
                val norm = sqrt(n).toFloat().takeIf { it > 0f } ?: 1f
                return FloatArray(v.size) { v[it] / norm }
            }
        }
    }

    override fun close() = session.close()

    private companion object {
        const val SIDE = 224
    }
}

/** MobileFaceNet ("Das bin ich"): Gesicht ausrichten wie auf Android, 128 Werte. */
class DesktopFaceEmbedder : FaceEmbedder {
    private val session = session("/models/mobile_facenet.onnx")
    private val names = session.inputNames.toList() // img1, img2: zwei Gesichter je Lauf

    override fun embed(image: DecodedImage, faces: List<IdentityFace>): List<FaceEmbedding> {
        if (faces.isEmpty()) return emptyList()
        val src = image.image
        val aligned = faces.map { align(src, FaceIdentity.orderLandmarks(it.landmarks)) }
        val results = ArrayList<FaceEmbedding>(aligned.size)
        for (start in aligned.indices step 2) {
            val a = aligned[start]
            val b = aligned.getOrElse(start + 1) { a }
            val shape = longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong())
            OnnxTensor.createTensor(env, FloatBuffer.wrap(planes(a)), shape).use { ta ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(planes(b)), shape).use { tb ->
                    session.run(mapOf(names[0] to ta, names[1] to tb)).use { res ->
                        @Suppress("UNCHECKED_CAST")
                        val out = res[0].value as Array<FloatArray>
                        results += FaceEmbedding(FaceIdentity.normalize(out[0]), thumbnail(src, faces[start].box))
                        if (start + 1 < aligned.size) {
                            results += FaceEmbedding(FaceIdentity.normalize(out[1]), thumbnail(src, faces[start + 1].box))
                        }
                    }
                }
            }
        }
        return results
    }

    private fun align(source: BufferedImage, points: FloatArray): BufferedImage {
        val (a, b, tx, ty) = FaceIdentity.similarity(points, FaceIdentity.REFERENCE).toList()
        val m = AffineTransform(a.toDouble(), b.toDouble(), -b.toDouble(), a.toDouble(), tx.toDouble(), ty.toDouble())
        val out = BufferedImage(SIDE, SIDE, BufferedImage.TYPE_INT_RGB)
        out.createGraphics().apply {
            color = Color.BLACK
            fillRect(0, 0, SIDE, SIDE)
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(source, m, null)
            dispose()
        }
        return out
    }

    private fun planes(face: BufferedImage): FloatArray {
        val plane = SIDE * SIDE
        val px = face.getRGB(0, 0, SIDE, SIDE, null, 0, SIDE)
        val out = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val p = px[i]
            out[i] = ((p shr 16) and 0xFF) / 255f
            out[plane + i] = ((p shr 8) and 0xFF) / 255f
            out[2 * plane + i] = (p and 0xFF) / 255f
        }
        return out
    }

    private fun thumbnail(source: BufferedImage, box: Box): ByteArray {
        val w = box.right - box.left
        val h = box.bottom - box.top
        val side = (maxOf(w, h) * THUMB_CONTEXT).toInt().coerceAtMost(minOf(source.width, source.height)).coerceAtLeast(1)
        val cx = (box.left + box.right) / 2
        val cy = (box.top + box.bottom) / 2 - h / 10
        val x = (cx - side / 2).coerceIn(0, source.width - side)
        val y = (cy - side / 2).coerceIn(0, source.height - side)
        val crop = source.getSubimage(x, y, side, side)
        val scaled = if (side > THUMB_SIDE) DesktopPhotoDecoder.scale(crop, THUMB_SIDE, THUMB_SIDE) else crop
        return DesktopPhotoDecoder.encodeJpeg(scaled, 85)
    }

    override fun close() = session.close()

    private companion object {
        const val SIDE = FaceIdentity.ALIGNED_SIDE
        const val THUMB_SIDE = 160
        const val THUMB_CONTEXT = 1.6f
    }
}
