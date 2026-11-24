// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GraphAnalysis
import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.GraphSolve
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.matheclipse.core.eval.EvalEngine
import kotlin.math.abs

/** P7-A: `\begin{cases}` functions in the graph dialect. */
class MathPiecewiseTest {
    private fun normalize(input: String): String {
        CoreRuntime.initialize()
        return ScalarInput(EvalEngine(true)).normalizeMathExpression(input, "x")
    }
    private fun graph(input: String, min: Double = -4.0, max: Double = 4.0) =
        MathGraphEvaluator.evaluate(input, "x", 1, min, max, min, max, Double.NaN, Double.NaN, 801, 2000) { false }
    private fun at(result: GraphResult, x: Double) = result.points.minBy { abs(it.x - x) }

    @Test fun casesBecomeCorePiecewiseWithAnUndefinedDefault() {
        assertEquals("Piecewise({{x^2,(x)<(0)},{x,(0)<=(x)}},Indeterminate)",
            normalize("\\begin{cases} x^2 & x<0 \\\\ x & 0 \\le x \\end{cases}"))
        assertEquals("Piecewise({{x^2,(x)<(0)}},2*x)", normalize("\\begin{cases} x^2 & x<0 \\\\ 2x & \\text{otherwise} \\end{cases}"))
        // Chains, words and macros: \le is not read inside \left, commas inside min(x,1) are kept.
        assertEquals("Piecewise({{1,And((0)<=(x),(x)<(1),(min(x,1))>=(0))}},Indeterminate)",
            normalize("\\begin{cases} 1 & 0 \\le x < 1 \\text{ and } min(x,1) \\geq 0 \\end{cases}"))
        assertEquals("Piecewise({{abs(x),(x)>(-1)}},Indeterminate)", normalize("\\begin{cases} \\left|x\\right| & x > -1 \\end{cases}"))
        for (bad in listOf("\\begin{cases} x \\end{cases}", "\\begin{cases} x & \\text{otherwise} \\\\ 1 & x>0 \\end{cases}",
            "\\begin{cases} x & x \\end{cases}", "\\begin{cases} x & \\text{otherwise} \\end{cases}"))
            assertThrows(bad, IllegalArgumentException::class.java) { normalize(bad) }
    }

    @Test fun piecesAreSampledWithJumpsBrokenAndOutsideConditionsUndefined() {
        val jump = graph("y=\\begin{cases} x & x<1 \\\\ x+2 & x \\ge 1 \\end{cases}")
        assertEquals(GraphResult.READY, jump.status)
        val i = jump.points.indexOfFirst { it.x >= 1 }
        assertFalse("no line up the jump", jump.points[i].connected)
        assertEquals(3.0, jump.points[i].y, 1e-9)
        assertTrue(jump.points[i - 1].x > 1 - 1e-3 && abs(jump.points[i - 1].y - jump.points[i - 1].x) < 1e-12)
        // Without an otherwise row the function is undefined where no condition holds.
        val interval = graph("y=\\begin{cases} 1 & -1 \\le x \\le 1 \\end{cases}")
        assertTrue(at(interval, -3.0).y.isNaN() && at(interval, 3.0).y.isNaN())
        assertEquals(1.0, at(interval, 0.0).y, 0.0)
        // A pole in a piece that is not chosen there does not break the other piece.
        val pole = graph("y=\\begin{cases} \\frac{1}{x} & x>1 \\\\ x & \\text{otherwise} \\end{cases}")
        assertTrue(pole.points.filter { it.x > -3 && it.x < 3 }.drop(1).all { it.connected })
    }

    @Test fun analysisAndSolvingTreatPiecesHonestly() {
        val analysis = MathGraphAnalyzer.analyze("y=\\begin{cases} \\frac{1}{x} & x>1 \\\\ x & \\text{otherwise} \\end{cases}", "x", 1, 2000) { false }
        assertEquals(GraphAnalysis.READY, analysis.status)
        assertFalse("restrictions inside pieces are not claimed", analysis.complete)
        assertTrue(analysis.conditions.isEmpty())
        val zeros = MathGraphSolver.solve(GraphSolve.Request(listOf(GraphSolve.Problem(GraphSolve.ZEROS,
            "\\begin{cases} x+1 & x<0 \\\\ x-1 & \\text{otherwise} \\end{cases}", "x", "", "", -3.0, 3.0, DoubleArray(0)))), 1, 2000) { false }
        val xs = zeros.solutions.single().points.map { it.x }
        assertTrue(xs.toString(), xs.any { abs(it + 1) < 1e-6 } && xs.any { abs(it - 1) < 1e-6 })
    }

    @Test fun aConstantPieceInAScalarFieldIsExact() {
        // Scalar fields share the extended dialect; with no variable the chosen row is exact.
        val result = MathScalarEvaluator.evaluate(arrayOf("\\begin{cases} 1 & 2>3 \\\\ 1/2 & \\text{otherwise} \\end{cases}"), 1, 2000) { false }
            .results.single()
        assertEquals(result.message, com.lavacrafter.plugin.math.MathResult.Status.EXACT, result.status)
        assertEquals(com.lavacrafter.plugin.math.MathValue.rational("1", "2"), result.value)
    }
}
