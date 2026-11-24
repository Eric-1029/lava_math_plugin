// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.DerivativeEval
import com.lavacrafter.plugin.math.GeometryEval
import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.MathResult
import com.lavacrafter.plugin.math.MathValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** P7-C2: exact derivatives in the function dialect and exact slopes at typed positions. */
class MathDerivativeEvaluatorTest {
    private fun differentiate(input: String, vararg positions: String, variable: String = "x"): DerivativeEval {
        val request = DerivativeEval.Request(input, variable, positions.map { GeometryEval.Operand.raw(it) })
        val result = MathDerivativeEvaluator.evaluate(request, 3, 2000) { false }
        val bytes = ByteArrayOutputStream().also(result::write).toByteArray()
        return DerivativeEval.read(ByteArrayInputStream(bytes)).also { it.requireMatches(request, 3) }
    }
    private fun MathResult.shown() = when (status) {
        MathResult.Status.EXACT -> value.toString()
        MathResult.Status.APPROXIMATE -> "≈$approximation"
        else -> status.name
    }
    private fun DerivativeEval.slopes() = points.map { it.slope.shown() }
    private fun DerivativeEval.values() = points.map { it.value.shown() }
    private fun rational(p: String, q: String) = MathValue.rational(p, q).toString()
    private fun int(n: String) = MathValue.integer(n).toString()

    /** The text is the dialect: a host can draw it as a function, and the plugin reads it back the same. */
    private fun assertReadsBack(result: DerivativeEval) {
        assertTrue("no text", result.derivative.isNotEmpty())
        val left = if (result.orientation == GraphResult.X_OF_Y) "x=" else "y="
        val again = MathGraphEvaluator.evaluate(left + result.derivative, result.variable, 1, -3.0, 3.0, -10.0, 10.0,
            Double.NaN, Double.NaN, 64, 2000) { false }
        assertEquals(GraphResult.READY, again.status)
    }

    @Test fun polynomialsHaveExactDerivativesAndSlopes() {
        val square = differentiate("y=x^2", "1/3", "\\frac{-3}{2}")
        assertEquals("2x", square.derivative)
        assertEquals(listOf(rational("1", "9"), rational("9", "4")), square.values())
        assertEquals(listOf(rational("2", "3"), int("-3")), square.slopes())
        assertEquals(rational("1", "3"), square.points[0].position.shown())
        assertReadsBack(square)
        val cubic = differentiate("f(x)=x^3-2x", "1")
        assertEquals("3x^{2} - 2", cubic.derivative)
        assertEquals(listOf(int("1")), cubic.slopes())
        assertReadsBack(cubic)
    }

    @Test fun elementaryFunctionsUseClosedForms() {
        val sine = differentiate("y=\\sin(x)", "\\frac{\\pi}{6}")
        assertEquals("\\cos\\left(x\\right)", sine.derivative)
        assertEquals(MathResult.Status.EXACT, sine.points[0].slope.status)
        assertEquals(Math.sqrt(3.0) / 2, sine.points[0].slope.approximation!!.toDouble(), 1e-15)
        assertReadsBack(sine)
        val tangent = differentiate("y=\\tan(x)", "\\frac{\\pi}{4}", "1/3")
        assertEquals(listOf(int("2")), tangent.slopes().take(1))
        // sec(1/3)² has no form in result format 1: the double is still Core's.
        assertEquals(MathResult.Status.APPROXIMATE, tangent.points[1].slope.status)
        assertEquals(1 / (Math.cos(1.0 / 3) * Math.cos(1.0 / 3)), tangent.points[1].slope.approximation!!.toDouble(), 1e-12)
        assertReadsBack(tangent)
        val log = differentiate("y=\\ln(x)", "e", "2")
        assertEquals("\\frac{1}{x}", log.derivative)
        assertEquals(rational("1", "2"), log.slopes()[1])
        assertEquals(MathResult.Status.EXACT, log.points[0].slope.status)
        val exp = differentiate("y=e^{x}", "0")
        assertEquals(listOf(int("1")), exp.slopes())
        assertReadsBack(exp)
        val root = differentiate("y=\\sqrt{x}", "4", "0", "-1")
        assertEquals(rational("1", "4"), root.slopes()[0])
        assertReadsBack(root)
        // √x at 0: defined, but the tangent is vertical; at −1 the function has no real value.
        assertEquals(listOf(int("0"), "UNDEFINED"), root.values().drop(1))
        assertEquals(listOf("UNDEFINED", "UNDEFINED"), root.slopes().drop(1))
    }

