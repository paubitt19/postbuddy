package app.postbuddy.desktop

import app.postbuddy.AppServices
import app.postbuddy.ai.AiService
import app.postbuddy.ai.ModelStore
import app.postbuddy.ai.VisionModel
import app.postbuddy.analysis.AnalysisRepository
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.db.create
import app.postbuddy.data.settings.SettingsRepository
import app.postbuddy.domain.EventCoordinator
import app.postbuddy.domain.PostEditor
import app.postbuddy.learning.LearningRepository
import app.postbuddy.posts.PostPlanner
import app.postbuddy.posts.PostRulesStore
import app.postbuddy.work.AnalysisPipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** Alle Bausteine der Mac-App; Daten liegen in ~/Library/Application Support/PostBuddy. */
class DesktopServices(
    val dataDir: File = defaultDataDir(),
    appVersion: String = "dev",
) : AppServices {
    override val database: PostBuddyDatabase by lazy { PostBuddyDatabase.create(dataDir) }
    override val settingsRepository: SettingsRepository by lazy { SettingsRepository(dataDir) }
    override val analysisRepository: AnalysisRepository by lazy { AnalysisRepository(database, settingsRepository) }
    override val modelStore: ModelStore by lazy { ModelStore(File(dataDir, "models")) }
    val previews: PreviewStore by lazy { PreviewStore(dataDir) }
    override val aiService: AiService by lazy {
        AiService(settingsRepository, modelStore, DesktopPhotoDecoder(previews), VisionModel.Loader, File(dataDir, "cache").apply { mkdirs() })
    }
    override val postRules: PostRulesStore by lazy { PostRulesStore(dataDir) }
    override val learning: LearningRepository by lazy { LearningRepository(database, settingsRepository) }
    override val postPlanner: PostPlanner by lazy {
        PostPlanner(database, settingsRepository, analysisRepository, aiService, postRules, learning)
    }
    val folders: DesktopEventFolders by lazy { DesktopEventFolders(database, settingsRepository) }
    override val jobs: DesktopJobs by lazy {
        DesktopJobs(folders, settingsRepository, modelStore) {
            analysisRepository to AnalysisPipeline(analysisRepository, aiService, settingsRepository, postPlanner) {
                desktopPhotoAnalyzer(previews)
            }
        }
    }
    override val postEditor: PostEditor by lazy { PostEditor(database, postPlanner, jobs, learning) }
    override val eventCoordinator: EventCoordinator by lazy {
        EventCoordinator(settingsRepository, folders, jobs, analysisRepository, database, postPlanner)
    }
    override val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    override val ui: DesktopPlatformUi by lazy { DesktopPlatformUi(folders, previews, appVersion) }

    companion object {
        fun defaultDataDir(): File {
            val home = System.getProperty("user.home")
            val mac = File(home, "Library/Application Support")
            return if (mac.isDirectory) File(mac, "PostBuddy") else File(home, ".postbuddy")
        }
    }
}
