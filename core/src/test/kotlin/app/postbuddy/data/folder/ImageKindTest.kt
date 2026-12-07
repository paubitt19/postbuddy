package app.postbuddy.data.folder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageKindTest {

    @Test
    fun `erkennt JPEG und HEIC am Dateinamen`() {
        assertEquals(ImageKind.JPEG, ImageKind.detect("IMG_1234.JPG", null))
        assertEquals(ImageKind.JPEG, ImageKind.detect("foto.jpeg", "image/jpeg"))
        assertEquals(ImageKind.HEIC, ImageKind.detect("20241201_101010.heic", "image/heic"))
        assertEquals(ImageKind.HEIC, ImageKind.detect("bild.HEIF", null))
    }

    @Test
    fun `erkennt RAW auch bei generischem MIME-Typ`() {
        assertEquals(ImageKind.RAW, ImageKind.detect("DSC0001.ARW", "application/octet-stream"))
        assertEquals(ImageKind.RAW, ImageKind.detect("20241201_101010.dng", "image/x-adobe-dng"))
        assertEquals(ImageKind.RAW, ImageKind.detect("IMG_0001.CR3", null))
    }

    @Test
    fun `nutzt MIME-Typ wenn Endung fehlt`() {
        assertEquals(ImageKind.JPEG, ImageKind.detect("ohne_endung", "image/jpeg"))
    }

    @Test
    fun `ignoriert Videos, PNG und Dokumente`() {
        assertNull(ImageKind.detect("clip.mp4", "video/mp4"))
        assertNull(ImageKind.detect("Screenshot.png", "image/png"))
        assertNull(ImageKind.detect("notizen.txt", "text/plain"))
    }
}
