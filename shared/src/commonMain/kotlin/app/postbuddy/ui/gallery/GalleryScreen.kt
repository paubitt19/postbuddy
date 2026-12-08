package app.postbuddy.ui.gallery

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import app.postbuddy.ui.common.HoverPreview
import app.postbuddy.ui.common.LocalAppServices
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.data.db.PhotoWithAnalysis
import app.postbuddy.data.folder.ImageKind
import app.postbuddy.ui.common.appViewModel
import app.postbuddy.ui.common.formatScore
import app.postbuddy.ui.common.imageModel
import app.postbuddy.ui.common.problemLabels
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade

@Composable
fun GalleryScreen(onOpenPhoto: (Long) -> Unit, modifier: Modifier = Modifier) {
    val vm = appViewModel { GalleryViewModel(it) }
    val photos by vm.photos.collectAsStateWithLifecycle()
    val sortByScore by vm.sortByScore.collectAsStateWithLifecycle()

    Column(modifier.fillMaxSize()) {
        Text(
            text = stringResource(Res.string.gallery_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp),
        )
        Row(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = !sortByScore,
                onClick = { vm.setSortByScore(false) },
                label = { Text(stringResource(Res.string.gallery_sort_newest)) },
            )
            FilterChip(
                selected = sortByScore,
                onClick = { vm.setSortByScore(true) },
                label = { Text(stringResource(Res.string.gallery_sort_best)) },
            )
        }
        val list = photos
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            list.isEmpty() -> Text(
                text = stringResource(Res.string.gallery_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 110.dp),
                contentPadding = PaddingValues(start = 2.dp, end = 2.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(list, key = { it.photo.id }) { item ->
                    PhotoTile(item, onClick = { onOpenPhoto(item.photo.id) })
                }
            }
        }
    }
}

@Composable
private fun PhotoTile(item: PhotoWithAnalysis, onClick: () -> Unit) {
    val photo = item.photo
    val analysis = item.analysis
    val model = imageModel(LocalAppServices.current.ui, photo)
    HoverPreview(
        photo,
        Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick),
        groupId = analysis?.groupId,
        groupSize = analysis?.groupSize ?: 1,
    ) {
        if (model == null) {
            Icon(
                painter = painterResource(Res.drawable.ic_photo_library),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.align(Alignment.Center),
            )
        } else {
            AsyncImage(
                model = ImageRequest.Builder(LocalPlatformContext.current).data(model).crossfade(true).build(),
                contentDescription = photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Oben links: RAW-Kennzeichen
        if (photo.kind == ImageKind.RAW) {
            Badge(stringResource(Res.string.gallery_raw_badge), Modifier.align(Alignment.TopStart))
        }
        // Oben rechts: Anzahl weiterer Bilder der Serie
        if (analysis != null && analysis.groupSize > 1) {
            Badge("+${analysis.groupSize - 1}", Modifier.align(Alignment.TopEnd))
        }
        // Unten: Score und ggf. Warnsymbol
        if (analysis != null) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatScore(analysis.finalScore),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (analysis.finalScore >= 0.75f) MaterialTheme.colorScheme.secondary else Color.White,
                )
                if (analysis.hasMe) {
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = stringResource(Res.string.detail_me_badge),
                        tint = Color.White,
                        modifier = Modifier.size(12.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (problemLabels(analysis.flags).isNotEmpty()) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.7f),
        shape = MaterialTheme.shapes.extraSmall,
        modifier = modifier.padding(6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
