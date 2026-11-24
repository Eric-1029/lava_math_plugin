// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.CurveResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.*

/**
 * P7-B3: parametric, polar and implicit curves against their true geometry, on an 800×800px view of
 * [-4, 4]² (0.01 units per pixel). Uncovered: the farthest point of the true curve (inside the view)
 * from what is drawn; overdraw: the farthest drawn segment point from the true curve (a false line).
 */
class MathCurveGoldenTest {
    private val upp = .01
    private class Case(val input: String, val kind: Int, val truth: () -> List<DoubleArray>, val t0: Double = 0.0, val t1: Double = 2 * PI,
        val uncovered: Double = 1.0, val overdraw: Double = 1.0)

    private fun param(t0: Double, t1: Double, n: Int = 400_000, f: (Double) -> DoubleArray?) =
        (0..n).mapNotNull { f(t0 + (t1 - t0) * it / n) }
    private val cases = listOf(
        Case("(\\cos(t), \\sin(t))", CurveResult.PARAMETRIC, { param(0.0, 2 * PI) { doubleArrayOf(cos(it), sin(it)) } }),
        Case("(3\\sin(3t), 3\\sin(4t))", CurveResult.PARAMETRIC, { param(0.0, 2 * PI) { doubleArrayOf(3 * sin(3 * it), 3 * sin(4 * it)) } }),
        Case("r = 1 + \\cos(\\theta)", CurveResult.POLAR, { param(0.0, 2 * PI) { val r = 1 + cos(it); doubleArrayOf(r * cos(it), r * sin(it)) } }),
        Case("r=3\\cos(4\\theta)", CurveResult.POLAR, { param(0.0, 2 * PI) { val r = 3 * cos(4 * it); doubleArrayOf(r * cos(it), r * sin(it)) } }),
        Case("r(\\theta)=\\frac{\\theta}{4}", CurveResult.POLAR, { param(0.0, 6 * PI) { val r = it / 4; doubleArrayOf(r * cos(it), r * sin(it)) } }, 0.0, 6 * PI),
        Case("x^2+y^2=4", CurveResult.IMPLICIT, { param(0.0, 2 * PI) { doubleArrayOf(2 * cos(it), 2 * sin(it)) } }),
        Case("x^2-y^2=1", CurveResult.IMPLICIT, { listOf(1.0, -1.0).flatMap { s -> param(-3.0, 3.0) { doubleArrayOf(s * cosh(it), sinh(it)) } } }),
        Case("x^3+y^3=3xy", CurveResult.IMPLICIT, {
            // Folium: x = 3t/(1+t³), y = 3t²/(1+t³), t ≠ −1; t = tan u reaches the node from both arms (t → 0, t → ±∞).
            param(-PI / 2 + 1e-9, PI / 2 - 1e-9, 2_000_000) { u -> val t = tan(u); val d = 1 + t * t * t
                if (abs(d) < 1e-9) null else doubleArrayOf(3 * t / d, 3 * t * t / d) }
        }),
        // A pole: the sign of y − 1/x changes across x = 0 without a curve there.
        Case("y=\\frac{1}{x}", CurveResult.IMPLICIT, { listOf(1.0, -1.0).flatMap { s -> param(.01, 100.0, 1_000_000) { val x = s * it; doubleArrayOf(x, 1 / x) } } }),
        // A jump: tan t leaves the view at ±∞ and comes back from the other side.
        Case("(\\tan(t), t)", CurveResult.PARAMETRIC, { param(-3.0, 3.0) { val x = tan(it); if (abs(x) > 1e6) null else doubleArrayOf(x, it) } }, -3.0, 3.0),
    )

    private data class Metrics(val uncoveredPx: Double, val overdrawPx: Double, val points: Int, val millis: Double)

