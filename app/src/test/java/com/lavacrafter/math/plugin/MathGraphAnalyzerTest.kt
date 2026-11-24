// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GraphAnalysis
import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.MathValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** P6-3: conditions and removable holes of a raw function in the real domain. */
class MathGraphAnalyzerTest {
    private fun analyze(input: String, variable: String = "x"): GraphAnalysis {
        val result = MathGraphAnalyzer.analyze(input, variable, 4, 2000) { false }
        val bytes = ByteArrayOutputStream().also(result::write).toByteArray()
        return GraphAnalysis.read(ByteArrayInputStream(bytes)).also { it.requireMatches(input, variable, 4) }
    }
    private fun GraphAnalysis.text() = conditions.map { "${it.relation}:${it.bound}" }
    private fun int(n: String) = MathValue.integer(n)

    /** P6-4: the analysis keeps to its budget and stops when superseded, without partial results. */
    @Test fun budgetAndCancellationAreHonoured() {
        val none = MathGraphAnalyzer.analyze("y=(x^2-1)/(x-1)", "x", 1, 0) { false }
        assertEquals(GraphAnalysis.TIMEOUT, none.status)
        assertTrue(none.conditions.isEmpty() && none.holes.isEmpty() && !none.complete)
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            MathGraphAnalyzer.analyze("y=(x^2-1)/(x-1)", "x", 1, 2000) { true }
        }
        // Superseded part-way: the first budget check passes, a later one sees the cancellation.
        var checks = 0
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            MathGraphAnalyzer.analyze("y=\\frac{x+2}{x^2-4}", "x", 1, 2000) { ++checks > 3 }
        }
        // A tight budget ends as TIMEOUT (or finishes in time), never past the budget by much
        // (Core is initialized first: initialization is outside the budget).
        CoreRuntime.initialize()
        val started = System.nanoTime()
        val tight = MathGraphAnalyzer.analyze("y=\\frac{1}{x^4-10x^2+1}+\\frac{x^2-1}{x-1}", "x", 1, 1) { false }
        assertTrue(tight.status == GraphAnalysis.TIMEOUT || tight.status == GraphAnalysis.READY)
        assertTrue((System.nanoTime() - started) / 1_000_000 < 1000)
        // The analyzer is usable afterwards.
        assertEquals(GraphAnalysis.READY, analyze("y=(x^2-1)/(x-1)").status)
    }

    @Test fun aRemovableHoleHasItsExactPointAndCondition() {
        val a = analyze("y=(x^2-1)/(x-1)")
        assertEquals(GraphAnalysis.READY, a.status)
        assertTrue(a.complete)
        assertEquals(listOf("${GraphAnalysis.NOT_EQUAL}:${int("1")}"), a.text())
        assertEquals(GraphAnalysis.Hole(int("1"), int("2"), 1.0, 2.0), a.holes.single())
    }

    @Test fun polesAreConditionsWithoutHoles() {
        val a = analyze("1/(x^2-4)")
        assertTrue(a.complete)
        assertEquals(listOf(-2.0, 2.0), a.conditions.map { it.approximate })
        assertTrue(a.conditions.all { it.relation == GraphAnalysis.NOT_EQUAL })
        assertTrue(a.holes.isEmpty())
        // No real roots: no condition at all.
        assertTrue(analyze("1/(x^2+1)").let { it.complete && it.conditions.isEmpty() })
    }

    @Test fun irrationalHolesAreExact() {
        // (x^2-2)/(x-√2) = x + √2 except at √2.
        val a = analyze("\\frac{x^2-2}{x-\\sqrt{2}}")
        val hole = a.holes.single()
        assertEquals(MathValue.apply(MathValue.Operator.SQRT, listOf(int("2"))), hole.axis)
        assertEquals(MathValue.apply(MathValue.Operator.TIMES, listOf(int("2"), MathValue.apply(MathValue.Operator.SQRT, listOf(int("2"))))), hole.value)
    }

    @Test fun rootsAndLogarithmsGiveBounds() {
        assertEquals(listOf("${GraphAnalysis.GREATER_EQUAL}:${int("2")}"), analyze("sqrt(x-2)").text())
        assertEquals(listOf("${GraphAnalysis.LESS}:${MathValue.rational("3", "2")}"), analyze("ln(3-2x)").text())
        // √x/x: x > 0 from the reciprocal root; x ≠ 0 is implied and not repeated.
        assertEquals(listOf("${GraphAnalysis.GREATER}:${int("0")}"), analyze("sqrt(x)^(-1)").text())
    }

    @Test fun inverseFunctionsUseTheirOwnVariable() {
        val a = analyze("x=1/(y-3)")
        assertEquals("y", a.variable); assertEquals(GraphResult.X_OF_Y, a.orientation)
        assertEquals(3.0, a.conditions.single().approximate, 0.0)
    }

    @Test fun restrictionsItCannotExpressAreMarkedIncomplete() {
        assertFalse(analyze("tan(x)").complete)
        assertFalse(analyze("1/sin(x)").complete)
        assertFalse(analyze("sqrt(x^2-1)").complete)
        // Everywhere defined.
        assertTrue(analyze("y=\\sqrt[3]{x}").let { it.complete && it.conditions.isEmpty() })
        assertTrue(analyze("x^2+sin(x)").let { it.complete && it.conditions.isEmpty() && it.holes.isEmpty() })
    }

    /** Review P6: real roots that Roots writes with i (Cardano) are not dropped while claiming completeness. */
    @Test fun realRootsInCardanoFormAreNotSilentlyDropped() {
        val analysis = analyze("y=\\frac{1}{x^3-3x+1}")
        assertEquals(GraphAnalysis.READY, analysis.status)
        if (analysis.complete) assertEquals(3, analysis.conditions.count { it.relation == GraphAnalysis.NOT_EQUAL })
    }

    /** Review P7: when conditions are cut to MAX_CONDITIONS, every kept hole keeps its x ≠ r condition. */
    @Test fun truncatedConditionsKeepTheConditionsOfKeptHoles() {
        val poles = (1..17).joinToString("+") { "\\frac{1}{x-$it}" }
        val analysis = analyze("y=$poles+\\frac{x^2-400}{x-20}")
        assertEquals(GraphAnalysis.READY, analysis.status)
        assertFalse(analysis.complete)
        assertEquals(GraphAnalysis.MAX_CONDITIONS, analysis.conditions.size)
        assertTrue(analysis.holes.isNotEmpty())
        for (hole in analysis.holes) assertTrue(analysis.conditions.any { it.relation == GraphAnalysis.NOT_EQUAL && it.bound == hole.axis })
    }
}
