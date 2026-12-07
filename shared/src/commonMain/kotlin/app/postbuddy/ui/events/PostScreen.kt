package app.postbuddy.ui.events

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import app.postbuddy.ui.common.LocalAppServices
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.postbuddy.resources.Res
import app.postbuddy.ui.platform.toast
import app.postbuddy.resources.*
import app.postbuddy.data.db.Platform
import app.postbuddy.data.db.PostEntity
import app.postbuddy.data.db.PostStatus
import app.postbuddy.ui.common.CroppedPhoto
import app.postbuddy.ui.common.PbCard
import app.postbuddy.ui.common.PostCheckCard
import app.postbuddy.ui.common.SectionLabel
import app.postbuddy.ui.common.EditField
import app.postbuddy.ui.common.TextEditDialog
import app.postbuddy.posts.TikTokFrame
import app.postbuddy.ui.common.appViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostScreen(postId: Long, onBack: () -> Unit, onEdit: (tiktok: Boolean) -> Unit) {
    val vm = appViewModel(key = "post_$postId") { PostViewModel(it, postId) }
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalAppServices.current.ui
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    /** Nach dem Teilen zurück in der App → fragen, ob gepostet wurde (Plattform-Name). */
    var sharedAwaitingAnswer by rememberSaveable { mutableStateOf<String?>(null) }
    var askPosted by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    /** Offener Bearbeiten-Dialog: "caption", "hashtags" oder "tiktok". */
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (sharedAwaitingAnswer != null) {
            askPosted = sharedAwaitingAnswer
            sharedAwaitingAnswer = null
        }
    }

    val post = state.post
    if (state.loaded && post == null) {
        // Vorschlag wurde neu gebaut (z. B. nach "Doch nicht gepostet").
        onBack()
        return
    }

    val markedText = stringResource(Res.string.post_marked_posted)
    val undoText = stringResource(Res.string.post_undo)
    val markPosted = {
        vm.setPosted(true)
        scope.launch {
            if (snackbar.showSnackbar(markedText, undoText, withDismissAction = true) == SnackbarResult.ActionPerformed) {
                vm.setPosted(false)
            }
        }
    }
    val copiedText = stringResource(Res.string.post_caption_copied)
    val share = {
        vm.export { uris ->
            if (state.shareText.isNotBlank()) {
                context.sharing.copyText(state.shareText)
                context.toast(copiedText)
            }
            if (context.sharing.share(uris, state.shareText)) {
                if (post?.status == PostStatus.SUGGESTED) sharedAwaitingAnswer = Platform.INSTAGRAM.name
            } else {
                context.toast(Res.string.post_share_no_app)
            }
        }
    }

    val tiktokMarkedText = stringResource(Res.string.tiktok_marked_posted)
    val markTikTokPosted = {
        vm.setTikTokPosted(true)
        scope.launch {
            if (snackbar.showSnackbar(tiktokMarkedText, undoText, withDismissAction = true) == SnackbarResult.ActionPerformed) {
                vm.setTikTokPosted(false)
            }
        }
    }
    val textsCopied = stringResource(Res.string.tiktok_texts_copied)
    val copied = stringResource(Res.string.tiktok_copied)
    val shareTikTok = {
        vm.exportTikTok { uris ->
            val p = state.post
            if (p?.hasTikTokTexts == true) {
                // Erst Titel, dann Beschreibung: Beide stehen danach im Zwischenablage-Verlauf der Tastatur.
                context.sharing.copyText(p.tiktokTitle.orEmpty(), "TikTok-Titel")
                context.sharing.copyText(state.tiktokDescriptionText, "TikTok-Beschreibung")
                context.toast(textsCopied)
            }
            if (context.sharing.shareTikTok(uris)) {
                if (p?.postedOnTikTok == false) sharedAwaitingAnswer = Platform.TIKTOK.name
            } else {
                context.toast(Res.string.post_share_no_app)
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (post?.status == PostStatus.POSTED) {
                            stringResource(Res.string.post_title_posted)
                        } else if (post?.edited == true) {
                            stringResource(Res.string.post_title_edited)
                        } else if (post?.postedOnTikTok == true) {
                            stringResource(Res.string.post_title_tiktok)
                        } else {
                            stringResource(Res.string.post_title, (post?.slot ?: 0) + 1)
                        },
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.detail_back))
                    }
                },
                actions = {
                    if (post?.status == PostStatus.SUGGESTED) {
                        IconButton(onClick = { onEdit(state.platform == Platform.TIKTOK) }) {
                            Icon(Icons.Filled.Edit, contentDescription = stringResource(Res.string.post_edit))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        if (post == null) return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // --- Plattform ---------------------------------------------------
            val platforms = Platform.entries
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                platforms.forEachIndexed { i, p ->
                    SegmentedButton(
                        selected = state.platform == p,
                        onClick = { vm.setPlatform(p) },
                        shape = SegmentedButtonDefaults.itemShape(i, platforms.size),
                        icon = {},
                    ) {
                        Text(stringResource(if (p == Platform.INSTAGRAM) Res.string.platform_instagram else Res.string.platform_tiktok))
                    }
                }
            }
            if (state.platform == Platform.TIKTOK) {
                if (state.photos.isNotEmpty()) {
                    TikTokPager(state)
                    Text(
                        stringResource(Res.string.tiktok_frame_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TikTokShare(
                        state,
                        onShare = { shareTikTok() },
                        onMarkPosted = { markTikTokPosted() },
                        onUnmark = { vm.setTikTokPosted(false) },
                    )
                    if (post.status == PostStatus.SUGGESTED) {
                        OutlinedButton(onClick = { onEdit(true) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Edit, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.post_edit_tiktok))
                        }
                    }
                    if (state.exportFailed) {
                        Text(
                            stringResource(Res.string.post_export_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    SectionLabel(stringResource(Res.string.tiktok_texts_title), Modifier.padding(top = 8.dp))
                    TikTokTexts(
                        state,
                        onCopy = { text ->
                            context.sharing.copyText(text, "TikTok")
                            context.toast(copied)
                        },
                        onRewrite = vm::rewriteTikTokTexts,
                        onEdit = { editing = "tiktok" },
                    )
                    MusicTip(post)
                }
                return@Column
            }
            // --- Bilder (so, wie sie gepostet werden) ------------------------
            if (state.photos.isNotEmpty()) {
                val pager = rememberPagerState { state.photos.size }
                Box {
                    HorizontalPager(
                        state = pager,
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        pageSpacing = 8.dp,
                    ) { page ->
                        CroppedPhoto(state.photos[page], Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)))
                    }
                    Text(
                        "${pager.currentPage + 1} / ${state.photos.size}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp, end = 32.dp)
                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Text(
                    stringResource(Res.string.post_order_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }

            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // --- Teilen / Status -----------------------------------------
                if (post.status == PostStatus.POSTED) {
                    PbCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                stringResource(
                                    Res.string.post_posted_at,
                                    LocalAppServices.current.ui.formatRelativeTime(post.postedAt ?: System.currentTimeMillis()),
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { vm.setPosted(false) }) { Text(stringResource(Res.string.post_unmark)) }
                    }
                }
                ShareButtons(
                    exporting = state.exporting,
                    posted = post.status == PostStatus.POSTED,
                    onShare = { share() },
                    onMarkPosted = { markPosted() },
                )
                if (post.status == PostStatus.SUGGESTED) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { onEdit(false) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Edit, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(Res.string.post_edit))
                        }
                        if (post.edited) {
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { confirmDiscard = true }) { Text(stringResource(Res.string.post_discard_edits)) }
                        }
                    }
                }
                PostCheckCard(state.checks, state.rules)
                if (state.exportFailed) {
                    Text(
                        stringResource(Res.string.post_export_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                // --- Texte ---------------------------------------------------
                SectionLabel(stringResource(Res.string.post_caption_title), Modifier.padding(top = 8.dp))
                CaptionChoice(
                    state,
                    onChoose = vm::chooseCaption,
                    onRetry = vm::rewriteCaptions,
                    onEdit = { editing = "caption" },
                )

                if (state.hashtags.isNotEmpty() || post.hasCaptions) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel(stringResource(Res.string.post_hashtags_title), Modifier.weight(1f))
                        TextButton(onClick = { editing = "hashtags" }) { Text(stringResource(Res.string.text_edit)) }
                    }
                    Text(
                        state.hashtags.joinToString("  ") { "#$it" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }

                // --- Musik-Tipp ----------------------------------------------
                MusicTip(post)
            }
        }
    }

    when (editing) {
        "caption" -> TextEditDialog(
            title = stringResource(Res.string.text_edit_caption),
            fields = listOf(EditField(stringResource(Res.string.post_caption_title), post?.chosenCaptionText.orEmpty())),
            hint = stringResource(Res.string.text_edit_learn_hint),
            onDismiss = { editing = null },
            onSave = { (text) -> vm.setCustomCaption(text); editing = null },
        )
        "hashtags" -> TextEditDialog(
            title = stringResource(Res.string.text_edit_hashtags),
            fields = listOf(EditField(stringResource(Res.string.post_hashtags_title), state.hashtags.joinToString(" ") { "#$it" })),
            hint = stringResource(Res.string.text_edit_hashtags_hint),
            onDismiss = { editing = null },
            onSave = { (text) -> vm.setHashtags(text); editing = null },
        )
        "tiktok" -> TextEditDialog(
            title = stringResource(Res.string.text_edit_tiktok),
            fields = listOf(
                EditField(stringResource(Res.string.tiktok_title_label), post?.tiktokTitle.orEmpty(), singleLine = true, maxChars = TikTokFrame.TITLE_MAX_CHARS),
                EditField(stringResource(Res.string.tiktok_description_label), post?.tiktokDescription.orEmpty()),
                EditField(stringResource(Res.string.post_hashtags_title), state.tiktokHashtags.joinToString(" ") { "#$it" }),
            ),
            hint = stringResource(Res.string.text_edit_learn_hint),
            onDismiss = { editing = null },
            onSave = { (title, description, tags) -> vm.setTikTokTexts(title, description, tags); editing = null },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(Res.string.post_discard_title)) },
            text = { Text(stringResource(Res.string.post_discard_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; vm.discardEdits() }) {
                    Text(stringResource(Res.string.post_discard_edits))
                }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(Res.string.dialog_cancel)) } },
        )
    }

    if (askPosted == Platform.INSTAGRAM.name && post?.status == PostStatus.SUGGESTED) {
        AlertDialog(
            onDismissRequest = { askPosted = null },
            title = { Text(stringResource(Res.string.post_ask_posted_title)) },
            text = { Text(stringResource(Res.string.post_ask_posted_body)) },
            confirmButton = {
                TextButton(onClick = { askPosted = null; markPosted() }) { Text(stringResource(Res.string.post_mark_posted)) }
            },
            dismissButton = {
                TextButton(onClick = { askPosted = null }) { Text(stringResource(Res.string.post_not_yet)) }
            },
        )
    }
    if (askPosted == Platform.TIKTOK.name && post?.postedOnTikTok == false) {
        AlertDialog(
            onDismissRequest = { askPosted = null },
            title = { Text(stringResource(Res.string.tiktok_ask_posted_title)) },
            text = { Text(stringResource(Res.string.tiktok_ask_posted_body)) },
            confirmButton = {
                TextButton(onClick = { askPosted = null; markTikTokPosted() }) { Text(stringResource(Res.string.tiktok_yes_posted)) }
            },
            dismissButton = {
                TextButton(onClick = { askPosted = null }) { Text(stringResource(Res.string.post_not_yet)) }
            },
        )
    }
}

