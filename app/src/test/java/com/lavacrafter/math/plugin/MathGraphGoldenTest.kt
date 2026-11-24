// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GraphResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.*

/**
 * P7-A: how the sampler draws the acceptance curves, measured against the true function on an
 * 800×800px isotropic view (the host sends one content scale for both axes), at the host's density
 * (401 samples, one per 2px) and at one per pixel (801). Old uniform-sampler values for the same views
 * are in plan/validation/phase-07-a/probe-before.tsv.
 */
class MathGraphGoldenTest {
    class Case(val input: String, val f: (Double) -> Double, val breaks: (Double, Double) -> Boolean = { _, _ -> false },
        val minX: Double = -10.0, val maxX: Double = 10.0, val minY: Double = -10.0, val maxY: Double = 10.0, val count: Int = 801) {
        fun at(n: Int) = Case(input, f, breaks, minX, maxX, minY, maxY, n)
    }
    data class Metrics(val falseConnections: Int, val spuriousBreaks: Int, val maxChordPx: Double, val badChords: Int,
        val endpointGapPx: Double, val uncoveredPx: Double, val overdrawPx: Double, val millis: Double)

    companion object {
        private fun crossesPole(period: Double, offset: Double) = { a: Double, b: Double -> floor((a - offset) / period) != floor((b - offset) / period) }
        val RESOLVABLE = listOf(
            Case("y=1/x", { 1 / it }, crossesPole(1e9, 0.0)),
            Case("y=\\tan(x)", { tan(it) }, crossesPole(PI, PI / 2)),
            Case("y=\\sin(x^2)", { sin(it * it) }),
            Case("y=\\sqrt{x}", { if (it < 0) Double.NaN else sqrt(it) }, minX = -9.97, maxX = 10.03),
            Case("y=\\log(x)", { if (it <= 0) Double.NaN else ln(it) }, minX = -9.97, maxX = 10.03),
            Case("y=floor(x)", { floor(it) }, crossesPole(1.0, 0.0)),
            Case("y=\\frac{1}{x^2}", { 1 / (it * it) }, crossesPole(1e9, 0.0)),
            Case("y=x*\\sin(1/x)", { it * sin(1 / it) }, minX = -1.0, maxX = 1.0, minY = -1.0, maxY = 1.0),
            // Piecewise: a jump, a continuous join, a closed interval only, a pole in a piece not chosen there.
            Case("y=\\begin{cases} x & x<1 \\\\ x+2 & x \\ge 1 \\end{cases}", { if (it < 1) it else it + 2 }, crossesPole(1e9, 1.0)),
            Case("y=\\begin{cases} x^2 & x<0 \\\\ x & \\text{otherwise} \\end{cases}", { if (it < 0) it * it else it }),
            Case("y=\\begin{cases} \\sqrt{16-x^2} & -4 \\le x \\le 4 \\end{cases}", { if (abs(it) <= 4) sqrt(16 - it * it) else Double.NaN },
                minX = -9.97, maxX = 10.03),
            Case("y=\\begin{cases} \\frac{1}{x} & x>1 \\\\ x & \\text{otherwise} \\end{cases}", { if (it > 1) 1 / it else it }),
        )
        /** More oscillation than samples somewhere in the view: no exact drawing exists at this density. */
        val UNRESOLVABLE = listOf(
            Case("y=\\sin(x^2)", { sin(it * it) }, minX = -50.0, maxX = 50.0, minY = -50.0, maxY = 50.0),
            Case("y=\\sin(1/x)", { sin(1 / it) }, crossesPole(1e9, 0.0), -1.0, 1.0, -1.0, 1.0),
        )

        fun measure(c: Case): Metrics {
            val started = System.nanoTime()
            val r = MathGraphEvaluator.evaluate(c.input, "x", 1, c.minX, c.maxX, c.minY, c.maxY, Double.NaN, Double.NaN, c.count, 2000) { false }
            val ms = (System.nanoTime() - started) / 1e6
            check(r.status == GraphResult.READY) { "${c.input}: ${r.status}" }
            assertEquals(c.count, r.points.size)
            val pxX = 800 / (c.maxX - c.minX); val pxY = 800 / (c.maxY - c.minY)
            var falseConn = 0; var spurious = 0; var maxChord = 0.0; var bad = 0
            val p = r.points
            for (i in 1 until p.size) {
                val a = p[i - 1]; val b = p[i]
                val crosses = c.breaks(a.x, b.x)
                if (b.connected && crosses) falseConn++
                val inView = a.y.isFinite() && b.y.isFinite() && abs(a.y) <= 2 * c.maxY && abs(b.y) <= 2 * c.maxY
                if (!b.connected && !crosses && inView && (1..7).all { c.f(a.x + (b.x - a.x) * it / 8).isFinite() }) spurious++
                if (b.connected && !crosses) {
                    // Deviation from the chord, clipped to the view (off-screen detail is not drawn).
                    val dev = (1..15).maxOf { k ->
                        val x = a.x + (b.x - a.x) * k / 16; val chord = a.y + (b.y - a.y) * k / 16
                        val fy = c.f(x).coerceIn(c.minY, c.maxY); abs(fy - chord.coerceIn(c.minY, c.maxY)) * pxY
                    }
                    maxChord = max(maxChord, dev); if (dev > 1) bad++
                }
            }
            // Where the drawn curve starts after a domain boundary inside the view (clipped to the view).
            fun clipY(v: Double) = v.coerceIn(c.minY, c.maxY)
            val firstFinite = p.indexOfFirst { it.y.isFinite() }
            val gap = if (firstFinite > 0) {
                var lo = p[firstFinite - 1].x; var hi = p[firstFinite].x
                repeat(60) { val m = (lo + hi) / 2; if (c.f(m).isFinite()) hi = m else lo = m }
                hypot((p[firstFinite].x - hi) * pxX, (clipY(p[firstFinite].y) - clipY(c.f(hi))) * pxY)
            } else 0.0
            // Per 1px column: the true range of f (dense) against the range the drawn segments cover.
            var uncovered = 0.0; var overdraw = 0.0; var worstU = 0.0; var worstO = 0.0
            // Columns at the resolution the host asked for: one sample spacing, at least 1px.
            val columnPx = max(1.0, 800.0 / (c.count - 1))
            for (col in 0 until (800 / columnPx).toInt()) {
                val c0 = c.minX + col * columnPx / pxX; val c1 = c0 + columnPx / pxX
                // Interior probes plus f at the samples inside the column (their values are exact).
                val truth = ((0 until 32).map { c.f(c0 + (c1 - c0) * (it + .5) / 32) } + p.filter { it.x > c0 + 1e-9 && it.x < c1 - 1e-9 }.map { c.f(it.x) })
                    .filter { it.isFinite() }.map(::clipY)
                var dMin = Double.POSITIVE_INFINITY; var dMax = Double.NEGATIVE_INFINITY
                for (i in 1 until p.size) {
                    val a = p[i - 1]; val b = p[i]
                    if (!b.connected || b.x <= c0 + 1e-9 || a.x >= c1 - 1e-9) continue
                    fun at(x: Double) = clipY(a.y + (b.y - a.y) * (x - a.x) / (b.x - a.x))
                    for (y in listOf(at(max(a.x, c0)), at(min(b.x, c1)))) { dMin = min(dMin, y); dMax = max(dMax, y) }
                }
                if (truth.isEmpty()) { if (dMax >= dMin) overdraw = max(overdraw, (dMax - dMin) * pxY); continue }
                val tMin = truth.min(); val tMax = truth.max()
                if (dMax < dMin) { uncovered = max(uncovered, (tMax - tMin) * pxY); continue }
                val un = max(dMin - tMin, tMax - dMax) * pxY; val ov = max(tMin - dMin, dMax - tMax) * pxY
                if (un > uncovered) { uncovered = un; worstU = c0 }
                if (ov > overdraw) { overdraw = ov; worstO = c0 }
            }
            return Metrics(falseConn, spurious, maxChord, bad, gap, uncovered, overdraw, ms)
        }
    }

