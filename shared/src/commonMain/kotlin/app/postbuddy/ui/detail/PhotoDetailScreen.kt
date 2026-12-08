package app.postbuddy.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import app.postbuddy.ui.common.LocalAppServices
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.ui.platform.toast
import app.postbuddy.resources.*
import app.postbuddy.data.db.AnalysisState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import app.postbuddy.ai.AiPrompt
import app.postbuddy.data.db.PhotoAnalysisEntity
import app.postbuddy.data.db.PhotoWithAnalysis
import app.postbuddy.ui.common.PbCard
import app.postbuddy.ui.common.SectionLabel
import app.postbuddy.ui.common.appViewModel
import app.postbuddy.ui.common.formatScore
import app.postbuddy.ui.common.imageModel
import app.postbuddy.ui.common.problemLabels
import app.postbuddy.ui.common.HoverPreview
import coil3.compose.AsyncImage
import java.util.Locale

/** Detailansicht: großes Bild, Score-Aufschlüsselung, Serie, Rohmesswerte. */
@Composable
fun PhotoDetailScreen(photoId: Long, onBack: () -> Unit, onOpenPhoto: (Long) -> Unit) {
    val vm = appViewModel(key = "detail-$photoId") { PhotoDetailViewModel(it, photoId) }
    val state by vm.state.collectAsStateWithLifecycle()
    val photo = state.photo
    val context = LocalAppServices.current.ui

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.padding(4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.detail_back))
        }
        if (photo == null) return@Column

        AsyncImage(
            model = imageModel(context, photo),
            contentDescription = photo.displayName,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .background(Color.Black),
        )

        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val captured = state.analysis?.capturedAt ?: photo.lastModified
            Column {
                Text(photo.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(
                        Res.string.detail_captured,
                        context.formatDateTime(captured),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val analysis = state.analysis
            when {
                // Auch während einer anstehenden Neu-Analyse die bisherigen Werte zeigen.
                analysis != null && photo.analysisState in setOf(AnalysisState.DONE, AnalysisState.PENDING) -> {
                    if (photo.analysisState == AnalysisState.PENDING) {
                        InfoText(stringResource(Res.string.detail_reanalysis_pending))
                    }
                    if (analysis.hasMe) MeBadge()
                    AiCard(analysis, state)
                    ScoreCard(analysis)
                    if (state.series.size > 1) SeriesStrip(state.series, currentId = photo.id, onOpenPhoto = onOpenPhoto)
                    MeasurementsCard(analysis)
                }
                photo.analysisState == AnalysisState.SKIPPED ->
                    InfoText(stringResource(Res.string.detail_skipped, photo.analysisError.orEmpty()))
                photo.analysisState == AnalysisState.FAILED ->
                    InfoText(stringResource(Res.string.detail_failed, photo.analysisError.orEmpty()))
                else -> InfoText(stringResource(Res.string.detail_not_analyzed))
            }
        }
    }
}

