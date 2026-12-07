package app.postbuddy.ui.events

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppContainer
import app.postbuddy.data.db.EventSummary
import app.postbuddy.data.db.PostEntity
import app.postbuddy.data.db.PostPhotoWithPhoto
import app.postbuddy.data.db.PostStatus
import app.postbuddy.ui.home.EventItem
import app.postbuddy.work.AnalysisRunState
import app.postbuddy.work.ScanState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Ein Post samt Bildern (in Reihenfolge). */
data class PostUi(val post: PostEntity, val photos: List<PostPhotoWithPhoto>)

/** Ein Vorschlag (Post 1, 2 …) mit seinen Versionen: [0] = Vorschlag, dann Alternativen. */
data class SlotUi(val slot: Int, val variants: List<PostUi>)

data class EventUiState(
    /** null = lädt noch oder gelöscht. */
    val event: EventItem? = null,
    val slots: List<SlotUi> = emptyList(),
    /** Im Editor geänderte oder auf TikTok gepostete Posts (bleiben beim Neubau erhalten). */
    val edited: List<PostUi> = emptyList(),
    val posted: List<PostUi> = emptyList(),
    val scan: ScanState = ScanState.Idle,
    val analysis: AnalysisRunState = AnalysisRunState.Idle,
    val loaded: Boolean = false,
)

class EventViewModel(private val container: AppContainer, private val eventId: Long) : ViewModel() {

    private val refreshTick = MutableStateFlow(0)
    private val postDao get() = container.database.postDao()

    private val summary = combine(container.database.eventDao().observeSummaries(), refreshTick) { list, _ ->
        list.firstOrNull { it.id == eventId }
    }

    private val posts = combine(postDao.observeForEvent(eventId), postDao.observePhotosForEvent(eventId)) { posts, photos ->
        val byPost = photos.groupBy { it.postId }
        posts.map { PostUi(it, byPost[it.id].orEmpty().sortedBy { p -> p.position }) }
    }

    val uiState: StateFlow<EventUiState> = combine(
        summary,
        posts,
        container.workScheduler.scanState,
        container.workScheduler.analysisState,
    ) { summary, posts, scan, analysis ->
        EventUiState(
            event = summary?.let { toItem(it) },
            edited = posts.filter { it.post.status == PostStatus.SUGGESTED && it.post.kept && it.photos.isNotEmpty() },
            slots = posts.filter { it.post.status == PostStatus.SUGGESTED && !it.post.kept && it.photos.isNotEmpty() }
                .groupBy { it.post.slot }
                .toSortedMap()
                .map { (slot, list) -> SlotUi(slot, list.sortedBy { it.post.variant }) },
            posted = posts.filter { it.post.status == PostStatus.POSTED }
                .sortedByDescending { it.post.postedAt ?: 0L },
            scan = scan,
            analysis = analysis,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EventUiState())

    private suspend fun toItem(e: EventSummary): EventItem {
        val cover = e.coverId?.let { container.database.eventDao().photos(listOf(it)).firstOrNull() }
        return EventItem(e, cover, accessLost = !container.folderRepository.hasAccess(Uri.parse(e.treeUri)))
    }

    fun newSuggestions() = viewModelScope.launch { container.eventCoordinator.newSuggestions(eventId) }

    fun rename(name: String) = viewModelScope.launch { container.eventCoordinator.renameEvent(eventId, name) }

    fun remove(onDone: () -> Unit) = viewModelScope.launch {
        container.eventCoordinator.removeEvent(eventId)
        onDone()
    }

    fun rescan() = viewModelScope.launch { container.eventCoordinator.rescan() }

    /** Zugriff verloren → Ordner erneut wählen (gleicher Ordner = gleiches Ereignis). */
    fun onFolderPicked(uri: Uri) = viewModelScope.launch {
        container.eventCoordinator.onEventFolderPicked(uri.toString())
        refreshTick.value++
    }

    fun analyzeNow() = viewModelScope.launch { container.workScheduler.requestAnalysis(manual = true) }

    fun onResume() {
        refreshTick.value++
    }
}
