package app.postbuddy.desktop

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import app.postbuddy.analysis.FaceIdentity
import app.postbuddy.platform.Log
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.PrintStream
import java.nio.FloatBuffer

/**
 * ONNX Runtime in einem eigenen Prozess. Im selben Prozess wie Gemma (LiteRT-LM) bricht
 * ORT auf macOS die App ab, sobald LiteRT-LM seine Rechenwerke abbaut
 * ("DefaultLogger ... none has been registered", gesehen im Mac-Lauf 4).
 *
 * Der Hilfsprozess ist die App selbst mit [SERVER_ARG] (beim Entwickeln: dieselbe Java-Laufzeit
 * mit [OrtServerMain]); er rechnet nur Embeddings. Protokoll binär über stdin/stdout.
 */
object OrtProcess {
    const val SERVER_ARG = "--ort-server"
    const val IMAGE_SIDE = 224
    private const val FACE_SIDE = FaceIdentity.ALIGNED_SIDE
    private const val REQ_IMAGE = 1
    private const val REQ_FACES = 2
    private const val TAG = "OrtProcess"

    private var process: Process? = null
    private var out: DataOutputStream? = null
    private var input: DataInputStream? = null

    /** 224×224 ARGB-Pixel → 1280 Werte (nicht normiert). */
    @Synchronized
    fun imageEmbedding(argb: IntArray): FloatArray = call { o, i ->
        o.writeInt(REQ_IMAGE)
        writeInts(o, argb)
        o.flush()
        readFloats(i)
    }

    /** Je Gesicht 112×112 ausgerichtete ARGB-Pixel → je Gesicht 128 Werte (nicht normiert). */
    @Synchronized
    fun faceEmbeddings(faces: List<IntArray>): List<FloatArray> = call { o, i ->
        o.writeInt(REQ_FACES)
        o.writeInt(faces.size)
        faces.forEach { writeInts(o, it) }
        o.flush()
        List(faces.size) { readFloats(i) }
    }

    private fun <T> call(block: (DataOutputStream, DataInputStream) -> T): T {
        var last: Exception? = null
        repeat(2) { attempt ->
            try {
                if (process?.isAlive != true) start()
                return block(out!!, input!!)
            } catch (e: Exception) {
                Log.w(TAG, "Embedding-Prozess fehlgeschlagen (Versuch ${attempt + 1})", e)
                stop()
                last = e
            }
        }
        throw last!!
    }

    private fun start() {
        val p = ProcessBuilder(command()).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        process = p
        out = DataOutputStream(BufferedOutputStream(p.outputStream, 1 shl 16))
        input = DataInputStream(BufferedInputStream(p.inputStream, 1 shl 16))
        Runtime.getRuntime().addShutdownHook(Thread { runCatching { p.destroy() } })
    }

    private fun stop() {
        runCatching { process?.destroy() }
        process = null
        out = null
        input = null
    }

    private fun command(): List<String> {
        val launcher = ProcessHandle.current().info().command().orElse("java")
        val isJava = File(launcher).name.let { it == "java" || it == "java.exe" }
        if (!isJava) return listOf(launcher, SERVER_ARG)
        return listOf(
            launcher, "-Xmx512m", "-cp", System.getProperty("java.class.path"),
            "app.postbuddy.desktop.OrtServerMain", SERVER_ARG,
        )
    }

    // --- Hilfsprozess ----------------------------------------------------------------

    fun serve(stdin: InputStream = System.`in`, stdout: OutputStream = System.out) {
        // Alles, was sonst auf stdout landen würde, gehört nicht ins Protokoll.
        System.setOut(PrintStream(System.err, true))
        val i = DataInputStream(BufferedInputStream(stdin, 1 shl 16))
        val o = DataOutputStream(BufferedOutputStream(stdout, 1 shl 16))
        val env = OrtEnvironment.getEnvironment()
        val image by lazy { session(env, "/models/mobilenet_v3_large_embedder.onnx") }
        val face by lazy { session(env, "/models/mobile_facenet.onnx") }
        while (true) {
            val type = try {
                i.readInt()
            } catch (_: EOFException) {
                return
            }
            when (type) {
                REQ_IMAGE -> {
                    val px = readInts(i)
                    val data = FloatArray(px.size * 3)
                    for (k in px.indices) {
                        val p = px[k]
                        data[3 * k] = ((p shr 16) and 0xFF) / 255f
                        data[3 * k + 1] = ((p shr 8) and 0xFF) / 255f
                        data[3 * k + 2] = (p and 0xFF) / 255f
                    }
                    val shape = longArrayOf(1, IMAGE_SIDE.toLong(), IMAGE_SIDE.toLong(), 3)
                    writeFloats(o, run(env, image, listOf(data), shape)[0])
                }
                REQ_FACES -> {
                    val n = i.readInt()
                    val planes = List(n) { planes(readInts(i)) }
                    val shape = longArrayOf(1, 3, FACE_SIDE.toLong(), FACE_SIDE.toLong())
                    // Das Modell nimmt zwei Gesichter je Lauf (img1, img2).
                    for (start in 0 until n step 2) {
                        val a = planes[start]
                        val b = planes.getOrElse(start + 1) { a }
                        val res = run(env, face, listOf(a, b), shape)
                        writeFloats(o, res[0])
                        if (start + 1 < n) writeFloats(o, res[1])
                    }
                }
                else -> error("Unbekannte Anfrage $type")
            }
            o.flush()
        }
    }

    private fun session(env: OrtEnvironment, resource: String): OrtSession {
        val bytes = OrtProcess::class.java.getResourceAsStream(resource)?.use { it.readBytes() } ?: error("Modell fehlt: $resource")
        val options = OrtSession.SessionOptions()
        runCatching { options.addCoreML() } // nur auf dem Mac verfügbar; sonst CPU
        return env.createSession(bytes, options)
    }

    private fun run(env: OrtEnvironment, session: OrtSession, inputs: List<FloatArray>, shape: LongArray): List<FloatArray> {
        val tensors = session.inputNames.toList().zip(inputs)
            .associate { (name, data) -> name to OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape) }
        try {
            session.run(tensors).use { res ->
                @Suppress("UNCHECKED_CAST")
                return (res[0].value as Array<FloatArray>).toList()
            }
        } finally {
            tensors.values.forEach { it.close() }
        }
    }

    private fun planes(px: IntArray): FloatArray {
        val plane = px.size
        val result = FloatArray(3 * plane)
        for (k in 0 until plane) {
            val p = px[k]
            result[k] = ((p shr 16) and 0xFF) / 255f
            result[plane + k] = ((p shr 8) and 0xFF) / 255f
            result[2 * plane + k] = (p and 0xFF) / 255f
        }
        return result
    }

    private fun writeInts(o: DataOutputStream, v: IntArray) {
        o.writeInt(v.size)
        v.forEach(o::writeInt)
    }

    private fun readInts(i: DataInputStream): IntArray = IntArray(i.readInt()) { i.readInt() }

    private fun writeFloats(o: DataOutputStream, v: FloatArray) {
        o.writeInt(v.size)
        v.forEach(o::writeFloat)
    }

    private fun readFloats(i: DataInputStream): FloatArray = FloatArray(i.readInt()) { i.readFloat() }
}

/** Startklasse des Hilfsprozesses beim Entwickeln und in Tests. */
object OrtServerMain {
    @JvmStatic
    fun main(args: Array<String>) = OrtProcess.serve()
}
