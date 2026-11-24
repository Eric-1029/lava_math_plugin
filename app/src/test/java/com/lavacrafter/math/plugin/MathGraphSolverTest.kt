// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.GraphSolve
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException
import kotlin.math.abs
import kotlin.math.sqrt

class MathGraphSolverTest {
    private val none = DoubleArray(0)
    private fun problem(kind: Int, input: String, min: Double, max: Double, params: DoubleArray = none,
        second: String = "", secondVariable: String = "", variable: String = "x") =
        GraphSolve.Problem(kind, input, variable, second, secondVariable, min, max, params)

    private fun solve(vararg problems: GraphSolve.Problem, budget: Int = 2000, canceled: () -> Boolean = { false }): List<GraphSolve.Solution> {
        val request = GraphSolve.Request(problems.toList())
        val result = MathGraphSolver.solve(request, 9, budget, canceled)
        // Round-trip through the wire format exactly as the host decodes it.
        val bytes = ByteArrayOutputStream().also(result::write).toByteArray()
        return GraphSolve.Result.read(ByteArrayInputStream(bytes)).also { it.requireMatches(request, 9) }.solutions
    }

    private fun assertSameBits(expected: Double, actual: Double) =
        assertEquals(java.lang.Double.doubleToRawLongBits(expected), java.lang.Double.doubleToRawLongBits(actual))

    @Test fun lineCrossingAtALargeEndpointKeepsDoubleBits() {
        val base = 16_777_217.125
        // y=0 on [base, base+2] crosses the segment (base,0)-(base+1,1) at its start.
        val point = solve(problem(GraphSolve.LINE, "0", base, base + 1.0, doubleArrayOf(base, 0.0, 1.0, 1.0))).single().points.single()
        assertSameBits(base, point.x)
        assertSameBits(0.0, point.y)
    }

    @Test fun zerosAndMinimaStayInDoublePrecision() {
        val axis = 16_777_217.125
        val zero = solve(problem(GraphSolve.ZEROS, "x - 16777217.125", axis - 2, axis + 2)).single()
        assertEquals(GraphSolve.READY, zero.status)
        assertSameBits(axis, zero.points.minBy { abs(it.x - axis) }.x)
        val minimum = solve(problem(GraphSolve.MINIMA, "(x - 16777217.125)^2", axis - 2, axis + 2)).single().points
            .minBy { abs(it.x - axis) }
        assertEquals(axis, minimum.x, 0.01)
        assertFalse(minimum.x == minimum.x.toFloat().toDouble())
        val maxima = solve(problem(GraphSolve.MAXIMA, "-(x-1)^2+3", -2.0, 4.0)).single().points
        assertTrue(maxima.any { abs(it.x - 1) < 0.01 && abs(it.y - 3) < 1e-3 })
    }

    @Test fun closedDomainEndpointsAreSingleAxisProblems() {
        // A vertical line through x=1 meets y=0 on [0,1] at the shared endpoint.
        assertEquals(listOf(1.0 to 0.0), solve(problem(GraphSolve.LINE, "0", 1 - 1e-6, 1.0, doubleArrayOf(1.0, -1.0, 0.0, 2.0)))
            .single().points.map { it.x to it.y })
        // Two y=0 pieces touching at x=1 and a circle tangent at (1,0).
        assertEquals(listOf(1.0 to 0.0), solve(problem(GraphSolve.FUNCTION, "0", 1.0, 1.0, doubleArrayOf(1.0, 2.0), "0", "x"))
            .single().points.map { it.x to it.y })
        assertEquals(listOf(1.0 to 0.0), solve(problem(GraphSolve.CIRCLE, "0", 1.0, 1.0, doubleArrayOf(2.0, 0.0, 1.0)))
            .single().points.map { it.x to it.y })
        // A vertical line outside the requested axis range is not evaluated.
        assertTrue(solve(problem(GraphSolve.LINE, "0", 0.0, 1.0, doubleArrayOf(1.0001, -1.0, 0.0, 2.0))).single().points.isEmpty())
    }

