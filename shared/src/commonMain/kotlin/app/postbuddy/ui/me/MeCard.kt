package app.postbuddy.ui.me

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.ui.common.PbCard
import app.postbuddy.ui.common.appViewModel

/**
 * Karte zu "Das bin ich".
 * @param full Einstellungen (immer sichtbar, mit Status); sonst Hinweis auf
 *   der Startseite, nur solange noch nicht eingerichtet und Gesichter da sind.
 */
@Composable
fun MeCard(full: Boolean, onOpen: () -> Unit) {
    val vm = appViewModel(key = "me-summary") { MeSummaryViewModel(it) }
    val summary by vm.summary.collectAsStateWithLifecycle()
    val s = summary ?: return
    if (!full && (s.configured || s.faceCount < MIN_FACES_FOR_HINT)) return

    PbCard {
        Text(stringResource(Res.string.me_title), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                s.configured -> pluralStringResource(Res.plurals.me_status_configured, s.photosWithMe, s.photosWithMe)
                s.faceCount == 0 -> stringResource(Res.string.me_status_no_faces)
                else -> stringResource(Res.string.me_status_hint)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (s.faceCount > 0) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onOpen) {
                Text(stringResource(if (s.configured) Res.string.me_change else Res.string.me_choose))
            }
        }
    }
}

private const val MIN_FACES_FOR_HINT = 10
