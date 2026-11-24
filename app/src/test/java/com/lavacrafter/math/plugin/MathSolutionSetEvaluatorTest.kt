// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GeometryEval
import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.GraphSolve
import com.lavacrafter.plugin.math.MathResult
import com.lavacrafter.plugin.math.SolveEval
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException
import kotlin.math.sqrt

class MathSolutionSetEvaluatorTest {
    private fun solve(kind: Int, input: String, min: Double = -5.0, max: Double = 5.0, operands: List<GeometryEval.Operand> = emptyList(),
        second: String = "", budget: Int = 2000): SolveEval {
        val request = SolveEval.Request(kind, input, "x", second, "x", min, max, operands)
        return MathSolutionSetEvaluator.evaluate(request, 3, budget) { false }.also { if (it.status == SolveEval.READY) it.requireMatches(request, 3) }
    }
    private fun raw(vararg values: String) = values.map { GeometryEval.Operand.raw(it) }
    private val MathResult.number get() = approximation!!.toDouble()
    private fun SolveEval.points() = solutions.map { it.x.number to it.y.number }
    private fun SolveEval.allExact() = solutions.all { it.x.status == MathResult.Status.EXACT && it.y.status == MathResult.Status.EXACT }

    @Test fun polynomialZerosAreExactAndCompleteOnTheRange() {
        val both = solve(GraphSolve.ZEROS, "y=x^2-2")
        assertEquals(SolveEval.READY, both.status)
        assertTrue(both.complete && both.allExact())
        assertEquals(listOf(-sqrt(2.0), sqrt(2.0)), both.solutions.map { it.x.number })
        assertTrue(both.solutions.all { it.residual < 1e-12 && it.y.number == 0.0 })
        // Only the range is searched; x = f(y) solves on its own axis.
        assertEquals(listOf(sqrt(2.0)), solve(GraphSolve.ZEROS, "y=x^2-2", 0.0).solutions.map { it.x.number })
        val sideways = solve(GraphSolve.ZEROS, "x=y^2-2")
        assertEquals(GraphResult.X_OF_Y, sideways.orientation)
        assertEquals(listOf(0.0 to -sqrt(2.0), 0.0 to sqrt(2.0)), sideways.points())
        // Rational exponents of the answer stay exact: x² = 1/3.
        assertTrue(solve(GraphSolve.ZEROS, "y=x^{2}-\\frac{1}{3}").allExact())
    }

    @Test fun rootsWithoutARealClosedFormAreApproximateButTheSetIsStillComplete() {
        // Three real roots (Cardano's form needs i) and a quintic: numerical, polished to machine precision.
        val cubic = solve(GraphSolve.ZEROS, "y=x^3-3x+1")
        assertTrue(cubic.complete)
        assertEquals(3, cubic.solutions.size)
        assertTrue(cubic.solutions.all { it.x.status == MathResult.Status.APPROXIMATE && it.residual < 1e-12 })
        val quintic = solve(GraphSolve.ZEROS, "y=x^5-x-1")
        assertEquals(1.1673039782614187, quintic.solutions.single().x.number, 1e-14)
        assertTrue(quintic.complete && quintic.solutions.single().residual < 1e-12)
    }

    @Test fun pointsOutsideTheDomainAreExcludedNotSolutions() {
        // (x²−1)/(x−1) = 2 only where x = 1: the hole.
        val hole = solve(GraphSolve.FUNCTION, "y=\\frac{x^2-1}{x-1}", second = "y=2")
        assertTrue(hole.complete && hole.solutions.isEmpty())
        assertEquals(listOf(1.0), hole.excluded.map { it.number })
        assertEquals(MathResult.Status.EXACT, hole.excluded.single().status)
        // Its zero at −1 is a solution.
        assertEquals(listOf(-1.0), solve(GraphSolve.ZEROS, "y=\\frac{x^2-1}{x-1}").solutions.map { it.x.number })
        assertEquals(listOf(-1.0 to -1.0, 1.0 to 1.0), solve(GraphSolve.FUNCTION, "y=\\frac{1}{x}", second = "y=x").points())
    }

