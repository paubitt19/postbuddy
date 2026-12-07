package app.postbuddy.domain

import app.postbuddy.data.db.inTransaction
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.db.PostPhotoEntity
import app.postbuddy.learning.FeedbackSource
import app.postbuddy.learning.LearningRepository
import app.postbuddy.posts.PostPlanner
import app.postbuddy.posts.PostRules
import app.postbuddy.posts.SmartCrop
import app.postbuddy.posts.TikTokFrame
import app.postbuddy.platform.BackgroundJobs

/**
 * Änderungen an einem Post im Editor: Reihenfolge, Fotos tauschen,
 * hinzufügen, entfernen, Zuschnitt. Ein geänderter Post wird als
 * "bearbeitet" markiert und beim Neubau der Vorschläge nicht überschrieben.
 */
class PostEditor(
    private val database: PostBuddyDatabase,
    private val planner: PostPlanner,
    private val scheduler: BackgroundJobs,
    private val learning: LearningRepository,
) {
    private val postDao get() = database.postDao()

    /** Neue Reihenfolge (Foto-IDs); Zuschnitte wandern mit. */
    suspend fun reorder(postId: Long, photoIds: List<Long>) = edit(postId) { photos ->
        val byId = photos.associateBy { it.photoId }
        val reordered = photoIds.mapNotNull(byId::get)
        // Sicherheitsnetz: nichts verlieren, falls die Liste nicht passt.
        reordered + photos.filter { it.photoId !in photoIds }
    }

    suspend fun swap(postId: Long, position: Int, newPhotoId: Long) {
        val crop = planner.autoCrop(newPhotoId)
        var oldPhotoId: Long? = null
        val changed = edit(postId) { photos ->
            if (photos.any { it.photoId == newPhotoId }) return@edit photos
            photos.map {
                if (it.position == position) {
                    oldPhotoId = it.photoId
                    // Neues Foto: eigener TikTok-Ausschnitt gilt nicht mehr.
                    it.copy(photoId = newPhotoId, ttLeft = null, ttTop = null, ttRight = null, ttBottom = null).withCrop(crop)
                } else {
                    it
                }
            }
        }
        if (changed) {
            // Gelernt (Etappe 6): das gewählte Foto bevorzugt, das ersetzte weniger.
            learning.record(newPhotoId, FeedbackSource.SWAPPED_IN)
            oldPhotoId?.let { learning.record(it, FeedbackSource.SWAPPED_OUT) }
        }
    }

    suspend fun add(postId: Long, photoId: Long) {
        val crop = planner.autoCrop(photoId)
        val changed = edit(postId) { photos ->
            if (photos.any { it.photoId == photoId }) photos else photos + PostPhotoEntity(postId, 0, photoId, 0f, 0f, 1f, 1f).withCrop(crop)
        }
        if (changed) learning.record(photoId, FeedbackSource.ADDED)
    }

    suspend fun remove(postId: Long, position: Int) {
        var removed: Long? = null
        val changed = edit(postId) { photos ->
            if (photos.size <= 1) {
                photos
            } else {
                removed = photos.firstOrNull { it.position == position }?.photoId
                photos.filter { it.position != position }
            }
        }
        if (changed) removed?.let { learning.record(it, FeedbackSource.REMOVED) }
    }

    suspend fun setCrop(postId: Long, position: Int, crop: SmartCrop.Rect) = edit(postId) { photos ->
        photos.map { if (it.position == position) it.withCrop(crop) else it }
    }

    suspend fun autoCrop(photoId: Long): SmartCrop.Rect = planner.autoCrop(photoId)

    /** Eigener 9:16-Ausschnitt für TikTok; null = wieder automatisch. */
    suspend fun setTikTokCrop(postId: Long, position: Int, crop: SmartCrop.Rect?) = edit(postId) { photos ->
        photos.map {
            if (it.position == position) {
                it.copy(ttLeft = crop?.left, ttTop = crop?.top, ttRight = crop?.right, ttBottom = crop?.bottom)
            } else {
                it
            }
        }
    }

    /** Automatischer 9:16-Ausschnitt eines Post-Bilds. */
    suspend fun autoTikTokCrop(postId: Long, position: Int): SmartCrop.Rect {
        val item = postDao.photosOf(postId).firstOrNull { it.position == position } ?: return SmartCrop.Rect(0f, 0f, 1f, 1f)
        return planner.autoTikTokCrop(item)
    }

    /**
     * Editor verlassen: Hat sich die Foto-Auswahl geändert, werden die Texte
     * neu geschrieben. Die übrigen Vorschläge werden ohne die Fotos dieses
     * Posts neu gebaut.
     */
    suspend fun finish(postId: Long, photosBefore: Set<Long>) {
        val post = postDao.get(postId) ?: return
        if (!post.edited) return
        val now = postDao.rawPhotos(postId).map { it.photoId }
        if (now.toSet() != photosBefore) {
            postDao.clearCaptions(postId)
            if (!post.postedOnTikTok) postDao.clearTikTokTexts(postId)
        }
        postDao.setSignature(postId, now.joinToString(","))
        planner.planAll()
        scheduler.requestAnalysis(manual = true)
    }

    /** Bearbeitung verwerfen: Der Post wird wieder ein normaler Vorschlag und neu gebaut. */
    suspend fun discard(postId: Long) {
        postDao.setEdited(postId, false)
        planner.planAll()
        scheduler.requestAnalysis(manual = true)
    }

    /** @return true, wenn sich etwas geändert hat */
    private suspend fun edit(postId: Long, change: (List<PostPhotoEntity>) -> List<PostPhotoEntity>): Boolean =
        database.inTransaction {
            val photos = postDao.rawPhotos(postId)
            val changed = change(photos).mapIndexed { i, p -> p.copy(postId = postId, position = i) }
            if (changed == photos) return@inTransaction false
            postDao.replacePhotos(postId, changed)
            postDao.setEdited(postId, true)
            true
        }

    // --- Eigene Texte (Etappe 6) ------------------------------------------------

    /** Eigene Instagram-Caption; der Post bleibt danach erhalten. */
    suspend fun setCustomCaption(postId: Long, text: String) {
        val t = text.trim()
        if (t.isEmpty()) {
            postDao.clearCustomCaption(postId)
        } else {
            postDao.setCustomCaption(postId, t, System.currentTimeMillis())
            postDao.setEdited(postId, true)
        }
    }

    /** Eigene Hashtags (Instagram), Eingabe mit oder ohne #. */
    suspend fun setHashtags(postId: Long, raw: String) {
        postDao.setHashtags(postId, cleanTags(raw), System.currentTimeMillis())
        postDao.setEdited(postId, true)
    }

    /** Eigene TikTok-Texte; der Post bleibt danach erhalten. */
    suspend fun setTikTokTexts(postId: Long, title: String, description: String, hashtags: String) {
        postDao.setTikTokTextsEdited(
            postId,
            TikTokFrame.shortenTitle(title),
            description.trim(),
            cleanTags(hashtags),
            System.currentTimeMillis(),
        )
        postDao.setEdited(postId, true)
    }

    private fun cleanTags(raw: String): String = raw
        .split(' ', ',', '\n')
        .map { it.trim().removePrefix("#").filter { c -> c.isLetterOrDigit() || c == '_' } }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }
        .take(MAX_OWN_HASHTAGS)
        .joinToString(" ")

    private companion object {
        /** Eigene Hashtags: Instagram erlaubt höchstens so viele. */
        const val MAX_OWN_HASHTAGS = PostRules.INSTAGRAM_MAX_HASHTAGS
    }

    private fun PostPhotoEntity.withCrop(r: SmartCrop.Rect) =
        copy(cropLeft = r.left, cropTop = r.top, cropRight = r.right, cropBottom = r.bottom)
}
