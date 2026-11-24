// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.matheclipse.core.eval.EvalEngine
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max

/** The compiled machine-real evaluator gives Core's values (NaN wherever Core's value is not a finite real). */
class MathFastRealTest {
    private val corpus = listOf(
        "y=7", "y=x", "y=x^2", "y=0.5x^2", "y=x^3-2x", "y=\\frac{3}{2}x^2+x", "y=\\pi \\cdot x^2", "y=x^{10}-3x^9+2x^8-x^7+5x^6-x^5+x^4-7x^3+x^2-x+1",
        "y=1/x", "y=\\frac{1}{x^2}", "y=\\frac{x+1}{x^2+1}", "y=\\frac{x^2-1}{x-1}", "y=(x^2-1)/(x-1)", "y=\\frac{x+2}{x^2-4}",
        "y=\\frac{1}{x^4-10x^2+1}+\\frac{x^2-1}{x-1}", "y=(9*x^2-1)/(3*x-1)", "y=(3*x-1)^2/(3*x-1)^2", "y=x^{-3}", "y=x^{0}", "y=0^{x}",
        "y=2^{x}", "y=e^{x}", "y=e^{-\\frac{1}{x^2}}", "y=x^{x}", "y=x^{x^{x^{x^{x}}}}", "y=x^{\\frac{1}{3}}", "y=x^{\\frac{2}{3}}", "y=x^{\\pi}", "y=(-2)^{x}",
        "y=\\sqrt{x}", "y=\\sqrt{16-x^2}", "y=\\sqrt[3]{x}", "y=\\sqrt[4]{x}", "y=\\sqrt{\\left|x\\right|}",
        "y=\\ln(x)", "y=\\log(x)", "y=\\log_{2}(x)", "y=\\ln(x^2+1)", "y=\\ln(\\left|x\\right|)",
        "y=\\sin(x)", "y=\\cos(x)", "y=\\tan(x)", "y=\\sec(x)", "y=\\csc(x)", "y=\\cot(x)", "y=\\sin(x)^2", "y=\\sin(x^2)", "y=\\sin(1/x)", "y=x*\\sin(1/x)",
        "y=\\frac{1}{\\sin(x)}", "y=x \\cdot \\sin(x)", "y=\\sin(\\sin(\\sin(\\sin(\\sin(x)))))",
        "y=\\asin(x)", "y=\\acos(x)", "y=\\atan(x)", "y=\\atan(\\frac{1}{x})", "y=\\sinh(x)", "y=\\cosh(x)", "y=\\tanh(x)",
        "y=\\left|x\\right|", "y=\\left|x^2-4\\right|", "y=floor(x)", "y=\\operatorname{floor}(x)", "y=ceil(x)", "y=round(x)", "y=max(x,0)", "y=min(x,x^2,1)",
        "y=\\frac{\\sin(x^2)}{x}+\\sqrt{\\left|x\\right|}\\cos(3x)-\\ln(x^2+1)",
        "y=\\sin(x)\\cos(x^2)\\tan(x^3)+\\frac{x^5-3x}{x^2-4}+e^{\\sin(x)}",
        "y=\\begin{cases} 1 & -1 \\le x \\le 1 \\end{cases}",
        "y=\\begin{cases} \\frac{1}{x} & x>1 \\\\ x & \\text{otherwise} \\end{cases}",
        "y=\\begin{cases} \\sqrt{16-x^2} & -4 \\le x \\le 4 \\end{cases}",
        "y=\\begin{cases} x^2 & x<0 \\\\ \\sin(x) & x\\ge 0\\end{cases}",
        "y=\\begin{cases} x & x<1 \\\\ x+2 & x \\ge 1 \\end{cases}",
        "x=y^2", "x=1/(y-3)",
    )
    private val points = (-400..400).map { it / 40.0 } + listOf(0.0, -0.0, 1e-9, -1e-9, 1e-3, PI / 2, -PI / 2, PI, 1.5, 2.5, -2.5,
        100.0, -100.0, 1e3, 1e6, -1e6, 1e15, 3.0000001, 1 / 3.0)

    /** A power of a negative base to a non-integer exponent somewhere in the tree, at [x]. */
    private fun complexIntermediate(e: org.matheclipse.core.interfaces.IExpr, v: org.matheclipse.core.interfaces.ISymbol, engine: EvalEngine, x: Double): Boolean {
        if (e !is org.matheclipse.core.interfaces.IAST) return false
        if (e.head() == org.matheclipse.core.expression.S.Power) {
            val base = MathGraphEvaluator.coreEvaluatorFor(e.get(1), v, engine).value(x)
            val exponent = MathGraphEvaluator.coreEvaluatorFor(e.get(2), v, engine).value(x)
            if (base < 0 && exponent.isFinite() && exponent != kotlin.math.floor(exponent)) return true
        }
        return (1 until e.size()).any { complexIntermediate(e.get(it), v, engine, x) }
    }

    @Test fun compiledValuesAreCoresValues() {
        CoreRuntime.initialize()
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            var compared = 0
            val failures = mutableListOf<String>()
            for (input in corpus) {
                val function = runCatching { MathGraphEvaluator.parseFunction(input, "x", engine) }.getOrNull()
                if (function == null) { failures += "$input: not parsed"; continue }
                val fast = FastRealFunction.compile1(function.parsed, function.variable, engine)
                assertNotNull("$input must compile", fast)
                val core = MathGraphEvaluator.coreEvaluatorFor(function.parsed, function.variable, engine)
                for (x in points) {
                    val expected = core.value(x).takeIf(Double::isFinite) ?: Double.NaN
                    val actual = fast!!.value(x)
                    compared++
                    // Core gives a complex value with a negligible imaginary part as real ((-0.5)^π…); the
                    // compiled function has no value there, as the real-domain analysis says.
                    val complex = expected.isFinite() && actual.isNaN() && complexIntermediate(function.parsed, function.variable, engine, x)
                    val same = complex || (expected.isNaN() && actual.isNaN()) || abs(expected - actual) <= 1e-9 * max(1.0, abs(expected))
                    if (!same && failures.size < 40) failures += "$input at $x: core $expected, compiled $actual"
                }
            }
            assertTrue(failures.joinToString("\n"), failures.isEmpty())
            assertTrue(compared > 50_000)
        } finally { EvalEngine.remove() }
    }

    @Test fun compiledIsFasterThanCore() {
        CoreRuntime.initialize()
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            val function = MathGraphEvaluator.parseFunction("y=\\frac{\\sin(x^2)}{x}+\\sqrt{\\left|x\\right|}\\cos(3x)-\\ln(x^2+1)", "x", engine)
            val fast = FastRealFunction.compile1(function.parsed, function.variable, engine)!!
            val core = MathGraphEvaluator.coreEvaluatorFor(function.parsed, function.variable, engine)
            fun time(f: MathGraphEvaluator.RealFunction): Long { val t = System.nanoTime(); var s = 0.0; for (i in 0 until 20_000) s += f.value(i / 997.0); return System.nanoTime() - t + (if (s.isNaN()) 0 else 0) }
            time(fast); time(core)
            val ratio = time(core).toDouble() / time(fast)
            assertTrue("compiled only ${ratio}x faster", ratio > 10)
            assertEquals(core.value(1.25), fast.value(1.25), 1e-12)
        } finally { EvalEngine.remove() }
    }
}