    @Test fun extremaAreCriticalPointsWhereTheSlopeChangesSign() {
        assertEquals(listOf(1.0 to -2.0), solve(GraphSolve.MINIMA, "y=x^3-3x").points())
        assertEquals(listOf(-1.0 to 2.0), solve(GraphSolve.MAXIMA, "y=x^3-3x").points())
        assertEquals(listOf(0.0 to 0.0), solve(GraphSolve.MINIMA, "y=x^4").points())
        // An inflection is no extremum.
        val inflection = solve(GraphSolve.MINIMA, "y=x^3")
        assertTrue(inflection.complete && inflection.solutions.isEmpty())
    }

    @Test fun crossingsWithLinesCirclesAndFunctionsAreExact() {
        val line = solve(GraphSolve.LINE, "y=x^2", operands = raw("0", "1", "1", "2"))
        val golden = (1 + sqrt(5.0)) / 2
        assertTrue(line.complete && line.allExact())
        assertEquals(listOf(1 - golden, golden), line.solutions.map { it.x.number })
        // A line parallel to the y-axis crosses at its own x.
        val vertical = solve(GraphSolve.LINE, "y=x^2", operands = raw("1/3", "0", "1/3", "1"))
        assertEquals(listOf(1.0 / 3 to 1.0 / 9), vertical.points())
        assertTrue(vertical.allExact() && vertical.solutions.single().residual == 0.0)
        val circle = solve(GraphSolve.CIRCLE, "y=x^2", operands = raw("0", "0", "1"))
        assertTrue(circle.allExact())
        assertEquals(listOf((sqrt(5.0) - 1) / 2, (sqrt(5.0) - 1) / 2), circle.solutions.map { it.y.number })
        assertEquals(listOf(-2.0 to 4.0, 1.0 to 1.0), solve(GraphSolve.FUNCTION, "y=x^2", second = "y=2-x").points())
    }

    @Test fun whatCannotBeReducedIsUnsupportedAndBudgetsHold() {
        assertEquals(SolveEval.UNSUPPORTED, solve(GraphSolve.ZEROS, "y=\\sin(x)").status)
        assertEquals(SolveEval.UNSUPPORTED, solve(GraphSolve.ZEROS, "y=\\sqrt{x}-1").status)
        assertEquals(SolveEval.UNSUPPORTED, solve(GraphSolve.LINE, "y=x^2", operands = raw("0", "1", "1") + GeometryEval.Operand.approximate(2.0)).status)
        assertEquals(SolveEval.UNSUPPORTED, solve(GraphSolve.FUNCTION, "y=x^2", second = "x=y^2").status)
        assertEquals(SolveEval.UNSUPPORTED, solve(GraphSolve.FUNCTION, "y=x", second = "y=x").status)
        assertEquals(SolveEval.UNSUPPORTED, solve(GraphSolve.ZEROS, "y=x^{30}-1").status)
        assertEquals(SolveEval.TIMEOUT, solve(GraphSolve.ZEROS, "y=x^2-2", budget = 0).status)
        assertThrows(CancellationException::class.java) {
            MathSolutionSetEvaluator.evaluate(SolveEval.Request(GraphSolve.ZEROS, "y=x", "x", "", "x", 0.0, 1.0, emptyList()), 1, 2000) { true }
        }
    }

    /** Review P4: an exact root where the denominator vanishes, though Core leaves it unexpanded, is excluded. */
    @Test fun exactRootsWhereTheDenominatorVanishesAreExcluded() {
        val result = solve(GraphSolve.ZEROS, "y=\\frac{(x^2-x-1)^2}{x^2-x-1}")
        assertEquals(SolveEval.READY, result.status)
        val golden = (1 + sqrt(5.0)) / 2
        assertTrue(result.solutions.none { kotlin.math.abs(it.x.number - golden) < 1e-6 || kotlin.math.abs(it.x.number - (1 - golden)) < 1e-6 })
    }
}
