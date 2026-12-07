package app.postbuddy.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import app.postbuddy.ui.common.LocalAppServices
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.ui.common.PbCard
import app.postbuddy.ui.common.SectionLabel
import app.postbuddy.ui.common.appViewModel
import app.postbuddy.ui.common.imageModel
import app.postbuddy.ui.platform.rememberFolderPicker
import app.postbuddy.ui.me.MeCard
import app.postbuddy.ui.model.ModelCard
import app.postbuddy.work.ScanState
import coil3.compose.AsyncImage

@Composable
fun HomeScreen(onOpenMe: () -> Unit, onOpenEvent: (Long) -> Unit, modifier: Modifier = Modifier) {
    val vm = appViewModel { HomeViewModel(it) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val pickFolder = rememberFolderPicker { uri -> vm.onFolderPicked(uri, onOpenEvent) }

    LifecycleResumeEffect(Unit) {
        vm.onResume()
        onPauseOrDispose { }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text = stringResource(Res.string.app_name), style = MaterialTheme.typography.headlineMedium)

        val events = state.events ?: return@Column
        if (events.isEmpty()) {
            OnboardingCard(onChoose = pickFolder)
            return@Column
        }

        // --- Ereignisse -------------------------------------------------------
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(stringResource(Res.string.events_title), Modifier.weight(1f))
            IconButton(onClick = vm::scanNow, enabled = state.scan !is ScanState.Running) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(Res.string.home_scan_now))
            }
            FilledTonalButton(onClick = pickFolder) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(Res.string.event_new))
            }
        }
        when (val scan = state.scan) {
            is ScanState.Running -> Column {
                Text(
                    text = if (scan.found > 0) {
                        pluralStringResource(Res.plurals.home_scanning_progress, scan.found, scan.found)
                    } else {
                        stringResource(Res.string.home_scanning)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            ScanState.Failed -> Text(
                text = stringResource(Res.string.home_scan_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            ScanState.Idle -> Unit
        }
        events.forEach { EventRow(it, scanning = state.scan is ScanState.Running, onClick = { onOpenEvent(it.summary.id) }) }

        // --- Analyse & Einrichtung --------------------------------------------
        Spacer(Modifier.height(4.dp))
        AnalysisCard(state.analysisCounts, state.analysis, state.ai, onAnalyzeNow = vm::analyzeNow)
        if (!state.modelInstalled) ModelCard(full = false)
        MeCard(full = false, onOpen = onOpenMe)
    }
}

@Composable
private fun OnboardingCard(onChoose: () -> Unit) {
    PbCard {
        Icon(
            painter = painterResource(Res.drawable.ic_folder),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
        )
        Spacer(Modifier.height(16.dp))
        Text(stringResource(Res.string.event_onboarding_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(Res.string.event_onboarding_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onChoose) { Text(stringResource(Res.string.event_choose_folder)) }
    }
}

@Composable
private fun EventRow(item: EventItem, scanning: Boolean, onClick: () -> Unit) {
    val e = item.summary
    val context = LocalAppServices.current.ui
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                if (item.cover != null) {
                    AsyncImage(
                        model = imageModel(context, item.cover),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        painterResource(Res.drawable.ic_folder),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    pluralStringResource(Res.plurals.home_photo_count, e.photoCount, e.photoCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                EventStatus(item, scanning)
            }
        }
    }
}

@Composable
fun EventStatus(item: EventItem, scanning: Boolean) {
    val e = item.summary
    val (text, warn) = when {
        item.accessLost -> stringResource(Res.string.event_access_lost_short) to true
        e.photoCount == 0 && (scanning || e.lastScanAt == null) -> stringResource(Res.string.event_status_scanning) to false
        e.photoCount == 0 -> stringResource(Res.string.event_status_empty) to false
        e.pendingCount > 0 -> pluralStringResource(Res.plurals.event_status_analyzing, e.pendingCount, e.pendingCount) to false
        e.postCount > 0 -> pluralStringResource(Res.plurals.event_status_posts, e.postCount, e.postCount) to false
        else -> stringResource(Res.string.event_status_planning) to false
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (warn) {
            Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
        )
        if (e.postedCount > 0) {
            Text(
                " · " + pluralStringResource(Res.plurals.event_status_posted, e.postedCount, e.postedCount),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
