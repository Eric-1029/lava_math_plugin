// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.*
import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.expression.F
import org.matheclipse.core.expression.S
import org.matheclipse.core.interfaces.*
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException

internal object MathExactEvaluator {
    fun evaluate(expression: String, revision: Long, budgetMillis: Int, canceled: () -> Boolean = { false }): MathResult {
        return evaluate(expression, revision, budgetMillis, false, canceled)
    }
    fun evaluateInput(expression: String, revision: Long, budgetMillis: Int, canceled: () -> Boolean): MathResult {
        return evaluate(expression, revision, budgetMillis, true, canceled)
    }
    private fun evaluate(expression: String, revision: Long, budgetMillis: Int, scalarInput: Boolean, canceled: () -> Boolean): MathResult {
        val hash = CurveBatch.hashExpression(expression)
        fun result(status: MathResult.Status, value: MathValue? = null, approx: String? = null, message: String = "") =
            MathResult(revision, hash, CoreRuntime.ENGINE, status, value, approx, if (approx == null) 0 else 53,
                "real", emptyList(), message.take(256))
        val deadline = System.nanoTime() + budgetMillis.coerceAtLeast(0) * 1_000_000L
        fun checkBudget() {
            if (canceled()) throw CancellationException("Superseded exact request")
            if (System.nanoTime() >= deadline) throw TimeoutException()
        }
        if (budgetMillis == 0) return result(MathResult.Status.TIMEOUT, message = "No computation budget remaining")
        require(expression.length <= (if (scalarInput) MathProtocol.MAX_INPUT_CHARS else MathProtocol.MAX_EXPRESSION_CHARS) && revision >= 0 && budgetMillis in 1..2000)
        try {
            checkBudget(); CoreRuntime.initialize(); checkBudget()
            val engine = EvalEngine(true)
            EvalEngine.set(engine)
            try {
                engine.setIterationLimit(10_000); engine.setRecursionLimit(128); engine.setOutputSizeLimit(16_384)
                engine.setTimeConstrainedMillis(System.currentTimeMillis() + budgetMillis)
                val variable = F.symbol(if (scalarInput) "__constant__" else "x", engine)
                val scalarNormalizer = if (scalarInput) ScalarInput(engine) else null
                val normalized = if (scalarInput) {
                    require(expression.isNotBlank()) { "Empty scalar input" }
                    scalarNormalizer!!.normalizeMathExpression(expression)
                } else expression
                val input = engine.parse(normalized)
                CoreRuntime.validate(input, variable, extended = scalarInput)
                var hasVariable = false; var approximateInput = scalarNormalizer?.approximateInput ?: false
                fun inspect(node: IExpr) {
                    if (node == variable) hasVariable = true
                    if (node.isInexactNumber) approximateInput = true
                    if (node is IAST) for (i in 1 until node.size()) inspect(node.get(i))
                }
                inspect(input); checkBudget()
                if (hasVariable) return result(MathResult.Status.UNEVALUATED, convert(input), message = "Variables retained without conditional simplification")
                CoreRuntime.guardExactPowers(input, allowInexact = scalarInput, engine = if (scalarInput) engine else null)
                // Real domain throughout, as the sampled graph path: a root of a negative number inside the
                // input has no value even when complex arithmetic would make the whole result real.
                if (!hasRealSubterms(engine, input)) return result(MathResult.Status.UNDEFINED, message = "No real value")
                checkBudget()
                val value = engine.evaluate(input)
                checkBudget()
                if (value.isIndeterminate || value.isInfinity || value.isNegativeInfinity || value.isComplexInfinity || value.isComplex || value.isComplexNumeric)
                    return result(MathResult.Status.UNDEFINED, message = "No finite real value")
                val approx = runCatching { engine.evalDouble(value).takeIf { it.isFinite() }?.toString() }.getOrNull()
                // A symbolic complex value (a principal root of a negative number, I*Pi) is not caught
                // above and has no real approximation; in the real domain it has no value.
                if (approx == null && !hasZeroImaginaryPart(engine, value)) return result(MathResult.Status.UNDEFINED, message = "No real value")
                val tree = try { convert(value) } catch (failure: IllegalArgumentException) {
                    if (!scalarInput || approx == null) throw failure
                    checkBudget()
                    return result(MathResult.Status.APPROXIMATE, MathValue.decimalValue(approx), approx,
                        "Core approximation; exact structure is outside result format 1")
                }
                checkBudget()
                if (approximateInput || tree.hasDecimal()) return result(MathResult.Status.APPROXIMATE, tree, approx)
                return result(MathResult.Status.EXACT, ExactNormalForm.normalize(tree), approx)
            } finally { EvalEngine.remove() }
        } catch (failure: CancellationException) { throw failure
        } catch (_: TimeoutException) { return result(MathResult.Status.TIMEOUT, message = "Computation budget exceeded")
        } catch (_: org.matheclipse.core.eval.exception.TimeoutException) { return result(MathResult.Status.TIMEOUT, message = "Core computation budget exceeded")
        } catch (failure: Exception) {
            if (canceled()) throw CancellationException("Superseded exact request")
            if (System.nanoTime() >= deadline) return result(MathResult.Status.TIMEOUT, message = "Computation budget exceeded")
            return result(MathResult.Status.UNSUPPORTED, message = failure.message ?: failure.javaClass.simpleName)
        }
    }
    private val partialHeads = setOf(S.Log, S.ArcSin, S.ArcCos)

