package app.postbuddy.work

import app.postbuddy.ai.AiService
import app.postbuddy.ai.ModelLoadException
import app.postbuddy.analysis.AnalysisRepository
import app.postbuddy.analysis.PhotoAnalyzer
import app.postbuddy.analysis.UnsupportedImageException
import app.postbuddy.data.db.PostEntity
import app.postbuddy.data.settings.SettingsRepository
import app.postbuddy.platform.Log
import app.postbuddy.posts.PostPlanner
import kotlinx.coroutines.CancellationException

/**
 * Der Analyse-Lauf, gemeinsam für Android (AnalysisWorker) und Mac (Job-Warteschlange):
 * 1. technische Analyse aller offenen Fotos, 2. KI-Bewertung, 3. Posts planen und Texte schreiben.
 */
class AnalysisPipeline(
    private val repo: AnalysisRepository,
    private val ai: AiService,
    private val settings: SettingsRepository,
    private val planner: PostPlanner,
    private val createAnalyzer: () -> PhotoAnalyzer,
) {
    /** Die Plattform: Abbruch, Fortschritt, ggf. Vordergrund-Dienst. */
    interface Host {
        val isStopped: Boolean

        /** Eine Phase beginnt (Android: Vordergrund-Benachrichtigung starten). */
        suspend fun phaseStarted(phase: Int, done: Int, total: Int) {}

        suspend fun report(phase: Int, done: Int, total: Int)
    }

    /** Ganzer Lauf: technische Analyse, KI-Bewertung, Posts und ihre Texte. null = fertig, sonst Fehlermeldung. */
    suspend fun run(host: Host): String? {

        // Geänderte Bewertungsregeln? Dann Scores aus Rohwerten neu berechnen.
        if (repo.rescoreOutdated() > 0) repo.regroup()

        val techResult = runTechnicalPhase(host)
        if (techResult != null) return techResult
        if (host.isStopped) return null
        val aiResult = runAiPhase(host)
        if (aiResult != null || host.isStopped) return aiResult
        return runPostPhase(host)
    }

    /**
     * Phase 3: Vorschläge bauen (schnell) und fehlende Post-Texte mit dem
     * Sprachmodell schreiben (je Post einige Sekunden).
     */
    private suspend fun runPostPhase(host: Host): String? {
        planner.planAll()
        val current = settings.current()
        if (!current.aiEnabled || !ai.store.isInstalled()) return null

        // Erst alle Instagram-Texte, dann die TikTok-Versionen.
        suspend fun nextJobs(): List<Pair<PostEntity, Boolean>> =
            planner.postsWithoutCaptions().map { it to false }.ifEmpty { planner.postsWithoutTikTokTexts().map { it to true } }

        var jobs = nextJobs()
        if (jobs.isEmpty()) return null
        var done = 0
        host.phaseStarted(PHASE_POSTS, 0, jobs.size)
        host.report(PHASE_POSTS, 0, jobs.size)
        ai.gate.lock()
        try {
            ai.Session().use { session ->
                while (!host.isStopped && jobs.isNotEmpty()) {
                    for ((i, job) in jobs.withIndex()) {
                        if (host.isStopped) break
                        val (post, tiktok) = job
                        try {
                            if (tiktok) planner.writeTikTokTexts(session, post) else planner.writeCaptions(session, post)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ModelLoadException) {
                            Log.e(TAG, "KI-Modell nicht ladbar", e)
                            return "KI-Modell: ${e.message}"
                        } catch (e: Throwable) {
                            Log.e(TAG, "Post-Texte fehlgeschlagen: ${post.id} (TikTok: $tiktok)", e)
                            if (tiktok) planner.markTikTokFailed(post, e) else planner.markCaptionFailed(post, e)
                        }
                        done++
                        host.report(PHASE_POSTS, done, done + jobs.size - i - 1)
                    }
                    jobs = nextJobs()
                }
            }
        } finally {
            ai.gate.unlock()
        }
        Log.i(TAG, "Post-Texte geschrieben: $done")
        return null
    }

    /** Phase 1: technische Analyse. Liefert ein Ergebnis nur bei Abbruch/Fehler. */
    private suspend fun runTechnicalPhase(host: Host): String? {
        var total = repo.countPending()
        if (total == 0) return null
        host.phaseStarted(PHASE_TECH, 0, total)

        var done = 0
        var sinceRegroup = 0
        val analyzer = try {
            createAnalyzer()
        } catch (e: Throwable) {
            // z. B. Modell oder native Bibliothek lässt sich nicht laden → auf der
            // Startseite anzeigen, damit der Fehler gemeldet werden kann.
            Log.e(TAG, "Analyse-Modelle konnten nicht geladen werden", e)
            return "${e::class.simpleName}: ${e.message}"
        }
        try {
            while (!host.isStopped) {
                val batch = repo.nextPending(BATCH)
                if (batch.isEmpty()) break
                for (photo in batch) {
                    if (host.isStopped) break
                    try {
                        repo.saveResult(analyzer.analyze(photo))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: UnsupportedImageException) {
                        repo.markSkipped(photo.id, e.message ?: "nicht unterstützt")
                    } catch (e: SecurityException) {
                        // Ordnerzugriff entzogen: alle weiteren Fotos würden auch scheitern.
                        Log.w(TAG, "Kein Zugriff mehr", e)
                        return "Kein Zugriff auf den Fotoordner"
                    } catch (e: Throwable) {
                        // OutOfMemoryError eingeschlossen: ein kaputtes Foto darf den Lauf nicht beenden.
                        Log.e(TAG, "Analyse fehlgeschlagen: ${photo.displayName}", e)
                        repo.markFailed(photo.id, "${e::class.simpleName}: ${e.message}")
                    }
                    done++
                    // Während des Laufs neu hinzugekommene Fotos mitzählen.
                    total = maxOf(total, done + repo.countPending())
                    host.report(PHASE_TECH, done, total)
                    if (++sinceRegroup >= REGROUP_EVERY) {
                        repo.regroup()
                        sinceRegroup = 0
                    }
                }
            }
        } finally {
            analyzer.close()
        }
        repo.regroup()
        Log.i(TAG, "Technische Analyse beendet: $done Fotos")
        return null
    }

    /**
     * Phase 2: KI-Bewertung mit dem lokalen Bild-Sprachmodell (Etappe 3).
     * Läuft nur, wenn das Modell installiert und die KI eingeschaltet ist.
     */
    private suspend fun runAiPhase(host: Host): String? {
        val current = settings.current()
        if (!current.aiEnabled || !ai.store.isInstalled()) return null

        var pending = repo.aiSelection().pending
        if (pending.isEmpty()) return null
        var total = pending.size
        var done = 0
        var sinceRegroup = 0
        host.phaseStarted(PHASE_AI, 0, total)
        host.report(PHASE_AI, 0, total)

        // Läuft gerade ein Modell-Test in den Einstellungen, kurz warten.
        ai.gate.lock()
        try {
            ai.Session().use { session ->
                while (!host.isStopped && pending.isNotEmpty()) {
                    for (photoId in pending) {
                        if (host.isStopped) break
                        val photo = repo.photo(photoId) ?: continue
                        try {
                            repo.saveAi(session.evaluate(photo, current.captionLanguage))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: SecurityException) {
                            return "Kein Zugriff auf den Fotoordner"
                        } catch (e: ModelLoadException) {
                            // Modell lässt sich gar nicht laden → Lauf abbrechen, Fehler zeigen.
                            Log.e(TAG, "KI-Modell nicht ladbar", e)
                            return "KI-Modell: ${e.message}"
                        } catch (e: Throwable) {
                            Log.e(TAG, "KI-Bewertung fehlgeschlagen: ${photo.displayName}", e)
                            repo.saveAi(ai.failure(photo, e, session.backend))
                        }
                        done++
                        host.report(PHASE_AI, done, maxOf(total, done))
                        if (++sinceRegroup >= AI_REGROUP_EVERY) {
                            repo.regroup()
                            sinceRegroup = 0
                        }
                    }
                    // Neue Fotos oder geänderte Serien während des Laufs?
                    pending = repo.aiSelection().pending
                    total = done + pending.size
                }
            }
        } finally {
            ai.gate.unlock()
        }
        repo.regroup()
        Log.i(TAG, "KI-Bewertung beendet: $done Fotos")
        return null
    }

    companion object {
        const val PHASE_TECH = 0
        const val PHASE_AI = 1
        const val PHASE_POSTS = 2
        private const val TAG = "AnalysisPipeline"
        private const val BATCH = 20

        /** Serien zwischendurch neu bilden, damit Galerie und Fortschritt mitwachsen. */
        private const val REGROUP_EVERY = 250

        /** KI-Bewertungen sind langsam → öfter neu sortieren. */
        private const val AI_REGROUP_EVERY = 20
    }
}
