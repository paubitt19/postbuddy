package app.postbuddy.ui.rules

import app.postbuddy.ui.platform.rememberCreateDocument
import app.postbuddy.ui.platform.rememberOpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.postbuddy.ui.common.LocalAppServices
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.ai.CaptionLanguage
import app.postbuddy.posts.PostRules
import app.postbuddy.posts.PostRulesConfig
import app.postbuddy.ui.common.PbCard
import app.postbuddy.ui.common.SectionLabel
import app.postbuddy.ui.common.appViewModel
import app.postbuddy.ui.common.formatScore
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostRulesScreen(onBack: () -> Unit) {
    val vm = appViewModel { PostRulesViewModel(it) }
    val rules by vm.rules.collectAsStateWithLifecycle()
    val captionLanguage by vm.captionLanguage.collectAsStateWithLifecycle()
    val context = LocalAppServices.current.ui
    val exportedText = stringResource(Res.string.rules_exported)
    val importedText = stringResource(Res.string.rules_imported)
    val failedText = stringResource(Res.string.rules_file_failed)
    val exportRules = rememberCreateDocument("application/json") { uri ->
        vm.export(uri) { ok -> context.toast(if (ok) exportedText else failedText) }
    }
    val importRules = rememberOpenDocument(listOf("application/json", "text/plain", "application/octet-stream")) { uri ->
        vm.import(uri) { ok -> context.toast(if (ok) importedText else failedText) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.rules_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.detail_back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(Res.string.rules_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SectionLabel(stringResource(Res.string.rules_section_selection), Modifier.padding(top = 8.dp))
            PbCard {
                IntRange(
                    title = stringResource(Res.string.rules_photos),
                    value = rules.minPhotos..rules.maxPhotos,
                    bounds = 1..PostRules.INSTAGRAM_MAX_PHOTOS,
                    label = { stringResource(Res.string.rules_photos_value, it.first, it.last) },
                    onDone = { vm.update(rules.copy(minPhotos = it.first, maxPhotos = it.last)) },
                )
                Divider()
                IntSlider(
                    title = stringResource(Res.string.rules_max_posts),
                    description = stringResource(Res.string.rules_max_posts_desc),
                    value = rules.maxPosts,
                    bounds = 1..PostRulesConfig.MAX_POSTS_LIMIT,
                    onDone = { vm.update(rules.copy(maxPosts = it)) },
                )
                Divider()
                IntSlider(
                    title = stringResource(Res.string.rules_alternatives),
                    description = stringResource(Res.string.rules_alternatives_desc),
                    value = rules.alternatives,
                    bounds = 0..PostRulesConfig.MAX_ALTERNATIVES,
                    onDone = { vm.update(rules.copy(alternatives = it)) },
                )
                Divider()
                ScoreSlider(
                    value = rules.minScore,
                    onDone = { vm.update(rules.copy(minScore = it)) },
                )
            }

            SectionLabel(stringResource(Res.string.rules_section_order), Modifier.padding(top = 8.dp))
            PbCard {
                SwitchRow(stringResource(Res.string.rules_hook_first), stringResource(Res.string.rules_hook_first_desc), rules.hookFirst) {
                    vm.update(rules.copy(hookFirst = it))
                }
                SwitchRow(stringResource(Res.string.rules_calm_ending), stringResource(Res.string.rules_calm_ending_desc), rules.calmEnding) {
                    vm.update(rules.copy(calmEnding = it))
                }
                SwitchRow(stringResource(Res.string.rules_avoid_similar), stringResource(Res.string.rules_avoid_similar_desc), rules.avoidSimilar) {
                    vm.update(rules.copy(avoidSimilar = it))
                }
                SwitchRow(stringResource(Res.string.rules_colors), stringResource(Res.string.rules_colors_desc), rules.consistentColors) {
                    vm.update(rules.copy(consistentColors = it))
                }
            }

            SectionLabel(stringResource(Res.string.rules_section_texts), Modifier.padding(top = 8.dp))
            PbCard {
                Text(stringResource(Res.string.model_language), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(Res.string.model_language_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                val languages = CaptionLanguage.entries
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    languages.forEachIndexed { i, lang ->
                        SegmentedButton(
                            selected = captionLanguage == lang,
                            onClick = { vm.setCaptionLanguage(lang) },
                            shape = SegmentedButtonDefaults.itemShape(i, languages.size),
                            icon = {},
                        ) {
                            Text(stringResource(if (lang == CaptionLanguage.DE) Res.string.language_de else Res.string.language_en))
                        }
                    }
                }
                Divider()
                IntRange(
                    title = stringResource(Res.string.rules_hashtags),
                    value = rules.minHashtags..rules.maxHashtags,
                    bounds = 1..PostRules.INSTAGRAM_MAX_HASHTAGS,
                    label = { stringResource(Res.string.rules_hashtags_value, it.first, it.last) },
                    onDone = { vm.update(rules.copy(minHashtags = it.first, maxHashtags = it.last)) },
                )
                Text(
                    stringResource(Res.string.rules_hashtags_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionLabel(stringResource(Res.string.rules_section_file), Modifier.padding(top = 8.dp))
            PbCard {
                Text(
                    stringResource(Res.string.rules_file_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { exportRules("post_rules.json") }) { Text(stringResource(Res.string.rules_export)) }
                    OutlinedButton(onClick = { importRules() }) {
                        Text(stringResource(Res.string.rules_import))
                    }
                }
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = vm::reset) { Text(stringResource(Res.string.rules_reset)) }
            }
        }
    }
}

@Composable
private fun Divider() {
    Spacer(Modifier.height(12.dp))
    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun IntRange(
    title: String,
    value: kotlin.ranges.IntRange,
    bounds: kotlin.ranges.IntRange,
    label: @Composable (kotlin.ranges.IntRange) -> String,
    onDone: (kotlin.ranges.IntRange) -> Unit,
) {
    var local by remember { mutableStateOf(value.first.toFloat()..value.last.toFloat()) }
    LaunchedEffect(value) { local = value.first.toFloat()..value.last.toFloat() }
    val current = local.start.roundToInt()..local.endInclusive.roundToInt()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(label(current), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
    }
    RangeSlider(
        value = local,
        onValueChange = { local = it },
        valueRange = bounds.first.toFloat()..bounds.last.toFloat(),
        steps = (bounds.last - bounds.first - 1).coerceAtLeast(0),
        onValueChangeFinished = { onDone(current) },
    )
}

@Composable
private fun IntSlider(title: String, description: String, value: Int, bounds: kotlin.ranges.IntRange, onDone: (Int) -> Unit) {
    var local by remember { mutableFloatStateOf(value.toFloat()) }
    LaunchedEffect(value) { local = value.toFloat() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Text("${local.roundToInt()}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
    }
    Slider(
        value = local,
        onValueChange = { local = it },
        valueRange = bounds.first.toFloat()..bounds.last.toFloat(),
        steps = (bounds.last - bounds.first - 1).coerceAtLeast(0),
        onValueChangeFinished = { onDone(local.roundToInt()) },
    )
}

/** Mindestwert in Zehntel-Noten (3,0 … 7,0 in Schritten von 0,5). */
@Composable
private fun ScoreSlider(value: Float, onDone: (Float) -> Unit) {
    var local by remember { mutableFloatStateOf(value) }
    LaunchedEffect(value) { local = value }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.rules_min_score), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.rules_min_score_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(formatScore(local), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.secondary)
    }
    Slider(
        value = local,
        onValueChange = { local = (it * 20f).roundToInt() / 20f },
        valueRange = 0.3f..0.7f,
        steps = 7,
        onValueChangeFinished = { onDone(local) },
    )
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
