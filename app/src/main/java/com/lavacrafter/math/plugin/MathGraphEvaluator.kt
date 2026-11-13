// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.CurveBatch
import com.lavacrafter.plugin.math.GraphResult
import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.expression.F
import org.matheclipse.core.generic.UnaryNumerical
import org.matheclipse.core.interfaces.IAST
import org.matheclipse.core.interfaces.IExpr
import org.matheclipse.core.interfaces.ISymbol
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import kotlin.math.abs

internal object MathGraphEvaluator {
    fun evaluate(input: String, defaultVariable: String, revision: Long, minAxis: Double, maxAxis: Double,
        minValue: Double, maxValue: Double, domainMin: Double, domainMax: Double, count: Int, budgetMillis: Int,
        canceled: () -> Boolean): GraphResult {
        GraphResult.validateRequest(input, defaultVariable, minAxis, maxAxis, minValue, maxValue, domainMin, domainMax, count, budgetMillis)
        require(revision >= 0)
        val started = System.nanoTime()
        var body = ""
        var variableName = defaultVariable
        var orientation = GraphResult.Y_OF_X
        fun result(status: Int, points: List<CurveBatch.Point> = emptyList()) = GraphResult(revision,
            GraphResult.hashInput(input, defaultVariable), CoreRuntime.ENGINE, status,
            if (status == GraphResult.READY) body else "", variableName, orientation,
            minAxis, maxAxis, minValue, maxValue, domainMin, domainMax, System.nanoTime() - started, points)
        if (canceled()) throw CancellationException("Superseded graph")
        if (budgetMillis == 0) return result(GraphResult.TIMEOUT)
        CoreRuntime.initialize()
        val deadline = System.nanoTime() + budgetMillis * 1_000_000L
        fun checkBudget() {
            if (canceled()) throw CancellationException("Superseded graph")
            if (System.nanoTime() >= deadline) throw TimeoutException()
        }
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            engine.setIterationLimit(10_000); engine.setRecursionLimit(128); engine.setOutputSizeLimit(16_384)
            engine.setTimeConstrainedMillis(System.currentTimeMillis() + budgetMillis)
            val function = parseFunction(input, defaultVariable, engine)
            body = function.body; variableName = function.variableName; orientation = function.orientation
            val variable = function.variable
            val parsed = function.parsed
            checkBudget()
            val evaluator = function.evaluator
            val denominatorBases = linkedSetOf<IExpr>()
            fun containsVariable(node: IExpr): Boolean = node == variable ||
                (node is IAST && (1 until node.size()).any { containsVariable(node.get(it)) })
            fun denominatorFactors(node: IExpr) {
                if (!containsVariable(node)) return
                if (node is IAST && node.head() == org.matheclipse.core.expression.S.Times) {
                    for (i in 1 until node.size()) denominatorFactors(node.get(i))
                } else if (node is IAST && node.head() == org.matheclipse.core.expression.S.Power && !containsVariable(node.get(2))) {
                    denominatorFactors(node.get(1))
                } else denominatorBases += node
            }
            fun collectDenominators(node: IExpr) {
                if (node !is IAST) return
                if (node.head() == org.matheclipse.core.expression.S.Power && !containsVariable(node.get(2)) &&
                    runCatching { engine.evalDouble(node.get(2)) < 0 }.getOrDefault(false)) denominatorFactors(node.get(1))
                for (i in 1 until node.size()) collectDenominators(node.get(i))
            }
            collectDenominators(parsed)
            require(denominatorBases.size <= 16) { "Domain check budget exceeded" }
            val denominators = denominatorBases.map { UnaryNumerical(it, variable, false, false, engine) }
            fun domainValues(axis: Double): List<Double> = denominators.map { checkBudget(); it.value(axis) }
            fun value(axis: Double): Double {
                checkBudget()
                if ((!domainMin.isNaN() && axis < domainMin) || (!domainMax.isNaN() && axis > domainMax)) return Double.NaN
                return evaluator.value(axis).takeIf(Double::isFinite) ?: Double.NaN
            }
            val points = ArrayList<CurveBatch.Point>(count)
            val span = maxValue - minValue
            var previousDomain = emptyList<Double>()
            repeat(count) { index ->
                val axis = if (index == count - 1) maxAxis else minAxis + (maxAxis - minAxis) * index / (count - 1)
                val dependent = value(axis)
                val domain = domainValues(axis)
                val previous = points.lastOrNull()
                var connected = previous != null && previous.y.isFinite() && dependent.isFinite()
                if (connected) connected = domain.indices.all { i ->
                    val before = previousDomain[i]; val after = domain[i]
                    before.isFinite() && after.isFinite() && before != 0.0 && after != 0.0 && ((before < 0) == (after < 0))
                }
                if (connected) {
                    val midpoint = value(previous!!.x + (axis - previous.x) * .5)
                    connected = midpoint.isFinite() && abs(dependent - previous.y) <= span * 1.5 &&
                        abs(midpoint - (previous.y * .5 + dependent * .5)) <= span * .5
                }
                points += CurveBatch.Point(axis, dependent, connected)
                previousDomain = domain
            }
            checkBudget()
            return result(GraphResult.READY, points)
        } catch (cancel: CancellationException) { throw cancel
        } catch (_: TimeoutException) { return result(GraphResult.TIMEOUT)
        } catch (_: org.matheclipse.core.eval.exception.TimeoutException) { return result(GraphResult.TIMEOUT)
        } catch (_: Exception) {
            if (canceled()) throw CancellationException("Superseded graph")
            return result(if (System.nanoTime() >= deadline) GraphResult.TIMEOUT else GraphResult.UNSUPPORTED)
        } finally { EvalEngine.remove() }
    }

    internal class ParsedFunction(val body: String, val variableName: String, val orientation: Int,
        val variable: ISymbol, val parsed: IExpr, val evaluator: UnaryNumerical)

    /** Shared by sampling and solving so both accept exactly the same raw function dialect. */
    internal fun parseFunction(input: String, defaultVariable: String, engine: EvalEngine): ParsedFunction {
        var body = stripDelimiters(CoreRuntime.foldFullWidth(input))
        var variableName = defaultVariable
        var orientation = GraphResult.Y_OF_X
        require(body.isNotBlank())
        // A finite sum has an '=' in its lower bound; only split a supported leading equation.
        val equation = Regex("^(y|x|f\\(x\\)|y\\(x\\)|f\\(y\\)|x\\(y\\))=", RegexOption.IGNORE_CASE)
            .find(body.replace(Regex("\\s+"), ""))
        if (equation != null) {
            val left = body.substringBefore('=').replace(Regex("\\s+"), "").lowercase()
            body = body.substringAfter('=').trim()
            if (left in setOf("x", "f(y)", "x(y)")) {
                variableName = "y"; orientation = GraphResult.X_OF_Y
            } else variableName = "x"
        }
        require(body.isNotBlank())
        val variable = F.symbol(variableName, engine)
        val parsed = engine.parse(ScalarInput(engine).normalizeMathExpression(body, variableName))
        CoreRuntime.validate(parsed, variable, extended = true)
        fun guardConstants(node: IExpr): Boolean {
            val children = if (node is IAST) (1 until node.size()).map { guardConstants(node.get(it)) } else emptyList()
            val hasVariable = node == variable || children.any { it }
            if (!hasVariable) CoreRuntime.guardExactPowers(node, allowInexact = true, engine = engine)
            return hasVariable
        }
        guardConstants(parsed)
        // Keep the unevaluated tree: simplifying first would erase removable domain holes.
        return ParsedFunction(body, variableName, orientation, variable, parsed, UnaryNumerical(parsed, variable, false, false, engine))
    }

    private fun stripDelimiters(input: String): String {
        val text = input.trim()
        return when {
            text.length > 1 && text.startsWith("$") && text.endsWith("$") -> text.substring(1, text.lastIndex).trim()
            (text.startsWith("\\(") && text.endsWith("\\)")) || (text.startsWith("\\[") && text.endsWith("\\]")) ->
                text.substring(2, text.length - 2).trim()
            else -> text
        }
    }
}