    @Test fun crossingsOfFunctionsLinesAndCirclesInBothOrientations() {
        val parabolas = solve(problem(GraphSolve.FUNCTION, "x^2", -0.5, 1.5, doubleArrayOf(-0.5, 1.5), "x=y^2", "x")).single()
        assertEquals(GraphResult.Y_OF_X, parabolas.orientation)
        assertTrue(parabolas.points.any { abs(it.x) < 1e-5 && abs(it.y) < 1e-5 })
        assertTrue(parabolas.points.any { abs(it.x - 1) < 1e-5 && abs(it.y - 1) < 1e-5 })
        val sameAxis = solve(problem(GraphSolve.FUNCTION, "x^2", -3.0, 3.0, doubleArrayOf(-3.0, 3.0), "x+2", "x")).single().points
        assertEquals(setOf(-1.0, 2.0), sameAxis.map { Math.round(it.x * 1e5) / 1e5 }.toSet())
        // x = y^2 crossing the line y = x - 2 (only at (4, 2) since x = y^2 is X_OF_Y on y).
        val xOfY = solve(problem(GraphSolve.LINE, "x=y^2", -3.0, 3.0, doubleArrayOf(0.0, -2.0, 1.0, 1.0))).single()
        assertEquals(GraphResult.X_OF_Y, xOfY.orientation)
        assertTrue(xOfY.points.any { abs(it.x - 4) < 1e-4 && abs(it.y - 2) < 1e-4 })
        assertTrue(xOfY.points.any { abs(it.x - 1) < 1e-4 && abs(it.y + 1) < 1e-4 })
        val circle = solve(problem(GraphSolve.CIRCLE, "x", -2.0, 2.0, doubleArrayOf(0.0, 0.0, 1.0))).single().points
        // The legacy circle tolerance keeps several near-root samples per crossing; the host picks the nearest one.
        assertEquals(setOf(-1, 1), circle.map { Math.signum(it.x).toInt() }.toSet())
        circle.forEach { assertEquals(1.0, sqrt(it.x * it.x + it.y * it.y), 0.05); assertEquals(it.x, it.y, 1e-9) }
        assertTrue(circle.any { abs(abs(it.x) - sqrt(.5)) < 1e-3 })
    }

    @Test fun crossingTangentAndTinyScaledRootsAreFoundLikeTheFormerHostSolver() {
        // A crossing is found from the sign change, not from a residual tolerance.
        assertTrue(solve(problem(GraphSolve.ZEROS, "x-1/8", -1.0, 1.0)).single().points.any { abs(it.x - 0.125) < 1e-6 })
        // A tangent root never changes sign; the residual minimum finds it.
        assertTrue(solve(problem(GraphSolve.ZEROS, "(x-1/3)^2", -2.0, 2.0)).single().points.any { abs(it.x - 1.0 / 3) < 1e-3 })
        // A very small scale still brackets the crossing.
        assertTrue(solve(problem(GraphSolve.ZEROS, "10^(-12)*(x-1/5)", -1.0, 1.0)).single().points.any { abs(it.x - 0.2) < 1e-6 })
    }

    @Test fun valuesReportUndefinedPointsWithoutInventingThem() {
        val values = solve(GraphSolve.Problem(GraphSolve.VALUES, "1/x", "x", "", "", Double.NaN, Double.NaN, doubleArrayOf(0.0, 2.0))).single()
        assertEquals(GraphSolve.READY, values.status)
        assertTrue(values.points[0].y.isNaN())
        assertEquals(.5, values.points[1].y, 0.0)
    }

    @Test fun unsupportedTimeoutTooManyRootsAndCancellationAreExplicit() {
        val results = solve(problem(GraphSolve.ZEROS, "unknown(x)", -1.0, 1.0), problem(GraphSolve.ZEROS, "x", -1.0, 1.0))
        assertEquals(GraphSolve.UNSUPPORTED, results[0].status)
        assertEquals(GraphSolve.READY, results[1].status)
        assertTrue(solve(problem(GraphSolve.ZEROS, "x", -1.0, 1.0), budget = 0).all { it.status == GraphSolve.TIMEOUT })
        // 16384 samples over [-1e4, 1e4] see about 6366 sign changes of sin(x), beyond the per-problem cap.
        assertEquals(GraphSolve.UNSUPPORTED, solve(problem(GraphSolve.ZEROS, "sin(x)", -10_000.0, 10_000.0)).single().status)
        assertThrows(CancellationException::class.java) { solve(problem(GraphSolve.ZEROS, "x", -1.0, 1.0)) { true } }
    }

    /** Review P1/P2: a point beyond ±MAX_COORDINATE no longer costs the batch; extrema stay in their range. */
    @Test fun largePointsAreLeftOutAndExtremaStayInTheirRange() {
        // exp on [0, 30]: the endpoint maximum is about 1e13, beyond what the host accepts.
        val (large, line) = solve(problem(GraphSolve.MAXIMA, "exp(x)", 0.0, 30.0), problem(GraphSolve.ZEROS, "x-1", -2.0, 2.0))
        assertTrue(large.points.all { abs(it.y) <= GraphSolve.MAX_COORDINATE })
        assertEquals(GraphSolve.READY, line.status)
        assertEquals(1.0, line.points.single().x, 1e-9)
        val maxima = solve(problem(GraphSolve.MAXIMA, "x", 0.0, 1.0)).single()
        assertEquals(GraphSolve.READY, maxima.status)
        assertTrue(maxima.points.isNotEmpty() && maxima.points.all { it.x in 0.0..1.0 })
        assertTrue(solve(problem(GraphSolve.MINIMA, "-x", 0.0, 1.0)).single().points.all { it.x in 0.0..1.0 })
    }
}
