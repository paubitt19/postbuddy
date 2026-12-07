package app.postbuddy

import android.content.Context
import app.postbuddy.ai.AiService
import app.postbuddy.ai.ModelStore
import app.postbuddy.ai.VisionModel
import app.postbuddy.analysis.AndroidPhotoDecoder
import app.postbuddy.analysis.AnalysisRepository
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.db.create
import app.postbuddy.data.folder.PhotoFolderRepository
import app.postbuddy.data.settings.SettingsRepository
import app.postbuddy.domain.EventCoordinator
import app.postbuddy.domain.PostEditor
import app.postbuddy.posts.PostExporter
import app.postbuddy.posts.PostPlanner
import app.postbuddy.posts.PostRulesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import app.postbuddy.work.WorkScheduler

/**
 * Einfache, manuelle Dependency Injection: Hier werden alle langlebigen
 * Objekte genau einmal erzeugt. Bewusst ohne Hilt/Dagger, damit der Code
 * ohne Framework-Wissen nachvollziehbar bleibt.
 */
class AppContainer(context: Context) {
    val appContext: android.content.Context = context.applicationContext

    val database: PostBuddyDatabase by lazy { PostBuddyDatabase.create(appContext) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val folderRepository: PhotoFolderRepository by lazy {
        PhotoFolderRepository(appContext, settingsRepository, database)
    }
    val workScheduler: WorkScheduler by lazy { WorkScheduler(appContext, settingsRepository) }
    val analysisRepository: AnalysisRepository by lazy { AnalysisRepository(database, settingsRepository) }
    val modelStore: ModelStore by lazy { ModelStore(appContext) }
    val aiService: AiService by lazy { AiService(settingsRepository, modelStore, AndroidPhotoDecoder(appContext), VisionModel.Loader, appContext.cacheDir) }
    val postRules: PostRulesStore by lazy { PostRulesStore(appContext) }
    val postPlanner: PostPlanner by lazy {
        PostPlanner(database, settingsRepository, analysisRepository, aiService, postRules, learning)
    }
    /** Für kurze Arbeiten, die einen Screen überdauern sollen (z. B. nach dem Editor neu planen). */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val postExporter: PostExporter by lazy { PostExporter(appContext) }
    val learning: app.postbuddy.learning.LearningRepository by lazy {
        app.postbuddy.learning.LearningRepository(database, settingsRepository)
    }
    val postEditor: PostEditor by lazy { PostEditor(database, postPlanner, workScheduler, learning) }
    val eventCoordinator: EventCoordinator by lazy {
        EventCoordinator(settingsRepository, folderRepository, workScheduler, analysisRepository, database, postPlanner)
    }
}