@Composable
private fun MusicTip(post: PostEntity) {
    PbCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(Res.drawable.ic_music_note),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.post_music_tip), style = MaterialTheme.typography.titleSmall)
                Text(
                    post.music?.takeIf { it.isNotBlank() }
                        ?.let { stringResource(Res.string.post_music_mood, it) }
                        ?: stringResource(Res.string.post_music_tip_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ShareButtons(exporting: Boolean, posted: Boolean, onShare: () -> Unit, onMarkPosted: () -> Unit) {
    val context = LocalAppServices.current.ui
    val instagram = remember { context.sharing.instagramInstalled }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onShare, enabled = !exporting, modifier = Modifier.fillMaxWidth()) {
            if (exporting) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(Res.string.post_preparing))
            } else {
                Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(if (instagram) Res.string.post_share_instagram else Res.string.post_share))
            }
        }
        if (!posted) {
            OutlinedButton(onClick = onMarkPosted, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.post_mark_posted))
            }
        }
        Text(
            stringResource(Res.string.post_share_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CaptionChoice(state: PostScreenState, onChoose: (Int) -> Unit, onRetry: () -> Unit, onEdit: () -> Unit) {
    val post = state.post ?: return
    when {
        post.hasCaptions || post.captionCustom != null -> {
            val labels = listOf(Res.string.post_caption_short, Res.string.post_caption_story, Res.string.post_caption_funny)
            // Eigene Fassung zuerst, dann die Vorschläge der KI.
            val options = buildList {
                post.captionCustom?.let { add(PostEntity.CUSTOM_CAPTION to it) }
                state.captions.forEachIndexed { i, text -> add(i to text) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (i, text) ->
                    val selected = i == post.chosenCaption
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .then(
                                if (selected) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.secondary, MaterialTheme.shapes.large)
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onChoose(i) },
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                            RadioButton(selected = selected, onClick = { onChoose(i) })
                            Spacer(Modifier.width(4.dp))
                            Column(Modifier.weight(1f).padding(top = 12.dp)) {
                                Text(
                                    if (i == PostEntity.CUSTOM_CAPTION) {
                                        stringResource(Res.string.post_caption_custom)
                                    } else {
                                        stringResource(labels.getOrElse(i) { labels.first() })
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(text, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                Row {
                    TextButton(onClick = onEdit) { Text(stringResource(Res.string.text_edit)) }
                    if (post.hasCaptions || state.aiReady) {
                        TextButton(onClick = onRetry) { Text(stringResource(Res.string.post_caption_rewrite)) }
                    }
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
        post.captionError != null -> Column {
            Text(
                stringResource(Res.string.post_caption_failed),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Row {
                TextButton(onClick = onRetry) { Text(stringResource(Res.string.post_caption_retry)) }
                TextButton(onClick = onEdit) { Text(stringResource(Res.string.text_write_own)) }
            }
        }
        else -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(Res.string.post_caption_pending),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
