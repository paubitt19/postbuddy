package app.postbuddy.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppContainer
import app.postbuddy.ai.AiCandidates
import app.postbuddy.data.db.AnalysisCounts
import app.postbuddy.data.db.EventSummary
import app.postbuddy.data.db.PhotoEntity
import app.postbuddy.work.AnalysisRunState
import app.postbuddy.work.ScanState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Ein Ereignis in der Liste der Startseite. */
data class EventItem(
    val summary: EventSummary,
    val cover: PhotoEntity?,
    val accessLost: Boolean,
)

data class HomeUiState(
    /** null = lädt noch. */
    val events: List<EventItem>? = null,
    val scan: ScanState = ScanState.Idle,
    val analysisCounts: AnalysisCounts = AnalysisCounts(0, 0, 0, 0, 0),
    val analysis: AnalysisRunState = AnalysisRunState.Idle,
    /** KI-Modell installiert (sonst Einrichtungs-Karte zeigen). */
    val modelInstalled: Boolean = true,
    /** Fortschritt der KI-Bewertung; null = KI aus oder Modell fehlt. */
    val ai: AiCandidates.Selection? = null,
)

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    /** Wird erhöht, wenn die App wieder sichtbar wird (Berechtigung neu prüfen). */
    private val refreshTick = MutableStateFlow(0)

    private data class AnalysisInfo(
        val counts: AnalysisCounts,
        val state: AnalysisRunState,
        val modelInstalled: Boolean,
        val ai: AiCandidates.Selection?,
    )

    private val analysisInfo = combine(
        container.analysisRepository.observeCounts(),
        container.workScheduler.analysisState,
        container.modelStore.installed,
        container.analysisRepository.observeAiSelection(),
        container.settingsRepository.settings,
    ) { counts, state, installed, selection, settings ->
        AnalysisInfo(counts, state, installed, selection.takeIf { installed && settings.aiEnabled })
    }

    private val events = combine(container.database.eventDao().observeSummaries(), refreshTick) { list, _ -> list }
        .map { list ->
            val covers = container.database.eventDao().photos(list.mapNotNull { it.coverId }).associateBy { it.id }
            list.map { e ->
                EventItem(
                    summary = e,
                    cover = e.coverId?.let(covers::get),
                    accessLost = !container.folderRepository.hasAccess(Uri.parse(e.treeUri)),
                )
            }
        }

    val uiState: StateFlow<HomeUiState> = combine(
        events,
        container.workScheduler.scanState,
        analysisInfo,
    ) { events, scan, info ->
        HomeUiState(
            events = events,
            scan = scan,
            analysisCounts = info.counts,
            analysis = info.state,
            modelInstalled = info.modelInstalled,
            ai = info.ai,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    /** Neues Ereignis aus einem Ordner; [onCreated] bekommt seine ID (zum Öffnen). */
    fun onFolderPicked(uri: Uri, onCreated: (Long) -> Unit) = viewModelScope.launch {
        onCreated(container.eventCoordinator.onEventFolderPicked(uri.toString()))
    }

    fun scanNow() = viewModelScope.launch { container.eventCoordinator.rescan() }

    /** Analyse sofort starten, unabhängig vom Ladezustand. */
    fun analyzeNow() = viewModelScope.launch { container.workScheduler.requestAnalysis(manual = true) }

    fun onResume() {
        refreshTick.value++
    }
}
