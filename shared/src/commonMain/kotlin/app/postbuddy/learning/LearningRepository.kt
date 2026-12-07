package app.postbuddy.learning

import app.postbuddy.analysis.EmbeddingCodec
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow

/**
 * Was PostBuddy aus deinen Entscheidungen lernt (Etappe 6). Alles bleibt
 * auf dem Gerät.
 */
class LearningRepository(
    private val database: PostBuddyDatabase,
    private val settings: SettingsRepository,
) {
    private val dao get() = database.feedbackDao()

    /** Entscheidung im Editor festhalten. */
    suspend fun record(photoId: Long, source: FeedbackSource, now: Long = System.currentTimeMillis()) =
        dao.insert(listOf(PhotoFeedbackEntity(photoId = photoId, source = source, createdAt = now)))

    /** Geschmacksmodell für die Fotoauswahl (leer, wenn abgeschaltet). */
    suspend fun taste(): TasteModel {
        val s = settings.current()
        if (!s.learnPhotos) return TasteModel.EMPTY
        return TasteModel(
            dao.tasteRows(s.learnSince).map { TasteModel.Example(it.photoId, EmbeddingCodec.decode(it.embedding), it.signal) },
        )
    }

    /** Stil für neue Instagram-Texte; [excludePostId] = der Post, für den geschrieben wird. */
    suspend fun instagramStyle(excludePostId: Long? = null): CaptionStyle {
        val s = settings.current()
        if (!s.learnCaptions) return CaptionStyle.NONE
        return CaptionStyle.instagram(dao.instagramStyle(s.learnSince, STYLE_ROWS).filter { it.postId != excludePostId })
    }

    suspend fun tiktokStyle(excludePostId: Long? = null): CaptionStyle {
        val s = settings.current()
        if (!s.learnCaptions) return CaptionStyle.NONE
        return CaptionStyle.tiktok(dao.tiktokStyle(s.learnSince, STYLE_ROWS).filter { it.postId != excludePostId })
    }

    fun observeCounts(since: Long): Flow<FeedbackCounts> = dao.observeCounts(since)

    fun observeInstagramStyle(since: Long) = dao.observeInstagramStyle(since)

    fun observeTikTokStyle(since: Long) = dao.observeTikTokStyle(since)

    /** Alles Gelernte vergessen: Entscheidungen löschen, ältere Posts zählen nicht mehr. */
    suspend fun reset() {
        dao.clear()
        settings.resetLearning()
    }

    private companion object {
        /** Genug Zeilen für Beispiele und eine stabile Vorliebe. */
        const val STYLE_ROWS = 20
    }
}
