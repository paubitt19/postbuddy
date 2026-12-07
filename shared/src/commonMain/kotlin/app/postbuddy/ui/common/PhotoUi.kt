package app.postbuddy.ui.common

import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.ui.platform.PlatformUi
import org.jetbrains.compose.resources.StringResource
import app.postbuddy.analysis.TechFlags
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.folder.ImageKind
import java.util.Locale

/** Score 0..1 → "7,4" (Dezimaltrennzeichen je nach Sprache). */
fun formatScore(score: Float): String = String.format(Locale.getDefault(), "%.1f", score * 10f)

/** Negative Kennzeichen als Texte (RAW-Vorschau ist kein Mangel und fehlt hier). */
fun problemLabels(flags: Int): List<StringResource> = buildList {
    if (TechFlags.has(flags, TechFlags.EYES_CLOSED)) add(Res.string.flag_eyes_closed)
    if (TechFlags.has(flags, TechFlags.BLURRY)) add(Res.string.flag_blurry)
    if (TechFlags.has(flags, TechFlags.OVEREXPOSED)) add(Res.string.flag_overexposed)
    if (TechFlags.has(flags, TechFlags.UNDEREXPOSED)) add(Res.string.flag_underexposed)
    if (TechFlags.has(flags, TechFlags.NOISY)) add(Res.string.flag_noisy)
}

/**
 * Was Coil laden soll: bei RAW die bei der Analyse gespeicherte Vorschau
 * (falls vorhanden), sonst das Original per Content-URI. Null = Platzhalter.
 */
fun imageModel(context: PlatformUi, photo: PhotoEntity): Any? = context.imageModel(photo)
