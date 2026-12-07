package app.postbuddy.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Prüft alle Schema-Versionen 1 → 10 mit den echten (automatischen) Migrationen über die
 * neue Treiber-API von Room. Schützt die Daten auf dem Handy beim Wechsel zu Room KMP.
 */
class MigrationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val schemas = File("schemas").toPath()

    private fun helper(db: File) = MigrationTestHelper(
        schemaDirectoryPath = schemas,
        databasePath = db.toPath(),
        driver = BundledSQLiteDriver(),
        databaseClass = PostBuddyDatabase::class,
    )

    @Test
    fun migratesFromEveryVersionToLatest() {
        for (from in 1 until LATEST) {
            val file = File(tmp.root, "v$from.db")
            val helper = helper(file)
            helper.createDatabase(from).close()
            helper.runMigrationsAndValidate(LATEST).close()
        }
    }

    @Test
    fun migration3To4CopiesTechnicalScoreIntoFinalScore() {
        val file = File(tmp.root, "v3.db")
        val helper = helper(file)
        helper.createDatabase(3).apply {
            execSQL(
                "INSERT INTO photos (id, document_uri, display_name, mime_type, kind, size_bytes, last_modified, " +
                    "discovered_at, analysis_state, missing) VALUES (1, 'content://x/1', 'a.jpg', 'image/jpeg', 'JPEG', 1, 1, 1, 'DONE', 0)",
            )
            execSQL(
                "INSERT INTO photo_analysis (photo_id, analyzed_at, analyzer_version, scoring_version, captured_at, width, " +
                    "height, sharpness_raw, sharpness_global_raw, highlights_clipped, shadows_crushed, mean_luma, noise_sigma, " +
                    "mean_r, mean_g, mean_b, mean_saturation, face_count, closed_eyes_count, largest_face_area, from_raw_preview, " +
                    "sharpness_score, exposure_score, noise_score, technical_score, flags, embedding, group_id, is_group_best, " +
                    "group_size) VALUES (1, 1, 1, 1, 1, 100, 100, 1, 1, 0, 0, 0.5, 1, 0.5, 0.5, 0.5, 0.3, 0, 0, 0, 0, " +
                    "6, 6, 6, 6.5, 0, x'00', 0, 1, 1)",
            )
            close()
        }
        helper.runMigrationsAndValidate(LATEST).use { conn ->
            conn.prepare("SELECT final_score FROM photo_analysis WHERE photo_id = 1").use { st ->
                st.step()
                assertEquals(6.5, st.getDouble(0), 1e-6)
            }
        }
    }

    private companion object {
        const val LATEST = 10
    }
}
