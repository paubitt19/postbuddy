package app.postbuddy.ui.editor

import app.postbuddy.ui.platform.PlatformBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import app.postbuddy.ui.common.LocalAppServices
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.ai.AiScoring
import app.postbuddy.posts.PostBuilder
import app.postbuddy.ui.common.SectionLabel
import app.postbuddy.ui.common.formatScore
import app.postbuddy.ui.common.imageModel
import app.postbuddy.ui.common.HoverPreview
import coil3.compose.AsyncImage

/** Ab dieser Ähnlichkeit (Bild-Embedding) gilt ein Foto als passende Alternative. */
private const val SIMILAR_FOR_SWAP = 0.6f
private const val MAX_SIMILAR = 9

/**
 * Foto auswählen (Tauschen oder Hinzufügen). Alle Fotos des Ereignisses,
 * beim Tauschen passende Alternativen (gleiche Serie, ähnliches Motiv) oben.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoPicker(
    photos: List<PickerPhoto>,
    /** Beim Tauschen: das bisherige Foto (für "passend"). null = Hinzufügen. */
    replacing: PickerPhoto?,
    onPick: (Long) -> Unit,
    onClose: () -> Unit,
) {
    PlatformBackHandler(onBack = onClose)
    val similar = remember(photos, replacing) {
        if (replacing == null) {
            emptyList()
        } else {
            photos.asSequence()
                .filter { it.row.photo.id != replacing.row.photo.id && it.use != PhotoUse.ThisPost }
                .map { it to if (it.row.groupId == replacing.row.groupId) 2f else PostBuilder.cosine(it.embedding, replacing.embedding) }
                .filter { it.second >= SIMILAR_FOR_SWAP }
                .sortedByDescending { it.second + AiScoring.rankScore(it.first.row.finalScore, it.first.row.hasMe) }
                .take(MAX_SIMILAR)
                .map { it.first }
                .toList()
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (replacing == null) Res.string.picker_add_title else Res.string.picker_swap_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(Res.string.dialog_cancel)) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (similar.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel(stringResource(Res.string.picker_similar), Modifier.padding(4.dp)) }
                items(similar, key = { "s_${it.row.photo.id}" }) { PickerCell(it, onPick) }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionLabel(stringResource(Res.string.picker_all), Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp))
                }
            }
            items(photos, key = { "a_${it.row.photo.id}" }) { PickerCell(it, onPick) }
        }
    }
}

@Composable
private fun PickerCell(p: PickerPhoto, onPick: (Long) -> Unit) {
    val context = LocalAppServices.current.ui
    val inPost = p.use == PhotoUse.ThisPost
    HoverPreview(
        p.row.photo,
        Modifier
            .fillMaxWidth()
            .aspectRatio(PICKER_ASPECT)
            .clip(RoundedCornerShape(8.dp))
            .then(if (p.row.hasMe) Modifier.border(2.dp, MaterialTheme.colorScheme.secondary, RoundedCornerShape(8.dp)) else Modifier)
            .alpha(if (inPost) 0.35f else 1f)
            .clickable(enabled = !inPost) { onPick(p.row.photo.id) },
        groupId = p.row.groupId,
        groupSize = p.row.groupSize,
    ) {
        AsyncImage(
            model = imageModel(context, p.row.photo),
            contentDescription = p.row.photo.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        Text(
            formatScore(p.row.finalScore),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(4.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        val label = when (val u = p.use) {
            PhotoUse.ThisPost -> stringResource(Res.string.picker_in_post)
            PhotoUse.Posted -> stringResource(Res.string.picker_posted)
            PhotoUse.OtherEdited -> stringResource(Res.string.picker_other_edited)
            is PhotoUse.Suggestion -> stringResource(Res.string.post_title, u.slot + 1)
            null -> null
        }
        if (label != null) {
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.55f))) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
    }
}

private const val PICKER_ASPECT = 4f / 5f
