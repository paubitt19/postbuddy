package app.postbuddy.domain

import app.postbuddy.analysis.AnalysisRepository
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.db.PostStatus
import app.postbuddy.posts.PostPlanner
import app.postbuddy.platform.EventFolders
import app.postbuddy.data.settings.SettingsRepository
import app.postbuddy.platform.BackgroundJobs

/**
 * Verbindet Ereignis-Ordner, Einstellungen und Hintergrund-Jobs (Scan,
 * Analyse, Post-Planung), damit die ViewModels diese Abläufe nicht
 * duplizieren.
 */
class EventCoordinator(
    private val settings: SettingsRepository,
    private val folderRepository: EventFolders,
    private val scheduler: BackgroundJobs,
    private val analysisRepository: AnalysisRepository,
    private val database: PostBuddyDatabase,
    private val planner: PostPlanner,
) {
    /** Neuer Ereignis-Ordner gewählt → Ereignis anlegen, Überwachung starten, sofort scannen. */
    suspend fun onEventFolderPicked(folder: String): Long {
        val id = folderRepository.addEvent(folder)
        scheduler.ensureBackgroundWatching()
        scheduler.requestScan()
        return id
    }

    suspend fun removeEvent(eventId: Long) {
        folderRepository.removeEvent(eventId)
        analysisRepository.regroup()
    }

    suspend fun renameEvent(eventId: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        database.eventDao().rename(eventId, trimmed)
        // Der Name fließt in die Captions ein → neu schreiben lassen.
        database.eventDao().setPlanSignature(eventId, null)
        replan()
    }

    /** "Neue Vorschläge": andere Auswahl, neue Captions – sofort. */
    suspend fun newSuggestions(eventId: Long) {
        database.eventDao().bumpSeed(eventId)
        replan()
    }

    /**
     * Post als gepostet markieren (oder zurücknehmen). Seine Fotos werden
     * danach nicht mehr vorgeschlagen → übrige Vorschläge neu bauen.
     */
    suspend fun setPosted(postId: Long, posted: Boolean) {
        database.postDao().setStatus(
            postId,
            if (posted) PostStatus.POSTED else PostStatus.SUGGESTED,
            if (posted) System.currentTimeMillis() else null,
        )
        replan()
    }

    suspend fun chooseCaption(postId: Long, index: Int) = database.postDao().chooseCaption(postId, index)

    /**
     * Auf TikTok gepostet (oder zurücknehmen). Der Post bleibt danach erhalten,
     * seine Fotos werden nicht mehr anderweitig vorgeschlagen.
     */
    suspend fun setTikTokPosted(postId: Long, posted: Boolean) {
        database.postDao().setTikTokPosted(postId, if (posted) System.currentTimeMillis() else null)
        replan()
    }

    /** TikTok-Texte eines Posts neu schreiben lassen. */
    suspend fun rewriteTikTokTexts(postId: Long) {
        database.postDao().clearTikTokTexts(postId)
        scheduler.requestAnalysis(manual = true)
    }

    /** Texte eines Posts neu schreiben lassen. */
    suspend fun rewriteCaptions(postId: Long) {
        database.postDao().clearCaptions(postId)
        scheduler.requestAnalysis(manual = true)
    }

    /** Vorschläge sofort neu bauen (schnell), Texte schreibt der Hintergrund-Job. */
    suspend fun replan() {
        planner.planAll()
        scheduler.requestAnalysis(manual = true)
    }

    /** App kommt in den Vordergrund → Überwachung sicherstellen und kurz nachsehen. */
    suspend fun onAppForeground() {
        folderRepository.migrateLegacyFolder()
        if (database.eventDao().count() == 0) return
        // Nach einem Update mit verbesserter Analyse: alte Ergebnisse neu einreihen.
        // Der anschließende Scan plant dann die Analyse ein.
        analysisRepository.requeueOutdated()
        if (analysisRepository.retryFailedAiAfterUpdate() > 0) scheduler.requestAnalysis(manual = false)
        scheduler.ensureBackgroundWatching()
        scheduler.requestScan()
    }

    suspend fun rescan() = scheduler.requestScan()

    suspend fun setIncludeSubfolders(value: Boolean) {
        settings.setIncludeSubfolders(value)
        scheduler.requestScan()
    }

    /** Anderer Zeitraum für den Altbestand → evtl. kommen Fotos in die Warteschlange. */
    suspend fun setAnalysisWindowDays(days: Int) {
        settings.setAnalysisWindowDays(days)
        scheduler.requestAnalysis(manual = false)
    }

    /** Akku-Einstellung geändert → wartenden Analyse-Job mit neuer Bedingung einplanen. */
    suspend fun setHeavyWorkOnlyWhileCharging(value: Boolean) {
        settings.setHeavyWorkOnlyWhileCharging(value)
        scheduler.requestAnalysis(manual = false)
    }
}
