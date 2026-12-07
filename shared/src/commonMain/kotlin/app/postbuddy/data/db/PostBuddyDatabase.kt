package app.postbuddy.data.db

import androidx.room.AutoMigration
import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import androidx.room.immediateTransaction
import androidx.room.migration.AutoMigrationSpec
import androidx.room.useWriterConnection
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Zentrale lokale Datenbank.
 *
 * Jede Schemaänderung bekommt eine echte Migration (hier: automatische
 * Room-Migrationen anhand der exportierten Schemas in shared/schemas), damit
 * Analyse- und Lerndaten bei App-Updates nie verloren gehen.
 *
 * Versionen:
 *  1 – Etappe 1: Fotos
 *  2 – Etappe 2: technische Analyse, Embeddings, Serien
 *  3 – Kalibrierung: Kantenschärfe, Gesichtsbelichtung, Augen-Diagnose
 *  4 – Etappe 3: KI-Urteil (photo_ai), Gesamtwert (final_score)
 *  5 – "Das bin ich": Gesichter (photo_face), has_me
 *  6 – Etappe 4: Ereignisse (events, photos.event_id), Post-Vorschläge (posts, post_photos)
 */
@Database(
    entities = [
        PhotoEntity::class, PhotoAnalysisEntity::class, app.postbuddy.learning.PhotoFeedbackEntity::class, PhotoAiEntity::class, PhotoFaceEntity::class,
        EventEntity::class, PostEntity::class, PostPhotoEntity::class,
    ],
    version = 10,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2),
        AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4, spec = PostBuddyDatabase.Migration3To4::class),
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
    ],
)
@ConstructedBy(PostBuddyDatabaseConstructor::class)
abstract class PostBuddyDatabase : RoomDatabase() {
    abstract fun photoDao(): PhotoDao
    abstract fun analysisDao(): AnalysisDao
    abstract fun eventDao(): EventDao
    abstract fun postDao(): PostDao
    abstract fun feedbackDao(): app.postbuddy.learning.FeedbackDao

    /** Bisherige Fotos: Gesamtwert = technischer Score, bis die KI sie bewertet hat. */
    class Migration3To4 : AutoMigrationSpec {
        override fun onPostMigrate(connection: SQLiteConnection) {
            connection.execSQL("UPDATE photo_analysis SET final_score = technical_score WHERE final_score < 0")
        }
    }

    /** Plattform-Bausteine (Android: Context, Mac: Dateipfad) liegen in androidMain/desktopMain. */
    companion object {
        const val FILE_NAME = "postbuddy.db"
    }
}

/** Von Room erzeugt (KSP), je Plattform. */
@Suppress("KotlinNoActualForExpect")
expect object PostBuddyDatabaseConstructor : RoomDatabaseConstructor<PostBuddyDatabase> {
    override fun initialize(): PostBuddyDatabase
}

/**
 * Ersatz für Androids `withTransaction`: alles im Block läuft in einer Schreib-Transaktion,
 * auch die DAO-Aufrufe darin.
 */
suspend fun <R> PostBuddyDatabase.inTransaction(block: suspend () -> R): R =
    useWriterConnection { transactor -> transactor.immediateTransaction { block() } }