    private fun measure(c: Case): Metrics {
        val started = System.nanoTime()
        val r = MathCurveEvaluator.evaluate(c.input, 3, c.t0, c.t1, -4.0, 4.0, -4.0, 4.0, upp, upp, 8192, 2000) { false }
        val ms = (System.nanoTime() - started) / 1e6
        val bytes = ByteArrayOutputStream().also(r::write).toByteArray()
        val read = CurveResult.read(ByteArrayInputStream(bytes)).also { it.requireMatches(c.input, 3, c.t0, c.t1, -4.0, 4.0, -4.0, 4.0) }
        assertEquals(c.input, CurveResult.READY, read.status)
        assertEquals(c.input, c.kind, read.kind)
        fun inView(x: Double, y: Double, marginPx: Double) = abs(x) <= 4 - marginPx * upp && abs(y) <= 4 - marginPx * upp
        // Drawn segments, densely (every ¼ px), clipped to the view.
        val drawn = ArrayList<DoubleArray>()
        for (i in 1 until read.points.size) {
            val b = read.points[i]; if (!b.connected) continue
            val a = read.points[i - 1]
            val n = max(1, (hypot(b.x - a.x, b.y - a.y) / upp * 4).toInt().coerceAtMost(200_000))
            for (k in 0..n) { val x = a.x + (b.x - a.x) * k / n; val y = a.y + (b.y - a.y) * k / n; if (inView(x, y, 0.0)) drawn += doubleArrayOf(x, y) }
        }
        val truth = c.truth().filter { inView(it[0], it[1], 0.0) }
        fun index(points: List<DoubleArray>): HashMap<Long, MutableList<DoubleArray>> {
            val map = HashMap<Long, MutableList<DoubleArray>>()
            for (p in points) map.getOrPut(key(floor(p[0] / upp / 4).toLong(), floor(p[1] / upp / 4).toLong())) { ArrayList() } += p
            return map
        }
        fun nearestPx(map: HashMap<Long, MutableList<DoubleArray>>, p: DoubleArray): Double {
            val cx = floor(p[0] / upp / 4).toLong(); val cy = floor(p[1] / upp / 4).toLong()
            var best = Double.MAX_VALUE
            for (i in -2..2) for (j in -2..2) map[key(cx + i, cy + j)]?.forEach { q -> best = min(best, hypot(q[0] - p[0], q[1] - p[1]) / upp) }
            return min(best, 8.0)
        }
        val drawnIndex = index(drawn); val truthIndex = index(truth)
        // Ignore the 3px next to the view edge (curves leaving the view).
        val uncovered = truth.filter { inView(it[0], it[1], 3.0) }.maxOfOrNull { nearestPx(drawnIndex, it) } ?: 0.0
        val overdraw = drawn.maxOfOrNull { nearestPx(truthIndex, it) } ?: 0.0
        return Metrics(uncovered, overdraw, read.points.size, ms)
    }
    private fun key(x: Long, y: Long) = (x shl 32) xor (y and 0xffffffffL)

    @Test fun curvesMatchTheirTrueGeometryWithoutFalseLines() {
        val failures = mutableListOf<String>()
        for (c in cases) {
            val m = measure(c)
            println("${c.input}\tuncovered=${"%.2f".format(m.uncoveredPx)}px\toverdraw=${"%.2f".format(m.overdrawPx)}px\tpoints=${m.points}\t${"%.0f".format(m.millis)}ms")
            if (m.uncoveredPx > c.uncovered || m.overdrawPx > c.overdraw) failures += "${c.input}: $m"
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun recognitionAndRefusals() {
        CoreRuntime.initialize()
        val engine = org.matheclipse.core.eval.EvalEngine(true)
        org.matheclipse.core.eval.EvalEngine.set(engine)
        try {
            assertEquals(CurveResult.PARAMETRIC, MathCurveEvaluator.parse("\\left(t^2, \\frac{t}{2}\\right)", engine)!!.kind)
            assertEquals(CurveResult.POLAR, MathCurveEvaluator.parse("r=2\\sin(3θ)", engine)!!.kind)
            assertEquals(CurveResult.IMPLICIT, MathCurveEvaluator.parse("xy=1", engine)!!.kind)
            assertEquals(CurveResult.IMPLICIT, MathCurveEvaluator.parse("\\sin(x)=\\cos(y)", engine)!!.kind)
            assertEquals(null, MathCurveEvaluator.parse("1+2", engine))
            assertEquals(null, MathCurveEvaluator.parse("2=3", engine))
        } finally { org.matheclipse.core.eval.EvalEngine.remove() }
        // Unknown symbols, budget 0 and cancellation.
        fun eval(input: String, budget: Int = 2000, canceled: () -> Boolean = { false }) =
            MathCurveEvaluator.evaluate(input, 1, 0.0, 1.0, -1.0, 1.0, -1.0, 1.0, .01, .01, 1024, budget, canceled)
        assertEquals(CurveResult.UNSUPPORTED, eval("(t, s)").status)
        assertEquals(CurveResult.UNSUPPORTED, eval("x^2+z^2=1").status)
        assertEquals(CurveResult.TIMEOUT, eval("x^2+y^2=1", 0).status)
        try { eval("x^2+y^2=1") { true }; throw AssertionError("not cancelled") } catch (_: java.util.concurrent.CancellationException) { }
    }
}
