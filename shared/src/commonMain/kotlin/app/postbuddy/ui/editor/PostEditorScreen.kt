package app.postbuddy.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.data.db.PostPhotoWithPhoto
import app.postbuddy.posts.PostRules
import app.postbuddy.posts.SmartCrop
import app.postbuddy.ui.common.CroppedPhoto
import app.postbuddy.ui.common.PostCheckCard
import app.postbuddy.ui.common.TikTokPhoto
import app.postbuddy.posts.TikTokFrame
import app.postbuddy.ui.common.appViewModel
import app.postbuddy.ui.common.formatScore

/** Was gerade über dem Editor offen ist. */
private sealed interface Overlay {
    data class Crop(val position: Int) : Overlay
    data class Swap(val position: Int) : Overlay
    data object Add : Overlay
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostEditorScreen(postId: Long, onBack: () -> Unit, tiktok: Boolean = false) {
    val vm = appViewModel(key = "editor_$postId") { PostEditorViewModel(it, postId) }
    val state by vm.state.collectAsStateWithLifecycle()
    var overlay by remember { mutableStateOf<Overlay?>(null) }

    if (state.loaded && state.post == null) {
        onBack()
        return
    }

    when (val o = overlay) {
        is Overlay.Crop -> {
            val item = state.photos.firstOrNull { it.position == o.position }
            val row = item?.let { state.rowsById[it.photo.id] }
            if (item == null || row == null) {
                overlay = null
            } else {
                if (tiktok) {
                    CropEditor(
                        photo = item.photo,
                        imageWidth = row.width,
                        imageHeight = row.height,
                        initial = state.tiktokFrames.getOrNull(o.position) ?: TikTokFrame.fit(row.width, row.height),
                        autoCrop = { vm.autoTikTokCrop(o.position) },
                        onDone = { vm.setTikTokCrop(o.position, it); overlay = null },
                        onCancel = { overlay = null },
                        tiktok = true,
                    )
                } else {
                    CropEditor(
                        photo = item.photo,
                        imageWidth = row.width,
                        imageHeight = row.height,
                        initial = SmartCrop.Rect(item.cropLeft, item.cropTop, item.cropRight, item.cropBottom),
                        autoCrop = { vm.autoCrop(item.photo.id) },
                        onDone = { vm.setCrop(o.position, it); overlay = null },
                        onCancel = { overlay = null },
                    )
                }
            }
            return
        }
        is Overlay.Swap -> {
            val current = state.photos.firstOrNull { it.position == o.position }
            PhotoPicker(
                photos = state.eventPhotos,
                replacing = current?.let { c -> state.eventPhotos.firstOrNull { it.row.photo.id == c.photo.id } },
                onPick = { vm.swap(o.position, it); overlay = null },
                onClose = { overlay = null },
            )
            return
        }
        Overlay.Add -> {
            PhotoPicker(
                photos = state.eventPhotos,
                replacing = null,
                onPick = { vm.add(it); overlay = null },
                onClose = { overlay = null },
            )
            return
        }
        null -> Unit
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (tiktok) Res.string.editor_title_tiktok else Res.string.editor_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.detail_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        ReorderableList(
            photos = state.photos,
            scoreOf = { state.rowsById[it]?.finalScore },
            tiktokFrameOf = if (tiktok) { position -> state.tiktokFrames.getOrNull(position) } else null,
            modifier = Modifier.fillMaxSize().padding(padding),
            header = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (!tiktok) PostCheckCard(state.checks, state.rules)
                    Text(
                        stringResource(if (tiktok) Res.string.editor_hint_tiktok else Res.string.editor_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            footer = {
                if (state.photos.size < PostRules.INSTAGRAM_MAX_PHOTOS) {
                    OutlinedButton(onClick = { overlay = Overlay.Add }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(Res.string.editor_add))
                    }
                }
            },
            onReorder = vm::reorder,
            onCrop = { overlay = Overlay.Crop(it) },
            onSwap = { overlay = Overlay.Swap(it) },
            onRemove = vm::remove,
        )
    }
}

/**
 * Liste der Bilder; lange drücken und ziehen ändert die Reihenfolge. Die
 * Liste wird lokal umsortiert und erst beim Loslassen gespeichert.
 */
@Composable
private fun ReorderableList(
    photos: List<PostPhotoWithPhoto>,
    scoreOf: (Long) -> Float?,
    /** TikTok: 9:16-Ausschnitt je Position; null = Instagram (4:5). */
    tiktokFrameOf: ((Int) -> SmartCrop.Rect?)?,
    modifier: Modifier,
    header: @Composable () -> Unit,
    footer: @Composable () -> Unit,
    onReorder: (List<Long>) -> Unit,
    onCrop: (Int) -> Unit,
    onSwap: (Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    val order = remember { mutableStateListOf<PostPhotoWithPhoto>() }
    var draggingId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val listState = rememberLazyListState()
    // Neuer Stand aus der Datenbank → übernehmen (nicht mitten im Ziehen).
    LaunchedEffect(photos) {
        if (draggingId == null) {
            order.clear()
            order.addAll(photos.sortedBy { it.position })
        }
    }
    val latestPhotos by rememberUpdatedState(photos)

    fun keyOf(p: PostPhotoWithPhoto) = "photo_${p.photo.id}"

    LazyColumn(
        state = listState,
        modifier = modifier.pointerInput(Unit) {
            detectDragGesturesAfterLongPress(
                onDragStart = { offset ->
                    val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                        offset.y.toInt() in it.offset..(it.offset + it.size) && (it.key as? String)?.startsWith("photo_") == true
                    }
                    draggingId = (hit?.key as? String)?.removePrefix("photo_")?.toLongOrNull()
                    dragOffset = 0f
                },
                onDrag = { change, amount ->
                    val id = draggingId ?: return@detectDragGesturesAfterLongPress
                    change.consume()
                    dragOffset += amount.y
                    val items = listState.layoutInfo.visibleItemsInfo
                    val current = items.firstOrNull { it.key == "photo_$id" } ?: return@detectDragGesturesAfterLongPress
                    val center = current.offset + dragOffset + current.size / 2f
                    val target = items.firstOrNull {
                        it.key != current.key && (it.key as? String)?.startsWith("photo_") == true &&
                            center.toInt() in it.offset..(it.offset + it.size)
                    } ?: return@detectDragGesturesAfterLongPress
                    val from = order.indexOfFirst { it.photo.id == id }
                    val to = order.indexOfFirst { keyOf(it) == target.key }
                    if (from < 0 || to < 0) return@detectDragGesturesAfterLongPress
                    order.add(to, order.removeAt(from))
                    // Fingerposition halten: das Element sitzt jetzt an der Stelle des Ziels.
                    dragOffset += current.offset - target.offset
                },
                onDragEnd = {
                    val newOrder = order.map { it.photo.id }
                    if (newOrder != latestPhotos.sortedBy { it.position }.map { it.photo.id }) onReorder(newOrder)
                    draggingId = null
                    dragOffset = 0f
                },
                onDragCancel = {
                    draggingId = null
                    dragOffset = 0f
                    order.clear()
                    order.addAll(latestPhotos.sortedBy { it.position })
                },
            )
        },
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") { header() }
        items(order, key = { keyOf(it) }) { item ->
            val index = order.indexOf(item)
            val dragging = item.photo.id == draggingId
            EditorRow(
                item = item,
                index = index,
                score = scoreOf(item.photo.id),
                tiktok = tiktokFrameOf != null,
                tiktokFrame = tiktokFrameOf?.invoke(item.position),
                canRemove = order.size > 1,
                modifier = if (dragging) {
                    Modifier
                        .zIndex(1f)
                        .graphicsLayer { translationY = dragOffset }
                        .shadow(8.dp, MaterialTheme.shapes.large)
                } else {
                    Modifier.animateItem()
                },
                onCrop = { onCrop(item.position) },
                onSwap = { onSwap(item.position) },
                onRemove = { onRemove(item.position) },
            )
        }
        item(key = "footer") { footer() }
    }
}

@Composable
private fun EditorRow(
    item: PostPhotoWithPhoto,
    index: Int,
    score: Float?,
    tiktok: Boolean,
    tiktokFrame: SmartCrop.Rect?,
    canRemove: Boolean,
    modifier: Modifier,
    onCrop: () -> Unit,
    onSwap: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(Res.drawable.ic_drag_handle),
                contentDescription = stringResource(Res.string.editor_drag),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            if (tiktok) {
                TikTokPhoto(
                    item.photo,
                    tiktokFrame,
                    Modifier
                        .width(52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onCrop),
                )
            } else {
                CroppedPhoto(
                    item,
                    Modifier
                        .width(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onCrop),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.check_photo_one, index + 1), style = MaterialTheme.typography.titleSmall)
                if (score != null) {
                    Text(
                        formatScore(score),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(onClick = onCrop) {
                Icon(painterResource(Res.drawable.ic_crop), contentDescription = stringResource(Res.string.editor_crop))
            }
            IconButton(onClick = onSwap) {
                Icon(painterResource(Res.drawable.ic_swap), contentDescription = stringResource(Res.string.editor_swap))
            }
            IconButton(onClick = onRemove, enabled = canRemove) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(Res.string.editor_remove))
            }
        }
    }
}
