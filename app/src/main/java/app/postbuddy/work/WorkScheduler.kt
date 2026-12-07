package app.postbuddy.work

import app.postbuddy.platform.BackgroundJobs
import android.content.Context
import android.provider.MediaStore
import app.postbuddy.data.settings.SettingsRepository
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.workDataOf
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.Duration

/** Zustand des Ordner-Scans für die Oberfläche. */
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

/**
 * Plant alle Hintergrund-Jobs. Neue Fotos werden auf drei Wegen erkannt:
 *
 * 1. **Medien-Trigger** (sofort): Android meldet Änderungen am MediaStore,
 *    z. B. ein neues Kamerafoto → [MediaChangeWorker] → Scan.
 * 2. **Periodischer Scan** (stündlich): Sicherheitsnetz, falls ein Ordner
 *    nicht im MediaStore indiziert ist (z. B. manche SD-Karten/Cloud-Ordner).
 * 3. **App-Start / manuell**: "Jetzt prüfen".
 *
 * Danach folgt die schwere Bildanalyse ([AnalysisWorker]): automatisch nur
 * beim Laden (einstellbar) oder sofort per "Jetzt analysieren".
 */
class WorkScheduler(context: Context, private val settings: SettingsRepository) : BackgroundJobs {

    private val workManager = WorkManager.getInstance(context)

