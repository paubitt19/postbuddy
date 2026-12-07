package spike

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import app.postbuddy.ai.AiBackend
import app.postbuddy.ai.CaptionLanguage
import app.postbuddy.ai.VisionModel
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.sqrt
import kotlin.system.exitProcess

/**
 * Etappe 0 der Mac-Version: prüft, ob die KI-Teile von PostBuddy auf dem Desktop laufen.
 *
 *   gemma <modell.litertlm> <foto.jpg> <CPU|GPU> <cacheDir>
 *   onnx  <models-Ordner>
 *
 * Jeder Aufruf gibt genau eine JSON-Zeile aus (für den Bericht).
 */
fun main(args: Array<String>) {
    val result: Map<String, Any?> = try {
        when (args.firstOrNull()) {
            "gemma" -> gemma(File(args[1]), File(args[2]), AiBackend.valueOf(args[3]), File(args[4]))
            "onnx" -> onnx(File(args[1]))
            else -> {
                System.err.println("usage: gemma <model> <jpg> <CPU|GPU> <cacheDir> | onnx <modelsDir>")
                exitProcess(2)
            }
        }
    } catch (t: Throwable) {
        mapOf("ok" to false, "error" to "${t::class.java.simpleName}: ${t.message}")
    }
    println(GsonBuilder().disableHtmlEscaping().create().toJson(result))
}

private fun gemma(model: File, photo: File, backend: AiBackend, cacheDir: File): Map<String, Any?> {
    cacheDir.mkdirs()
    val jpeg = photo.readBytes()
    val t0 = System.currentTimeMillis()
    VisionModel.open(model, cacheDir, backend).use { vm ->
        val loadMs = System.currentTimeMillis() - t0
        // Zweimal dasselbe Foto: der erste Lauf enthält Aufwärmkosten.
        val first = vm.evaluate(jpeg, CaptionLanguage.DE)
        val second = vm.evaluate(jpeg, CaptionLanguage.EN)
        val (text, textMs) = vm.generateText(
            system = "You write short Instagram captions. Answer only with JSON.",
            prompt = "Write one caption for a post about: ${second.output.subject}",
            schema = """{"type":"object","properties":{"caption":{"type":"string"}},"required":["caption"]}""",
        )
        return mapOf(
            "ok" to true,
            "backend" to backend.name,
            "load_ms" to loadMs,
            "first_eval_ms" to first.durationMs,
            "second_eval_ms" to second.durationMs,
            "text_ms" to textMs,
            "scores" to with(second.output) {
                mapOf("aesthetic" to aesthetic, "composition" to composition, "light" to light, "moment" to moment, "hook" to hook)
            },
            "subject_de" to first.output.subject,
            "caption_en" to second.output.caption,
            "hashtags" to second.output.hashtags,
            "text_reply" to text.take(200),
        )
    }
}

private fun onnx(dir: File): Map<String, Any?> {
    val env = OrtEnvironment.getEnvironment()
    val out = linkedMapOf<String, Any?>("ok" to true, "ort_version" to env.version)
    for (name in listOf("mobile_facenet", "mobilenet_v3_large_embedder")) {
        val meta = JsonParser.parseString(File(dir, "$name.fixture.meta.json").readText()).asJsonObject
        val expected = readFloats(File(dir, meta["expected"].asString))
        val inputs = meta["inputs"].asJsonArray.map { it.asJsonObject }
        val perProvider = linkedMapOf<String, Any?>()
        for (provider in listOf("CPU", "CoreML")) {
            perProvider[provider] = try {
                val opts = OrtSession.SessionOptions()
                if (provider == "CoreML") opts.addCoreML()
                env.createSession(File(dir, "$name.onnx").path, opts).use { session ->
                    fun runOnce(): FloatArray {
                        val tensors = inputs.associate { inp ->
                            val shape = inp["shape"].asJsonArray.map { it.asLong }.toLongArray()
                            val data = readFloats(File(dir, inp["file"].asString))
                            inp["name"].asString to OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape)
                        }
                        try {
                            session.run(tensors).use { res ->
                                @Suppress("UNCHECKED_CAST")
                                val v = res[0].value as Array<FloatArray>
                                return v.flatMap { it.asIterable() }.toFloatArray()
                            }
                        } finally {
                            tensors.values.forEach { it.close() }
                        }
                    }
                    val first = runOnce() // Aufwärmen (Core ML kompiliert hier das Modell)
                    val runs = 20
                    val start = System.nanoTime()
                    repeat(runs) { runOnce() }
                    val avgMs = (System.nanoTime() - start) / 1e6 / runs
                    mapOf(
                        "cosine_vs_tflite" to cosine(first, expected),
                        "avg_ms" to "%.2f".format(avgMs),
                    )
                }
            } catch (t: Throwable) {
                mapOf("error" to "${t::class.java.simpleName}: ${t.message}")
            }
        }
        out[name] = perProvider
    }
    return out
}

private fun readFloats(f: File): FloatArray {
    val buf = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
    return FloatArray(buf.remaining()).also { buf.get(it) }
}

private fun cosine(a: FloatArray, b: FloatArray): Double {
    require(a.size == b.size) { "size ${a.size} != ${b.size}" }
    var dot = 0.0; var na = 0.0; var nb = 0.0
    for (i in a.indices) { dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
    return dot / (sqrt(na) * sqrt(nb))
}
