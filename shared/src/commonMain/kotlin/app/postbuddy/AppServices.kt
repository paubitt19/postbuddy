package app.postbuddy

import app.postbuddy.ai.AiService
import app.postbuddy.ai.ModelStore
import app.postbuddy.analysis.AnalysisRepository
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.settings.SettingsRepository
import app.postbuddy.domain.EventCoordinator
import app.postbuddy.domain.PostEditor
import app.postbuddy.learning.LearningRepository
import app.postbuddy.posts.PostPlanner
import app.postbuddy.posts.PostRulesStore
import app.postbuddy.ui.platform.PlatformUi
import app.postbuddy.work.AppJobs
import kotlinx.coroutines.CoroutineScope

/**
 * Alles, was die Screens brauchen: gemeinsame Bausteine plus die Plattform-Teile
 * ([jobs], [ui]). Android: AppContainer, Mac: DesktopServices.
 */
interface AppServices {
    val database: PostBuddyDatabase
    val settingsRepository: SettingsRepository
    val analysisRepository: AnalysisRepository
    val modelStore: ModelStore
    val aiService: AiService
    val postRules: PostRulesStore
    val postPlanner: PostPlanner
    val learning: LearningRepository
    val postEditor: PostEditor
    val eventCoordinator: EventCoordinator

    /** Für kurze Arbeiten, die einen Screen überdauern sollen (z. B. nach dem Editor neu planen). */
    val appScope: CoroutineScope

    val jobs: AppJobs
    val ui: PlatformUi
}