    /** Beobachtet den laufenden/letzten Scan. */
    val scanState: Flow<ScanState> = workManager.getWorkInfosForUniqueWorkFlow(SCAN_NOW).map { infos ->
        val running = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
        when {
            running != null -> ScanState.Running(running.progress.getInt(FolderScanWorker.KEY_FOUND, 0))
            infos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED } ->
                ScanState.Running(0)
            // Ein fehlgeschlagener Scan wird beim nächsten requestScan() ersetzt (REPLACE).
            infos.any { it.state == WorkInfo.State.FAILED } -> ScanState.Failed
            else -> ScanState.Idle
        }
    }

    val analysisState: Flow<AnalysisRunState> = workManager.getWorkInfosForUniqueWorkFlow(ANALYSIS).map { infos ->
        val running = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
        val waiting = infos.filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
        when {
            running != null -> AnalysisRunState.Running(
                running.progress.getInt(AnalysisWorker.KEY_DONE, 0),
                running.progress.getInt(AnalysisWorker.KEY_TOTAL, 0),
                running.progress.getInt(AnalysisWorker.KEY_PHASE, 0) == AnalysisWorker.PHASE_AI,
                running.progress.getInt(AnalysisWorker.KEY_PHASE, 0) == AnalysisWorker.PHASE_POSTS,
            )
            waiting.any { !it.constraints.requiresCharging() } -> AnalysisRunState.Running(0, 0)
            waiting.isNotEmpty() -> AnalysisRunState.WaitingForCharging
            else -> infos.firstOrNull { it.state == WorkInfo.State.FAILED }
                ?.let { AnalysisRunState.Failed(it.outputData.getString(AnalysisWorker.KEY_ERROR) ?: "?") }
                ?: AnalysisRunState.Idle
        }
    }

    val modelTransferState: Flow<ModelTransferState> =
        workManager.getWorkInfosForUniqueWorkFlow(MODEL).map { infos ->
            val info = infos.lastOrNull() ?: return@map ModelTransferState.Idle
            when (info.state) {
                WorkInfo.State.RUNNING -> ModelTransferState.Running(
                    info.progress.getLong(ModelDownloadWorker.KEY_BYTES, 0),
                    info.progress.getLong(ModelDownloadWorker.KEY_TOTAL, 0),
                    info.progress.getInt(ModelDownloadWorker.KEY_STAGE, 0) == ModelDownloadWorker.STAGE_VERIFY,
                )
                WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> ModelTransferState.WaitingForWifi
                WorkInfo.State.FAILED ->
                    ModelTransferState.Failed(info.outputData.getString(ModelDownloadWorker.KEY_ERROR) ?: "?")
                else -> ModelTransferState.Idle
            }
        }

    /** Modell herunterladen – nur über WLAN, mit genug freiem Speicher. */
    fun downloadModel() {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.UNMETERED)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, Duration.ofSeconds(30))
            .build()
        workManager.enqueueUniqueWork(MODEL, ExistingWorkPolicy.KEEP, request)
    }

    /** Vom Nutzer gewählte Modelldatei in den App-Speicher kopieren. */
    fun importModel(uri: android.net.Uri) {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(workDataOf(ModelDownloadWorker.KEY_SOURCE_URI to uri.toString()))
            .build()
        workManager.enqueueUniqueWork(MODEL, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelModelTransfer() {
        workManager.cancelUniqueWork(MODEL)
    }

    /**
     * Plant die Bildanalyse ein.
     *
     * @param manual true = vom Nutzer angestoßen → startet sofort, unabhängig
     *   vom Ladezustand. false = automatisch → je nach Einstellung erst beim Laden.
     */
    override suspend fun requestAnalysis(manual: Boolean) {
        val chargingOnly = !manual && settings.current().heavyWorkOnlyWhileCharging
        val infos = workManager.getWorkInfosForUniqueWorkFlow(ANALYSIS).first()
        val running = infos.any { it.state == WorkInfo.State.RUNNING }
        val waiting = infos.filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }

        // Ein wartender Job ohne Lade-Bedingung erfüllt jede Anfrage; einer mit
        // Lade-Bedingung nur Anfragen, die ebenfalls aufs Laden warten dürfen.
        if (waiting.any { !it.constraints.requiresCharging() || chargingOnly }) return
        // Der laufende Job arbeitet die Warteschlange ohnehin komplett ab.
        if (manual && running) return

        waiting.forEach { workManager.cancelWorkById(it.id) }
        val request = OneTimeWorkRequestBuilder<AnalysisWorker>()
            .setConstraints(Constraints.Builder().setRequiresCharging(chargingOnly).build())
            .build()
        workManager.enqueueUniqueWork(
            ANALYSIS,
            // Läuft einer, hinten anhängen (fängt Fotos ab, die kurz vor dessen
            // Ende kamen); sonst neu starten.
            if (running) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    /**
     * Fordert einen Scan an. Läuft gerade einer, wird genau EIN weiterer
     * dahinter eingereiht (damit Fotos, die während des Scans gespeichert
     * wurden, nicht verloren gehen). Wartet bereits einer, passiert nichts.
     */
    override suspend fun requestScan() {
        val infos = workManager.getWorkInfosForUniqueWorkFlow(SCAN_NOW).first()
        val alreadyWaiting = infos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
        if (alreadyWaiting) return
        workManager.enqueueUniqueWork(
            SCAN_NOW,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<FolderScanWorker>().build(),
        )
    }

    /** Richtet die dauerhafte Hintergrund-Überwachung ein (idempotent). */
    override fun ensureBackgroundWatching() {
        workManager.enqueueUniquePeriodicWork(
            SCAN_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<FolderScanWorker>(Duration.ofHours(1)).build(),
        )
        armMediaTrigger(rearm = false)
    }

    /**
     * Content-URI-Trigger auf den MediaStore. Ein solcher Trigger feuert nur
     * einmal; [MediaChangeWorker] ruft diese Funktion deshalb nach jeder
     * Auslösung mit rearm = true erneut auf (APPEND, damit sich der laufende
     * Job nicht selbst abbricht).
     */
    fun armMediaTrigger(rearm: Boolean) {
        val constraints = Constraints.Builder()
            .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
            .setTriggerContentUpdateDelay(Duration.ofSeconds(5))
            .setTriggerContentMaxDelay(Duration.ofMinutes(1))
            .build()
        workManager.enqueueUniqueWork(
            MEDIA_TRIGGER,
            if (rearm) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<MediaChangeWorker>().setConstraints(constraints).build(),
        )
    }

    private companion object {
        const val SCAN_NOW = "scan-now"
        const val SCAN_PERIODIC = "scan-periodic"
        const val MEDIA_TRIGGER = "media-trigger"
        const val ANALYSIS = "analysis"
        const val MODEL = "model-download"
    }
}