    @Test fun resolvableCurvesHaveNoFalseLinesAndStayWithinPixels() {
        for (n in listOf(401, 801)) for (c in RESOLVABLE.map { it.at(n) }) {
            val m = measure(c)
            val name = "${c.input} @$n: $m"
            assertEquals(name, 0, m.falseConnections)
            assertEquals(name, 0, m.spuriousBreaks)
            assertTrue(name, m.endpointGapPx <= .5)
            // One sample per pixel: within a pixel; the host's one per 2px: within 4px. Pole and domain
            // boundary columns may overdraw a few pixels (the last samples sit beyond the edge).
            assertTrue(name, m.uncoveredPx <= if (n == 801) 1.0 else 4.0)
            assertTrue(name, m.overdrawPx <= 4.0)
        }
    }

    @Test fun unresolvableCurvesHaveNoFalseLines() {
        for (n in listOf(401, 801)) for ((c, limits) in UNRESOLVABLE.map { it.at(n) }.zip(listOf(16.0 to 8.0, 200.0 to 32.0))) {
            val m = measure(c)
            val name = "${c.input} @$n: $m"
            assertEquals(name, 0, m.falseConnections)
            assertEquals(name, 0, m.spuriousBreaks)
            // Regression locks below the old uniform sampler (sin(x²): 15.9px of the 16px band;
            // sin(1/x): 800px, a missing stretch near 0).
            assertTrue(name, m.uncoveredPx < limits.first)
            assertTrue(name, m.overdrawPx <= limits.second)
        }
    }
}
