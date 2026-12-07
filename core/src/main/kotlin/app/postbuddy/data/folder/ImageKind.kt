package app.postbuddy.data.folder

/**
 * Bildformate, die PostBuddy berücksichtigt.
 *
 * RAW-Dateien werden erkannt, aber nicht selbst entwickelt: Die Analyse
 * (Etappe 2) nutzt die eingebettete JPEG-Vorschau oder überspringt die Datei.
 */
enum class ImageKind {
    JPEG,
    HEIC,
    RAW;

    companion object {
        private val RAW_EXTENSIONS = setOf(
            "dng", "arw", "cr2", "cr3", "nef", "nrw", "raf", "orf", "rw2", "pef", "srw", "x3f",
        )
        private val HEIC_EXTENSIONS = setOf("heic", "heif", "hif")
        private val JPEG_EXTENSIONS = setOf("jpg", "jpeg")

        /**
         * Bestimmt das Format aus Dateiname und MIME-Typ. Der Dateiname hat
         * Vorrang, weil manche Dokument-Provider RAW-Dateien nur als
         * "application/octet-stream" melden. Gibt null für alles andere zurück
         * (Videos, PNG-Screenshots, Dokumente …).
         */
        fun detect(displayName: String, mimeType: String?): ImageKind? {
            val ext = displayName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
            val mime = mimeType?.lowercase().orEmpty()
            return when {
                ext in JPEG_EXTENSIONS -> JPEG
                ext in HEIC_EXTENSIONS -> HEIC
                ext in RAW_EXTENSIONS -> RAW
                mime == "image/jpeg" -> JPEG
                mime == "image/heic" || mime == "image/heif" -> HEIC
                mime == "image/x-adobe-dng" || mime.startsWith("image/x-") && mime.endsWith("-raw") -> RAW
                else -> null
            }
        }
    }
}