    /** Every root, logarithm and inverse sine/cosine in [input] has a real value. */
    internal fun hasRealSubterms(engine: EvalEngine, input: IExpr): Boolean {
        if (input !is IAST) return true
        for (i in 1 until input.size()) if (!hasRealSubterms(engine, input.get(i))) return false
        val partial = input.head() in partialHeads || (input.head() == S.Power && !input.get(2).isInteger)
        if (!partial) return true
        val value = engine.evaluate(input)
        if (value.isIndeterminate || value.isComplexInfinity || value.isComplex || value.isComplexNumeric) return false
        if (runCatching { engine.evalDouble(value).isFinite() }.getOrDefault(false)) return true
        return value.isInfinity || value.isNegativeInfinity || hasZeroImaginaryPart(engine, value)
    }

    /** Exactly when Core can tell, otherwise numerically; an unknown sign of the imaginary part is not real. */
    internal fun hasZeroImaginaryPart(engine: EvalEngine, value: IExpr): Boolean {
        val imaginary = runCatching { engine.evaluate(F.Im(value)) }.getOrNull() ?: return false
        if (imaginary.isZero) return true
        return runCatching { engine.evalDouble(imaginary) == 0.0 }.getOrDefault(false)
    }

    internal fun convert(expr: IExpr): MathValue {
        if (expr is IInteger) return MathValue.integer(expr.toBigNumerator().toString())
        if (expr is IRational) return MathValue.rational(expr.toBigNumerator().toString(), expr.toBigDenominator().toString())
        if (expr.isInexactNumber && expr is IReal) return MathValue.decimalValue(expr.doubleValue().toString())
        if (expr == S.Pi) return MathValue.symbol("Pi")
        if (expr == S.E) return MathValue.symbol("E")
        if (expr.isSymbol && expr.toString() == "x") return MathValue.symbol("x")
        require(expr is IAST) { "Unsupported exact value: $expr" }
        if (expr.head() == S.Power && expr.get(2) is IRational) {
            val exponent = expr.get(2) as IRational
            if (exponent.toBigNumerator() == java.math.BigInteger.ONE && exponent.toBigDenominator() == java.math.BigInteger.valueOf(2))
                return MathValue.apply(MathValue.Operator.SQRT, listOf(convert(expr.get(1))))
        }
        val op = when (expr.head()) {
            S.Plus -> MathValue.Operator.PLUS; S.Times -> MathValue.Operator.TIMES; S.Power -> MathValue.Operator.POWER
            S.Sin -> MathValue.Operator.SIN; S.Cos -> MathValue.Operator.COS; S.Tan -> MathValue.Operator.TAN
            S.Exp -> MathValue.Operator.EXP; S.Log -> MathValue.Operator.LOG; S.Abs -> MathValue.Operator.ABS
            else -> throw IllegalArgumentException("Unsupported result head: ${expr.head()}")
        }
        return MathValue.apply(op, (1 until expr.size()).map { convert(expr.get(it)) })
    }
}
