package app.postbuddy.ui.events

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import app.postbuddy.ui.common.LocalAppServices
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import app.postbuddy.resources.Res
import app.postbuddy.resources.*
import app.postbuddy.posts.TikTokFrame
import app.postbuddy.ui.common.PbCard
import app.postbuddy.ui.common.SectionLabel
import app.postbuddy.ui.common.TikTokPhoto

/** Die Bilder der TikTok-Version, schmaler als bei Instagram (9:16 ist hoch). */
@Composable
fun TikTokPager(state: PostScreenState) {
    val pager = rememberPagerState { state.photos.size }
    Box {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 72.dp),
            pageSpacing = 8.dp,
        ) { page ->
            TikTokPhoto(
                state.photos[page].photo,
                state.tiktokFrames?.getOrNull(page),
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
            )
        }
        Text(
            "${pager.currentPage + 1} / ${state.photos.size}",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 84.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/** Teilen an TikTok, Status „Auf TikTok gepostet“. */
@Composable
fun TikTokShare(
    state: PostScreenState,
    onShare: () -> Unit,
    onMarkPosted: () -> Unit,
    onUnmark: () -> Unit,
) {
    val post = state.post ?: return
    val context = LocalAppServices.current.ui
    val installed = remember { context.sharing.tiktokInstalled }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        post.tiktokPostedAt?.let { at ->
            PbCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(
                            Res.string.tiktok_posted_at,
                            LocalAppServices.current.ui.formatRelativeTime(at),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onUnmark) { Text(stringResource(Res.string.post_unmark)) }
            }
        }
        Button(onClick = onShare, enabled = !state.exporting, modifier = Modifier.fillMaxWidth()) {
            if (state.exporting) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(Res.string.post_preparing))
            } else {
                Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(if (installed) Res.string.tiktok_share else Res.string.post_share))
            }
        }
        if (!post.postedOnTikTok) {
            OutlinedButton(onClick = onMarkPosted, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.tiktok_mark_posted))
            }
        }
        if (state.photos.size > TikTokFrame.MAX_PHOTOS) {
            Text(
                stringResource(Res.string.tiktok_too_many, TikTokFrame.MAX_PHOTOS),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Text(
            stringResource(Res.string.tiktok_share_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Titel, Beschreibung und Hashtags der TikTok-Version. */
@Composable
fun TikTokTexts(state: PostScreenState, onCopy: (String) -> Unit, onRewrite: () -> Unit, onEdit: () -> Unit) {
    val post = state.post ?: return
    when {
        post.hasTikTokTexts -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val title = post.tiktokTitle.orEmpty()
            TextCard(
                label = stringResource(Res.string.tiktok_title_label),
                counter = stringResource(Res.string.tiktok_title_count, title.length, TikTokFrame.TITLE_MAX_CHARS),
                text = title,
                onCopy = { onCopy(title) },
            )
            TextCard(
                label = stringResource(Res.string.tiktok_description_label),
                counter = null,
                text = state.tiktokDescriptionText,
                onCopy = { onCopy(state.tiktokDescriptionText) },
            )
            Row {
                TextButton(onClick = onEdit) { Text(stringResource(Res.string.text_edit)) }
                if (!post.postedOnTikTok && state.aiReady) {
                    TextButton(onClick = onRewrite) { Text(stringResource(Res.string.post_caption_rewrite)) }
                }
            }
        }
        !state.aiReady -> Column {
            Text(
                stringResource(Res.string.post_caption_no_ai),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onEdit) { Text(stringResource(Res.string.text_write_own)) }
        }
        post.tiktokError != null -> Column {
            Text(
                stringResource(Res.string.tiktok_texts_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Row {
                TextButton(onClick = onRewrite) { Text(stringResource(Res.string.post_caption_retry)) }
                TextButton(onClick = onEdit) { Text(stringResource(Res.string.text_write_own)) }
            }
        }
        else -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(if (post.hasCaptions) Res.string.tiktok_texts_pending else Res.string.tiktok_texts_waiting),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TextCard(label: String, counter: String?, text: String, onCopy: () -> Unit) {
    PbCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel(label)
                if (counter != null) {
                    Text(counter, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = onCopy) { Text(stringResource(Res.string.tiktok_copy)) }
        }
        Spacer(Modifier.height(4.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
