package app.postbuddy.ui.events

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.ui.common.LocalAppServices
import app.postbuddy.resources.*
import app.postbuddy.ui.common.CroppedPhoto
import app.postbuddy.ui.common.PbCard
import app.postbuddy.ui.common.SectionLabel
import app.postbuddy.ui.common.appViewModel
import app.postbuddy.ui.platform.rememberFolderPicker
import app.postbuddy.ui.home.EventStatus
import app.postbuddy.work.AnalysisRunState
import app.postbuddy.work.ScanState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventScreen(eventId: Long, onBack: () -> Unit, onOpenPost: (Long) -> Unit) {
    val vm = appViewModel(key = "event_$eventId") { EventViewModel(it, eventId) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val pickFolder = rememberFolderPicker(vm::onFolderPicked)
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    LifecycleResumeEffect(Unit) {
        vm.onResume()
        onPauseOrDispose { }
    }

    val event = state.event
    if (state.loaded && event == null) {
        // Ereignis wurde entfernt.
        onBack()
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(event?.summary?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.detail_back))
                    }
                },
                actions = {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(Res.string.more))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.event_rename)) },
                            onClick = { menu = false; renaming = true },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.home_scan_now)) },
                            onClick = { menu = false; vm.rescan() },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.event_remove)) },
                            onClick = { menu = false; removing = true },
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (event == null) return@Scaffold
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column {
                    Text(
                        pluralStringResource(Res.plurals.home_photo_count, event.summary.photoCount, event.summary.photoCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    EventStatus(event, scanning = state.scan is ScanState.Running)
                    val running = state.analysis as? AnalysisRunState.Running
                    if (state.scan is ScanState.Running || (running != null && event.summary.pendingCount > 0)) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }

            if (event.accessLost) {
                item {
                    PbCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(12.dp))
                            Text(stringResource(Res.string.folder_access_lost_title), style = MaterialTheme.typography.titleMedium)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(Res.string.event_access_lost_body, event.summary.name),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = pickFolder) { Text(stringResource(Res.string.event_choose_folder)) }
                    }
                }
            }

            if (state.edited.isNotEmpty()) {
                item {
                    SectionLabel(
                        stringResource(
                            if (state.edited.none { it.post.edited }) Res.string.event_tiktok_title else Res.string.event_edited_title,
                        ),
                    )
                }
                items(state.edited, key = { "edited_${it.post.id}" }) { p ->
                    EditedCard(p, onOpen = { onOpenPost(p.post.id) })
                }
            }

            if (state.slots.isEmpty() && state.edited.isEmpty()) {
                item { EmptySuggestions(event.summary.pendingCount, event.summary.photoCount, state.analysis, vm::analyzeNow) }
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel(stringResource(Res.string.home_suggestions_title), Modifier.weight(1f))
                        TextButton(onClick = vm::newSuggestions) {
                            Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.event_new_suggestions))
                        }
                    }
                }
                items(state.slots, key = { "slot_${it.slot}" }) { slot ->
                    SlotCard(slot, onOpenPost)
                }
            }

            if (state.posted.isNotEmpty()) {
                item { SectionLabel(stringResource(Res.string.event_posted_title), Modifier.padding(top = 8.dp)) }
                items(state.posted, key = { "posted_${it.post.id}" }) { p ->
                    PostedRow(p, onClick = { onOpenPost(p.post.id) })
                }
            }
        }
    }

    if (renaming && event != null) {
        RenameDialog(event.summary.name, onDismiss = { renaming = false }, onConfirm = { vm.rename(it); renaming = false })
    }
    if (removing && event != null) {
        AlertDialog(
            onDismissRequest = { removing = false },
            title = { Text(stringResource(Res.string.event_remove_title, event.summary.name)) },
            text = { Text(stringResource(Res.string.event_remove_body)) },
            confirmButton = {
                TextButton(onClick = { removing = false; vm.remove(onBack) }) { Text(stringResource(Res.string.event_remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = false }) { Text(stringResource(Res.string.dialog_cancel)) } },
        )
    }
}

