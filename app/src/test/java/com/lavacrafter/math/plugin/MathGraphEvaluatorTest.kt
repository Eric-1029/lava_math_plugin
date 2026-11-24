// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GraphResult
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class MathGraphEvaluatorTest {
    @Test fun constantFunctionsProduceFiniteConnectedContours() {
        val result = graph("y=7")
        assertEquals(GraphResult.READY, result.status)
        assertTrue(result.points.all { it.y == 7.0 })
        assertTrue(result.points.drop(1).all { it.connected })
    }
    @Test fun unsampledRationalHolesAndFactoredDenominatorsDoNotJoinContours() {
        listOf("(9*x^2-1)/(3*x-1)", "(3*x-1)^2/(3*x-1)^2").forEach { input ->
            val result = graph(input, min = 0.0, max = 1.0, count = 5)
            assertEquals(GraphResult.READY, result.status)
            assertTrue(result.points.all { it.y.isFinite() })
            assertFalse(input, result.points[2].connected)
            assertTrue(input, result.points.last().connected)
        }
    }
    private fun graph(input: String, variable: String = "x", min: Double = -2.0, max: Double = 2.0, count: Int = 5,
        domainMin: Double = Double.NaN, domainMax: Double = Double.NaN, budget: Int = 2000) =
        MathGraphEvaluator.evaluate(input, variable, 7, min, max, -10.0, 10.0, domainMin, domainMax, count, budget) { false }

    @Test fun fullWidthEquationsAreTheSameFunctionAsTheirAsciiForm() {
        val raw = "ｙ＝（ｘ＋１）＊２"
        val result = graph(raw)
        assertEquals(GraphResult.READY, result.status)
        assertEquals(GraphResult.Y_OF_X, result.orientation)
        assertEquals(listOf(-2.0, 0.0, 2.0, 4.0, 6.0), result.points.map { it.y })
        assertEquals(GraphResult.hashInput(raw, "x"), result.inputHash)
    }

    @Test fun equationDirectionsRawBodiesAndDefaultVariablesArePreserved() {
        listOf("x=y^2", "f(y)=y^2", "x(y)=y^2", "X ( y ) = y^2").forEach { raw ->
            val result = graph(raw)
            assertEquals(GraphResult.READY, result.status)
            assertEquals(GraphResult.X_OF_Y, result.orientation)
            assertEquals("y", result.variable); assertEquals("y^2", result.expression)
            assertEquals(listOf(4.0, 1.0, 0.0, 1.0, 4.0), result.points.map { it.y })
            assertEquals(GraphResult.hashInput(raw, "x"), result.inputHash)
        }
        listOf("y=x^2", "f(x)=x^2", "y(x)=x^2").forEach { raw ->
            assertEquals(GraphResult.Y_OF_X, graph(raw).orientation)
        }
        assertEquals("y", graph("y^2", "y").variable)
    }
    @Test fun latexFiniteSumsAndCompoundExponentsUseCore() {
        val inputs = listOf("\\frac{x}{2}", "\\sum_{i=1}^{2}{i*x}", "2^(1+1)*x", "\\log_{2}{x}", "\\sqrt[3]{x}")
        val expected = listOf(1.0, 6.0, 8.0, 1.0, Math.cbrt(2.0))
        inputs.forEachIndexed { i, raw ->
            val result = graph(raw)
            assertEquals(raw, GraphResult.READY, result.status)
            assertEquals(raw, expected[i], result.points.last().y, 1e-12)
        }
        assertEquals(-Math.cbrt(2.0), graph("\\sqrt[3]{x}").points.first().y, 1e-12)
    }
    @Test fun originalHolesAsymptotesAndUserDomainBreakContours() {
        val hole = graph("(x^2-1)/(x-1)", min = 0.0, max = 2.0)
        assertTrue(hole.points[2].y.isNaN()); assertFalse(hole.points[3].connected)
        val crossing = graph("1/x", min = -1.0, max = 1.0, count = 2)
        assertFalse(crossing.points.last().connected)
        val domain = graph("x^2", domainMin = -1.0, domainMax = 1.0)
        assertTrue(domain.points.first().y.isNaN()); assertTrue(domain.points.last().y.isNaN())
        assertFalse(domain.points[1].connected); assertTrue(domain.points[2].connected)
        assertEquals(GraphResult.READY, graph("sqrt(x)", min = -2.0, max = -1.0).status)
    }
    @Test fun invalidInputsTypedTimeoutAndCancellationDoNotPublishPartialGeometry() {
        listOf("", "x+z", "x=", "z=x", "x+y", "unknown(x)", "x+2^(2^500)", "x;1").forEach {
            val result = graph(it)
            assertEquals(it, GraphResult.UNSUPPORTED, result.status); assertTrue(result.points.isEmpty())
        }
        assertEquals(GraphResult.TIMEOUT, graph("x", budget = 0).status)
        assertThrows(CancellationException::class.java) {
            MathGraphEvaluator.evaluate("x", "x", 0, -2.0, 2.0, -10.0, 10.0, Double.NaN, Double.NaN, 16384, 2000) { true }
        }
        assertEquals(16384, graph("x", count = 16384).points.size)
    }
}
