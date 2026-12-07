package app.postbuddy.posts

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Wie ein Foto im 9:16-Hochformat von TikTok erscheint.
 *
 * Der Ausschnitt ist ein 9:16-Rechteck in normierten Bildkoordinaten, das
 * über das Foto hinausreichen darf: Dort zeigt der Export eine abgedunkelte,
 * unscharfe Version des Fotos. Ganz herausgezoomt ([fit]) ist das ganze Foto
 * sichtbar, ganz ausgefüllt ([cover]) gibt es keinen Rand.
 *
 * Automatisch ([layout]):
 * - Hochformat-Fotos füllen das Bild. Der Ausschnitt liegt im
 *   Instagram-Ausschnitt, so wirken dessen Zoom und Verschiebung mit;
 *   Gesichter bleiben im Bild.
 * - Querformat- und fast quadratische Fotos bleiben ganz sichtbar.
 */
object TikTokFrame {

    const val ASPECT = 9f / 16f
    const val EXPORT_WIDTH = 1080
    const val EXPORT_HEIGHT = 1920

    /** Ab diesem Seitenverhältnis (Breite / Höhe) bleibt das ganze Foto sichtbar. */
    const val BLUR_FROM_RATIO = 0.8f

    /** Hinweis im Post: TikTok zeigt höchstens so viele Fotos. */
    const val MAX_PHOTOS = 35

    /** TikTok-Titel für Foto-Posts. */
    const val TITLE_MAX_CHARS = 90

    /** Normierte Breite des Ausschnitts, bei dem das ganze Foto sichtbar ist. */
    fun fitWidth(ratio: Float): Float = maxOf(1f, ASPECT / ratio)

    /** Normierte Breite des größten Ausschnitts ganz im Foto. */
    fun coverWidth(ratio: Float): Float = minOf(1f, ASPECT / ratio)

    /** Ganzes Foto mittig, Rest unscharf. */
    fun fit(width: Int, height: Int): SmartCrop.Rect {
        val ratio = ratioOf(width, height)
        return centered(fitWidth(ratio), ratio)
    }

    /** Ragt der Ausschnitt über das Foto hinaus (→ unscharfer Rand)? */
    fun needsBackdrop(r: SmartCrop.Rect): Boolean =
        r.left < -EPS || r.top < -EPS || r.right > 1f + EPS || r.bottom > 1f + EPS

    /** Teil des Ausschnitts, der im Foto liegt. */
    fun visible(r: SmartCrop.Rect): SmartCrop.Rect =
        SmartCrop.Rect(r.left.coerceIn(0f, 1f), r.top.coerceIn(0f, 1f), r.right.coerceIn(0f, 1f), r.bottom.coerceIn(0f, 1f))

    /**
     * Automatischer Ausschnitt.
     * @param width, height Bildgröße nach EXIF-Drehung
     * @param instagram 4:5-Ausschnitt des Posts (normiert)
     * @param faces Gesichter, normiert 0..1
     */
    fun layout(width: Int, height: Int, instagram: SmartCrop.Rect, faces: List<SmartCrop.Rect>): SmartCrop.Rect {
        if (width <= 0 || height <= 0) return SmartCrop.Rect(0f, 0f, 1f, 1f)
        if (width.toFloat() / height >= BLUR_FROM_RATIO) return fit(width, height)
        val cw = (instagram.right - instagram.left).coerceIn(0.01f, 1f)
        val ch = (instagram.bottom - instagram.top).coerceIn(0.01f, 1f)
        val regionW = max(1, (cw * width).roundToInt())
        val regionH = max(1, (ch * height).roundToInt())
        // Gesichter in Koordinaten des Instagram-Ausschnitts (nur, was darin liegt).
        val inside = faces.mapNotNull { f ->
            val l = ((f.left - instagram.left) / cw).coerceIn(0f, 1f)
            val t = ((f.top - instagram.top) / ch).coerceIn(0f, 1f)
            val r = ((f.right - instagram.left) / cw).coerceIn(0f, 1f)
            val b = ((f.bottom - instagram.top) / ch).coerceIn(0f, 1f)
            if (r - l > 0.001f && b - t > 0.001f) SmartCrop.Rect(l, t, r, b) else null
        }
        val sub = SmartCrop.crop(regionW, regionH, ASPECT, inside)
        return SmartCrop.Rect(
            instagram.left + sub.left * cw,
            instagram.top + sub.top * ch,
            instagram.left + sub.right * cw,
            instagram.top + sub.bottom * ch,
        )
    }

    /**
     * Ausschnitt mit Mittelpunkt (cx, cy) und Breite [w] (Höhe folgt aus 9:16).
     * Ist er kleiner als das Foto, bleibt er im Foto; ist er größer, bleibt
     * das Foto in ihm (kein Rand nur auf einer Seite ohne Grund).
     */
    fun place(cx: Float, cy: Float, w: Float, ratio: Float): SmartCrop.Rect {
        val h = w * ratio / ASPECT
        val left = (cx - w / 2f).coerceIn(minOf(0f, 1f - w), maxOf(0f, 1f - w))
        val top = (cy - h / 2f).coerceIn(minOf(0f, 1f - h), maxOf(0f, 1f - h))
        return SmartCrop.Rect(left, top, left + w, top + h)
    }

    private fun centered(w: Float, ratio: Float) = place(0.5f, 0.5f, w, ratio)

    private fun ratioOf(width: Int, height: Int) =
        if (width > 0 && height > 0) width.toFloat() / height else 3f / 4f

    private const val EPS = 1e-3f

    /**
     * Weichzeichnen (dreifacher Box-Blur, horizontal und vertikal) für den
     * Hintergrund. Arbeitet auf einem kleinen Bild, das danach hochskaliert wird.
     */
    fun blur(pixels: IntArray, width: Int, height: Int, radius: Int): IntArray {
        if (radius < 1 || width < 2 || height < 2) return pixels.copyOf()
        var src = pixels.copyOf()
        var tmp = IntArray(src.size)
        repeat(3) {
            boxPass(src, tmp, width, height, radius, horizontal = true)
            boxPass(tmp, src, width, height, radius, horizontal = false)
        }
        return src
    }

    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = 2 * r + 1
        for (line in 0 until lines) {
            fun idx(i: Int): Int {
                val c = i.coerceIn(0, len - 1)
                return if (horizontal) line * w + c else c * w + line
            }
            var a = 0; var red = 0; var g = 0; var b = 0
            for (i in -r..r) {
                val p = src[idx(i)]
                a += p ushr 24; red += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
            }
            for (i in 0 until len) {
                dst[idx(i)] = ((a / div) shl 24) or ((red / div) shl 16) or ((g / div) shl 8) or (b / div)
                val out = src[idx(i - r)]
                val inn = src[idx(i + r + 1)]
                a += (inn ushr 24) - (out ushr 24)
                red += ((inn shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                g += ((inn shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                b += (inn and 0xFF) - (out and 0xFF)
            }
        }
    }

    /** Titel auf [TITLE_MAX_CHARS] kürzen, möglichst an einer Wortgrenze. */
    fun shortenTitle(title: String): String {
        val t = title.trim().replace(Regex("\\s+"), " ")
        if (t.length <= TITLE_MAX_CHARS) return t
        val cut = t.take(TITLE_MAX_CHARS - 1)
        val space = cut.lastIndexOf(' ')
        return (if (space >= TITLE_MAX_CHARS / 2) cut.take(space) else cut).trimEnd(',', ';', ':', ' ', '-') + "…"
    }
}
