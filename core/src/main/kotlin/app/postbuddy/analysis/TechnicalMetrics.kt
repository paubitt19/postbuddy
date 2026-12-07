package app.postbuddy.analysis

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Rohe technische Messwerte eines Bildes. Sie werden unverändert gespeichert;
 * die Scores (0..1) berechnet [TechnicalScoring] daraus. So lassen sich die
 * Schwellenwerte später neu kalibrieren, ohne jedes Bild neu zu dekodieren.
 */
data class RawMetrics(
    /**
     * Kantenschärfe: Verhältnis Laplace/Gradient an den Kanten der schärfsten
     * Bildbereiche. Misst die *Breite* von Kanten statt ihrer Stärke und ist
     * dadurch weitgehend unabhängig von Kontrast und Motiv (glatte Haut,
     * Bokeh). Scharf ≈ 2,5–4, leicht weich ≈ 1,5, unscharf < 1. −1 = nicht
     * messbar (Bild ohne nennenswerte Kanten).
     */
    val edgeRatio: Float,
    /** Laplace-Varianz der schärfsten Bildbereiche (nur zur Info). */
    val sharpness: Float,
    /** Laplace-Varianz über das ganze Bild (nur zur Info). */
    val sharpnessGlobal: Float,
    /** Anteil ausgefressener Pixel (Helligkeit ≥ 250), 0..1. */
    val highlightsClipped: Float,
    /** Anteil abgesoffener Pixel (Helligkeit ≤ 5), 0..1. */
    val shadowsCrushed: Float,
    /** Mittlere Helligkeit 0..255. */
    val meanLuma: Float,
    /** Geschätzte Standardabweichung des Bildrauschens (Helligkeitsstufen). */
    val noiseSigma: Float,
    /** Mittlere Farbe 0..1 – für die einheitliche Farbstimmung eines Posts (Etappe 4). */
    val meanR: Float,
    val meanG: Float,
    val meanB: Float,
    /** Mittlere Sättigung 0..1. */
    val meanSaturation: Float,
    /** Anteil ausgefressener Pixel innerhalb der Gesichter, null ohne Gesicht. */
    val faceHighlightsClipped: Float? = null,
    /** Mittlere Helligkeit der Gesichter 0..255, null ohne Gesicht. */
    val faceMeanLuma: Float? = null,
)

/** Rechteck in Pixelkoordinaten des analysierten Bildes (rechts/unten exklusiv). */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * Berechnet [RawMetrics] aus ARGB-Pixeln (wie von Bitmap.getPixels geliefert).
 * Reines Kotlin ohne Android-Abhängigkeiten.
 */
object TechnicalMetrics {

    /** Raster für die Laplace-Varianz (Info-Wert). */
    private const val GRID = 4
    /** Mittelwert der so vielen schärfsten Kacheln ergibt den Schärfewert. */
    private const val TOP_TILES = 3

    /** Feineres Raster für die Kantenschärfe: Augenpartie o. Ä. bekommt eigene Kacheln. */
    private const val EDGE_GRID = 8
    /** Kacheln, deren stärkste Kanten (99. Perzentil des Gradienten) schwächer sind, zählen nicht. */
    private const val MIN_EDGE_GRADIENT = 8f
    private const val LAP_MAX = 1020f
    private const val GRAD_MAX = 181f
    private const val LAP_BINS = 2048
    private const val GRAD_BINS = 1024

    /**
     * @param faces Gesichter im Bild; für sie werden Belichtungswerte separat
     *   gemessen (ein gut belichtetes Gesicht vor weißer Wand ist kein Fehler).
     */
    fun compute(pixels: IntArray, width: Int, height: Int, faces: List<Box> = emptyList()): RawMetrics {
        require(pixels.size >= width * height && width >= 8 && height >= 8) { "Bild zu klein" }
        val n = width * height
        val luma = FloatArray(n)
        val histogram = IntArray(256)
        var sumR = 0.0
        var sumG = 0.0
        var sumB = 0.0
        var sumSat = 0.0

        for (i in 0 until n) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val y = 0.299f * r + 0.587f * g + 0.114f * b
            luma[i] = y
            histogram[y.toInt().coerceIn(0, 255)]++
            sumR += r
            sumG += g
            sumB += b
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            sumSat += if (mx == 0) 0.0 else (mx - mn).toDouble() / mx
        }

