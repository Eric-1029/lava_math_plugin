// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.MathResult
import com.lavacrafter.plugin.math.MathValue
import com.lavacrafter.plugin.math.MathValue.Operator
import org.junit.Assert.assertEquals
import org.junit.Test

/** P6-2: exact results come out in the usual simplest form, with the same value. */
class ExactNormalFormTest {
    private fun int(n: Long) = MathValue.integer(n.toString())
    private fun rat(n: Long, d: Long) = MathValue.rational(n.toString(), d.toString())
    private fun sqrt(n: Long) = MathValue.apply(Operator.SQRT, listOf(int(n)))
    private fun times(vararg v: MathValue) = MathValue.apply(Operator.TIMES, v.toList())
    private fun plus(vararg v: MathValue) = MathValue.apply(Operator.PLUS, v.toList())
    private val pi = MathValue.symbol("Pi")

    private fun exact(vararg inputs: String) = MathScalarEvaluator.evaluate(arrayOf(*inputs), 1, 2000) { false }.results.onEach {
        assertEquals(it.message, MathResult.Status.EXACT, it.status)
    }

    /** P6-4: the integer square root used in place of BigInteger.sqrt() (API 33; the plugin runs from API 24). */
    @Test fun integerSquareRootMatchesTheJdkOnLargeValues() {
        val random = java.util.Random(7)
        val values = (0L..300L).map(java.math.BigInteger::valueOf) +
            List(300) { java.math.BigInteger(1 + random.nextInt(660), random) } +
            listOf(java.math.BigInteger.TEN.pow(199), java.math.BigInteger.TEN.pow(200) - java.math.BigInteger.ONE)
        for (n in values) assertEquals(n.toString(), n.sqrt(), ExactNormalForm.isqrt(n))
    }

    @Test fun denominatorsAreRationalized() {
        val r = exact("1/sqrt(2)", "\\frac{1}{1+\\sqrt{2}}", "\\frac{3}{\\sqrt{12}}", "\\frac{1}{\\sqrt{2}+\\sqrt{3}}")
        assertEquals(times(rat(1, 2), sqrt(2)), r[0].value)                 // √2/2
        assertEquals(plus(sqrt(2), int(-1)), r[1].value)                    // √2 − 1
        assertEquals(times(rat(1, 2), sqrt(3)), r[2].value)                 // √3/2
        assertEquals(plus(sqrt(3), times(int(-1), sqrt(2))), r[3].value)    // √3 − √2
    }

    @Test fun simpleNestedRootsAreDenestedAndRadicalsCombined() {
        val r = exact("sqrt(3+2*sqrt(2))", "cos(pi/12)", "sin(pi/5)", "sqrt(2)*sqrt(6)", "(1+sqrt(2))^2")
        assertEquals(plus(int(1), sqrt(2)), r[0].value)                     // 1 + √2
        assertEquals(times(rat(1, 4), plus(sqrt(2), sqrt(6))), r[1].value)  // (√2 + √6)/4
        // Not denestable: the rational content leaves the root, √((5 − √5)/8) = √(10 − 2√5)/4.
        assertEquals(times(rat(1, 4), MathValue.apply(Operator.SQRT, listOf(plus(int(10), times(int(-2), sqrt(5)))))), r[2].value)
        assertEquals(times(int(2), sqrt(3)), r[3].value)
        assertEquals(plus(int(3), times(int(2), sqrt(2))), r[4].value)
        r.forEach { result -> assertEquals(result.approximation!!.toDouble(), result.value.evaluateDouble(), 1e-12) }
    }

    @Test fun aSumOfNegativeTermsTakesItsSignOutside() {
        val r = exact("-5-9*sqrt(2/145)", "-1-sqrt(2)")
        // −(725 + 9√290)/145, −(1 + √2)
        assertEquals(times(rat(-1, 145), plus(int(725), times(int(9), sqrt(290)))), r[0].value)
        assertEquals(times(int(-1), plus(int(1), sqrt(2))), r[1].value)
    }

    @Test fun otherFactorsAndAlreadySimpleValuesAreKept() {
        val r = exact("2*sqrt(2)*pi", "pi^2/6", "\\log_{3}{5}", "sin(pi/7)", "1/3+1/6", "2^100", "sqrt(8)")
        assertEquals(times(int(2), sqrt(2), pi), r[0].value)
        assertEquals("TIMES[RATIONAL(1/6), POWER[SYMBOL(Pi), INTEGER(2)]]", r[1].value.toString())
        assertEquals("TIMES[POWER[LOG[INTEGER(3)], INTEGER(-1)], LOG[INTEGER(5)]]", r[2].value.toString())
        assertEquals("SIN[TIMES[RATIONAL(1/7), SYMBOL(Pi)]]", r[3].value.toString())
        assertEquals(rat(1, 2), r[4].value)
        assertEquals(MathValue.integer("1267650600228229401496703205376"), r[5].value)
        assertEquals(times(int(2), sqrt(2)), r[6].value)
    }
}
