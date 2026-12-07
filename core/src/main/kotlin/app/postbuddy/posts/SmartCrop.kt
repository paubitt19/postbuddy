package app.postbuddy.posts

/**
 * Automatischer Zuschnitt auf ein Seitenverhältnis (größtmöglicher
 * Ausschnitt, kein Zoom).
 *
 * - Gesichter bleiben vollständig im Bild, soweit möglich, und liegen
 *   horizontal mittig – so bleiben sie auch im 3:4-Profilraster erhalten.
 * - Bei Hochformat stehen Gesichter etwas oberhalb der Mitte (Blickraum).
 * - Ohne Gesichter: horizontal mittig, vertikal leicht über der Mitte.
 */
object SmartCrop {

    /** Rechteck in normierten Koordinaten (0..1). */
    data class Rect(val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** Gesichter liegen bei Hochformat-Zuschnitt auf dieser Höhe (Anteil der Ausschnitthöhe). */
    private const val FACE_Y = 0.4f

    /**
     * @param width, height Bildgröße (gedreht, beliebige Einheit)
     * @param aspect Ziel Breite / Höhe, z. B. 4/5
     * @param faces Gesichter, normiert 0..1
     */
    fun crop(width: Int, height: Int, aspect: Float, faces: List<Rect>): Rect {
        if (width <= 0 || height <= 0) return Rect(0f, 0f, 1f, 1f)
        val w = width.toFloat()
        val h = height.toFloat()
        val union = faces.takeIf { it.isNotEmpty() }?.let { f ->
            Rect(f.minOf { it.left } * w, f.minOf { it.top } * h, f.maxOf { it.right } * w, f.maxOf { it.bottom } * h)
        }
        // Größe des Gesichts-Schwerpunkts: große Gesichter zählen mehr.
        val weighted = faces.takeIf { it.isNotEmpty() }?.let { f ->
            val weights = f.map { (it.right - it.left) * (it.bottom - it.top) + 1e-6f }
            val sum = weights.sum()
            val cx = f.indices.sumOf { ((f[it].left + f[it].right) / 2f * weights[it]).toDouble() }.toFloat() / sum * w
            val cy = f.indices.sumOf { ((f[it].top + f[it].bottom) / 2f * weights[it]).toDouble() }.toFloat() / sum * h
            cx to cy
        }

        return if (w / h > aspect) {
            // Zu breit → links/rechts abschneiden.
            val cw = h * aspect
            val cx = weighted?.first ?: (w / 2f)
            var left = cx - cw / 2f
            if (union != null && union.right - union.left <= cw) {
                left = left.coerceIn(union.right - cw, union.left)
            }
            left = left.coerceIn(0f, w - cw)
            Rect(left / w, 0f, (left + cw) / w, 1f)
        } else {
            // Zu hoch → oben/unten abschneiden.
            val ch = w / aspect
            var top = if (weighted != null) weighted.second - FACE_Y * ch else (h - ch) * 0.4f
            if (union != null && union.bottom - union.top <= ch) {
                top = top.coerceIn(union.bottom - ch, union.top)
            }
            top = top.coerceIn(0f, h - ch)
            Rect(0f, top / h, 1f, (top + ch) / h)
        }
    }
}