        val (sharpTop, sharpGlobal) = laplacianSharpness(luma, width, height)
        val (faceClipped, faceMean) = faceExposure(luma, width, height, faces)
        return RawMetrics(
            edgeRatio = edgeRatio(luma, width, height),
            sharpness = sharpTop,
            sharpnessGlobal = sharpGlobal,
            highlightsClipped = (250..255).sumOf { histogram[it] }.toFloat() / n,
            shadowsCrushed = (0..5).sumOf { histogram[it] }.toFloat() / n,
            meanLuma = luma.average().toFloat(),
            noiseSigma = estimateNoise(luma, width, height),
            meanR = (sumR / n / 255.0).toFloat(),
            meanG = (sumG / n / 255.0).toFloat(),
            meanB = (sumB / n / 255.0).toFloat(),
            meanSaturation = (sumSat / n).toFloat(),
            faceHighlightsClipped = faceClipped,
            faceMeanLuma = faceMean,
        )
    }

    /** Belichtung nur innerhalb der Gesichter: (Anteil ≥ 250, mittlere Helligkeit). */
    private fun faceExposure(luma: FloatArray, w: Int, h: Int, faces: List<Box>): Pair<Float?, Float?> {
        var count = 0
        var clipped = 0
        var sum = 0.0
        for (f in faces) {
            for (y in f.top.coerceIn(0, h) until f.bottom.coerceIn(0, h)) {
                for (x in f.left.coerceIn(0, w) until f.right.coerceIn(0, w)) {
                    val v = luma[y * w + x]
                    if (v >= 250f) clipped++
                    sum += v
                    count++
                }
            }
        }
        if (count == 0) return null to null
        return clipped.toFloat() / count to (sum / count).toFloat()
    }

    /**
     * Kantenschärfe nach Kantenbreite. Für eine weichgezeichnete Kante mit
     * Kontrast C und Unschärfe σ gilt grob: Gradient ∝ C/σ, Laplace ∝ C/σ².
     * Das Verhältnis der jeweils stärksten Antworten (99. Perzentil) einer
     * Kachel ist daher ∝ 1/σ – der Kontrast kürzt sich heraus. Gewertet wird
     * der Mittelwert der 3 schärfsten Kacheln eines 8×8-Rasters, damit ein
     * scharfes Motiv vor unscharfem Hintergrund als scharf gilt.
     */
    internal fun edgeRatio(luma: FloatArray, w: Int, h: Int): Float {
        val tiles = EDGE_GRID * EDGE_GRID
        val lapHist = IntArray(tiles * LAP_BINS)
        val gradHist = IntArray(tiles * GRAD_BINS)
        val count = IntArray(tiles)
        for (y in 1 until h - 1) {
            val ty = min(EDGE_GRID - 1, (y - 1) * EDGE_GRID / (h - 2))
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val lap = abs(luma[i - 1] + luma[i + 1] + luma[i - w] + luma[i + w] - 4f * luma[i])
                val gx = (luma[i + 1] - luma[i - 1]) * 0.5f
                val gy = (luma[i + w] - luma[i - w]) * 0.5f
                val grad = sqrt(gx * gx + gy * gy)
                val t = ty * EDGE_GRID + min(EDGE_GRID - 1, (x - 1) * EDGE_GRID / (w - 2))
                lapHist[t * LAP_BINS + min(LAP_BINS - 1, (lap / LAP_MAX * LAP_BINS).toInt())]++
                gradHist[t * GRAD_BINS + min(GRAD_BINS - 1, (grad / GRAD_MAX * GRAD_BINS).toInt())]++
                count[t]++
            }
        }
        val ratios = ArrayList<Float>(tiles)
        for (t in 0 until tiles) {
            if (count[t] == 0) continue
            val gradP99 = histPercentile(gradHist, t * GRAD_BINS, GRAD_BINS, count[t], 0.99f) * GRAD_MAX / GRAD_BINS
            if (gradP99 < MIN_EDGE_GRADIENT) continue
            val lapP99 = histPercentile(lapHist, t * LAP_BINS, LAP_BINS, count[t], 0.99f) * LAP_MAX / LAP_BINS
            ratios += lapP99 / gradP99
        }
        if (ratios.size < TOP_TILES) return -1f
        ratios.sortDescending()
        return ratios.take(TOP_TILES).average().toFloat()
    }

    /** Perzentil aus einem Histogramm-Abschnitt, in Bin-Einheiten (Bin-Mitte). */
    private fun histPercentile(hist: IntArray, offset: Int, bins: Int, total: Int, p: Float): Float {
        val target = total * p
        var acc = 0
        for (b in 0 until bins) {
            acc += hist[offset + b]
            if (acc >= target) return b + 0.5f
        }
        return bins.toFloat()
    }

    /**
     * Schärfe = Varianz des Laplace-Filters (Kernel 0 1 0 / 1 -4 1 / 0 1 0).
     * Unscharfe Bilder haben kaum Kanten → geringe Varianz. Weil bei Porträts
     * nur das Motiv scharf ist, zählen die schärfsten Kacheln eines 4×4-Rasters.
     */
    internal fun laplacianSharpness(luma: FloatArray, w: Int, h: Int): Pair<Float, Float> {
        val tileSum = DoubleArray(GRID * GRID)
        val tileSq = DoubleArray(GRID * GRID)
        val tileCount = IntArray(GRID * GRID)
        var gSum = 0.0
        var gSq = 0.0
        var gCount = 0

        for (y in 1 until h - 1) {
            val ty = min(GRID - 1, y * GRID / h)
            val row = y * w
            for (x in 1 until w - 1) {
                val i = row + x
                val lap = (luma[i - 1] + luma[i + 1] + luma[i - w] + luma[i + w] - 4f * luma[i]).toDouble()
                val t = ty * GRID + min(GRID - 1, x * GRID / w)
                tileSum[t] += lap
                tileSq[t] += lap * lap
                tileCount[t]++
                gSum += lap
                gSq += lap * lap
                gCount++
            }
        }
        val tileVar = (0 until GRID * GRID).filter { tileCount[it] > 0 }.map {
            val mean = tileSum[it] / tileCount[it]
            tileSq[it] / tileCount[it] - mean * mean
        }.sortedDescending()
        val top = tileVar.take(TOP_TILES).average()
        val gMean = gSum / gCount
        return top.toFloat() to (gSq / gCount - gMean * gMean).toFloat()
    }

    /**
     * Rauschschätzung nach Immerkær (1996): Faltung mit einem Kernel, der
     * Bildstrukturen weitgehend auslöscht und vor allem Rauschen übrig lässt.
     * Starke Kanten (oberste 10 % der Gradienten) werden ausgeklammert, damit
     * Details nicht als Rauschen zählen.
     */
    internal fun estimateNoise(luma: FloatArray, w: Int, h: Int): Float {
        val count = (w - 2) * (h - 2)
        val grad = FloatArray(count)
        val resp = FloatArray(count)
        var k = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val a = luma[i - w - 1]; val b = luma[i - w]; val c = luma[i - w + 1]
                val d = luma[i - 1]; val e = luma[i]; val f = luma[i + 1]
                val g = luma[i + w - 1]; val hh = luma[i + w]; val ii = luma[i + w + 1]
                // Sobel-Gradient (Betragssumme reicht als Kantenmaß)
                val gx = (c + 2 * f + ii) - (a + 2 * d + g)
                val gy = (g + 2 * hh + ii) - (a + 2 * b + c)
                grad[k] = abs(gx) + abs(gy)
                // Immerkær-Kernel: 1 -2 1 / -2 4 -2 / 1 -2 1
                resp[k] = abs(a - 2 * b + c - 2 * d + 4 * e - 2 * f + g - 2 * hh + ii)
                k++
            }
        }
        val edgeThreshold = percentile(grad, 0.90f)
        var sum = 0.0
        var used = 0
        for (j in 0 until count) {
            if (grad[j] <= edgeThreshold) {
                sum += resp[j]
                used++
            }
        }
        if (used == 0) return 0f
        return (sqrt(Math.PI / 2.0) * sum / (6.0 * used)).toFloat()
    }

    /** Näherungsweises Perzentil über ein Histogramm (schnell, ohne Sortieren). */
    private fun percentile(values: FloatArray, p: Float): Float {
        var maxV = 0f
        for (v in values) if (v > maxV) maxV = v
        if (maxV == 0f) return 0f
        val bins = 1024
        val hist = IntArray(bins)
        for (v in values) hist[min(bins - 1, (v / maxV * (bins - 1)).toInt())]++
        val target = (values.size * p).toInt()
        var acc = 0
        for (bIdx in 0 until bins) {
            acc += hist[bIdx]
            if (acc >= target) return (bIdx + 1).toFloat() / bins * maxV
        }
        return maxV
    }
}
