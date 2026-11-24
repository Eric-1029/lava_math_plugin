// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class MathScalarEvaluatorTest {
    private fun evaluate(vararg inputs: String) = MathScalarEvaluator.evaluate(arrayOf(*inputs), 7, 2000) { false }.results

    @Test fun arithmeticAndIrrationalExponentsAreComputedWithinTheExistingBudget() {
        val results = evaluate("2^(1+1)", "2^sqrt(2)", "2^(2^500)")
        assertEquals(results[0].message, MathValue.integer("4"), results[0].value)
        assertEquals(results[1].message, MathResult.Status.EXACT, results[1].status)
        assertEquals(Math.pow(2.0, kotlin.math.sqrt(2.0)), results[1].approximation.toDouble(), 1e-14)
        assertEquals(MathResult.Status.UNSUPPORTED, results[2].status)
    }

    @Test fun rawLatexAndLargeIntegersRetainExactResultsAndOriginalHashes() {
        val inputs = listOf("\\frac{1}{3}+\\frac{1}{6}", "\\sqrt{8}", "\\sin(\\pi/6)", "\\pi", "\\sqrt{2}", "9007199254740993+1")
        val results = evaluate(*inputs.toTypedArray())
        assertTrue(results.all { it.status == MathResult.Status.EXACT })
        assertEquals(MathValue.rational("1", "2"), results[0].value)
        assertEquals(MathValue.rational("1", "2"), results[2].value)
        assertEquals(MathValue.symbol("Pi"), results[3].value)
        assertEquals(MathValue.integer("9007199254740994"), results[5].value)
        inputs.forEachIndexed { i, input ->
            assertEquals(CurveBatch.hashExpression(input), results[i].inputHash)
            assertEquals(7, results[i].revision.toInt())
        }
    }

    @Test fun fullWidthPunctuationAndDigitsReadAsAsciiAndKeepTheRawHash() {
        val inputs = listOf("（１／３）＋1/6", "\\sqrt｛８｝", "2\u3000*\u30003")
        val results = evaluate(*inputs.toTypedArray())
        assertEquals(results[0].message, MathValue.rational("1", "2"), results[0].value)
        assertEquals(results[1].message, MathResult.Status.EXACT, results[1].status)
        assertEquals(MathValue.integer("6"), results[2].value)
        inputs.forEachIndexed { i, input -> assertEquals(CurveBatch.hashExpression(input), results[i].inputHash) }
        assertEquals(CoreRuntime.ENGINE, results[0].engine)
    }

    @Test fun boundsAndBodiesOfFiniteSumsAreComputedByCore() {
        val results = evaluate("\\sum_{i=1}^{3}{i^2}", "\\sum_{k=\\sqrt{4}}^{4}{\\frac{1}{k}}", "\\sum_{i=4}^{2}{i}")
        results.forEach { assertEquals(it.message, MathResult.Status.EXACT, it.status) }
        assertEquals(MathValue.integer("14"), results[0].value)
        assertEquals(MathValue.rational("13", "12"), results[1].value)
        assertEquals(MathValue.integer("0"), results[2].value)
    }

    @Test fun existingConstantFunctionNamesAndLatexLogBaseAreUnderstood() {
        val results = evaluate("ln(e)", "log(e)", "\\log_{2}{8}", "asin(1)", "floor(3/2)", "ceil(3/2)", "min(2,3)", "max(2,3)", "round(2.5)", "sinh(1)", "cosh(1)", "tanh(1)")
        results.forEach { assertTrue("${it.status}: ${it.message}", it.status == MathResult.Status.EXACT || it.status == MathResult.Status.APPROXIMATE) }
        assertEquals(MathValue.integer("1"), results[0].value)
        assertEquals(MathValue.integer("1"), results[1].value)
        assertEquals(MathValue.integer("3"), results[2].value)
        assertEquals(MathValue.integer("1"), results[4].value)
        assertEquals(MathValue.integer("2"), results[5].value)
        assertEquals(MathValue.integer("2"), results[6].value)
        assertEquals(MathValue.integer("3"), results[7].value)
    }

    @Test fun decimalsScientificNotationAndEulerMultiplicationHaveExplicitSemantics() {
        val results = evaluate("0.1+0.2", "1e-7", "1e2", "16777217.125", "2e")
        results.take(4).forEach { assertEquals(it.message, MathResult.Status.APPROXIMATE, it.status) }
        assertEquals(1e-7, results[1].approximation.toDouble(), 0.0)
        assertEquals(100.0, results[2].approximation.toDouble(), 0.0)
        assertEquals(16777217.125, results[3].approximation.toDouble(), 0.0)
        assertEquals(MathResult.Status.EXACT, results[4].status)
        assertEquals(2 * Math.E, results[4].approximation.toDouble(), 1e-14)
    }

    @Test fun malformedVariableDomainAndUnsupportedFieldsDoNotEraseValidNeighbours() {
        val results = evaluate("\\frac{1}", "x+1", "x=4", "1/0", "sqrt(-1)", "unknown(2)", "", "1e1000000", "\\sum_{i=1}^{2^10000}{i}", "1/2")
        assertEquals(listOf(MathResult.Status.UNSUPPORTED, MathResult.Status.UNSUPPORTED, MathResult.Status.UNSUPPORTED,
            MathResult.Status.UNDEFINED, MathResult.Status.UNDEFINED, MathResult.Status.UNSUPPORTED, MathResult.Status.UNSUPPORTED,
            MathResult.Status.UNSUPPORTED, MathResult.Status.UNSUPPORTED, MathResult.Status.EXACT), results.map { it.status })
        assertEquals(MathValue.rational("1", "2"), results.last().value)
    }

    @Test fun sharedZeroBudgetCancellationAndInputLimitsAreBounded() {
        val zero = MathScalarEvaluator.evaluate(arrayOf("1/2", "3"), 0, 0) { false }
        assertTrue(zero.results.all { it.status == MathResult.Status.TIMEOUT })
        assertThrows(CancellationException::class.java) { MathScalarEvaluator.evaluate(arrayOf("1/2"), 0, 2000) { true } }
        assertThrows(IllegalArgumentException::class.java) { evaluate("1".repeat(2049)) }
        assertEquals(MathResult.Status.UNSUPPORTED, evaluate("(".repeat(33) + "1" + ")".repeat(33)).single().status)
        assertEquals(MathResult.Status.UNSUPPORTED, evaluate("-".repeat(129) + "1").single().status)
        assertEquals(MathValue.rational("1", "2"), evaluate("1/2").single().value)
    }

    @Test fun fractionAndSumGroupingAndRealOddRootsKeepTheirMathematicalMeaning() {
        val results = evaluate("\\frac{2}{3}^2", "2\\sum_{i=1}^{2}{i}", "\\sqrt[3]{-8}", "\\sqrt[2]{-1}")
        assertEquals(MathValue.rational("4", "9"), results[0].value)
        assertEquals(MathValue.integer("6"), results[1].value)
        assertEquals(MathValue.integer("-2"), results[2].value)
        assertEquals(MathResult.Status.UNDEFINED, results[3].status)
    }

    @Test fun decimalSumBoundsAndRootIndicesDoNotSilentlyBecomeExactIntegers() {
        val results = evaluate("\\sum_{i=1.0}^{3}{i}", "\\sqrt[3.0]{-8}", "2^0.5")
        results.forEach { assertEquals(it.message, MathResult.Status.APPROXIMATE, it.status) }
        assertEquals(6.0, results[0].approximation.toDouble(), 0.0)
        assertEquals(-2.0, results[1].approximation.toDouble(), 0.0)
        assertEquals(kotlin.math.sqrt(2.0), results[2].approximation.toDouble(), 1e-14)
    }
}
