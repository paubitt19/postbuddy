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
        val c = container
        val pipeline = AnalysisPipeline(c.analysisRepository, c.aiService, c.settingsRepository, c.postPlanner) {
            androidPhotoAnalyzer(applicationContext)
        }
        val error = pipeline.run(object : AnalysisPipeline.Host {
            override val isStopped: Boolean get() = this@AnalysisWorker.isStopped

            override suspend fun phaseStarted(phase: Int, done: Int, total: Int) {
                // Technische Phase startet den Dienst immer, spätere nur, wenn er noch nicht läuft (wie bisher).
                if (phase == PHASE_TECH || !isForeground) tryStartForeground(phase, done, total)
            }

            override suspend fun report(phase: Int, done: Int, total: Int) = this@AnalysisWorker.report(phase, done, total)
        })
        return if (error == null) Result.success() else Result.failure(workDataOf(KEY_ERROR to error))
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
        const val PHASE_TECH = AnalysisPipeline.PHASE_TECH
        const val PHASE_AI = AnalysisPipeline.PHASE_AI
        const val PHASE_POSTS = AnalysisPipeline.PHASE_POSTS
        private const val TAG = "AnalysisWorker"
        // Serien zwischendurch neu berechnen, damit die Galerie schon während
        // langer Läufe gruppiert ist (lädt alle Embeddings → nicht zu oft).
        // KI ist langsam (Sekunden pro Foto) → Serien öfter auffrischen.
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
