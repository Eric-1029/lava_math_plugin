// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.MathResult
import com.lavacrafter.plugin.math.MathValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** P6-1: results are real-valued or explicitly Undefined; a complex value is never reported as exact. */
class MathRealDomainTest {
    private fun evaluate(vararg inputs: String) =
        inputs.toList().chunked(16).flatMap { MathScalarEvaluator.evaluate(it.toTypedArray(), 1, 2000) { false }.results }

    @Test fun complexValuesAreUndefinedInTheRealDomain() {
        val inputs = arrayOf("(-8)^(1/3)", "(-8)^(2/3)", "log(-1)", "\\ln(-2)", "asin(2)", "acos(-3/2)", "sqrt(-1)",
            "\\sqrt{-4}", "log(0)", "1/0", "0^0", "sqrt(-2)*sqrt(-2)")
        evaluate(*inputs).forEachIndexed { i, result ->
            assertEquals("${inputs[i]}: ${result.value} ${result.message}", MathResult.Status.UNDEFINED, result.status)
            assertNull(inputs[i], result.value)
            assertEquals("real", result.domain)
        }
    }

    @Test fun realValuesKeepTheirExactStructure() {
        val results = evaluate("(-2)^3", "(-8)^2", "acos(-1)", "10^400", "sin(pi/7)", "\\log_{2}{8}", "abs(-3/4)", "-sqrt(4)")
        results.forEach { assertEquals(it.message, MathResult.Status.EXACT, it.status) }
        assertEquals(MathValue.integer("-8"), results[0].value)
        assertEquals(MathValue.integer("64"), results[1].value)
        assertEquals(MathValue.symbol("Pi"), results[2].value)
        // Exact although no finite double approximation exists.
        assertEquals(MathValue.integer("1" + "0".repeat(400)), results[3].value)
        assertNull(results[3].approximation)
        assertNotNull(results[4].approximation)
        assertEquals(MathValue.integer("3"), results[5].value)
        assertEquals(MathValue.rational("3", "4"), results[6].value)
        assertEquals(MathValue.integer("-2"), results[7].value)
    }
}
