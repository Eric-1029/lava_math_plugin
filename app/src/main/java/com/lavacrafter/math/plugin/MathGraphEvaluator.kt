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
                // A denominator inside one piece applies only where that piece is chosen; the sampler's
                // continuity check finds its poles.
                if (node.head() == org.matheclipse.core.expression.S.Piecewise) return
                if (node.head() == org.matheclipse.core.expression.S.Power && !containsVariable(node.get(2)) &&
                    runCatching { engine.evalDouble(node.get(2)) < 0 }.getOrDefault(false)) denominatorFactors(node.get(1))
                for (i in 1 until node.size()) collectDenominators(node.get(i))
            }
            collectDenominators(parsed)
            require(denominatorBases.size <= 16) { "Domain check budget exceeded" }
            val denominators = denominatorBases.map { evaluatorFor(it, variable, engine) }
            fun domainValues(axis: Double): List<Double> = denominators.map { checkBudget(); it.value(axis) }
            fun value(axis: Double): Double {
                checkBudget()
                if ((!domainMin.isNaN() && axis < domainMin) || (!domainMax.isNaN() && axis > domainMax)) return Double.NaN
                return evaluator.value(axis).takeIf(Double::isFinite) ?: Double.NaN
            }
            // P7-A: positions chosen where they matter on screen (same count as requested); the
            // denominator guard still breaks a connection where a denominator is zero or changes sign.
            val forced = listOf(domainMin, domainMax).filter { !it.isNaN() }
            val sampled = AdaptiveSampler(::value, minAxis, maxAxis, minValue, maxValue, count, forced).sample()
            val points = ArrayList<CurveBatch.Point>(count)
            var previousDomain = emptyList<Double>()
            for (point in sampled) {
                val domain = domainValues(point.x)
                val connected = point.connected && domain.indices.all { i ->
                    val before = previousDomain[i]; val after = domain[i]
                    before.isFinite() && after.isFinite() && before != 0.0 && after != 0.0 && ((before < 0) == (after < 0))
                }
                points += CurveBatch.Point(point.x, point.y, connected)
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

    internal fun interface RealFunction { fun value(x: Double): Double }

    internal class ParsedFunction(val body: String, val variableName: String, val orientation: Int,
        val variable: ISymbol, val parsed: IExpr, val evaluator: RealFunction)

    internal fun hasPiecewise(node: IExpr): Boolean =
        node is IAST && (node.head() == org.matheclipse.core.expression.S.Piecewise || (1 until node.size()).any { hasPiecewise(node.get(it)) })

    /**
     * UnaryNumerical, except for piecewise functions: this Core does not decide a comparison of
     * machine reals (`-2.0<1` stays unevaluated), so Piecewise would never choose a row. The engine's
     * double evaluator decides them; where no row holds (the Indeterminate default) the value is NaN.
     */
    internal fun evaluatorFor(parsed: IExpr, variable: ISymbol, engine: EvalEngine): RealFunction =
        FastRealFunction.compile1(parsed, variable, engine) ?: coreEvaluatorFor(parsed, variable, engine)

    /** Core's own machine evaluation (the reference [FastRealFunction] matches; its fallback). */
    internal fun coreEvaluatorFor(parsed: IExpr, variable: ISymbol, engine: EvalEngine): RealFunction {
        if (!hasPiecewise(parsed)) return UnaryNumerical(parsed, variable, false, false, engine).let { u -> RealFunction { u.value(it) } }
        return RealFunction { x ->
            try { engine.evalDouble(parsed.replaceAll(F.Rule(variable, F.num(x))).orElse(parsed)) }
            catch (_: org.matheclipse.core.eval.exception.ArgumentTypeException) { Double.NaN }
        }
    }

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
        return ParsedFunction(body, variableName, orientation, variable, parsed, evaluatorFor(parsed, variable, engine))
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