@Composable
private fun EmptySuggestions(pending: Int, photos: Int, analysis: AnalysisRunState, onAnalyzeNow: () -> Unit) {
    PbCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(Res.drawable.ic_auto_awesome),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = when {
                    photos == 0 -> stringResource(Res.string.event_empty_no_photos)
                    pending > 0 -> stringResource(Res.string.event_empty_analyzing)
                    else -> stringResource(Res.string.event_empty_planning)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        if (photos > 0 && analysis !is AnalysisRunState.Running) {
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onAnalyzeNow) { Text(stringResource(Res.string.analysis_start_now)) }
        }
    }
}

/** Ein Vorschlag mit Umschalter Vorschlag / Alternative 1 / Alternative 2. */
@Composable
private fun SlotCard(slot: SlotUi, onOpenPost: (Long) -> Unit) {
    var selected by rememberSaveable(slot.slot) { mutableIntStateOf(0) }
    val current = slot.variants.getOrElse(selected) { slot.variants.first() }
    PbCard {
        Text(stringResource(Res.string.post_title, slot.slot + 1), style = MaterialTheme.typography.titleMedium)
        Text(
            pluralStringResource(Res.plurals.post_photo_count, current.photos.size, current.photos.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (slot.variants.size > 1) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                slot.variants.forEachIndexed { i, _ ->
                    FilterChip(
                        selected = i == selected,
                        onClick = { selected = i },
                        label = {
                            Text(
                                if (i == 0) stringResource(Res.string.post_variant_main) else stringResource(Res.string.post_variant_alt, i),
                            )
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(current.photos, key = { "${it.postId}_${it.position}" }) { p ->
                CroppedPhoto(
                    p,
                    Modifier
                        .width(if (p.position == 0) 120.dp else 88.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenPost(current.post.id) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        CaptionPreview(current)
        Spacer(Modifier.height(12.dp))
        Button(onClick = { onOpenPost(current.post.id) }) { Text(stringResource(Res.string.post_open)) }
    }
}

@Composable
private fun EditedCard(p: PostUi, onOpen: () -> Unit) {
    PbCard {
        Text(
            stringResource(if (p.post.edited) Res.string.post_title_edited else Res.string.post_title_tiktok),
            style = MaterialTheme.typography.titleMedium,
        )
        if (p.post.edited && p.post.postedOnTikTok) {
            Text(stringResource(Res.string.post_title_tiktok), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
        }
        Text(
            pluralStringResource(Res.plurals.post_photo_count, p.photos.size, p.photos.size),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(p.photos, key = { "${it.postId}_${it.position}" }) { photo ->
                CroppedPhoto(
                    photo,
                    Modifier
                        .width(if (photo.position == 0) 120.dp else 88.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpen),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        CaptionPreview(p)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onOpen) { Text(stringResource(Res.string.post_open)) }
    }
}

@Composable
private fun CaptionPreview(p: PostUi) {
    val post = p.post
    val text = when {
        post.hasCaptions || post.captionCustom != null -> post.chosenCaptionText.orEmpty()
        post.captionError != null -> stringResource(Res.string.post_caption_failed)
        else -> stringResource(Res.string.post_caption_pending)
    }
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (post.hasCaptions || post.captionCustom != null) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PostedRow(p: PostUi, onClick: () -> Unit) {
    PbCard(Modifier.clip(MaterialTheme.shapes.large).clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            p.photos.firstOrNull()?.let {
                CroppedPhoto(it, Modifier.width(56.dp).clip(RoundedCornerShape(8.dp)))
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    pluralStringResource(Res.plurals.post_photo_count, p.photos.size, p.photos.size),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (p.post.postedOnTikTok) {
                    Text(
                        stringResource(Res.string.post_title_tiktok),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                p.post.postedAt?.let {
                    Text(
                        stringResource(
                            Res.string.post_posted_at,
                            LocalAppServices.current.ui.formatRelativeTime(it),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.event_rename)) },
        text = {
            Column {
                Text(
                    stringResource(Res.string.event_rename_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text(stringResource(Res.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.dialog_cancel)) } },
    )
}
