package app.postbuddy.posts

import app.postbuddy.platform.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** Hält die Post-Regeln in filesDir/post_rules.json. */
class PostRulesStore(dir: File) {

    private val file = File(dir, FILE_NAME)
    private val state = MutableStateFlow(load())

    val rules: StateFlow<PostRulesConfig> = state.asStateFlow()

    fun current(): PostRulesConfig = state.value

    suspend fun save(config: PostRulesConfig) = withContext(Dispatchers.IO) {
        val clean = config.sanitized()
        val tmp = File(file.parentFile, "$FILE_NAME.tmp")
        tmp.writeText(clean.toJson())
        if (!tmp.renameTo(file)) {
            file.writeText(clean.toJson())
            tmp.delete()
        }
        state.value = clean
    }

    private fun load(): PostRulesConfig = try {
        if (file.exists()) PostRulesConfig.fromJson(file.readText()) else PostRulesConfig()
    } catch (e: Exception) {
        Log.w("PostRulesStore", "post_rules.json unlesbar, nehme Standard", e)
        PostRulesConfig()
    }

    companion object {
        const val FILE_NAME = "post_rules.json"
    }
}
