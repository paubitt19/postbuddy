package app.postbuddy.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppServices
import app.postbuddy.data.db.PhotoAiEntity
import app.postbuddy.data.db.PhotoAnalysisEntity
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.data.db.PhotoWithAnalysis
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class PhotoDetailState(
    val loading: Boolean = true,
    val photo: PhotoEntity? = null,
    val analysis: PhotoAnalysisEntity? = null,
    /** Urteil des KI-Modells (Etappe 3), falls vorhanden. */
    val ai: PhotoAiEntity? = null,
    /** Alle Bilder der Serie (bestes zuerst); leer bei Einzelbildern. */
    val series: List<PhotoWithAnalysis> = emptyList(),
    /** KI-Modell installiert und eingeschaltet (für die Erklärung, warum ein Urteil fehlt). */
    val aiAvailable: Boolean = true,
    val modelInstalled: Boolean = true,
)

@OptIn(ExperimentalCoroutinesApi::class)
class PhotoDetailViewModel(container: AppServices, photoId: Long) : ViewModel() {
    private val dao = container.database.analysisDao()

    private val analysis = dao.observeAnalysis(photoId)

    private val series = analysis
        .map { a -> a?.takeIf { it.groupSize > 1 }?.groupId }
        .distinctUntilChanged()
        .flatMapLatest { groupId -> if (groupId == null) flowOf(emptyList()) else dao.observeSeries(groupId) }

    private val aiAvailability = combine(
        container.modelStore.installed,
        container.settingsRepository.settings.map { it.aiEnabled }.distinctUntilChanged(),
    ) { installed, enabled -> installed to enabled }

    val state: StateFlow<PhotoDetailState> = combine(
        dao.observePhoto(photoId),
        analysis,
        series,
        dao.observeAi(photoId),
        aiAvailability,
    ) { p, a, s, ai, (installed, enabled) ->
        PhotoDetailState(
            loading = false, photo = p, analysis = a, ai = ai, series = s,
            aiAvailable = installed && enabled, modelInstalled = installed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PhotoDetailState())
}
