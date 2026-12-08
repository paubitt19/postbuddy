package app.postbuddy.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp

/**
 * Begrenzt die Breite eines Bildes mit Seitenverhältnis [aspect] (Breite/Höhe) so, dass es höchstens
 * [heightFraction] der Fensterhöhe einnimmt. Auf dem Handy ändert das nichts; im großen Mac-Fenster
 * (Vollbild) passt das ganze Bild auf den Bildschirm, statt über den Rand hinauszuragen.
 * Vor `fillMaxWidth()` setzen.
 */
@Composable
fun Modifier.fitToWindowHeight(aspect: Float, heightFraction: Float = 0.7f): Modifier {
    val heightPx = LocalWindowInfo.current.containerSize.height
    if (heightPx <= 0) return this
    val maxWidth: Dp = with(LocalDensity.current) { (heightPx * heightFraction * aspect).toDp() }
    return this.widthIn(max = maxWidth)
}

/** „2 / 5“ oben rechts auf einem Bild im Karussell. */
@Composable
fun PageCounter(page: Int, count: Int, modifier: Modifier = Modifier) {
    if (count < 2) return
    Text(
        "${page + 1} / $count",
        style = MaterialTheme.typography.labelMedium,
        color = Color.White,
        modifier = modifier
            .padding(12.dp)
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}