    @Test fun cornersPolesAndHolesHaveNoSlope() {
        val absolute = differentiate("y=\\left|x\\right|", "0", "-2", "1/2")
        assertEquals(listOf("UNDEFINED", int("-1"), int("1")), absolute.slopes())
        assertEquals(int("0"), absolute.values()[0])
        assertReadsBack(absolute)
        val pole = differentiate("y=\\frac{1}{x}", "0", "2")
        assertEquals(listOf("UNDEFINED", rational("-1", "4")), pole.slopes())
        val hole = differentiate("y=\\frac{x^2-1}{x-1}", "1", "2")
        // A removable hole: no value at 1, so no slope either, although the cancelled form has both.
        assertEquals(listOf("UNDEFINED", int("3")), hole.values())
        assertEquals(listOf("UNDEFINED", int("1")), hole.slopes())
    }

    @Test fun piecesAndStepsAreDecidedOnlyInsideAPiece() {
        val cases = differentiate("y=\\begin{cases} x^2 & x < 0 \\\\ x & \\text{otherwise} \\end{cases}", "-1", "0", "2")
        assertEquals(listOf(int("-2"), "UNSUPPORTED", int("1")), cases.slopes())
        assertEquals(int("0"), cases.values()[1])
        assertReadsBack(cases)
        val floor = differentiate("y=\\operatorname{floor}(x)", "1/3", "1")
        assertEquals(listOf(int("0"), "UNDEFINED"), floor.slopes())
        // An approximate position cannot choose a piece in this Core.
        val approximate = MathDerivativeEvaluator.evaluate(DerivativeEval.Request("y=\\operatorname{floor}(x)", "x",
            listOf(GeometryEval.Operand.approximate(0.5))), 1, 2000) { false }
        assertEquals("UNSUPPORTED", approximate.slopes().single())
    }

    @Test fun otherVariablesApproximatePositionsAndUnsupportedFunctions() {
        val sideways = differentiate("x=y^2", "3")
        assertEquals(GraphResult.X_OF_Y, sideways.orientation)
        assertEquals("y", sideways.variable)
        assertEquals("2y", sideways.derivative)
        assertEquals(listOf(int("6")), sideways.slopes())
        assertReadsBack(sideways)
        val approximate = MathDerivativeEvaluator.evaluate(DerivativeEval.Request("y=x^2", "x",
            listOf(GeometryEval.Operand.approximate(0.25), GeometryEval.Operand.raw("0.5"))), 1, 2000) { false }
        assertEquals(listOf("≈0.5", "≈1.0"), approximate.slopes())
        assertEquals(DerivativeEval.UNSUPPORTED, differentiate("y=\\max(x,0)", "1").status)
        assertEquals(DerivativeEval.UNSUPPORTED, differentiate("y=x+").status)
        // Only the derivative: no positions.
        assertEquals("-\\frac{1}{x^{2}}", differentiate("y=\\frac{1}{x}").derivative)
    }

    @Test fun budgetAndCancellationAreHonoured() {
        val request = DerivativeEval.Request("y=x^2", "x", listOf(GeometryEval.Operand.raw("1")))
        val none = MathDerivativeEvaluator.evaluate(request, 1, 0) { false }
        assertEquals(DerivativeEval.TIMEOUT, none.status)
        assertTrue(none.points.isEmpty() && none.derivative.isEmpty())
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            MathDerivativeEvaluator.evaluate(request, 1, 2000) { true }
        }
    }

    /** Every printed derivative is drawable: sums, products, quotients, roots, logs, powers, pieces and steps. */
    @Test fun everyDerivativeReadsBackAsAFunction() {
        for (input in listOf("y=x^2", "y=x^3-2x", "y=\\sin(x)", "y=\\tan(x)", "y=\\sqrt{x}", "y=\\left|x\\right|", "y=\\ln(x)",
            "y=e^{x}", "y=\\frac{1}{x}", "y=\\frac{x^2-1}{x-1}", "y=\\operatorname{floor}(x)", "y=x \\cdot \\sin(x)", "y=\\sin(x)^2",
            "y=\\frac{x+1}{x^2+1}", "y=\\asin(x)", "y=\\sqrt[3]{x}", "y=\\log_{2}(x)", "y=2^{x}", "y=\\cosh(x)", "y=\\sec(x)", "y=x^{x}", "y=\\frac{1}{\\sin(x)}",
            "y=\\begin{cases} x^2 & x < 0 \\\\ x & \\text{otherwise} \\end{cases}", "y=0.5x^2", "y=\\pi \\cdot x^2", "y=\\frac{3}{2}x^2+x")) {
            val result = MathDerivativeEvaluator.evaluate(DerivativeEval.Request(input, "x", emptyList()), 1, 2000) { false }
            assertEquals(input, DerivativeEval.READY, result.status)
            assertReadsBack(result)
        }
    }
}
