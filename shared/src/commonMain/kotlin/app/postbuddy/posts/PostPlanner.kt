package app.postbuddy.posts

import app.postbuddy.platform.Log
import app.postbuddy.data.db.inTransaction
import app.postbuddy.ai.AiParseException
import app.postbuddy.ai.AiScoring
import app.postbuddy.ai.AiService
import app.postbuddy.analysis.AnalysisRepository
import app.postbuddy.analysis.EmbeddingCodec
import app.postbuddy.analysis.PhotoAnalyzer
import app.postbuddy.data.db.EventEntity
import app.postbuddy.data.db.EventPhotoRow
import app.postbuddy.data.db.PostPhotoWithPhoto
import app.postbuddy.data.db.FaceBoxRow
import app.postbuddy.data.db.Platform
import app.postbuddy.data.db.PlanRow
import app.postbuddy.data.db.PostEntity
import app.postbuddy.data.db.PostPhotoEntity
import app.postbuddy.data.db.PostBuddyDatabase
import app.postbuddy.data.settings.SettingsRepository
import app.postbuddy.learning.LearningRepository
import app.postbuddy.learning.TasteModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Baut die Post-Vorschläge der Ereignisse und lässt ihre Texte schreiben.
 *
 * - Vorschläge entstehen erst, wenn ein Ereignis fertig analysiert ist
 *   (sonst würden sie sich mit jedem bewerteten Foto ändern).
 * - Neu gebaut wird nur, wenn sich die Grundlage geändert hat (neue Fotos,
 *   neue Bewertungen, "Das bin ich", "Neue Vorschläge"). Captions bleiben
 *   erhalten, wenn ein Post gleich bleibt.
 * - Gepostete Posts bleiben unangetastet; ihre Fotos werden nicht erneut
 *   vorgeschlagen.
 */