/** "Du bist drauf" – Fotos mit dir rücken beim Sortieren nach vorn. */
@Composable
private fun MeBadge() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(Res.string.detail_me_badge),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun InfoText(text: String) {
    PbCard {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ScoreCard(a: PhotoAnalysisEntity) {
    PbCard {
        SectionLabel(stringResource(Res.string.detail_technical_score))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(formatScore(a.technicalScore), style = MaterialTheme.typography.displaySmall)
            Text(
                " / 10",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        ScoreBar(stringResource(Res.string.detail_sharpness), a.sharpnessScore)
        ScoreBar(stringResource(Res.string.detail_exposure), a.exposureScore)
        ScoreBar(stringResource(Res.string.detail_noise), a.noiseScore)

        Spacer(Modifier.height(8.dp))
        Text(
            text = if (a.faceCount == 0) {
                stringResource(Res.string.detail_no_faces)
            } else {
                pluralStringResource(Res.plurals.detail_faces, a.faceCount, a.faceCount) + " · " +
                    stringResource(if (a.closedEyesCount > 0) Res.string.detail_eyes_closed else Res.string.detail_eyes_open)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (a.closedEyesCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )

        val problems = problemLabels(a.flags)
        if (problems.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                problems.forEach { label ->
                    AssistChip(
                        onClick = {},
                        label = { Text(stringResource(label)) },
                        colors = AssistChipDefaults.assistChipColors(labelColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    )
                }
            }
        }
    }
}

/** KI-Urteil: Gesamtwert, Einzelnoten, Beschreibung, Caption mit Kopieren. */
@Composable
private fun AiCard(a: PhotoAnalysisEntity, state: PhotoDetailState) {
    val ai = state.ai
    if (ai == null) {
        // Erklären, warum (noch) kein Urteil da ist.
        InfoText(
            stringResource(
                when {
                    !a.isGroupBest -> Res.string.detail_ai_none_series
                    !state.modelInstalled -> Res.string.detail_ai_none_no_model
                    !state.aiAvailable -> Res.string.detail_ai_none_disabled
                    else -> Res.string.detail_ai_none_waiting
                },
            ),
        )
        return
    }
    if (!ai.ok) {
        InfoText(stringResource(Res.string.detail_ai_failed, ai.error.orEmpty()))
        return
    }
    val clipboard = LocalClipboardManager.current
    val context = LocalAppServices.current.ui
    PbCard {
        SectionLabel(stringResource(Res.string.detail_ai_title))
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(formatScore(a.finalScore), style = MaterialTheme.typography.displaySmall)
            Text(
                " / 10 · " + stringResource(Res.string.detail_overall),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        if (ai.subject.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(ai.subject, style = MaterialTheme.typography.bodyMedium)
        }
        if (ai.reason.isNotBlank()) {
            Text(
                ai.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))
        ScoreBar(stringResource(Res.string.detail_ai_hook), ai.hook / 10f)
        ScoreBar(stringResource(Res.string.detail_ai_aesthetic), ai.aesthetic / 10f)
        ScoreBar(stringResource(Res.string.detail_ai_composition), ai.composition / 10f)
        ScoreBar(stringResource(Res.string.detail_ai_light), ai.light / 10f)
        ScoreBar(stringResource(Res.string.detail_ai_moment), ai.moment / 10f)
        if (ai.flawsIntentional) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(Res.string.detail_ai_intentional),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }

        val hashtags = ai.hashtags.split(' ').filter { it.isNotBlank() }.take(AiPrompt.MAX_HASHTAGS)
            .joinToString(" ") { "#$it" }
        if (ai.caption.isNotBlank() || hashtags.isNotBlank()) {
            Spacer(Modifier.height(16.dp))
            SectionLabel(stringResource(Res.string.detail_ai_caption))
            Spacer(Modifier.height(6.dp))
            SelectionContainer {
                Column {
                    if (ai.caption.isNotBlank()) Text(ai.caption, style = MaterialTheme.typography.bodyLarge)
                    if (hashtags.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(hashtags, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = {
                    clipboard.setText(AnnotatedString(listOf(ai.caption, hashtags).filter { it.isNotBlank() }.joinToString("\n\n")))
                    context.toast(Res.string.detail_ai_copied)
                },
            ) { Text(stringResource(Res.string.detail_ai_copy)) }
        }

        val tags = ai.tags.split(',').filter { it.isNotBlank() }
        if (tags.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { tag ->
                    AssistChip(onClick = {}, label = { Text(tag, style = MaterialTheme.typography.labelSmall) })
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "%s · %s · %.1f s".format(Locale.getDefault(), ai.model, ai.backend, ai.durationMs / 1000f),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScoreBar(label: String, value: Float) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(formatScore(value), style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { value },
            modifier = Modifier.fillMaxWidth(),
            color = if (value >= 0.5f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun SeriesStrip(series: List<PhotoWithAnalysis>, currentId: Long, onOpenPhoto: (Long) -> Unit) {
    val context = LocalAppServices.current.ui
    Column {
        SectionLabel(stringResource(Res.string.detail_series_title, series.size))
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(series, key = { it.photo.id }) { item ->
                val selected = item.photo.id == currentId
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    HoverPreview(
                        item.photo,
                        Modifier
                            .size(84.dp)
                            .then(
                                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.secondary) else Modifier,
                            )
                            .clickable { if (!selected) onOpenPhoto(item.photo.id) },
                    ) {
                        AsyncImage(
                            model = imageModel(context, item.photo),
                            contentDescription = item.photo.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    val a = item.analysis
                    Text(
                        text = when {
                            a == null -> ""
                            a.isGroupBest -> "${formatScore(a.finalScore)} · ${stringResource(Res.string.detail_best_in_series)}"
                            // Ohne KI-Urteil ist der Wert nur die Technik-Note – so kennzeichnen.
                            !a.rated -> stringResource(Res.string.detail_series_technical, formatScore(a.finalScore))
                            else -> formatScore(a.finalScore)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (a?.isGroupBest == true) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Rohwerte zum Kalibrieren der Schwellen (technisch, bewusst nicht übersetzt). */
@Composable
private fun MeasurementsCard(a: PhotoAnalysisEntity) {
    val l = Locale.getDefault()
    PbCard {
        SectionLabel(stringResource(Res.string.detail_measurements))
        Spacer(Modifier.height(8.dp))
        val lines = listOfNotNull(
            if (a.edgeRatio >= 0f) "Kantenschärfe: %.2f".format(l, a.edgeRatio) else "Kantenschärfe: –",
            "Laplace: %.0f (gesamt %.0f)".format(l, a.sharpnessRaw, a.sharpnessGlobalRaw),
            "Lichter ≥250: %.1f %% · Tiefen ≤5: %.1f %%".format(l, a.highlightsClipped * 100, a.shadowsCrushed * 100),
            "Helligkeit Ø: %.0f · Rauschen σ: %.1f".format(l, a.meanLuma, a.noiseSigma),
            "Sättigung Ø: %.2f · Lächeln: %s".format(l, a.meanSaturation, a.maxSmile?.let { "%.2f".format(l, it) } ?: "–"),
            a.faceMeanLuma?.let {
                "Gesicht: Helligkeit %.0f · Lichter %.1f %%".format(l, it, (a.faceHighlightsClipped ?: 0f) * 100)
            },
            a.eyeOpenMin?.let {
                "Augen offen: %.2f · Kopfneigung: %.0f°".format(l, it, a.headPitch ?: 0f)
            },
            "Original: %d × %d%s".format(l, a.width, a.height, if (a.fromRawPreview) " (RAW-Vorschau)" else ""),
        )
        lines.forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
