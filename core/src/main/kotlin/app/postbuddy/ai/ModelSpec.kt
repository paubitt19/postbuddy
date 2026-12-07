package app.postbuddy.ai

/**
 * Das lokale Bild-Sprachmodell. Bewusst fest auf eine Datei-Revision
 * gepinnt: Größe und SHA-256 werden nach dem Download geprüft.
 *
 * Gemma 4 E2B (Google, Apache 2.0) im LiteRT-LM-Format: versteht Bild + Text,
 * ca. 2,6 GB, läuft auf GPU oder CPU. Siehe docs/THIRD_PARTY.md.
 */
object ModelSpec {
    const val DISPLAY_NAME = "Gemma 4 E2B"
    const val FILE_NAME = "gemma-4-E2B-it.litertlm"
    private const val REPO = "litert-community/gemma-4-E2B-it-litert-lm"
    private const val REVISION = "2e12bfd869b2962984f97a1f2a26807316d534cc"
    const val URL = "https://huggingface.co/$REPO/resolve/$REVISION/$FILE_NAME"
    const val SIZE_BYTES = 2_588_147_712L
    const val SHA256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c"
}
