package app.postbuddy.ui.gallery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.postbuddy.AppServices
import app.postbuddy.data.db.PhotoWithAnalysis
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Galerie: pro Serie nur das beste Bild, sortierbar nach Datum oder Score. */
@OptIn(ExperimentalCoroutinesApi::class)
class GalleryViewModel(container: AppServices) : ViewModel() {

    private val _sortByScore = MutableStateFlow(false)
    val sortByScore: StateFlow<Boolean> = _sortByScore.asStateFlow()

    /** null = lädt noch. */
    val photos: StateFlow<List<PhotoWithAnalysis>?> = _sortByScore
        .flatMapLatest { container.database.analysisDao().observeGallery(it) }
        .map<List<PhotoWithAnalysis>, List<PhotoWithAnalysis>?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setSortByScore(value: Boolean) {
        _sortByScore.value = value
    }
}
