package app.postbuddy.ui.events

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppServices
import app.postbuddy.data.db.Platform
import app.postbuddy.data.db.PostEntity
import app.postbuddy.data.db.PostPhotoWithPhoto
import app.postbuddy.posts.PostCheck
import app.postbuddy.posts.PostRulesConfig
import app.postbuddy.posts.SmartCrop
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PostScreenState(
    val post: PostEntity? = null,
    val photos: List<PostPhotoWithPhoto> = emptyList(),
    /** KI an und Modell installiert (sonst gibt es keine Texte). */
    val aiReady: Boolean = true,
    /** Bilder werden gerade für Instagram vorbereitet. */
    val exporting: Boolean = false,
    val exportFailed: Boolean = false,
    val loaded: Boolean = false,
    val checks: List<PostCheck.Item> = emptyList(),
    val rules: PostRulesConfig = PostRulesConfig(),
    val platform: Platform = Platform.INSTAGRAM,
    /** 9:16-Ausschnitt je Bild (null = wird noch berechnet). */
    val tiktokFrames: List<SmartCrop.Rect>? = null,
) {
    val tiktokHashtags: List<String>
        get() = post?.tiktokHashtags?.split(' ')?.filter { it.isNotBlank() }.orEmpty()

    /** TikTok-Beschreibung mit Hashtags (für die Zwischenablage). */
    val tiktokDescriptionText: String
        get() = listOf(post?.tiktokDescription.orEmpty(), tiktokHashtags.joinToString(" ") { "#$it" })
            .filter { it.isNotBlank() }.joinToString("\n\n")

    val captions: List<String>
        get() = post?.let { listOfNotNull(it.captionShort, it.captionStory, it.captionFunny) }.orEmpty()

    val hashtags: List<String>
        get() = post?.hashtags?.split(' ')?.filter { it.isNotBlank() }.orEmpty()

    /** Was in die Zwischenablage kommt: gewählte Caption (oder eigene Fassung) + Hashtags. */
    val shareText: String
        get() {
            val caption = post?.chosenCaptionText.orEmpty()
            val tags = hashtags.joinToString(" ") { "#$it" }
            return listOf(caption, tags).filter { it.isNotBlank() }.joinToString("\n\n")
        }
}

class PostViewModel(private val container: AppServices, private val postId: Long) : ViewModel() {

    private val busy = MutableStateFlow(false to false) // exporting, failed
    private val platform = MutableStateFlow(Platform.INSTAGRAM)
    private val postDao get() = container.database.postDao()

    /** Post-Check, neu berechnet bei jeder Änderung am Post oder an den Regeln. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val checks = postDao.observe(postId).filterNotNull().map { it.eventId }.distinctUntilChanged()
        .flatMapLatest { eventId ->
            combine(
                postDao.observe(postId),
                postDao.observePhotosOf(postId),
                postDao.observeEventPhotos(eventId),
                container.postRules.rules,
            ) { post, photos, rows, _ ->
                if (post == null) emptyList() else container.postPlanner.check(post, photos, rows.associateBy { it.photo.id })
            }
        }

    private val layouts = postDao.observePhotosOf(postId).map<_, List<SmartCrop.Rect>?> {
        container.postPlanner.tiktokFrames(it)
    }

    val uiState: StateFlow<PostScreenState> = combine(
        combine(postDao.observe(postId), postDao.observePhotosOf(postId), ::Pair),
        container.settingsRepository.settings,
        container.modelStore.installed,
        busy,
        combine(checks, container.postRules.rules, platform, layouts) { c, r, p, l -> Quad(c, r, p, l) },
    ) { (post, photos), settings, installed, (exporting, failed), (checks, rules, platform, layouts) ->
        PostScreenState(
            post = post,
            photos = photos,
            aiReady = settings.aiEnabled && installed,
            exporting = exporting,
            exportFailed = failed,
            loaded = true,
            checks = checks,
            rules = rules,
            platform = platform,
            tiktokFrames = layouts,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PostScreenState())

    fun chooseCaption(index: Int) = viewModelScope.launch { container.eventCoordinator.chooseCaption(postId, index) }

    fun setCustomCaption(text: String) = viewModelScope.launch { container.postEditor.setCustomCaption(postId, text) }

    fun setHashtags(raw: String) = viewModelScope.launch { container.postEditor.setHashtags(postId, raw) }

    fun setTikTokTexts(title: String, description: String, hashtags: String) =
        viewModelScope.launch { container.postEditor.setTikTokTexts(postId, title, description, hashtags) }

    fun rewriteCaptions() = viewModelScope.launch { container.eventCoordinator.rewriteCaptions(postId) }

    /** Bearbeitung verwerfen → wieder ein normaler Vorschlag (wird neu gebaut). */
    fun discardEdits() = viewModelScope.launch { container.postEditor.discard(postId) }

    fun setPlatform(value: Platform) {
        platform.value = value
    }

    fun setTikTokPosted(posted: Boolean) = viewModelScope.launch { container.eventCoordinator.setTikTokPosted(postId, posted) }

    fun rewriteTikTokTexts() = viewModelScope.launch { container.eventCoordinator.rewriteTikTokTexts(postId) }

    /** TikTok-Version in 1080×1920 exportieren. */
    fun exportTikTok(onReady: (List<String>) -> Unit) = viewModelScope.launch {
        if (busy.value.first) return@launch
        busy.value = true to false
        val result = runCatching {
            val photos = postDao.photosOf(postId)
            container.ui.sharing.exportTikTok(postId, photos, container.postPlanner.tiktokFrames(photos))
        }
        busy.update { false to result.isFailure }
        result.getOrNull()?.takeIf { it.isNotEmpty() }?.let(onReady)
    }

    fun setPosted(posted: Boolean) = viewModelScope.launch { container.eventCoordinator.setPosted(postId, posted) }

    /** Bilder in 1080×1350 exportieren; [onReady] bekommt die URIs zum Teilen. */
    fun export(onReady: (List<String>) -> Unit) = viewModelScope.launch {
        if (busy.value.first) return@launch
        busy.value = true to false
        val result = runCatching { container.ui.sharing.export(postId, postDao.photosOf(postId)) }
        busy.update { false to result.isFailure }
        result.getOrNull()?.takeIf { it.isNotEmpty() }?.let(onReady)
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
