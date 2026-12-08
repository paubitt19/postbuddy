package app.postbuddy.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import java.awt.GraphicsEnvironment
import java.util.prefs.Preferences

/** Merkt sich Größe, Position und Vollbild des Fensters bis zum nächsten Start. */
object WindowMemory {
    private val prefs = Preferences.userRoot().node("app/postbuddy/window")

    fun initial(): WindowState {
        val screen = runCatching { GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }.getOrNull()
        // Standard: Hochformat, aber nie höher als der Bildschirm (MacBook Air 13": ≈ 900 pt nutzbar).
        val defaultH = screen?.let { minOf(920, it.height - 40) } ?: 920
        val w = prefs.getInt("w", 520)
        val h = prefs.getInt("h", defaultH)
        val x = prefs.getInt("x", Int.MIN_VALUE)
        val y = prefs.getInt("y", Int.MIN_VALUE)
        val onScreen = screen != null && x != Int.MIN_VALUE &&
            x in (screen.x - w / 2)..(screen.x + screen.width - 80) && y in screen.y..(screen.y + screen.height - 80)
        return WindowState(
            placement = if (prefs.getBoolean("fullscreen", false)) WindowPlacement.Fullscreen else WindowPlacement.Floating,
            position = if (onScreen) WindowPosition(x.dp, y.dp) else WindowPosition.PlatformDefault,
            size = DpSize(w.coerceAtLeast(MIN_W).dp, h.coerceAtLeast(MIN_H).dp),
        )
    }

    fun save(state: WindowState) {
        prefs.putBoolean("fullscreen", state.placement == WindowPlacement.Fullscreen)
        if (state.placement == WindowPlacement.Floating) {
            prefs.putInt("w", state.size.width.value.toInt())
            prefs.putInt("h", state.size.height.value.toInt())
            val p = state.position
            if (p is WindowPosition.Absolute) {
                prefs.putInt("x", p.x.value.toInt())
                prefs.putInt("y", p.y.value.toInt())
            }
        }
        runCatching { prefs.flush() }
    }

    const val MIN_W = 400
    const val MIN_H = 560
}
