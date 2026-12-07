package app.postbuddy.posts

import app.postbuddy.posts.SmartCrop.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCropTest {

    private val aspect = PostRules.ASPECT

    @Test
    fun `portrait 3 to 4 keeps full width and the face`() {
        val face = Rect(0.4f, 0.05f, 0.6f, 0.2f)
        val r = SmartCrop.crop(3000, 4000, aspect, listOf(face))
        assertEquals(0f, r.left, 1e-4f)
        assertEquals(1f, r.right, 1e-4f)
        assertEquals(aspect, (r.right - r.left) * 3000 / ((r.bottom - r.top) * 4000), 1e-3f)
        assertTrue(r.top <= face.top && r.bottom >= face.bottom)
    }

    @Test
    fun `landscape crops around an off-centre face`() {
        val face = Rect(0.8f, 0.3f, 0.9f, 0.5f)
        val r = SmartCrop.crop(4000, 3000, aspect, listOf(face))
        assertEquals(0f, r.top, 1e-4f)
        assertEquals(1f, r.bottom, 1e-4f)
        assertTrue(r.left <= face.left && r.right >= face.right)
        assertEquals(aspect, (r.right - r.left) * 4000 / 3000, 1e-3f)
    }

    @Test
    fun `without faces landscape is centred`() {
        val r = SmartCrop.crop(4000, 3000, aspect, emptyList())
        assertEquals(0.5f, (r.left + r.right) / 2, 1e-3f)
    }

    @Test
    fun `crop never leaves the image`() {
        for (face in listOf(Rect(0f, 0f, 0.1f, 0.1f), Rect(0.9f, 0.9f, 1f, 1f))) {
            for ((w, h) in listOf(4000 to 3000, 3000 to 4000, 1000 to 1000, 1080 to 1920)) {
                val r = SmartCrop.crop(w, h, aspect, listOf(face))
                assertTrue(r.left >= -1e-4f && r.top >= -1e-4f && r.right <= 1.0001f && r.bottom <= 1.0001f)
            }
        }
    }
}
