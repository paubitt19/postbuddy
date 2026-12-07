package app.postbuddy.ui.rules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppServices
import app.postbuddy.ai.CaptionLanguage
import app.postbuddy.posts.PostRulesConfig
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PostRulesViewModel(private val container: AppServices) : ViewModel() {

    val rules: StateFlow<PostRulesConfig> = container.postRules.rules

    val captionLanguage: StateFlow<CaptionLanguage?> = container.settingsRepository.settings
        .map { it.captionLanguage }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Sprache wechseln: offene Vorschläge bekommen neue Texte in der neuen Sprache. */
    fun setCaptionLanguage(value: CaptionLanguage) = viewModelScope.launch {
        if (value == captionLanguage.value) return@launch
        container.settingsRepository.setCaptionLanguage(value)
        container.eventCoordinator.replan()
    }

    /** Regeln speichern und Vorschläge neu bauen (bearbeitete Posts bleiben). */
    fun update(config: PostRulesConfig) = viewModelScope.launch {
        if (config.sanitized() == rules.value) return@launch
        container.postRules.save(config)
        container.eventCoordinator.replan()
    }

    fun reset() = update(PostRulesConfig())

    fun export(uri: String, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = runCatching {
            withContext(Dispatchers.IO) { container.ui.writeText(uri, rules.value.toJson()) }
        }.isSuccess
        onResult(ok)
    }

    fun import(uri: String, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        val config = runCatching {
            withContext(Dispatchers.IO) {
                val text = container.ui.readText(uri)
                PostRulesConfig.fromJson(text)
            }
        }.getOrNull()
        if (config != null) update(config)
        onResult(config != null)
    }
}
