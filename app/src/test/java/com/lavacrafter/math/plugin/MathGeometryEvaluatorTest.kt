// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GeometryEval
import com.lavacrafter.plugin.math.GeometryEval.Kind
import com.lavacrafter.plugin.math.GeometryEval.Operand
import com.lavacrafter.plugin.math.MathResult
import com.lavacrafter.plugin.math.MathValue
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException

class MathGeometryEvaluatorTest {
    private fun raw(vararg values: String) = values.map(Operand::raw)
    private fun solve(vararg items: GeometryEval.Item, budget: Int = 2000, canceled: () -> Boolean = { false }): List<GeometryEval.Solution> {
        val request = GeometryEval.Request(items.toList())
        val result = MathGeometryEvaluator.evaluate(request, 5, budget, canceled)
        val bytes = ByteArrayOutputStream().also(result::write).toByteArray()
        return GeometryEval.Result.read(ByteArrayInputStream(bytes)).also { it.requireMatches(request, 5) }.solutions
    }
    private fun one(kind: Kind, operands: List<Operand>) = solve(GeometryEval.Item(kind, operands)).single()
        .also { assertEquals("$kind $operands", GeometryEval.READY, it.status) }
    private fun MathResult.text(): String = value.toString()
    private val rational = { n: String, d: String -> MathValue.rational(n, d) }
    private fun sqrt(n: String) = MathValue.apply(MathValue.Operator.SQRT, listOf(MathValue.integer(n)))
    private fun times(vararg values: MathValue) = MathValue.apply(MathValue.Operator.TIMES, values.toList())

    @Test fun aTypedOperandWithoutARealValueGivesNoExactAnswer() {
        // P6-1: sqrt(-2)*sqrt(-2) is -2 only through complex intermediates.
        val solution = solve(GeometryEval.Item(Kind.MIDPOINT, raw("sqrt(-2)*sqrt(-2)", "0", "0", "0"))).single()
        // No candidate (or an Undefined one): never an exact -1.
        assertTrue(solution.candidates.all { candidate -> candidate[0].status == MathResult.Status.UNDEFINED })
    }

    @Test fun fractionsRootsConstantsAndBigIntegersStayExact() {
        val mid = one(Kind.MIDPOINT, raw("1/3", "0", "1", "0")).candidates.single()
        assertEquals(MathResult.Status.EXACT, mid[0].status)
        assertEquals(rational("2", "3"), mid[0].value)
        assertEquals(MathValue.integer("0"), mid[1].value)
        // Integers above 2^53 never pass through a double.
        val big = one(Kind.MIDPOINT, raw("9007199254740993", "0", "9007199254740995", "0")).candidates.single()
        assertEquals(MathValue.integer("9007199254740994"), big[0].value)
        assertEquals(sqrt("2"), one(Kind.LENGTH, raw("0", "0", "1", "1")).candidates.single().single().value)
        assertEquals(MathValue.integer("5"), one(Kind.LENGTH, raw("0", "0", "3", "4")).candidates.single().single().value)
        // r = sqrt(8): diameter 4*sqrt(2), circumference 4*sqrt(2)*Pi, area 8*Pi.
        val circle = one(Kind.CIRCLE_MEASURES, raw("\\sqrt{8}")).candidates.single()
        assertTrue(circle.all { it.status == MathResult.Status.EXACT })
        assertEquals(times(MathValue.integer("4"), sqrt("2")), circle[0].value)
        assertEquals(8 * Math.PI, circle[2].approximation.toDouble(), 1e-12)
        assertTrue(circle[2].text().contains("Pi"))
        // sin(Pi/6) as an operand is the exact 1/2.
        val fromTrig = one(Kind.MIDPOINT, raw("\\sin(\\pi/6)", "0", "\\sin(\\pi/6)", "0")).candidates.single()
        assertEquals(rational("1", "2"), fromTrig[0].value)
    }

