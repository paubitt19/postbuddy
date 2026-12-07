package app.postbuddy.posts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TikTokFrameTest {

    private val full = SmartCrop.Rect(0f, 0f, 1f, 1f)

    private fun pixelRatio(r: SmartCrop.Rect, w: Int, h: Int) = (r.right - r.left) * w / ((r.bottom - r.top) * h)

    @Test
    fun landscapeShowsWholePhotoOnBackdrop() {
        val r = TikTokFrame.layout(4000, 3000, full, emptyList())
        assertEquals(TikTokFrame.ASPECT, pixelRatio(r, 4000, 3000), 0.01f)
        assertEquals(0f, r.left, 1e-4f)
        assertEquals(1f, r.right, 1e-4f)
        assertTrue(r.top < 0f && r.bottom > 1f)
        assertTrue(TikTokFrame.needsBackdrop(r))
        assertEquals(full, TikTokFrame.visible(r))
        assertTrue(TikTokFrame.needsBackdrop(TikTokFrame.layout(3000, 3000, full, emptyList())))
    }

    @Test
    fun portraitFillsNineBySixteenInsideInstagramCrop() {
        // 3:4-Hochformat, Instagram-Ausschnitt 4:5 (volle Breite).
        val ig = SmartCrop.crop(3000, 4000, PostRules.ASPECT, emptyList())
        val c = TikTokFrame.layout(3000, 4000, ig, emptyList())
        assertEquals(TikTokFrame.ASPECT, pixelRatio(c, 3000, 4000), 0.01f)
        assertFalse(TikTokFrame.needsBackdrop(c))
        assertTrue(c.left >= ig.left - 1e-4f && c.right <= ig.right + 1e-4f)
        assertTrue(c.top >= ig.top - 1e-4f && c.bottom <= ig.bottom + 1e-4f)
        assertEquals(ig.bottom - ig.top, c.bottom - c.top, 0.01f)
    }

    @Test
    fun portraitKeepsFaceAtTheEdgeInFrame() {
        val face = SmartCrop.Rect(0.05f, 0.3f, 0.2f, 0.4f)
        val c = TikTokFrame.layout(3000, 4000, full, listOf(face))
        assertTrue(c.left <= face.left + 1e-4f)
        assertTrue(c.right >= face.right - 1e-4f)
    }

    @Test
    fun zoomedInstagramCropIsRespected() {
        val zoomed = SmartCrop.Rect(0.5f, 0.5f, 0.9f, 0.875f) // 4:5 bei 3:4-Bild
        val c = TikTokFrame.layout(3000, 4000, zoomed, emptyList())
        assertTrue(c.left >= 0.5f - 1e-4f && c.right <= 0.9f + 1e-4f)
    }

    @Test
    fun fitShowsWholePortraitWithBorderTopAndBottom() {
        val r = TikTokFrame.fit(3000, 4000)
        assertEquals(TikTokFrame.ASPECT, pixelRatio(r, 3000, 4000), 0.01f)
        assertEquals(0f, r.left, 1e-4f)
        assertEquals(1f, r.right, 1e-4f)
        assertTrue(r.top < 0f && r.bottom > 1f)
    }

    @Test
    fun placeKeepsPhotoInsideLargeFrameAndFrameInsidePhotoWhenSmall() {
        val ratio = 4f / 3f
        // Größer als das Foto in der Höhe: Das Foto bleibt im Rahmen.
        val big = TikTokFrame.place(0.9f, 0.9f, 1f, ratio)
        assertTrue(big.top <= 0f && big.bottom >= 1f)
        // Kleiner als das Foto: Der Rahmen bleibt im Foto.
        val small = TikTokFrame.place(0.99f, 0.01f, 0.2f, ratio)
        assertTrue(small.right <= 1f + 1e-4f && small.top >= -1e-4f)
    }

    @Test
    fun blurKeepsUniformImageUniform() {
        val px = IntArray(20 * 10) { 0xFF336699.toInt() }
        val out = TikTokFrame.blur(px, 20, 10, 3)
        assertTrue(out.all { it == 0xFF336699.toInt() })
    }

    @Test
    fun blurSpreadsASinglePoint() {
        val px = IntArray(21 * 21) { 0xFF000000.toInt() }
        px[10 * 21 + 10] = 0xFFFFFFFF.toInt()
        val out = TikTokFrame.blur(px, 21, 21, 2)
        val center = out[10 * 21 + 10] and 0xFF
        val near = out[10 * 21 + 12] and 0xFF
        assertTrue(center in 1..254)
        assertTrue(near in 1..center)
    }

    @Test
    fun shortTitlesStayAndLongOnesAreCutAtAWord() {
        assertEquals("Kurz und gut", TikTokFrame.shortenTitle("  Kurz   und gut "))
        val long = "Das ist ein ziemlich langer Titel, der eindeutig viel zu lang für TikTok ist und deshalb gekürzt wird"
        val short = TikTokFrame.shortenTitle(long)
        assertTrue(short.length <= TikTokFrame.TITLE_MAX_CHARS)
        assertTrue(short.endsWith("…"))
        assertTrue(long.startsWith(short.removeSuffix("…")))
    }
}
