package app.postbuddy.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.posts.PostCheck
import app.postbuddy.posts.PostCheck.Kind
import app.postbuddy.posts.PostCheck.Level
import app.postbuddy.posts.PostRulesConfig

/** Checkliste eines Posts: Hinweise oben, aufklappbar alle erfüllten Punkte. */
@Composable
fun PostCheckCard(items: List<PostCheck.Item>, rules: PostRulesConfig, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    val problems = items.filter { it.level != Level.OK }.sortedByDescending { it.level }
    val shown = if (expanded) problems + items.filter { it.level == Level.OK } else problems
    PbCard(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { expanded = !expanded },
        ) {
            SectionLabel(stringResource(Res.string.check_title), Modifier.weight(1f))
            Text(
                if (problems.isEmpty()) {
                    stringResource(Res.string.check_all_good)
                } else {
                    pluralStringResource(Res.plurals.check_hints, problems.size, problems.size)
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (problems.any { it.level == Level.WARN }) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
            )
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(if (expanded) Res.string.check_collapse else Res.string.check_expand),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        shown.forEach { item ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                val (icon, tint) = when (item.level) {
                    Level.OK -> Icons.Filled.CheckCircle to MaterialTheme.colorScheme.secondary
                    Level.HINT -> Icons.Filled.Info to MaterialTheme.colorScheme.onSurfaceVariant
                    Level.WARN -> Icons.Filled.Warning to MaterialTheme.colorScheme.error
                }
                Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    checkText(item, rules),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (item.level == Level.OK) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
                )
            }
        }
    }
}

@Composable
private fun positions(item: PostCheck.Item): String {
    val list = item.positions.map { it + 1 }
    return if (list.size == 1) {
        stringResource(Res.string.check_photo_one, list.first())
    } else {
        stringResource(Res.string.check_photo_many, list.joinToString(", "))
    }
}

@Composable
private fun checkText(item: PostCheck.Item, rules: PostRulesConfig): String {
    val ok = item.level == Level.OK
    return when (item.kind) {
        Kind.COUNT -> when (item.level) {
            Level.OK -> stringResource(Res.string.check_count_ok, item.value)
            Level.HINT -> stringResource(Res.string.check_count_rule, item.value, rules.minPhotos, rules.maxPhotos)
            Level.WARN -> stringResource(Res.string.check_count_max, item.value)
        }
        Kind.HOOK_FIRST -> if (ok) stringResource(Res.string.check_hook_ok) else stringResource(Res.string.check_hook_warn, positions(item))
        Kind.SECOND_DIFFERENT -> stringResource(if (ok) Res.string.check_second_ok else Res.string.check_second_warn)
        Kind.SIMILAR_NEIGHBOURS -> if (ok) stringResource(Res.string.check_similar_ok) else stringResource(Res.string.check_similar_warn, positions(item))
        Kind.COLORS -> if (ok) stringResource(Res.string.check_colors_ok) else stringResource(Res.string.check_colors_hint, positions(item))
        Kind.FACES_CUT -> if (ok) stringResource(Res.string.check_faces_ok) else stringResource(Res.string.check_faces_warn, positions(item))
        Kind.GRID_SAFE -> stringResource(if (ok) Res.string.check_grid_ok else Res.string.check_grid_hint)
        Kind.RESOLUTION -> if (ok) stringResource(Res.string.check_resolution_ok) else stringResource(Res.string.check_resolution_hint, positions(item))
        Kind.CAPTION_FIRST_LINE -> if (ok) stringResource(Res.string.check_first_line_ok) else stringResource(Res.string.check_first_line_hint, item.value)
        Kind.HASHTAGS -> when (item.level) {
            Level.OK -> stringResource(Res.string.check_hashtags_ok, item.value)
            Level.HINT -> stringResource(Res.string.check_hashtags_rule, item.value, rules.minHashtags, rules.maxHashtags)
            Level.WARN -> stringResource(Res.string.check_hashtags_max, item.value)
        }
        Kind.ENGAGEMENT_BAIT -> stringResource(if (ok) Res.string.check_bait_ok else Res.string.check_bait_warn)
        Kind.QUESTIONS -> if (ok) stringResource(Res.string.check_questions_ok) else stringResource(Res.string.check_questions_hint, item.value)
    }
}
