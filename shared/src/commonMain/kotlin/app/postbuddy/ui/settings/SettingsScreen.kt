package app.postbuddy.ui.settings

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.postbuddy.ui.common.LocalAppServices
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.data.settings.AppSettings
import app.postbuddy.ui.common.AppLanguage
import app.postbuddy.learning.TasteModel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.roundToInt
import app.postbuddy.ui.common.PbCard
import app.postbuddy.ui.common.SectionLabel
import app.postbuddy.ui.common.appViewModel
import app.postbuddy.ui.model.ModelCard
import app.postbuddy.ui.me.MeCard

@Composable
fun SettingsScreen(onOpenMe: () -> Unit, onOpenRules: () -> Unit, modifier: Modifier = Modifier) {
    val vm = appViewModel { SettingsViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val counts by vm.analysisCounts.collectAsStateWithLifecycle()
    val hasLegacy by vm.hasLegacyFolder.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val learning by vm.learning.collectAsStateWithLifecycle()
    val s = settings ?: return

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(Res.string.settings_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(4.dp))

        // --- App-Sprache ------------------------------------------------------
        if (AppLanguage.isSupported(LocalAppServices.current.ui)) {
            SectionLabel(stringResource(Res.string.settings_section_language))
            PbCard { AppLanguageChooser() }
        }

        // --- Ereignisse -------------------------------------------------------
        SectionLabel(stringResource(Res.string.settings_section_events))
        PbCard {
            Text(
                stringResource(Res.string.settings_events_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SwitchRow(
                title = stringResource(Res.string.settings_include_subfolders),
                description = stringResource(Res.string.settings_include_subfolders_desc),
                checked = s.includeSubfolders,
                onCheckedChange = vm::setIncludeSubfolders,
            )
        }

        // --- Post-Regeln --------------------------------------------------------
        SectionLabel(stringResource(Res.string.rules_title), Modifier.padding(top = 8.dp))
        PbCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painter = painterResource(Res.drawable.ic_tune),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(Res.string.rules_summary, rules.minPhotos, rules.maxPhotos, rules.maxPosts, rules.alternatives),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = onOpenRules) { Text(stringResource(Res.string.rules_open)) }
        }

        // --- Analyse --------------------------------------------------------
        SectionLabel(stringResource(Res.string.settings_section_analysis), Modifier.padding(top = 8.dp))
        PbCard {
            if (hasLegacy) {
                Text(stringResource(Res.string.settings_analysis_window), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(Res.string.settings_analysis_window_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                val options = AppSettings.ANALYSIS_WINDOW_OPTIONS
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, days ->
                        SegmentedButton(
                            selected = s.analysisWindowDays == days,
                            onClick = { vm.setAnalysisWindowDays(days) },
                            shape = SegmentedButtonDefaults.itemShape(index, options.size),
                            icon = {},
                        ) {
                            Text(
                                if (days == 0) {
                                    stringResource(Res.string.settings_window_all)
                                } else {
                                    stringResource(Res.string.settings_window_days, days)
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(12.dp))
            }
            counts?.let { c ->
                Text(
                    stringResource(Res.string.settings_analysis_stats, c.analyzed, c.skipped, c.failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (c.failed > 0) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = vm::retryFailed) { Text(stringResource(Res.string.settings_retry_failed)) }
                }
            }
        }

        // --- KI ---------------------------------------------------------------
        SectionLabel(stringResource(Res.string.settings_section_ai), Modifier.padding(top = 8.dp))
        ModelCard(full = true)

        // --- Das bin ich ------------------------------------------------------
        SectionLabel(stringResource(Res.string.settings_section_me), Modifier.padding(top = 8.dp))
        MeCard(full = true, onOpen = onOpenMe)

        // --- Akku (nur Android: der Mac rechnet, solange die App offen ist) ---
        if (LocalAppServices.current.ui.supportsChargingOnly) {
            SectionLabel(stringResource(Res.string.settings_section_battery), Modifier.padding(top = 8.dp))
            PbCard {
                SwitchRow(
                    title = stringResource(Res.string.settings_charging_only),
                    description = stringResource(Res.string.settings_charging_only_desc),
                    checked = s.heavyWorkOnlyWhileCharging,
                    onCheckedChange = vm::setHeavyWorkOnlyWhileCharging,
                )
            }
        }

        // --- Datenschutz ----------------------------------------------------
        SectionLabel(stringResource(Res.string.settings_section_privacy), Modifier.padding(top = 8.dp))
        PbCard {
            Text(
                stringResource(Res.string.settings_privacy_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // --- Lernen (Etappe 6) -------------------------------------------------
        SectionLabel(stringResource(Res.string.learn_section), Modifier.padding(top = 8.dp))
        PbCard {
            LearningCard(
                settings = s,
                learning = learning,
                onLearnPhotos = vm::setLearnPhotos,
                onLearnCaptions = vm::setLearnCaptions,
                onReset = vm::resetLearning,
            )
        }

        // --- Über -----------------------------------------------------------
        SectionLabel(stringResource(Res.string.settings_section_about), Modifier.padding(top = 8.dp))
        PbCard {
            Text(
                stringResource(Res.string.settings_version, LocalAppServices.current.ui.appVersion),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LearningCard(
    settings: AppSettings,
    learning: LearningUi?,
    onLearnPhotos: (Boolean) -> Unit,
    onLearnCaptions: (Boolean) -> Unit,
    onReset: () -> Unit,
) {
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    Text(
        stringResource(Res.string.learn_intro),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // Fotoauswahl
    SwitchRow(
        title = stringResource(Res.string.learn_photos),
        description = stringResource(Res.string.learn_photos_desc),
        checked = settings.learnPhotos,
        onCheckedChange = onLearnPhotos,
    )
    if (learning != null && settings.learnPhotos) {
        val c = learning.counts
        val total = c.posted + c.preferred + c.rejected
        LearnFact(stringResource(Res.string.learn_photos_counts, c.posted, c.preferred, c.rejected))
        LearnFact(
            if (total < TasteModel.VERSION_STEP) {
                stringResource(Res.string.learn_photos_too_few)
            } else {
                stringResource(Res.string.learn_photos_strength, (minOf(1f, total.toFloat() / TasteModel.FULL_CONFIDENCE_AT) * 100).roundToInt())
            },
        )
    }
    // Caption-Stil
    SwitchRow(
        title = stringResource(Res.string.learn_captions),
        description = stringResource(Res.string.learn_captions_desc),
        checked = settings.learnCaptions,
        onCheckedChange = onLearnCaptions,
    )
    if (learning != null && settings.learnCaptions) {
        val kinds = listOf(Res.string.post_caption_short, Res.string.post_caption_story, Res.string.post_caption_funny)
        LearnFact(
            buildString {
                append(stringResource(Res.string.learn_instagram_examples, learning.instagramCount))
                learning.instagram.preferredKind?.let {
                    append(" · ").append(stringResource(Res.string.learn_preferred_kind, stringResource(kinds[it])))
                }
            },
        )
        learning.instagram.examples.take(2).forEach { LearnExample(it) }
        LearnFact(stringResource(Res.string.learn_tiktok_examples, learning.tiktokCount))
        learning.tiktok.examples.take(1).forEach { LearnExample(it) }
    }
    Spacer(Modifier.height(12.dp))
    OutlinedButton(onClick = { confirmReset = true }) { Text(stringResource(Res.string.learn_reset)) }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(Res.string.learn_reset_title)) },
            text = { Text(stringResource(Res.string.learn_reset_body)) },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; onReset() }) { Text(stringResource(Res.string.learn_reset)) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(Res.string.dialog_cancel)) } },
        )
    }
}

@Composable
private fun LearnFact(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.secondary,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun LearnExample(text: String) {
    Text(
        "„${text.replace('\n', ' ')}“",
        style = MaterialTheme.typography.bodySmall,
        fontStyle = FontStyle.Italic,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 8.dp, top = 2.dp),
    )
}

@Composable
private fun AppLanguageChooser() {
    val context = LocalAppServices.current.ui
    var selected by remember { mutableStateOf(AppLanguage.current(context)) }
    Text(
        stringResource(Res.string.settings_language_desc),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    val choices = AppLanguage.choices
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { i, tag ->
            SegmentedButton(
                selected = selected == tag,
                onClick = {
                    selected = tag
                    AppLanguage.set(context, tag)
                },
                shape = SegmentedButtonDefaults.itemShape(i, choices.size),
                icon = {},
            ) {
                // Sprachnamen in ihrer eigenen Sprache, damit man zurückfindet.
                Text(
                    when (tag) {
                        "de" -> "Deutsch"
                        "en" -> "English"
                        else -> stringResource(Res.string.settings_language_system)
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(2.dp))
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
