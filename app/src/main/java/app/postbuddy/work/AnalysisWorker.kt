package app.postbuddy.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.postbuddy.data.db.PostEntity
import app.postbuddy.PostBuddyApp
import app.postbuddy.R
import app.postbuddy.ai.ModelLoadException
import app.postbuddy.analysis.PhotoAnalyzer
import app.postbuddy.analysis.androidPhotoAnalyzer
import app.postbuddy.analysis.UnsupportedImageException
import kotlinx.coroutines.CancellationException

/**
 * Schwerer Hintergrund-Job in drei Phasen:
 *  1. technische Analyse aller wartenden Fotos (neueste zuerst)
 *  2. KI-Bewertung der Kandidaten mit dem lokalen Bild-Sprachmodell
 *  3. Post-Vorschläge der fertigen Ereignisse bauen und ihre Texte schreiben
 *
 * - Fortschritt wird pro Foto gespeichert. Wird der Job unterbrochen (Ladekabel
 *   ab, System beendet ihn), macht der nächste Lauf einfach weiter.
 * - Läuft möglichst als Vordergrund-Dienst mit Fortschritts-Benachrichtigung,
 *   damit Android ihn bei langen Läufen nicht nach 10 Minuten stoppt.
 * - Serien werden zwischendurch und am Ende neu berechnet.
 */
class AnalysisWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    private val container get() = (applicationContext as PostBuddyApp).container

    override suspend fun doWork(): Result {
        val repo = container.analysisRepository

        // Geänderte Bewertungsregeln? Dann Scores aus Rohwerten neu berechnen.
        if (repo.rescoreOutdated() > 0) repo.regroup()

        val techResult = runTechnicalPhase()
        if (techResult != null) return techResult
        if (isStopped) return Result.success()
        val aiResult = runAiPhase()
        if (aiResult != null || isStopped) return aiResult ?: Result.success()
        return runPostPhase()
    }

    /**
     * Phase 3: Vorschläge bauen (schnell) und fehlende Post-Texte mit dem
     * Sprachmodell schreiben (je Post einige Sekunden).
     */
    private suspend fun runPostPhase(): Result {
        val planner = container.postPlanner
        planner.planAll()
        val ai = container.aiService
        val settings = container.settingsRepository.current()
        if (!settings.aiEnabled || !ai.store.isInstalled()) return Result.success()

        // Erst alle Instagram-Texte, dann die TikTok-Versionen.
        suspend fun nextJobs(): List<Pair<PostEntity, Boolean>> =
            planner.postsWithoutCaptions().map { it to false }.ifEmpty { planner.postsWithoutTikTokTexts().map { it to true } }

        var jobs = nextJobs()
        if (jobs.isEmpty()) return Result.success()
        var done = 0
        if (!isForeground) tryStartForeground(PHASE_POSTS, 0, jobs.size)
        report(PHASE_POSTS, 0, jobs.size)
        ai.gate.lock()
        try {
            ai.Session().use { session ->
                while (!isStopped && jobs.isNotEmpty()) {
                    for ((i, job) in jobs.withIndex()) {
                        if (isStopped) break
                        val (post, tiktok) = job
                        try {
                            if (tiktok) planner.writeTikTokTexts(session, post) else planner.writeCaptions(session, post)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ModelLoadException) {
                            Log.e(TAG, "KI-Modell nicht ladbar", e)
                            return Result.failure(workDataOf(KEY_ERROR to "KI-Modell: ${e.message}"))
                        } catch (e: Throwable) {
                            Log.e(TAG, "Post-Texte fehlgeschlagen: ${post.id} (TikTok: $tiktok)", e)
                            if (tiktok) planner.markTikTokFailed(post, e) else planner.markCaptionFailed(post, e)
                        }
                        done++
                        report(PHASE_POSTS, done, done + jobs.size - i - 1)
                    }
                    jobs = nextJobs()
                }
            }
        } finally {
            ai.gate.unlock()
        }
        Log.i(TAG, "Post-Texte geschrieben: $done")
        return Result.success()
    }

    /** Phase 1: technische Analyse. Liefert ein Ergebnis nur bei Abbruch/Fehler. */
    private suspend fun runTechnicalPhase(): Result? {
        val repo = container.analysisRepository
        var total = repo.countPending()
        if (total == 0) return null
        tryStartForeground(PHASE_TECH, 0, total)

        var done = 0
        var sinceRegroup = 0
        val analyzer = try {
            androidPhotoAnalyzer(applicationContext)
        } catch (e: Throwable) {
            // z. B. Modell oder native Bibliothek lässt sich nicht laden → auf der
            // Startseite anzeigen, damit der Fehler gemeldet werden kann.
            Log.e(TAG, "Analyse-Modelle konnten nicht geladen werden", e)
            return Result.failure(workDataOf(KEY_ERROR to "${e::class.simpleName}: ${e.message}"))
        }
        try {
            while (!isStopped) {
                val batch = repo.nextPending(BATCH)
                if (batch.isEmpty()) break
                for (photo in batch) {
                    if (isStopped) break
                    try {
                        repo.saveResult(analyzer.analyze(photo))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: UnsupportedImageException) {
                        repo.markSkipped(photo.id, e.message ?: "nicht unterstützt")
                    } catch (e: SecurityException) {
                        // Ordnerzugriff entzogen: alle weiteren Fotos würden auch scheitern.
                        Log.w(TAG, "Kein Zugriff mehr", e)
                        return Result.failure(workDataOf(KEY_ERROR to "Kein Zugriff auf den Fotoordner"))
                    } catch (e: Throwable) {
                        // OutOfMemoryError eingeschlossen: ein kaputtes Foto darf den Lauf nicht beenden.
                        Log.e(TAG, "Analyse fehlgeschlagen: ${photo.displayName}", e)
                        repo.markFailed(photo.id, "${e::class.simpleName}: ${e.message}")
                    }
                    done++
                    // Während des Laufs neu hinzugekommene Fotos mitzählen.
                    total = maxOf(total, done + repo.countPending())
                    report(PHASE_TECH, done, total)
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
    private suspend fun runAiPhase(): Result? {
        val repo = container.analysisRepository
        val ai = container.aiService
        val settings = container.settingsRepository.current()
        if (!settings.aiEnabled || !ai.store.isInstalled()) return null

        var pending = repo.aiSelection().pending
        if (pending.isEmpty()) return null
        var total = pending.size
        var done = 0
        var sinceRegroup = 0
        if (!isForeground) tryStartForeground(PHASE_AI, 0, total)
        report(PHASE_AI, 0, total)

        // Läuft gerade ein Modell-Test in den Einstellungen, kurz warten.
        ai.gate.lock()
        try {
            ai.Session().use { session ->
                while (!isStopped && pending.isNotEmpty()) {
                    for (photoId in pending) {
                        if (isStopped) break
                        val photo = repo.photo(photoId) ?: continue
                        try {
                            repo.saveAi(session.evaluate(photo, settings.captionLanguage))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: SecurityException) {
                            return Result.failure(workDataOf(KEY_ERROR to "Kein Zugriff auf den Fotoordner"))
                        } catch (e: ModelLoadException) {
                            // Modell lässt sich gar nicht laden → Lauf abbrechen, Fehler zeigen.
                            Log.e(TAG, "KI-Modell nicht ladbar", e)
                            return Result.failure(workDataOf(KEY_ERROR to "KI-Modell: ${e.message}"))
                        } catch (e: Throwable) {
                            Log.e(TAG, "KI-Bewertung fehlgeschlagen: ${photo.displayName}", e)
                            repo.saveAi(ai.failure(photo, e, session.backend))
                        }
                        done++
                        report(PHASE_AI, done, maxOf(total, done))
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

    private suspend fun report(phase: Int, done: Int, total: Int) {
        setProgress(workDataOf(KEY_PHASE to phase, KEY_DONE to done, KEY_TOTAL to total))
        updateForeground(phase, done, total)
    }

    // --- Benachrichtigung ----------------------------------------------------

    /** true, wenn der Job als Vordergrund-Dienst (mit Benachrichtigung) läuft. */
    private var isForeground = false
    private var lastNotificationAt = 0L

    private suspend fun tryStartForeground(phase: Int, done: Int, total: Int) {
        try {
            setForeground(foregroundInfo(phase, done, total))
            isForeground = true
        } catch (e: Exception) {
            // Android 12+ erlaubt den Start eines Vordergrund-Dienstes aus dem
            // Hintergrund nicht immer. Dann läuft der Job normal weiter; wird er
            // nach 10 Minuten gestoppt, setzt der nächste Lauf fort.
            Log.i(TAG, "Kein Vordergrund-Dienst möglich: ${e.message}")
        }
    }

    /** Aktualisiert die Fortschritts-Benachrichtigung (höchstens einmal pro Sekunde). */
    private suspend fun updateForeground(phase: Int, done: Int, total: Int) {
        if (!isForeground) return
        val now = System.currentTimeMillis()
        if (now - lastNotificationAt < 1_000 && done < total) return
        lastNotificationAt = now
        try {
            setForeground(foregroundInfo(phase, done, total))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Benachrichtigung nicht aktualisiert: ${e.message}")
        }
    }

    private fun foregroundInfo(phase: Int, done: Int, total: Int) = ForegroundInfo(
        NOTIFICATION_ID,
        buildNotification(phase, done, total),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
    )

    private fun buildNotification(phase: Int, done: Int, total: Int): android.app.Notification {
        ensureChannel(applicationContext)
        val ctx = applicationContext
        return NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_auto_awesome)
            .setContentTitle(
                ctx.getString(
                    when (phase) {
                        PHASE_AI -> R.string.ai_notification_title
                        PHASE_POSTS -> R.string.posts_notification_title
                        else -> R.string.analysis_notification_title
                    },
                ),
            )
            .setContentText(ctx.getString(R.string.analysis_notification_progress, done, total))
            .setProgress(total, done, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(
                0,
                ctx.getString(R.string.analysis_notification_stop),
                WorkManager.getInstance(ctx).createCancelPendingIntent(id),
            )
            .build()
    }

    companion object {
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        const val KEY_PHASE = "phase"
        const val PHASE_TECH = 0
        const val PHASE_AI = 1
        const val PHASE_POSTS = 2
        private const val TAG = "AnalysisWorker"
        private const val BATCH = 20
        // Serien zwischendurch neu berechnen, damit die Galerie schon während
        // langer Läufe gruppiert ist (lädt alle Embeddings → nicht zu oft).
        private const val REGROUP_EVERY = 250
        // KI ist langsam (Sekunden pro Foto) → Serien öfter auffrischen.
        private const val AI_REGROUP_EVERY = 20
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "analysis"

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.analysis_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
        }
    }
}