    @Test fun constructionsChainThroughExactValues() {
        val center = one(Kind.CIRCLE_3P, raw("0", "0", "2", "0", "0", "2")).candidates.single()
        assertEquals(listOf(MathValue.integer("1"), MathValue.integer("1"), sqrt("2")), center.map { it.value })
        // Feed the exact radius back in: area of a circle of radius sqrt(2) is 2*Pi.
        val area = one(Kind.CIRCLE_MEASURES, listOf(Operand.value(center[2].value))).candidates.single()[2]
        assertEquals(MathResult.Status.EXACT, area.status)
        assertEquals(times(MathValue.integer("2"), MathValue.symbol("Pi")), area.value)
        val rotated = one(Kind.ROTATE, raw("1", "0", "0", "0", "30")).candidates.single()
        assertEquals(MathValue.apply(MathValue.Operator.TIMES, listOf(rational("1", "2"), sqrt("3"))), rotated[0].value)
        assertEquals(rational("1", "2"), rotated[1].value)
        assertEquals(MathValue.integer("45"), one(Kind.ANGLE, raw("0", "0", "1", "1")).candidates.single().single().value)
        // atan2 quadrants: (-1, 1) is 135 degrees, (-1, -1) is -135, straight down is -90.
        assertEquals(MathValue.integer("135"), one(Kind.ANGLE, raw("0", "0", "-1", "1")).candidates.single().single().value)
        assertEquals(MathValue.integer("-135"), one(Kind.ANGLE, raw("0", "0", "-1", "-1")).candidates.single().single().value)
        assertEquals(MathValue.integer("-90"), one(Kind.ANGLE, raw("0", "0", "0", "-3")).candidates.single().single().value)
        val crossings = one(Kind.CIRCLE_CIRCLE, raw("0", "0", "1", "1", "0", "1")).candidates
        assertEquals(2, crossings.size)
        crossings.forEach { assertEquals(rational("1", "2"), it[0].value) }
        assertEquals(setOf(0.8660254037844386, -0.8660254037844386), crossings.map { it[1].approximation.toDouble() }.toSet())
        val line = one(Kind.LINE_CIRCLE, raw("-2", "0", "2", "0", "0", "0", "1")).candidates
        assertEquals(setOf(MathValue.integer("-1"), MathValue.integer("1")), line.map { it[0].value }.toSet())
        assertEquals(listOf(MathValue.integer("1"), MathValue.integer("1")),
            one(Kind.LINE_LINE, raw("0", "0", "2", "2", "0", "2", "2", "0")).candidates.single().map { it.value })
        assertEquals(listOf(rational("1", "2"), rational("1", "2")),
            one(Kind.PROJECT, raw("0", "1", "0", "0", "1", "1")).candidates.single().map { it.value })
        assertEquals(listOf(MathValue.integer("1"), MathValue.integer("0")),
            one(Kind.MIRROR_LINE, raw("0", "1", "0", "0", "1", "1")).candidates.single().map { it.value })
        // A parallel line through (0, 1) of length 4 along y = x: endpoints (-sqrt(2), 1-sqrt(2)) and (sqrt(2), 1+sqrt(2)).
        val parallel = one(Kind.PARALLEL, raw("0", "0", "1", "1", "0", "1", "4")).candidates.single()
        assertTrue(parallel.all { it.status == MathResult.Status.EXACT })
        assertEquals(Math.sqrt(2.0), parallel[2].approximation.toDouble(), 1e-12)
    }

    @Test fun approximationIsExplicitAndNeverGuessed() {
        val approximate = one(Kind.MIDPOINT, listOf(Operand.approximate(0.1), Operand.raw("0"), Operand.raw("1"), Operand.raw("0"))).candidates.single()
        assertTrue(approximate.all { it.status == MathResult.Status.APPROXIMATE })
        assertEquals(0.55, approximate[0].approximation.toDouble(), 1e-15)
        // A decimal literal in a raw input is approximate too.
        assertEquals(MathResult.Status.APPROXIMATE, one(Kind.LENGTH, raw("0", "0", "0.5", "0")).candidates.single().single().status)
        // ArcTan(2) is exact in Core but outside the closed node set: approximate, no invented node.
        val angle = one(Kind.ANGLE, raw("0", "0", "1", "2")).candidates.single().single()
        assertEquals(MathResult.Status.APPROXIMATE, angle.status)
        assertEquals(Math.toDegrees(Math.atan2(2.0, 1.0)), angle.approximation.toDouble(), 1e-12)
        // A radicand too large to factor within budget is approximate rather than a timeout.
        val huge = one(Kind.LENGTH, raw("0", "0", "123456789012345678901", "98765432109876543211")).candidates.single().single()
        assertEquals(MathResult.Status.APPROXIMATE, huge.status)
    }

    @Test fun degenerateCasesFollowTheHostAndFailuresAreExplicit() {
        assertTrue(one(Kind.LINE_LINE, raw("0", "0", "1", "1", "0", "1", "1", "2")).candidates.isEmpty())
        assertTrue(one(Kind.CIRCLE_3P, raw("0", "0", "1", "1", "2", "2")).candidates.isEmpty())
        assertTrue(one(Kind.LINE_CIRCLE, raw("-2", "5", "2", "5", "0", "0", "1")).candidates.isEmpty())
        assertEquals(1, one(Kind.LINE_CIRCLE, raw("-2", "1", "2", "1", "0", "0", "1")).candidates.size)
        // A zero-length reference falls back to the x direction, as the host does.
        assertEquals(listOf("-1", "0", "1", "0"), one(Kind.PARALLEL, raw("3", "3", "3", "3", "0", "0", "2")).candidates.single()
            .map { (it.value.text) })
        assertEquals(MathValue.integer("0"), one(Kind.ANGLE, raw("1", "1", "1", "1")).candidates.single().single().value)
        val failures = solve(GeometryEval.Item(Kind.LENGTH, raw("0", "0", "x+1", "0")), GeometryEval.Item(Kind.LENGTH, raw("0", "0", "1", "0")))
        assertEquals(GeometryEval.UNSUPPORTED, failures[0].status)
        assertEquals(GeometryEval.READY, failures[1].status)
        assertTrue(solve(GeometryEval.Item(Kind.LENGTH, raw("0", "0", "1", "0")), budget = 0).all { it.status == GeometryEval.TIMEOUT })
        assertThrows(CancellationException::class.java) { solve(GeometryEval.Item(Kind.LENGTH, raw("0", "0", "1", "0"))) { true } }
    }
}
