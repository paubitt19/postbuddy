package app.postbuddy.desktop

import app.postbuddy.analysis.Box
import app.postbuddy.analysis.FaceStats
import app.postbuddy.platform.DecodedImage
import app.postbuddy.platform.FaceDetection
import app.postbuddy.platform.FaceDetector
import app.postbuddy.platform.IdentityFace
import app.postbuddy.platform.Log
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import kotlin.math.abs
import kotlin.math.max

/**
 * Gesichter mit Apple Vision über den Hilfsprozess `postbuddy-vision` (Swift, liegt in
 * der App). Fehlt er (z. B. beim Entwickeln unter Linux), gibt es keine Gesichter.
 *
 * Gleiche Regeln wie FaceAnalyzer auf Android. Die Umrechnung der Augen-Offenheit
 * (Höhe/Breite der Augenkontur → 0..1) ist vorläufig und wird an echten Fotos kalibriert.
 */
class DesktopFaceDetector(private val helper: File?) : FaceDetector {
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null
    private var warned = false

    override suspend fun analyze(image: DecodedImage): FaceDetection {
        val faces = detect(image) ?: return FaceDetection(FaceStats.NONE, emptyList())
        return FaceDetection(stats(image, faces), identityFaces(faces))
    }

    private class VisionFace(
        val box: Box,
        val yaw: Float,
        val pitch: Float?,
        val eyeOpen: Float?,
        val landmarks: FloatArray?,
    )

    @Synchronized
    private fun detect(image: DecodedImage): List<VisionFace>? {
        if (helper == null || !helper.canExecute()) {
            if (!warned) Log.w(TAG, "Vision-Hilfsprogramm fehlt, keine Gesichtserkennung").also { warned = true }
            return null
        }
        val tmp = File.createTempFile("pb-face-", ".jpg")
        try {
            tmp.writeBytes(DesktopPhotoDecoder.encodeJpeg(image.image, 92))
            val line = request(tmp.absolutePath) ?: return null
            val json = JsonParser.parseString(line).asJsonObject
            if (json.has("error")) {
                Log.w(TAG, "Vision: ${json["error"].asString}")
                return emptyList()
            }
            return json["faces"].asJsonArray.map { parse(it.asJsonObject) }
        } catch (e: Exception) {
            Log.w(TAG, "Vision-Hilfsprogramm fehlgeschlagen", e)
            stop()
            return null
        } finally {
            tmp.delete()
        }
    }

    private fun request(path: String): String? {
        if (process?.isAlive != true) start()
        val w = writer ?: return null
        w.write(path)
        w.newLine()
        w.flush()
        return reader?.readLine()
    }

    private fun start() {
        val p = ProcessBuilder(helper!!.absolutePath).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        process = p
        writer = p.outputStream.bufferedWriter()
        reader = p.inputStream.bufferedReader()
    }

    private fun stop() {
        runCatching { process?.destroy() }
        process = null
        writer = null
        reader = null
    }

    private fun parse(o: JsonObject): VisionFace {
        fun d(key: String) = if (o.has(key)) o[key].asFloat else null
        fun pt(key: String) = if (o.has(key)) o[key].asJsonArray.let { floatArrayOf(it[0].asFloat, it[1].asFloat) } else null
        val x = d("x")!!; val y = d("y")!!; val w = d("w")!!; val h = d("h")!!
        val open = listOfNotNull(d("leftOpen"), d("rightOpen")).takeIf { it.size == 2 }?.average()?.toFloat()
        val points = listOf(pt("leftEye"), pt("rightEye"), pt("mouthLeft"), pt("mouthRight"))
        return VisionFace(
            box = Box(x.toInt(), y.toInt(), (x + w).toInt(), (y + h).toInt()),
            yaw = d("yaw") ?: 0f,
            // Vision: positiv = Kopf nach unten geneigt; ML Kit (Android): positiv = nach oben.
            pitch = d("pitch")?.let { -it },
            eyeOpen = open?.let { ((it - OPEN_RATIO_CLOSED) / (OPEN_RATIO_OPEN - OPEN_RATIO_CLOSED)).coerceIn(0f, 1f) },
            landmarks = if (points.all { it != null }) FloatArray(8) { i -> points[i / 2]!![i % 2] } else null,
        )
    }

    private fun stats(image: DecodedImage, faces: List<VisionFace>): FaceStats {
        val imageArea = image.width.toFloat() * image.height
        fun area(f: VisionFace) = (f.box.right - f.box.left).toFloat() * (f.box.bottom - f.box.top)
        val prominent = faces.filter { area(it) / imageArea >= PROMINENT_AREA }
        if (prominent.isEmpty()) return FaceStats.NONE
        val withEyes = prominent.filter { it.eyeOpen != null }
        val closed = withEyes.count { f ->
            f.eyeOpen!! < EYES_CLOSED_BELOW && abs(f.yaw) <= MAX_YAW && (f.pitch ?: 0f) >= MIN_PITCH
        }
        val weakest = withEyes.minByOrNull { it.eyeOpen!! }
        return FaceStats(
            faceCount = prominent.size,
            closedEyesCount = closed,
            maxSmile = null, // Vision erkennt kein Lächeln
            largestFaceArea = max(0f, prominent.maxOf(::area) / imageArea),
            minEyeOpen = weakest?.eyeOpen,
            headPitch = weakest?.pitch,
            boxes = prominent.map { it.box },
        )
    }

    private fun identityFaces(faces: List<VisionFace>): List<IdentityFace> = faces
        .filter { (it.box.right - it.box.left) >= MIN_IDENTITY_FACE_PX && abs(it.yaw) <= MAX_IDENTITY_YAW && it.landmarks != null }
        .sortedByDescending { it.box.right - it.box.left }
        .take(MAX_IDENTITY_FACES)
        .map { IdentityFace(it.box, it.landmarks!!) }

    override fun close() = stop()

    companion object {
        private const val TAG = "DesktopFaceDetector"
        private const val PROMINENT_AREA = 0.01f
        private const val EYES_CLOSED_BELOW = 0.15f
        private const val MAX_YAW = 25f
        private const val MIN_PITCH = -10f
        private const val MIN_IDENTITY_FACE_PX = 48
        private const val MAX_IDENTITY_FACES = 6
        private const val MAX_IDENTITY_YAW = 40f

        /**
         * Augenkontur Höhe/Breite aus Apple Vision, kalibriert an 35 echten Porträts (Fuji, frontal):
         * offene Augen 0,29–0,52 (Mittel beider Augen ≥ 0,31), halb geschlossene ≈ 0,19.
         * Mit [EYES_CLOSED_BELOW] gilt ein Gesicht unter einem Mittelwert von ≈ 0,25 als geschlossen.
         */
        private const val OPEN_RATIO_CLOSED = 0.22f
        private const val OPEN_RATIO_OPEN = 0.40f

        /** Hilfsprogramm in der App (Compose legt App-Ressourcen hierhin) oder per Umgebungsvariable. */
        fun locateHelper(): File? {
            System.getenv("PB_VISION_HELPER")?.let { return File(it) }
            val dir = System.getProperty("compose.application.resources.dir") ?: return null
            return File(dir, "postbuddy-vision").takeIf { it.isFile }
        }
    }
}
