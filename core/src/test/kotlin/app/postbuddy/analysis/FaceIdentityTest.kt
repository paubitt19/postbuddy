package app.postbuddy.analysis

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class FaceIdentityTest {

    private fun transform(p: FloatArray, a: Float, b: Float, tx: Float, ty: Float) =
        FloatArray(p.size) { i ->
            val x = p[i - i % 2]; val y = p[i - i % 2 + 1]
            if (i % 2 == 0) a * x - b * y + tx else b * x + a * y + ty
        }

    @Test
    fun `similarity recovers rotation, scale and shift`() {
        val src = floatArrayOf(300f, 400f, 380f, 410f, 310f, 500f, 370f, 505f)
        val s = 0.7f; val angle = 0.3f
        val a = s * cos(angle); val b = s * sin(angle)
        val dst = transform(src, a, b, -12f, 40f)
        val t = FaceIdentity.similarity(src, dst)
        assertArrayEquals(floatArrayOf(a, b, -12f, 40f), t, 1e-3f)
    }

    @Test
    fun `aligned landmarks land on the reference points`() {
        // Ein schräg und klein aufgenommenes Gesicht: nach dem Ausrichten
        // müssen Augen und Mund auf der Referenz liegen.
        val face = transform(FaceIdentity.REFERENCE, 2.1f, -0.4f, 500f, 220f)
        val t = FaceIdentity.similarity(face, FaceIdentity.REFERENCE)
        assertArrayEquals(FaceIdentity.REFERENCE, transform(face, t[0], t[1], t[2], t[3]), 1e-2f)
    }

    @Test
    fun `reference keeps the head inside the 112 px crop`() {
        val r = FaceIdentity.REFERENCE
        assertEquals(44.2f, r[0], 0.05f) // linkes Auge x: (38,29 + 28) · 112/168
        assertTrue(r.all { it in 30f..85f })
    }

    @Test
    fun `landmarks named from the subject's view are swapped`() {
        // ML Kit: "linkes Auge" der Person liegt im Bild rechts.
        val mlKitOrder = floatArrayOf(70f, 50f, 40f, 50f, 68f, 90f, 42f, 90f)
        val ordered = FaceIdentity.orderLandmarks(mlKitOrder)
        assertArrayEquals(floatArrayOf(40f, 50f, 70f, 50f, 42f, 90f, 68f, 90f), ordered, 0f)
        // Schon richtig sortiert → unverändert.
        assertArrayEquals(ordered, FaceIdentity.orderLandmarks(ordered), 0f)
        // Augen und Mundwinkel unterschiedlich benannt → trotzdem nie gespiegelt.
        val mixed = floatArrayOf(70f, 50f, 40f, 50f, 42f, 90f, 68f, 90f)
        assertArrayEquals(ordered, FaceIdentity.orderLandmarks(mixed), 0f)
    }

    @Test
    fun `upside-down face keeps its orientation`() {
        // Um 180° gedreht ist die Reihenfolge weiterhin korrekt (Drehung, keine Spiegelung).
        val rotated = transform(FaceIdentity.REFERENCE, -1f, 0f, 200f, 200f)
        assertArrayEquals(rotated, FaceIdentity.orderLandmarks(rotated), 0f)
    }

    private fun randomUnit(rnd: Random) = FaceIdentity.normalize(FloatArray(128) { rnd.nextFloat() * 2 - 1 })

    /** Ein Gesicht derselben Person: Personenvektor plus starkes Rauschen (Kosinus ≈ 0,3–0,5). */
    private fun sample(person: FloatArray, rnd: Random, noise: Float = 1.2f): FloatArray {
        val n = randomUnit(rnd)
        return FaceIdentity.normalize(FloatArray(person.size) { person[it] + noise * n[it] })
    }

    @Test
    fun `clusters separate people and centroid recognizes me`() {
        val rnd = Random(7)
        val me = randomUnit(rnd)
        val friend = randomUnit(rnd)
        var id = 0L
        val faces = (List(30) { sample(me, rnd) to 0 } + List(12) { sample(friend, rnd) to 1 } +
            List(10) { randomUnit(rnd) to 2 })
            .map { (e, who) -> FaceIdentity.Face(id++, id, 100 - who, e) to who }
        val clusters = FaceIdentity.cluster(faces.map { it.first })
        val whoById = faces.associate { it.first.id to it.second }

        // Größte Gruppe = ich, und nur ich.
        val top = clusters.first()
        assertTrue(top.faceIds.size >= 20)
        assertTrue(top.faceIds.all { whoById[it] == 0 })
        // Keine Gruppe mischt Personen.
        for (c in clusters) assertEquals(1, c.faceIds.map { whoById[it] }.distinct().size)

        val centroid = FaceIdentity.centroid(
            faces.filter { it.first.id in top.faceIds }.map { it.first.embedding },
        )!!
        val newMe = List(20) { sample(me, rnd) }
        val strangers = List(50) { randomUnit(rnd) } + List(20) { sample(friend, rnd) }
        assertTrue(newMe.count { FaceIdentity.containsMe(listOf(it), centroid) } >= 18)
        assertEquals(0, strangers.count { FaceIdentity.containsMe(listOf(it), centroid) })
    }

    @Test
    fun `no identity means nobody is me`() {
        assertFalse(FaceIdentity.containsMe(listOf(FloatArray(128) { 1f }), null))
        assertFalse(FaceIdentity.containsMe(emptyList(), FloatArray(128) { 1f }))
    }
}
