package app.postbuddy.desktop

import app.postbuddy.ai.ModelSpec
import app.postbuddy.ai.ModelStore
import app.postbuddy.analysis.AnalysisRepository
import app.postbuddy.analysis.PhotoAnalyzer
import app.postbuddy.ai.AiService
import app.postbuddy.data.settings.SettingsRepository
import app.postbuddy.platform.Log
import app.postbuddy.posts.PostPlanner
import app.postbuddy.work.AnalysisPipeline
import app.postbuddy.work.AnalysisRunState
import app.postbuddy.work.AppJobs
import app.postbuddy.work.ModelTransferState
import app.postbuddy.work.ScanState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.net.HttpURLConnection
import java.net.URI

/**
 * Hintergrund-Arbeit auf dem Mac: läuft im App-Prozess, solange das Fenster offen ist.
 * Ein Analyse-Lauf zur Zeit; Anfragen während eines Laufs werden danach nachgeholt.
 */
class DesktopJobs(
    private val folders: DesktopEventFolders,
    private val settings: SettingsRepository,
    private val store: ModelStore,
    private val pipeline: () -> Pair<AnalysisRepository, AnalysisPipeline>,
) : AppJobs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val runLock = Mutex()
    @Volatile private var analysisRequested = false
    private var modelJob: Job? = null

    private val _scan = MutableStateFlow<ScanState>(ScanState.Idle)
    private val _analysis = MutableStateFlow<AnalysisRunState>(AnalysisRunState.Idle)
    private val _model = MutableStateFlow<ModelTransferState>(ModelTransferState.Idle)
    override val scanState: StateFlow<ScanState> = _scan
    override val analysisState: StateFlow<AnalysisRunState> = _analysis
    override val modelTransferState: StateFlow<ModelTransferState> = _model

    override suspend fun requestScan() {
        if (_scan.value is ScanState.Running) return
        scope.launch {
            _scan.value = ScanState.Running(0)
            val ok = runCatching { folders.scanAll { _scan.value = ScanState.Running(it) } }
                .onFailure { Log.w(TAG, "Scan fehlgeschlagen", it) }
                .isSuccess
            _scan.value = if (ok) ScanState.Idle else ScanState.Failed
            if (ok) requestAnalysis(manual = false)
        }
    }

    /** Auf dem Mac gibt es keinen Akku-Vorbehalt: jede Anfrage startet sofort (oder direkt nach dem laufenden Lauf). */
    override suspend fun requestAnalysis(manual: Boolean) {
        analysisRequested = true
        if (runLock.isLocked) return
        scope.launch {
            runLock.withLock {
                while (analysisRequested) {
                    analysisRequested = false
                    _analysis.value = AnalysisRunState.Running(0, 0)
                    val error = try {
                        val (_, p) = pipeline()
                        p.run(object : AnalysisPipeline.Host {
                            override val isStopped: Boolean get() = !scope.isActive

                            override suspend fun report(phase: Int, done: Int, total: Int) {
                                _analysis.value = AnalysisRunState.Running(
                                    done, total,
                                    ai = phase == AnalysisPipeline.PHASE_AI,
                                    posts = phase == AnalysisPipeline.PHASE_POSTS,
                                )
                            }
                        })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        Log.e(TAG, "Analyse fehlgeschlagen", e)
                        "${e::class.simpleName}: ${e.message}"
                    }
                    _analysis.value = if (error == null) AnalysisRunState.Idle else AnalysisRunState.Failed(error)
                }
            }
        }
    }

    /** Ordner-Überwachung: der Mac scannt beim Start und auf Knopfdruck (später: Dateisystem-Ereignisse). */
    override fun ensureBackgroundWatching() = Unit

    override fun downloadModel() = transfer { downloadTo(store.partFile) }

    override fun importModel(source: String) = transfer {
        val src = File(source)
        val total = src.length()
        src.inputStream().use { input ->
            store.partFile.outputStream().use { out -> copy(input, out, total) }
        }
    }

    override fun cancelModelTransfer() {
        modelJob?.cancel()
        modelJob = null
        _model.value = ModelTransferState.Idle
    }

    private fun transfer(fill: suspend () -> Unit) {
        modelJob?.cancel()
        modelJob = scope.launch(Dispatchers.IO) {
            try {
                store.ensureDir()
                store.partFile.delete()
                _model.value = ModelTransferState.Running(0, ModelSpec.SIZE_BYTES, verifying = false)
                fill()
                _model.value = ModelTransferState.Running(ModelSpec.SIZE_BYTES, ModelSpec.SIZE_BYTES, verifying = true)
                val sha = ModelStore.sha256(store.partFile)
                if (sha != ModelSpec.SHA256) error("Prüfsumme stimmt nicht")
                store.commitPart()
                store.refresh()
                _model.value = ModelTransferState.Idle
            } catch (e: CancellationException) {
                store.partFile.delete()
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Modell-Übertragung fehlgeschlagen", e)
                store.partFile.delete()
                _model.value = ModelTransferState.Failed("${e::class.simpleName}: ${e.message}")
            }
        }
    }

    private fun downloadTo(file: File) {
        var url = URI(ModelSpec.URL).toURL()
        var conn: HttpURLConnection
        var redirects = 0
        while (true) {
            conn = url.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 30_000
            conn.readTimeout = 60_000
            val code = conn.responseCode
            if (code in 300..399 && redirects++ < 5) {
                url = URI(url.toString()).resolve(conn.getHeaderField("Location")).toURL()
                conn.disconnect()
                continue
            }
            if (code != 200) error("HTTP $code")
            break
        }
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: ModelSpec.SIZE_BYTES
        conn.inputStream.use { input -> file.outputStream().use { out -> copy(input, out, total) } }
    }

    private fun copy(input: java.io.InputStream, out: java.io.OutputStream, total: Long) {
        val buf = ByteArray(1 shl 20)
        var done = 0L
        var lastReport = 0L
        while (true) {
            if (modelJob?.isActive == false) throw CancellationException()
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            done += n
            if (done - lastReport >= (8 shl 20)) {
                lastReport = done
                _model.value = ModelTransferState.Running(done, total, verifying = false)
            }
        }
    }

    private companion object {
        const val TAG = "DesktopJobs"
    }
}

/** Analyse-Bausteine des Macs. */
fun desktopPhotoAnalyzer(previews: PreviewStore): PhotoAnalyzer = PhotoAnalyzer(
    decoder = DesktopPhotoDecoder(previews),
    faces = DesktopFaceDetector(DesktopFaceDetector.locateHelper()),
    embedder = DesktopImageEmbedder(),
    faceEmbedder = DesktopFaceEmbedder(),
    rawPreviews = previews,
)

