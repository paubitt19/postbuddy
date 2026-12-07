package app.postbuddy.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * Gestaltung: dunkel, ruhig, fotografisch. Fast-Schwarz als Fläche, damit
 * Fotos wirken; ein warmes Papierweiß als Primärfarbe und ein dezentes
 * Bernstein nur für Hervorhebungen (z. B. Scores, "passt zu deinem Stil").
 */
object PbColors {
    val Background = Color(0xFF0E0E0F)
    val Surface = Color(0xFF161618)
    val SurfaceHigh = Color(0xFF1E1E21)
    val Outline = Color(0xFF2C2C30)
    val Paper = Color(0xFFE8E3DA)
    val Muted = Color(0xFF9A968F)
    val Amber = Color(0xFFD9A55B)
    val Error = Color(0xFFE5776B)
}

private val ColorScheme = darkColorScheme(
    primary = PbColors.Paper,
    onPrimary = PbColors.Background,
    primaryContainer = PbColors.SurfaceHigh,
    onPrimaryContainer = PbColors.Paper,
    secondary = PbColors.Amber,
    onSecondary = PbColors.Background,
    secondaryContainer = Color(0xFF3A2E1C),
    onSecondaryContainer = PbColors.Amber,
    background = PbColors.Background,
    onBackground = PbColors.Paper,
    surface = PbColors.Background,
    onSurface = PbColors.Paper,
    surfaceVariant = PbColors.Surface,
    onSurfaceVariant = PbColors.Muted,
    surfaceContainerLowest = PbColors.Background,
    surfaceContainerLow = PbColors.Surface,
    surfaceContainer = PbColors.Surface,
    surfaceContainerHigh = PbColors.SurfaceHigh,
    surfaceContainerHighest = PbColors.SurfaceHigh,
    outline = PbColors.Outline,
    outlineVariant = PbColors.Outline,
    error = PbColors.Error,
)

private val BaseTypography = Typography()

private val PbTypography = BaseTypography.copy(
    headlineMedium = BaseTypography.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    titleLarge = BaseTypography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.2.sp),
)

@Composable
fun PostBuddyTheme(content: @Composable () -> Unit) {
    // Bewusst immer dunkel und ohne Dynamic Color: Die Oberfläche soll sich
    // gegenüber den Fotos neutral verhalten.
    MaterialTheme(colorScheme = ColorScheme, typography = PbTypography, content = content)
}
