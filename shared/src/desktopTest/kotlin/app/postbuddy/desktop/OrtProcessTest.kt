package app.postbuddy.desktop

import app.postbuddy.platform.DecodedImage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.image.BufferedImage
import kotlin.math.sqrt

/** Der Embedding-Hilfsprozess startet und liefert normierte Vektoren der richtigen Länge. */
class OrtProcessTest {
    @Test
    fun imageEmbeddingViaHelperProcess() {
        val img = BufferedImage(320, 240, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.color = java.awt.Color.ORANGE
        g.fillOval(40, 30, 200, 160)
        g.dispose()
        val v = DesktopImageEmbedder().embed(DecodedImage(320, 240, 320, 240, null, false, img))
        assertEquals(1280, v.size)
        assertEquals(1.0, sqrt(v.sumOf { (it * it).toDouble() }), 1e-4)
    }
}
