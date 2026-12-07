package app.postbuddy.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppServices
import app.postbuddy.data.db.AnalysisCounts
import app.postbuddy.data.settings.AppSettings
import app.postbuddy.learning.CaptionStyle
import app.postbuddy.learning.FeedbackCounts
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Karte "Was PostBuddy gelernt hat". */
data class LearningUi(
    val counts: FeedbackCounts,
    val instagram: CaptionStyle,
    val instagramCount: Int,
    val tiktok: CaptionStyle,
    val tiktokCount: Int,
)

class SettingsViewModel(private val container: AppServices) : ViewModel() {

    /** Gelerntes seit dem letzten Zurücksetzen. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val learning: StateFlow<LearningUi?> = container.settingsRepository.settings
        .map { it.learnSince }
        .distinctUntilChanged()
        .flatMapLatest { since ->
            combine(
                container.learning.observeCounts(since),
                container.learning.observeInstagramStyle(since),
                container.learning.observeTikTokStyle(since),
            ) { counts, ig, tt ->
                LearningUi(counts, CaptionStyle.instagram(ig), ig.size, CaptionStyle.tiktok(tt), tt.size)
            }
        }
        .map<LearningUi, LearningUi?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setLearnPhotos(value: Boolean) = viewModelScope.launch {
        container.settingsRepository.setLearnPhotos(value)
        container.eventCoordinator.replan()
    }

    fun setLearnCaptions(value: Boolean) = viewModelScope.launch {
        container.settingsRepository.setLearnCaptions(value)
    }

    /** Alles Gelernte vergessen; Vorschläge ohne Geschmacksbonus neu bauen. */
    fun resetLearning() = viewModelScope.launch {
        container.learning.reset()
        container.eventCoordinator.replan()
    }

    /** null = lädt noch. */
    val settings: StateFlow<AppSettings?> = container.settingsRepository.settings
        .map<AppSettings, AppSettings?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val rules = container.postRules.rules

    /** Gibt es noch den früheren allgemeinen Fotoordner? Nur dann zählt der Analyse-Zeitraum. */
    val hasLegacyFolder: StateFlow<Boolean> = container.database.eventDao().observeHasLegacy()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setIncludeSubfolders(value: Boolean) = viewModelScope.launch {
        container.eventCoordinator.setIncludeSubfolders(value)
    }

    fun setHeavyWorkOnlyWhileCharging(value: Boolean) = viewModelScope.launch {
        container.eventCoordinator.setHeavyWorkOnlyWhileCharging(value)
    }

    val analysisCounts: StateFlow<AnalysisCounts?> = container.analysisRepository.observeCounts()
        .map<AnalysisCounts, AnalysisCounts?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setAnalysisWindowDays(days: Int) = viewModelScope.launch {
        container.eventCoordinator.setAnalysisWindowDays(days)
    }

    /** Fehlgeschlagene Fotos zurück in die Warteschlange und Analyse anstoßen. */
    fun retryFailed() = viewModelScope.launch {
        if (container.analysisRepository.retryFailed() > 0) {
            container.jobs.requestAnalysis(manual = true)
        }
    }
}
