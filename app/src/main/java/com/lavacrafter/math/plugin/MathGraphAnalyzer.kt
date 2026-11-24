// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GraphAnalysis
import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.MathProtocol
import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.expression.F
import org.matheclipse.core.expression.S
import org.matheclipse.core.interfaces.IAST
import org.matheclipse.core.interfaces.IExpr
import java.util.concurrent.CancellationException
import kotlin.math.abs
import kotlin.math.max
import java.util.concurrent.TimeoutException

/**
 * P6-3: the real domain of a raw function and its removable holes, from the unevaluated Core tree.
 * Denominators give x ≠ r for their real roots (polynomial numerators up to degree 4); square roots,
 * other non-integer powers and logarithms of linear arguments give one-sided bounds. A root where the
 * cancelled form (Together, Cancel) is finite and real is a removable hole with that exact value.
 * Restrictions it cannot express (trigonometric denominators, nonlinear radicands) clear [complete].
 */
internal object MathGraphAnalyzer {
    private const val MAX_DEGREE = 4

    fun analyze(input: String, defaultVariable: String, revision: Long, budgetMillis: Int, canceled: () -> Boolean): GraphAnalysis {
        require(input.isNotEmpty() && input.length <= MathProtocol.MAX_INPUT_CHARS && revision >= 0 && budgetMillis in 0..2000)
        require(defaultVariable == "x" || defaultVariable == "y")
        val started = System.nanoTime()
        var variableName = defaultVariable
        var orientation = GraphResult.Y_OF_X
        fun result(status: Int, complete: Boolean = false, conditions: List<GraphAnalysis.Condition> = emptyList(),
            holes: List<GraphAnalysis.Hole> = emptyList()) = GraphAnalysis(revision, GraphResult.hashInput(input, defaultVariable),
            CoreRuntime.ENGINE, status, variableName, orientation, complete, System.nanoTime() - started, conditions, holes)
        if (canceled()) throw CancellationException("Superseded analysis")
        if (budgetMillis == 0) return result(GraphAnalysis.TIMEOUT)
        CoreRuntime.initialize()
        val deadline = System.nanoTime() + budgetMillis * 1_000_000L
        fun checkBudget() {
            if (canceled()) throw CancellationException("Superseded analysis")
            if (System.nanoTime() >= deadline) throw TimeoutException()
        }
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            engine.setIterationLimit(10_000); engine.setRecursionLimit(128); engine.setOutputSizeLimit(16_384)
            engine.setTimeConstrainedMillis(System.currentTimeMillis() + budgetMillis)
            val function = MathGraphEvaluator.parseFunction(input, defaultVariable, engine)
            variableName = function.variableName; orientation = function.orientation
            val x = function.variable
            checkBudget()

            var complete = true
            val excluded = mutableListOf<IExpr>()
            val bounds = mutableListOf<Pair<Int, IExpr>>()
            fun ev(expr: IExpr): IExpr { checkBudget(); return engine.evaluate(expr).also { checkBudget() } }
            fun depends(node: IExpr): Boolean = node == x || (node is IAST && (1 until node.size()).any { depends(node.get(it)) })
            fun num(expr: IExpr): Double? = runCatching { engine.evalDouble(expr) }.getOrNull()?.takeIf(Double::isFinite)

            fun negligibleImaginaryPart(root: IExpr): Boolean {
                val im = num(F.Im(root)) ?: return true
                val re = num(F.Re(root)) ?: return true
                return abs(im) <= 1e-9 * max(1.0, abs(re))
            }

            /** Real roots of g, or null when they cannot all be found exactly. */
            fun realRoots(g: IExpr): List<IExpr>? {
                val numerator = ev(F.unaryAST1(S.Numerator, ev(F.unaryAST1(S.Together, g))))
                if (!ev(F.binaryAST2(S.PolynomialQ, numerator, x)).isTrue) return null
                val degree = num(ev(F.binaryAST2(S.Exponent, numerator, x)))?.toInt() ?: -1
                if (degree < 1 || degree > MAX_DEGREE) return if (degree == 0) emptyList() else null
                val roots = ev(F.binaryAST2(S.Roots, F.binaryAST2(S.Equal, numerator, F.C0), x))
                val equations = when {
                    roots.isFalse -> return emptyList()
                    roots is IAST && roots.head() == S.Or -> (1 until roots.size()).map { roots.get(it) }
                    else -> listOf(roots)
                }
                return equations.mapNotNull { equation ->
                    if (equation !is IAST || equation.head() != S.Equal || equation.get(1) != x) return null
                    val root = equation.get(2)
                    if (depends(root)) return null
                    // Complex roots are not in the real domain. A real root in Cardano form keeps an imaginary
                    // part that is only numerical noise: not provably real, it makes the analysis incomplete.
                    if (MathExactEvaluator.hasZeroImaginaryPart(engine, root)) root
                    else if (negligibleImaginaryPart(root)) return null
                    else null
                }
            }

            /** a·x + b with numeric a ≠ 0: the bound −b/a and the sign of a. */
            fun linear(g: IExpr): Pair<IExpr, Int>? {
                val coefficients = ev(F.binaryAST2(S.CoefficientList, g, x))
                if (coefficients !is IAST || coefficients.size() != 3) return null
                val b = coefficients.get(1); val a = coefficients.get(2)
                val sign = num(a)?.let { if (it > 0) 1 else if (it < 0) -1 else 0 } ?: return null
                if (sign == 0 || depends(a) || depends(b)) return null
                return ev(F.Times(F.CN1, b, F.Power(a, F.CN1))) to sign
            }

            fun positive(g: IExpr, strict: Boolean) {
                val (bound, sign) = linear(g) ?: run { complete = false; return }
                bounds += when {
                    sign > 0 -> (if (strict) GraphAnalysis.GREATER else GraphAnalysis.GREATER_EQUAL) to bound
                    else -> (if (strict) GraphAnalysis.LESS else GraphAnalysis.LESS_EQUAL) to bound
                }
            }

            fun visit(node: IExpr) {
                if (node !is IAST) return
                // A piece's restrictions hold only where its condition does: not expressed (P7-A).
                if (node.head() == S.Piecewise) { complete = false; return }
                for (i in 1 until node.size()) visit(node.get(i))
                if (!depends(node)) return
                when (node.head()) {
                    S.Power -> {
                        val base = node.get(1); val exponent = node.get(2)
                        if (depends(exponent)) { if (depends(base) || (num(base) ?: -1.0) <= 0) complete = false; return }
                        val e = num(exponent) ?: run { complete = false; return }
                        val integer = exponent.isInteger
                        if (!integer) positive(base, strict = e < 0)
                        else if (e < 0) excluded += realRoots(base) ?: run { complete = false; emptyList() }
                    }
                    S.Sqrt -> positive(node.get(1), strict = false)
                    // An odd-order real root (\\sqrt[3]{x}) is defined everywhere; an even one needs a non-negative radicand.
                    S.Surd -> if ((num(node.get(2))?.toInt() ?: 0) % 2 == 0) positive(node.get(1), strict = false)
                    S.Log -> if (node.size() == 2) positive(node.get(1), strict = true) else {
                        if (depends(node.get(1))) complete = false
                        positive(node.get(2), strict = true)
                    }
                    S.Plus, S.Times, S.Sin, S.Cos, S.Exp, S.Abs, S.ArcTan, S.Sinh, S.Cosh, S.Tanh -> Unit
                    else -> complete = false
                }
            }
            visit(function.parsed)

            // Bounds hold for the listed values; an excluded root outside them is already excluded.
            fun satisfies(value: Double): Boolean = bounds.all { (relation, bound) ->
                val b = num(bound) ?: return@all true
                when (relation) {
                    GraphAnalysis.GREATER -> value > b; GraphAnalysis.GREATER_EQUAL -> value >= b
                    GraphAnalysis.LESS -> value < b; else -> value <= b
                }
            }
            val conditions = mutableListOf<GraphAnalysis.Condition>()
            fun exact(value: IExpr) = runCatching { ExactNormalForm.normalize(MathExactEvaluator.convert(value)) }.getOrNull()
                ?.takeIf { !it.hasDecimal() }
            for ((relation, bound) in bounds.distinctBy { it.first to it.second.toString() }) {
                val approx = num(bound); val value = exact(bound)
                if (approx == null || value == null) { complete = false; continue }
                conditions += GraphAnalysis.Condition(relation, value, approx)
            }
            val roots = excluded.distinctBy { it.toString() }.mapNotNull { root -> num(root)?.let { root to it } }
                .filter { (_, approx) -> satisfies(approx) }.sortedBy { it.second }
            val cancelled = ev(F.unaryAST1(S.Cancel, ev(F.unaryAST1(S.Together, function.parsed))))
            val holes = mutableListOf<GraphAnalysis.Hole>()
            for ((root, approx) in roots) {
                val value = exact(root) ?: run { complete = false; null } ?: continue
                conditions += GraphAnalysis.Condition(GraphAnalysis.NOT_EQUAL, value, approx)
                // Substituted in Java: ReplaceAll is not among the initialized Core functions.
                val limit = ev(cancelled.replaceAll(F.Rule(x, root)).orElse(cancelled))
                val limitApprox = num(limit)
                if (limitApprox != null && MathExactEvaluator.hasZeroImaginaryPart(engine, limit)) {
                    exact(limit)?.let { holes += GraphAnalysis.Hole(value, it, approx, limitApprox) }
                }
            }
            if (conditions.size > GraphAnalysis.MAX_CONDITIONS || holes.size > GraphAnalysis.MAX_HOLES) {
                complete = false
            }
            checkBudget()
            // Every kept hole keeps its x ≠ r condition; the other conditions fill the rest in order.
            val keptHoles = holes.take(GraphAnalysis.MAX_HOLES)
            val holeConditions = conditions.filter { c -> c.relation == GraphAnalysis.NOT_EQUAL && keptHoles.any { it.axis == c.bound } }
            val keptConditions = (holeConditions + (conditions - holeConditions.toSet()).sortedBy { it.approximate }
                .take((GraphAnalysis.MAX_CONDITIONS - holeConditions.size).coerceAtLeast(0)))
                .take(GraphAnalysis.MAX_CONDITIONS).sortedBy { it.approximate }
            return result(GraphAnalysis.READY, complete, keptConditions, keptHoles)
        } catch (cancel: CancellationException) { throw cancel
        } catch (_: TimeoutException) { return result(GraphAnalysis.TIMEOUT)
        } catch (_: org.matheclipse.core.eval.exception.TimeoutException) { return result(GraphAnalysis.TIMEOUT)
        } catch (_: Exception) {
            if (canceled()) throw CancellationException("Superseded analysis")
            return result(if (System.nanoTime() >= deadline) GraphAnalysis.TIMEOUT else GraphAnalysis.UNSUPPORTED)
        } finally { EvalEngine.remove() }
    }
}
