package app.postbuddy.desktop

import app.postbuddy.ai.ModelSpec
import app.postbuddy.work.AnalysisRunState
import androidx.room.useReaderConnection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

/**
 * Ganzer Ablauf der Mac-App ohne Oberfläche: Ordner hinzufügen, scannen, analysieren,
 * mit Gemma bewerten, Posts bauen. Läuft nur mit PB_E2E_PHOTOS (Ordner mit Fotos) und
 * optional PB_E2E_MODEL (Gemma-Datei); schreibt einen Bericht nach PB_E2E_REPORT.
 */
class EndToEndTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun scanAnalyzeScoreAndPlan() = runBlocking {
        val photos = System.getenv("PB_E2E_PHOTOS")?.let(::File)
        assumeTrue("PB_E2E_PHOTOS nicht gesetzt", photos?.isDirectory == true)
        val services = DesktopServices(dataDir = tmp.newFolder("data"), appVersion = "e2e")
        System.getenv("PB_E2E_MODEL")?.let(::File)?.takeIf { it.isFile }?.let { model ->
            services.modelStore.ensureDir()
            Files.createSymbolicLink(services.modelStore.modelFile.toPath(), model.toPath())
            services.modelStore.refresh()
        }
        // Ohne GPU (Linux-Testrechner): gleich CPU, statt erst einen GPU-Start scheitern zu lassen.
        if (System.getenv("PB_E2E_CPU") == "1") services.settingsRepository.setAiAvoidGpu(true)
        val report = StringBuilder()
        fun log(line: String) {
            println(line)
            report.appendLine(line)
        }
        val start = System.currentTimeMillis()

        val eventId = services.eventCoordinator.onEventFolderPicked(photos!!.absolutePath)
        log("Ereignis $eventId angelegt: ${photos.name}")
        withTimeout(60 * 60_000L) {
            // Scan startet die Analyse; warten, bis beides durch ist.
            while (count(services, "SELECT COUNT(*) FROM photos") == 0L && System.currentTimeMillis() - start < 60_000) delay(200)
            delay(1_000)
            services.jobs.analysisState.first { it is AnalysisRunState.Idle || it is AnalysisRunState.Failed }
            while (services.jobs.analysisState.value !is AnalysisRunState.Idle && services.jobs.analysisState.value !is AnalysisRunState.Failed) delay(500)
        }
        val state = services.jobs.analysisState.value
        log("Analyse-Status: $state nach ${(System.currentTimeMillis() - start) / 1000} s")

        val photoRows = rows(
            services,
            "SELECT p.display_name, p.analysis_state, a.technical_score, a.face_count, a.closed_eyes_count, " +
                "ai.ok, ai.backend, ai.duration_ms, ai.subject, ai.caption, ai.error " +
                "FROM photos p LEFT JOIN photo_analysis a ON a.photo_id = p.id LEFT JOIN photo_ai ai ON ai.photo_id = p.id",
        )
        log("Fotos: ${photoRows.size}")
        photoRows.forEach { r ->
            log("- ${r[0]}: Zustand ${r[1]}, Technik ${r[2]}, Gesichter ${r[3]}, Augen zu ${r[4]}, KI ok=${r[5]} ${r[6]} ${r[7]} ms: ${r[8]} | ${r[9]} ${r[10] ?: ""}")
        }
        val postRows = rows(services, "SELECT id, caption_short, tiktok_title FROM posts")
        log("Posts: ${postRows.size}")
        postRows.forEach { log("- Post ${it[0]}: ${it[1] ?: "(ohne Caption)"} | TikTok: ${it[2] ?: "-"}") }
        System.getenv("PB_E2E_REPORT")?.let { File(it).apply { parentFile?.mkdirs() }.writeText(report.toString()) }
        check(state is AnalysisRunState.Idle) { "Analyse fehlgeschlagen: $state" }
        check(photoRows.isNotEmpty()) { "keine Fotos gefunden" }
        check(photoRows.none { it[1] == "PENDING" }) { "nicht alle Fotos analysiert" }
        if (services.modelStore.isInstalled()) check(postRows.isNotEmpty()) { "keine Posts gebaut" }
        println("Modell: ${ModelSpec.DISPLAY_NAME}, installiert: ${services.modelStore.isInstalled()}")
    }

    private suspend fun rows(services: DesktopServices, sql: String): List<List<String?>> =
        services.database.useReaderConnection { conn ->
            conn.usePrepared(sql) { st ->
                buildList {
                    while (st.step()) add((0 until st.getColumnCount()).map { if (st.isNull(it)) null else st.getText(it) })
                }
            }
        }

    private suspend fun count(services: DesktopServices, sql: String): Long = rows(services, sql).first().first()!!.toLong()
}
