package app.postbuddy.analysis

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Werkzeug zum Kalibrieren an echten Fotos, kein normaler Test: läuft nur,
 * wenn PB_CALIB_DIR auf einen Ordner mit Bildern im PPM-Format (P6) zeigt.
 * Umwandeln z. B. mit `convert foto.jpg foto.ppm`, dann:
 *   PB_CALIB_DIR=/pfad ./gradlew testDebugUnitTest --tests '*CalibrationTest*' -i
 * Gibt pro Bild Messwerte und Scores aus (ohne Gesichtserkennung).
 * Persönliche Fotos gehören nicht ins Repository.
 */
class CalibrationTest {

    private class Image(val width: Int, val height: Int, val argb: IntArray)

    /** Minimaler Leser für binäres PPM (P6, maxval 255) – ohne AWT/ImageIO. */
    private fun readPpm(f: File): Image {
        val b = f.readBytes()
        var pos = 0
        fun token(): String {
            while (true) {
                while (b[pos].toInt().toChar().isWhitespace()) pos++
                if (b[pos] == '#'.code.toByte()) { while (b[pos] != '\n'.code.toByte()) pos++ } else break
            }
            val start = pos
            while (!b[pos].toInt().toChar().isWhitespace()) pos++
            return String(b, start, pos - start)
        }
        require(token() == "P6") { "${f.name}: kein P6-PPM" }
        val w = token().toInt(); val h = token().toInt()
        require(token().toInt() == 255) { "${f.name}: nur maxval 255" }
        pos++
        val px = IntArray(w * h) { i ->
            val o = pos + i * 3
            (0xFF shl 24) or ((b[o].toInt() and 0xFF) shl 16) or ((b[o + 1].toInt() and 0xFF) shl 8) or (b[o + 2].toInt() and 0xFF)
        }
        return Image(w, h, px)
    }

    @Test
    fun printMetrics() {
        val dir = System.getenv("PB_CALIB_DIR")?.let(::File)
        assumeTrue(dir != null && dir.isDirectory)
        dir!!.listFiles { f -> f.extension.lowercase() == "ppm" }!!.sorted().forEach { f ->
            val img = readPpm(f)
            val m = TechnicalMetrics.compute(img.argb, img.width, img.height)
            val s = TechnicalScoring.score(m, FaceStats.NONE, false)
            println(
                "CALIB %-12s %4dx%-4d kanten=%.2f laplace=%.0f lichter=%.1f%% hell=%.0f rauschen=%.1f → schärfe=%.2f belichtung=%.2f gesamt=%.2f flags=%d"
                    .format(f.nameWithoutExtension, img.width, img.height, m.edgeRatio, m.sharpness,
                        m.highlightsClipped * 100, m.meanLuma, m.noiseSigma, s.sharpness, s.exposure, s.total, s.flags),
            )
        }
    }
}
