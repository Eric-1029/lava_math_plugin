// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.*
import org.junit.Assert.*
import org.junit.Test

class MathExactEvaluatorTest {
    @Test fun exactValuesUseCoreWithoutDoubleRoundtrip() {
        val cases = listOf("1/3+1/6" to MathValue.rational("1", "2"),
            "sin(Pi/6)" to MathValue.rational("1", "2"), "9007199254740993+1" to MathValue.integer("9007199254740994"),
            "Pi" to MathValue.symbol("Pi"), "sqrt(2)" to MathValue.apply(MathValue.Operator.SQRT, listOf(MathValue.integer("2"))),
            "sqrt(8)" to MathValue.apply(MathValue.Operator.TIMES, listOf(MathValue.integer("2"), MathValue.apply(MathValue.Operator.SQRT, listOf(MathValue.integer("2"))))))
        for ((input, expected) in cases) {
            val result = MathExactEvaluator.evaluate(input, 3, 2000)
            assertEquals("$input: ${result.message}", MathResult.Status.EXACT, result.status)
            assertEquals(input, expected, result.value)
        }
    }
    @Test fun statusesKeepApproximationUndefinedUnsupportedAndUnevaluatedDistinct() {
        assertEquals(MathResult.Status.APPROXIMATE, MathExactEvaluator.evaluate("0.1+0.2", 0, 2000).status)
        assertEquals(MathResult.Status.UNDEFINED, MathExactEvaluator.evaluate("1/0", 0, 2000).status)
        assertEquals(MathResult.Status.UNDEFINED, MathExactEvaluator.evaluate("sqrt(-1)", 0, 2000).status)
        assertEquals(MathResult.Status.UNSUPPORTED, MathExactEvaluator.evaluate("unknown(x)", 0, 2000).status)
        assertEquals(MathResult.Status.UNSUPPORTED, MathExactEvaluator.evaluate("x=4", 0, 2000).status)
        assertEquals(MathResult.Status.UNSUPPORTED, MathExactEvaluator.evaluate("2^1000", 0, 2000).status)
        assertEquals(MathResult.Status.UNSUPPORTED, MathExactEvaluator.evaluate("((2^500)^500)^500", 0, 2000).status)
        assertEquals(MathResult.Status.UNEVALUATED, MathExactEvaluator.evaluate("(x^2-1)/(x-1)", 0, 2000).status)
        assertEquals(MathResult.Status.TIMEOUT, MathExactEvaluator.evaluate("1/2", 0, 0).status)
        assertEquals(MathResult.Status.EXACT, MathExactEvaluator.evaluate("1/2", 0, 2000).status)
    }
}
