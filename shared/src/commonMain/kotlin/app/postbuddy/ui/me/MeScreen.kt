package app.postbuddy.ui.me

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.ui.common.PbCard
import app.postbuddy.ui.common.appViewModel

/**
 * "Das bin ich": Die App zeigt die häufigsten Gesichter, gruppiert nach
 * Person. Du tippst die Gruppen an, die du bist (oft mehrere, z. B. mit und
 * ohne Brille). Fotos mit dir rücken danach beim Sortieren nach vorn.
 */
@Composable
fun MeScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm = appViewModel { MeViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.detail_back))
            }
            Text(stringResource(Res.string.me_title), style = MaterialTheme.typography.headlineSmall)
        }
        Text(
            stringResource(Res.string.me_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )

        when {
            state.loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(Res.string.me_loading), style = MaterialTheme.typography.bodyMedium)
                }
            }
            state.groups.isEmpty() -> Column(Modifier.weight(1f)) {
                PbCard {
                    Text(stringResource(Res.string.me_empty), style = MaterialTheme.typography.bodyMedium)
                }
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(100.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                itemsIndexed(state.groups) { index, group ->
                    FaceGroupItem(group, selected = index in state.selected, onClick = { vm.toggle(index) })
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            state.savedCount?.let { n ->
                Text(
                    pluralStringResource(Res.plurals.me_saved, n, n),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = vm::save,
                    enabled = state.selected.isNotEmpty() && !state.saving,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        if (state.selected.isEmpty()) {
                            stringResource(Res.string.me_save_none)
                        } else {
                            pluralStringResource(Res.plurals.me_save, state.selected.size, state.selected.size)
                        },
                    )
                }
                if (state.configured) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = vm::reset, enabled = !state.saving) { Text(stringResource(Res.string.me_reset)) }
                }
            }
        }
    }
}

@Composable
private fun FaceGroupItem(group: FaceGroupUi, selected: Boolean, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Column(Modifier.clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(shape)
                .then(
                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier,
                ),
        ) {
            group.thumbnails.firstOrNull()?.let {
                Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(24.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = stringResource(Res.string.me_selected),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            pluralStringResource(Res.plurals.me_group_photos, group.photoCount, group.photoCount),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (group.thumbnails.size > 1) {
            Spacer(Modifier.height(4.dp))
            Row {
                group.thumbnails.drop(1).forEach {
                    Image(
                        it,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(32.dp).clip(CircleShape),
                    )
                    Spacer(Modifier.width(4.dp))
                }
            }
        }
    }
}
