package app.postbuddy.ui.me

import org.jetbrains.compose.resources.decodeToImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppServices
import app.postbuddy.analysis.FaceIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Kurzstatus für die Karten auf Start- und Einstellungsseite. */
data class MeSummary(
    val configured: Boolean,
    /** Fotos, auf denen du erkannt wurdest. */
    val photosWithMe: Int,
    /** Bisher gesammelte Gesichter (entstehen bei der Analyse). */
    val faceCount: Int,
)

class MeSummaryViewModel(container: AppServices) : ViewModel() {
    val summary: StateFlow<MeSummary?> = combine(
        container.settingsRepository.settings,
        container.analysisRepository.observeMeCount(),
        container.analysisRepository.observeFaceCount(),
    ) { s, me, faces -> MeSummary(s.meEmbedding != null, me, faces) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Eine Personengruppe zur Auswahl. */
data class FaceGroupUi(
    val faceIds: List<Long>,
    val photoCount: Int,
    /** Bis zu drei Gesichter der Gruppe, typischstes zuerst. */
    val thumbnails: List<ImageBitmap>,
)

data class MeUiState(
    val loading: Boolean = true,
    val groups: List<FaceGroupUi> = emptyList(),
    val selected: Set<Int> = emptySet(),
    val configured: Boolean = false,
    val saving: Boolean = false,
    /** Nach dem Speichern: auf so vielen Fotos bist du (null = noch nicht gespeichert). */
    val savedCount: Int? = null,
)

class MeViewModel(private val container: AppServices) : ViewModel() {

    private val repo = container.analysisRepository
    private val _state = MutableStateFlow(MeUiState())
    val state: StateFlow<MeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val me = container.settingsRepository.current().meVector()
        val groups = withContext(Dispatchers.Default) {
            val clusters = repo.faceClusters()
            // Häufige Personen zuerst, aber auch Einzelfotos zeigen: Wer selten
            // fotografiert wird oder auf mehrere Gruppen verteilt ist, soll sich finden.
            val shown = clusters.take(MAX_GROUPS)
            val thumbs = repo.faceThumbnails(shown.flatMap { it.faceIds.take(THUMBS_PER_GROUP) })
            shown.map { c ->
                val images = c.faceIds.take(THUMBS_PER_GROUP).mapNotNull { id ->
                    thumbs[id]?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() }
                }
                c to FaceGroupUi(c.faceIds, c.photoCount, images)
            }
        }
        // Bereits eingerichtet: Gruppen vorauswählen, die zu dir passen.
        val preselected = if (me == null) {
            emptySet()
        } else {
            groups.indices.filter { FaceIdentity.cosine(groups[it].first.centroid, me) >= FaceIdentity.MATCH_THRESHOLD }.toSet()
        }
        _state.value = MeUiState(
            loading = false,
            groups = groups.map { it.second },
            selected = preselected,
            configured = me != null,
        )
    }

    fun toggle(index: Int) = _state.update {
        it.copy(selected = if (index in it.selected) it.selected - index else it.selected + index, savedCount = null)
    }

    fun save() {
        val s = _state.value
        if (s.selected.isEmpty() || s.saving) return
        val ids = s.selected.flatMap { s.groups[it].faceIds }.toSet()
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val count = repo.setMe(ids)
            _state.update { it.copy(saving = false, configured = true, savedCount = count) }
        }
    }

    fun reset() {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            repo.setMe(null)
            _state.update { it.copy(saving = false, configured = false, selected = emptySet(), savedCount = null) }
        }
    }

    private companion object {
        const val MAX_GROUPS = 60
        const val THUMBS_PER_GROUP = 3
    }
}