class PostPlanner(
    private val database: PostBuddyDatabase,
    private val settings: SettingsRepository,
    private val analysis: AnalysisRepository,
    private val ai: AiService,
    private val rules: PostRulesStore,
    private val learning: LearningRepository,
) {
    private val postDao get() = database.postDao()
    private val eventDao get() = database.eventDao()
    /** Worker und Oberfläche können gleichzeitig planen wollen. */
    private val lock = Mutex()

    /** Alle fertig analysierten Ereignisse planen. @return Anzahl neu geplanter Ereignisse */
    suspend fun planAll(platform: Platform = Platform.INSTAGRAM): Int = lock.withLock {
        withContext(Dispatchers.Default) { planAllLocked(platform) }
    }

    private suspend fun planAllLocked(platform: Platform): Int {
        val s = settings.current()
        val aiActive = s.aiEnabled && ai.store.isInstalled()
        val aiPending = if (aiActive) analysis.aiSelection().pending.toSet() else emptySet()
        // Sprache geändert → Texte der offenen Vorschläge neu schreiben lassen.
        postDao.clearCaptionsNotIn(s.captionLanguage.code)
        postDao.clearTikTokTextsNotIn(s.captionLanguage.code)
        val taste = learning.taste()
        var planned = 0
        for (event in eventDao.all()) {
            if (analysis.countPendingForEvent(event.id) > 0) continue
            val rows = postDao.planRows(event.id, platform)
            if (rows.any { it.photoId in aiPending }) continue
            if (plan(event, rows, platform, taste)) planned++
        }
        return planned
    }

    private suspend fun plan(event: EventEntity, rows: List<PlanRow>, platform: Platform, taste: TasteModel): Boolean {
        val pool = rows.filter { it.isGroupBest && !it.posted }
        val signature = signature(event, pool, taste)
        if (signature == event.planSignature) return false

        val candidates = pool.map { it.toCandidate(taste) }
        val planned = PostBuilder.plan(candidates, event.planSeed, rules.current())
        val faces = postDao.faceBoxes(planned.flatMap { it.photoIds }.distinct()).groupBy { it.photoId }
        val rowById = pool.associateBy { it.photoId }
        val now = System.currentTimeMillis()

        database.inTransaction {
            // Fertige Captions gleich gebliebener Posts weiterverwenden.
            val oldPosts = postDao.suggested(event.id, platform)
            val oldTexts = oldPosts.filter { it.hasCaptions }.associateBy { it.signature }
            val oldTikTok = oldPosts.filter { it.hasTikTokTexts }.associateBy { it.signature }
            postDao.deleteSuggested(event.id, platform)
            for (p in planned) {
                val sig = p.photoIds.joinToString(",")
                val old = oldTexts[sig]
                val oldTt = oldTikTok[sig]
                val id = postDao.insertPost(
                    PostEntity(
                        eventId = event.id,
                        platform = platform,
                        slot = p.slot,
                        variant = p.variant,
                        createdAt = now,
                        signature = sig,
                        captionShort = old?.captionShort,
                        captionStory = old?.captionStory,
                        captionFunny = old?.captionFunny,
                        hashtags = old?.hashtags,
                        music = old?.music,
                        captionLanguage = old?.captionLanguage,
                        chosenCaption = old?.chosenCaption ?: 0,
                        tiktokTitle = oldTt?.tiktokTitle,
                        tiktokDescription = oldTt?.tiktokDescription,
                        tiktokHashtags = oldTt?.tiktokHashtags,
                        tiktokLanguage = oldTt?.tiktokLanguage,
                    ),
                )
                postDao.insertPhotos(
                    p.photoIds.mapIndexed { i, photoId ->
                        val row = rowById.getValue(photoId)
                        val crop = SmartCrop.crop(row.width, row.height, PostRules.ASPECT, faceRects(row.width, row.height, faces[photoId].orEmpty()))
                        PostPhotoEntity(id, i, photoId, crop.left, crop.top, crop.right, crop.bottom)
                    },
                )
            }
            eventDao.setPlanSignature(event.id, signature)
        }
        Log.i(TAG, "Ereignis ${event.id}: ${planned.size} Vorschläge")
        return true
    }

    /**
     * Schreibt die Texte eines Posts mit dem Sprachmodell (muss in einer
     * offenen [AiService.Session] laufen, die der Aufrufer hält).
     */
    suspend fun writeCaptions(session: AiService.Session, post: PostEntity) {
        val language = settings.current().captionLanguage
        val infos = photoInfos(post.id)
        val eventName = eventDao.get(post.eventId)?.name.orEmpty()
        val r = rules.current()
        val style = learning.instagramStyle(excludePostId = post.id)
        val prompt = PostPrompt.user(eventName, infos, language, r, style)
        val texts = try {
            PostPrompt.parse(session.generateText(PostPrompt.SYSTEM, prompt, PostPrompt.SCHEMA), r.maxHashtags)
        } catch (e: AiParseException) {
            // Wie bei der Bildbewertung: ohne erzwungenes Schema noch einmal.
            Log.w(TAG, "Post-Texte unlesbar, zweiter Versuch ohne Schema: ${e.message}")
            PostPrompt.parse(session.generateText(PostPrompt.SYSTEM, prompt, PostPrompt.SCHEMA, noSchema = true), r.maxHashtags)
        }
        postDao.setCaptions(
            post.id, texts.short, texts.story, texts.funny, texts.hashtags.joinToString(" "), texts.music, language.code,
        )
        // Meistgewählte Caption-Art vorauswählen (eine eigene Fassung bleibt gewählt).
        val preferred = style.preferredKind
        if (preferred != null && post.chosenCaption == 0) postDao.chooseCaption(post.id, preferred)
    }

    suspend fun postsWithoutCaptions(): List<PostEntity> = postDao.withoutCaptions()

    /** Titel, Beschreibung und Hashtags der TikTok-Version (in offener Session). */
    suspend fun writeTikTokTexts(session: AiService.Session, post: PostEntity) {
        val language = settings.current().captionLanguage
        val infos = photoInfos(post.id)
        if (infos.isEmpty()) {
            postDao.setTikTokError(post.id, "Keine Fotos")
            return
        }
        val eventName = eventDao.get(post.eventId)?.name.orEmpty()
        val r = rules.current()
        val prompt = TikTokPrompt.user(eventName, infos, language, r, learning.tiktokStyle(excludePostId = post.id))
        val texts = try {
            TikTokPrompt.parse(session.generateText(TikTokPrompt.SYSTEM, prompt, TikTokPrompt.SCHEMA), r.maxHashtags)
        } catch (e: AiParseException) {
            Log.w(TAG, "TikTok-Texte unlesbar, zweiter Versuch ohne Schema: ${e.message}")
            TikTokPrompt.parse(session.generateText(TikTokPrompt.SYSTEM, prompt, TikTokPrompt.SCHEMA, noSchema = true), r.maxHashtags)
        }
        postDao.setTikTokTexts(post.id, texts.title, texts.description, texts.hashtags.joinToString(" "), language.code)
    }

    suspend fun postsWithoutTikTokTexts(): List<PostEntity> = postDao.withoutTikTokTexts()

    suspend fun markTikTokFailed(post: PostEntity, error: Throwable) =
        postDao.setTikTokError(post.id, "${error::class.simpleName}: ${error.message}".take(300))

    /** Die Bilder eines Posts, wie das Sprachmodell sie sieht. */
    private suspend fun photoInfos(postId: Long): List<PostPhotoInfo> {
        val photos = postDao.photosOf(postId)
        val ai = analysis.aiFor(photos.map { it.photo.id }).associateBy { it.photoId }
        return photos.map { p ->
            val a = ai[p.photo.id]?.takeIf { it.ok }
            PostPhotoInfo(
                subject = a?.subject.orEmpty(),
                tags = a?.tags?.split(',')?.filter { it.isNotBlank() }.orEmpty(),
                note = a?.caption.orEmpty(),
            )
        }
    }

    /**
     * 9:16-Ausschnitt jedes Bilds (in Post-Reihenfolge) für Vorschau und
     * Export: der eigene TikTok-Ausschnitt oder der automatische.
     */
    suspend fun tiktokFrames(photos: List<PostPhotoWithPhoto>): List<SmartCrop.Rect> {
        val sorted = photos.sortedBy { it.position }
        val faces = postDao.faceBoxes(sorted.map { it.photo.id }.distinct()).groupBy { it.photoId }
        return sorted.map { p ->
            p.tiktokCrop() ?: autoTikTok(p, faces[p.photo.id].orEmpty())
        }
    }

    /** Automatischer 9:16-Ausschnitt eines Post-Bilds (aus seinem Instagram-Ausschnitt). */
    suspend fun autoTikTokCrop(item: PostPhotoWithPhoto): SmartCrop.Rect =
        autoTikTok(item, postDao.faceBoxes(listOf(item.photo.id)))

    private suspend fun autoTikTok(p: PostPhotoWithPhoto, boxes: List<FaceBoxRow>): SmartCrop.Rect {
        val size = postDao.photoSize(p.photo.id) ?: return SmartCrop.Rect(0f, 0f, 1f, 1f)
        return TikTokFrame.layout(
            size.width,
            size.height,
            SmartCrop.Rect(p.cropLeft, p.cropTop, p.cropRight, p.cropBottom),
            faceRects(size.width, size.height, boxes),
        )
    }

    private fun PostPhotoWithPhoto.tiktokCrop(): SmartCrop.Rect? {
        val l = ttLeft ?: return null
        val t = ttTop ?: return null
        val r = ttRight ?: return null
        val b = ttBottom ?: return null
        return SmartCrop.Rect(l, t, r, b)
    }

    suspend fun markCaptionFailed(post: PostEntity, error: Throwable) =
        postDao.setCaptionError(post.id, "${error::class.simpleName}: ${error.message}".take(300))

    // --- Hilfen -----------------------------------------------------------------

    /** Ändert sich etwas davon, werden die Vorschläge neu gebaut. */
    private fun signature(event: EventEntity, pool: List<PlanRow>, taste: TasteModel): String {
        val parts = pool.sortedBy { it.photoId }.joinToString(";") {
            "${it.photoId}:${(it.finalScore * 100).roundToInt()}:${it.hook?.roundToInt() ?: -1}:${if (it.hasMe) 1 else 0}"
        }
        return "v${PostRules.VERSION}|t${taste.version}|${rules.current().hashCode()}|${event.planSeed}|${event.name}|${parts.hashCode()}|${pool.size}"
    }

    private fun PlanRow.toCandidate(taste: TasteModel): PostBuilder.Candidate {
        val vector = EmbeddingCodec.decode(embedding)
        // Persönlicher Geschmack (Etappe 6) verschiebt ähnlich gute Fotos.
        val rank = AiScoring.rankScore(finalScore, hasMe) + taste.boost(vector, excludePhotoId = photoId)
        return PostBuilder.Candidate(
            photoId = photoId,
            score = rank,
            hook = hook?.let { it / 10f } ?: rank,
            aesthetic = aesthetic?.let { it / 10f } ?: rank,
            hasFaces = faceCount > 0,
            embedding = vector,
            color = floatArrayOf(meanR / 255f, meanG / 255f, meanB / 255f, meanSaturation),
        )
    }

    /**
     * Post-Check für einen Post: [rows] sind die analysierten Fotos des
     * Ereignisses (für Hook, Embedding, Farbe und Größe).
     */
    suspend fun check(
        post: PostEntity,
        photos: List<PostPhotoWithPhoto>,
        rows: Map<Long, EventPhotoRow>,
    ): List<PostCheck.Item> {
        val faces = postDao.faceBoxes(photos.map { it.photo.id }).groupBy { it.photoId }
        val checkPhotos = photos.sortedBy { it.position }.mapNotNull { p ->
            val row = rows[p.photo.id] ?: return@mapNotNull null
            PostCheck.Photo(
                hook = row.hook,
                embedding = EmbeddingCodec.decode(row.embedding),
                color = floatArrayOf(row.meanR / 255f, row.meanG / 255f, row.meanB / 255f, row.meanSaturation),
                crop = SmartCrop.Rect(p.cropLeft, p.cropTop, p.cropRight, p.cropBottom),
                faces = faceRects(row.width, row.height, faces[p.photo.id].orEmpty()),
                widthPx = row.width,
            )
        }
        val caption = post.chosenCaptionText?.takeIf { post.hasCaptions || post.captionCustom != null }
        val tags = post.hashtags?.split(' ')?.filter { it.isNotBlank() }?.takeIf { post.hasCaptions }
        return PostCheck.check(checkPhotos, caption, tags, rules.current())
    }

    /** Automatischer 4:5-Zuschnitt eines Fotos (wie bei den Vorschlägen). */
    suspend fun autoCrop(photoId: Long): SmartCrop.Rect {
        val size = postDao.photoSize(photoId) ?: return SmartCrop.Rect(0f, 0f, 1f, 1f)
        return SmartCrop.crop(size.width, size.height, PostRules.ASPECT, faces(photoId, size.width, size.height))
    }

    /** Gesichter eines Fotos normiert 0..1 (für Zuschnitt und Post-Check). */
    suspend fun faces(photoId: Long, width: Int, height: Int): List<SmartCrop.Rect> =
        faceRects(width, height, postDao.faceBoxes(listOf(photoId)))

    /** Gesichter vom Analysebild (lange Seite ≈1024 px) auf 0..1 umrechnen. */
    fun faceRects(width: Int, height: Int, boxes: List<FaceBoxRow>): List<SmartCrop.Rect> {
        if (width <= 0 || height <= 0) return emptyList()
        val scale = minOf(1f, PhotoAnalyzer.ANALYSIS_SIDE.toFloat() / max(width, height))
        val w = (width * scale).roundToInt().coerceAtLeast(1).toFloat()
        val h = (height * scale).roundToInt().coerceAtLeast(1).toFloat()
        return boxes.map { b ->
            SmartCrop.Rect(
                (b.left / w).coerceIn(0f, 1f),
                (b.top / h).coerceIn(0f, 1f),
                (b.right / w).coerceIn(0f, 1f),
                (b.bottom / h).coerceIn(0f, 1f),
            )
        }
    }

    private companion object {
        const val TAG = "PostPlanner"
    }
}
