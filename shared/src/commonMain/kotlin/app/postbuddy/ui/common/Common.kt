package app.postbuddy.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.postbuddy.ui.common.LocalAppServices
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.postbuddy.AppServices
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Erzeugt ein ViewModel mit Zugriff auf den [AppServices] – der Ersatz für
 * ein DI-Framework.
 */
@Composable
inline fun <reified VM : ViewModel> appViewModel(
    key: String? = null,
    crossinline create: (AppServices) -> VM,
): VM {
    val services = LocalAppServices.current
    return viewModel(key = key, factory = viewModelFactory { initializer { create(services) } })
}

/** Die App-Bausteine; jede Plattform setzt sie an der Wurzel (Android: MainActivity, Mac: main). */
val LocalAppServices = staticCompositionLocalOf<AppServices> { error("LocalAppServices fehlt") }


/** Ruhige Karte als Grundbaustein aller Screens. */
@Composable
fun PbCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

/** Kleine Abschnittsüberschrift in Versalien. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}
