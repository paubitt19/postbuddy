package app.postbuddy.work

/* Zustände der Hintergrund-Arbeit, gemeinsam für Android (WorkManager) und Mac. */

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val found: Int) : ScanState
    data object Failed : ScanState
}

/** Zustand der Bildanalyse für die Oberfläche. */
sealed interface AnalysisRunState {
    data object Idle : AnalysisRunState
    /** Eingeplant, wartet aber aufs Ladegerät (Akku-Einstellung). */
    data object WaitingForCharging : AnalysisRunState
    /** total = 0, solange der Job gerade startet. [ai] = Phase 2 (KI-Bewertung). */
    data class Running(val done: Int, val total: Int, val ai: Boolean = false, val posts: Boolean = false) : AnalysisRunState
    /** Letzter Lauf ist mit einem Fehler abgebrochen (Meldung zur Diagnose). */
    data class Failed(val message: String) : AnalysisRunState
}

/** Download/Import des KI-Modells. */
sealed interface ModelTransferState {
    data object Idle : ModelTransferState
    /** Wartet auf WLAN. */
    data object WaitingForWifi : ModelTransferState
    data class Running(val bytes: Long, val total: Long, val verifying: Boolean) : ModelTransferState
    data class Failed(val message: String) : ModelTransferState
}

/** Hintergrund-Arbeit samt Zuständen für die Oberfläche (Android: WorkManager, Mac: Warteschlange der App). */
interface AppJobs : app.postbuddy.platform.BackgroundJobs {
    val scanState: kotlinx.coroutines.flow.Flow<ScanState>
    val analysisState: kotlinx.coroutines.flow.Flow<AnalysisRunState>
    val modelTransferState: kotlinx.coroutines.flow.Flow<ModelTransferState>
    fun downloadModel()
    /** Modelldatei übernehmen; [source] ist eine URI (Android) bzw. ein Pfad (Mac). */
    fun importModel(source: String)
    fun cancelModelTransfer()
}
