package app.postbuddy.ui.editor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppServices
import app.postbuddy.analysis.EmbeddingCodec
import app.postbuddy.data.db.EventPhotoRow
import app.postbuddy.data.db.PostEntity
import app.postbuddy.data.db.PostPhotoWithPhoto
import app.postbuddy.data.db.PostStatus
import app.postbuddy.posts.PostCheck
import app.postbuddy.posts.PostRulesConfig
import app.postbuddy.posts.SmartCrop
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Wo ein Foto des Ereignisses sonst noch steckt (für die Foto-Auswahl). */
sealed interface PhotoUse {
    data object ThisPost : PhotoUse
    data object Posted : PhotoUse
    data object OtherEdited : PhotoUse
    data class Suggestion(val slot: Int) : PhotoUse
}

/** Ein Foto zur Auswahl beim Tauschen/Hinzufügen. */
data class PickerPhoto(val row: EventPhotoRow, val use: PhotoUse?, val embedding: FloatArray)

data class EditorState(
    val post: PostEntity? = null,
    val photos: List<PostPhotoWithPhoto> = emptyList(),
    /** Alle analysierten Fotos des Ereignisses, beste zuerst. */
    val eventPhotos: List<PickerPhoto> = emptyList(),
    val checks: List<PostCheck.Item> = emptyList(),
    val rules: PostRulesConfig = PostRulesConfig(),
    val loaded: Boolean = false,
    /** 9:16-Ausschnitt je Bild in Post-Reihenfolge (TikTok). */
    val tiktokFrames: List<SmartCrop.Rect> = emptyList(),
) {
    val rowsById: Map<Long, EventPhotoRow> by lazy { eventPhotos.associate { it.row.photo.id to it.row } }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PostEditorViewModel(private val container: AppServices, private val postId: Long) : ViewModel() {

    private val postDao get() = container.database.postDao()
    private val editor get() = container.postEditor

    /** Fotos beim Öffnen – hat sich die Auswahl geändert, werden die Texte neu geschrieben. */
    private var photosAtStart: Set<Long>? = null

    init {
        viewModelScope.launch { photosAtStart = postDao.rawPhotos(postId).map { it.photoId }.toSet() }
    }

    private val eventId = postDao.observe(postId).filterNotNull().map { it.eventId }.distinctUntilChanged()

    /** Fotos des Ereignisses samt "steckt schon in …". */
    private val eventPhotos = eventId.flatMapLatest { id ->
        combine(postDao.observeEventPhotos(id), postDao.observeForEvent(id), postDao.observePhotosForEvent(id)) { rows, posts, used ->
            val postById = posts.associateBy { it.id }
            val useByPhoto = HashMap<Long, PhotoUse>()
            for (u in used) {
                val p = postById[u.postId] ?: continue
                val use = when {
                    p.id == postId -> PhotoUse.ThisPost
                    p.status == PostStatus.POSTED -> PhotoUse.Posted
                    p.kept -> PhotoUse.OtherEdited
                    p.variant == 0 -> PhotoUse.Suggestion(p.slot)
                    else -> null
                } ?: continue
                // Wichtigste Verwendung gewinnt.
                val old = useByPhoto[u.photo.id]
                if (old == null || priority(use) > priority(old)) useByPhoto[u.photo.id] = use
            }
            rows.map { PickerPhoto(it, useByPhoto[it.photo.id], EmbeddingCodec.decode(it.embedding)) }
        }
    }

    val state: StateFlow<EditorState> = combine(
        postDao.observe(postId),
        postDao.observePhotosOf(postId),
        eventPhotos,
        container.postRules.rules,
    ) { post, photos, eventPhotos, rules ->
        val rows = eventPhotos.associate { it.row.photo.id to it.row }
        EditorState(
            post = post,
            photos = photos,
            eventPhotos = eventPhotos,
            checks = if (post == null) emptyList() else container.postPlanner.check(post, photos, rows),
            rules = rules,
            loaded = true,
            tiktokFrames = container.postPlanner.tiktokFrames(photos),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorState())

    fun reorder(photoIds: List<Long>) = viewModelScope.launch { editor.reorder(postId, photoIds) }

    fun swap(position: Int, photoId: Long) = viewModelScope.launch { editor.swap(postId, position, photoId) }

    fun add(photoId: Long) = viewModelScope.launch { editor.add(postId, photoId) }

    fun remove(position: Int) = viewModelScope.launch { editor.remove(postId, position) }

    fun setCrop(position: Int, crop: SmartCrop.Rect) = viewModelScope.launch { editor.setCrop(postId, position, crop) }

    suspend fun autoCrop(photoId: Long): SmartCrop.Rect = editor.autoCrop(photoId)

    fun setTikTokCrop(position: Int, crop: SmartCrop.Rect) = viewModelScope.launch { editor.setTikTokCrop(postId, position, crop) }

    suspend fun autoTikTokCrop(position: Int): SmartCrop.Rect = editor.autoTikTokCrop(postId, position)

    override fun onCleared() {
        // Läuft über den Screen hinaus: Texte und übrige Vorschläge aktualisieren.
        val before = photosAtStart ?: return
        container.appScope.launch { editor.finish(postId, before) }
    }

    private fun priority(use: PhotoUse) = when (use) {
        PhotoUse.ThisPost -> 3
        PhotoUse.Posted -> 2
        PhotoUse.OtherEdited -> 1
        is PhotoUse.Suggestion -> 0
    }
}
