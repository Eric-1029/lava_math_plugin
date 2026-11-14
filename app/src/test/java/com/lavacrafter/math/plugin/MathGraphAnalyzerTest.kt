package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GraphAnalysis
import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.MathValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
