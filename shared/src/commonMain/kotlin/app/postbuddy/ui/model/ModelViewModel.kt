package app.postbuddy.ui.model

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppServices
import app.postbuddy.ai.AiCandidates
import app.postbuddy.data.db.PhotoAiEntity
import app.postbuddy.data.settings.AppSettings
import app.postbuddy.work.ModelTransferState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Ergebnis des Modell-Tests in den Einstellungen. */
sealed interface ModelTestState {
    data object Idle : ModelTestState
    data object Running : ModelTestState
    /** Ein Analyse-Lauf nutzt das Modell gerade. */
    data object Busy : ModelTestState
    data object NoPhoto : ModelTestState
    data class Done(val photoName: String, val result: PhotoAiEntity) : ModelTestState
    data class Failed(val message: String) : ModelTestState
}

data class ModelUiState(
    val installed: Boolean = false,
    val sizeBytes: Long = 0,
    val transfer: ModelTransferState = ModelTransferState.Idle,
    val settings: AppSettings? = null,
    val selection: AiCandidates.Selection = AiCandidates.Selection(emptyList(), 0),
    val failedCount: Int = 0,
)

class ModelViewModel(private val container: AppServices) : ViewModel() {
    private val store = container.modelStore

    val state: StateFlow<ModelUiState> = combine(
        store.installed,
        container.jobs.modelTransferState,
        container.settingsRepository.settings,
        container.analysisRepository.observeAiSelection(),
        container.analysisRepository.observeFailedAiCount(),
    ) { installed, transfer, settings, selection, failed ->
        ModelUiState(installed, store.installedSize(), transfer, settings, selection, failed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ModelUiState())

    private val _test = MutableStateFlow<ModelTestState>(ModelTestState.Idle)
    val test: StateFlow<ModelTestState> = _test

    fun download() = container.jobs.downloadModel()

    /** [persist] = Lesezugriff über das Schließen der App hinaus sichern (Kopie läuft im Hintergrund). */
    fun import(uri: String, persist: () -> Unit) {
        runCatching(persist)
        container.jobs.importModel(uri)
    }

    fun cancelTransfer() = container.jobs.cancelModelTransfer()

    fun delete() {
        container.jobs.cancelModelTransfer()
        store.delete()
        _test.value = ModelTestState.Idle
    }

    fun setAiEnabled(value: Boolean) = viewModelScope.launch {
        container.settingsRepository.setAiEnabled(value)
        if (value) container.jobs.requestAnalysis(manual = false)
    }

    /** GPU wieder erlauben, nachdem sie automatisch gemieden wurde. */
    fun allowGpuAgain() = viewModelScope.launch {
        container.settingsRepository.setAiAvoidGpu(false)
        container.settingsRepository.setAiGpuAttemptPending(false)
    }

    fun retryFailed() = viewModelScope.launch {
        if (container.analysisRepository.retryFailedAi() > 0) {
            container.jobs.requestAnalysis(manual = true)
        }
    }

    /** Bewertet das bisher beste Foto einmal – zeigt Dauer, Rechenwerk und Antwort. */
    fun runTest() = viewModelScope.launch {
        val ai = container.aiService
        if (!ai.gate.tryLock()) {
            _test.value = ModelTestState.Busy
            return@launch
        }
        try {
            _test.value = ModelTestState.Running
            val photo = container.analysisRepository.bestPhoto()
            if (photo == null) {
                _test.value = ModelTestState.NoPhoto
                return@launch
            }
            val language = container.settingsRepository.current().captionLanguage
            val result = ai.Session().use { it.evaluate(photo, language) }
            container.analysisRepository.saveAi(result)
            _test.value = ModelTestState.Done(photo.displayName, result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            _test.value = ModelTestState.Failed("${e::class.simpleName}: ${e.message}")
        } finally {
            ai.gate.unlock()
        }
    }
}
