// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.DerivativeEval
import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.MathProtocol
import com.lavacrafter.plugin.math.MathResult
import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.expression.F
import org.matheclipse.core.expression.S
import org.matheclipse.core.interfaces.IAST
import org.matheclipse.core.interfaces.IExpr
import org.matheclipse.core.interfaces.IInteger
import org.matheclipse.core.interfaces.IRational
import org.matheclipse.core.interfaces.ISymbol
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import kotlin.math.abs
import kotlin.math.max

/** `BigInteger.TWO` is API 33: on Android 7–12 it threw NoSuchFieldError and every derivative came back empty. */
private val BigTwo: java.math.BigInteger = java.math.BigInteger.valueOf(2)

/**
 * P7-C2 (math2/8 differentiate): Core's `D` of a raw function, printed back into the function
 * dialect (and checked by parsing it again), with the function's value and slope at each position.
 * Values are exact where Core gives a closed form in result format 1; the real domain is enforced
 * as for typed inputs, so a pole, a corner (|x| at 0) or a vertical tangent (√x at 0) is Undefined.
 */
internal object MathDerivativeEvaluator {
    /** Where the printed derivative is compared with Core's (not at small integers, where poles often are). */
    private val CHECK_POINTS = doubleArrayOf(-2.71, -1.37, -0.43, 0.29, 0.83, 1.61, 3.07)

    fun evaluate(request: DerivativeEval.Request, revision: Long, budgetMillis: Int, canceled: () -> Boolean): DerivativeEval {
        require(revision >= 0 && budgetMillis in 0..2000)
        val started = System.nanoTime()
        val hash = request.hash()
        var variableName = request.defaultVariable
        var orientation = GraphResult.Y_OF_X
        fun failed(status: Int) = DerivativeEval(revision, hash, CoreRuntime.ENGINE, status, variableName, orientation, "",
            System.nanoTime() - started, emptyList())
        if (canceled()) throw CancellationException("Superseded derivative")
        if (budgetMillis == 0) return failed(DerivativeEval.TIMEOUT)
        CoreRuntime.initialize()
        val deadline = System.nanoTime() + budgetMillis * 1_000_000L
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            engine.setIterationLimit(10_000); engine.setRecursionLimit(128); engine.setOutputSizeLimit(16_384)
            engine.setTimeConstrainedMillis(System.currentTimeMillis() + budgetMillis)
            val context = MathGeometryEvaluator.Context(engine, deadline, canceled)
            val function = MathGraphEvaluator.parseFunction(request.input, request.defaultVariable, engine)
            variableName = function.variableName; orientation = function.orientation
            val x = function.variable
            context.check()
            // Real |u| as √(u²): Core has no real derivative of Abs, and u/√(u²) is 0/0 where u = 0 (a corner).
            val derivative = absBack(context.ev(F.D(absAsRoot(function.parsed), x)))
            context.check()
            // Anything Core could not differentiate (Max, a pure Derivative) is outside the dialect.
            CoreRuntime.validate(derivative, x, extended = true)
            val text = runCatching { printChecked(derivative, function, request.defaultVariable, engine, context) }.getOrNull().orEmpty()
            context.check()
            val boundaries = pieceBoundaries(function.parsed)
            val points = request.positions.map { operand ->
                // Approximate per position: a fresh context, so one typed decimal does not taint the others.
                val local = MathGeometryEvaluator.Context(engine, deadline, canceled)
                val position = local.operand(operand)
                fun at(tree: IExpr): IExpr {
                    if (position.isIndeterminate) return S.Indeterminate
                    val substituted = tree.replaceAll(F.Rule(x, position)).orElse(tree)
                    // A piece's terms hold only where it is chosen; the evaluated value is checked below.
                    if (!MathGraphEvaluator.hasPiecewise(tree) && !MathExactEvaluator.hasRealSubterms(engine, substituted)) return S.Indeterminate
                    return substituted
                }
                fun unsupported(message: String) = MathResult(revision, hash, CoreRuntime.ENGINE, MathResult.Status.UNSUPPORTED,
                    null, null, 0, "real", emptyList(), message)
                // This Core does not decide comparisons of machine reals, so no piece would be chosen.
                if (local.approximate && (boundaries.isNotEmpty() || MathGraphEvaluator.hasPiecewise(derivative))) {
                    return@map DerivativeEval.Point(local.result(position, hash, revision), unsupported("Approximate position in a piecewise function"),
                        unsupported("Approximate position in a piecewise function"))
                }
                val value = local.result(at(function.parsed), hash, revision)
                val defined = value.status == MathResult.Status.EXACT || value.status == MathResult.Status.APPROXIMATE
                val onBoundary = defined && boundaries.any { boundary ->
                    runCatching { local.nearZero(boundary.replaceAll(F.Rule(x, position)).orElse(boundary), 0.0) }.getOrDefault(true)
                }
                val slope = when {
                    !defined -> local.result(S.Indeterminate, hash, revision)
                    // Between two pieces the slope needs both one-sided derivatives: not decided here.
                    onBoundary -> unsupported("On a boundary between pieces")
                    else -> local.result(at(derivative), hash, revision)
                }
                DerivativeEval.Point(local.result(position, hash, revision), value, slope)
            }
            context.check()
            return DerivativeEval(revision, hash, CoreRuntime.ENGINE, DerivativeEval.READY, variableName, orientation, text,
                System.nanoTime() - started, points)
        } catch (cancel: CancellationException) { throw cancel
        } catch (_: MathGeometryEvaluator.Exhausted) { return failed(DerivativeEval.TIMEOUT)
        } catch (_: TimeoutException) { return failed(DerivativeEval.TIMEOUT)
        } catch (_: org.matheclipse.core.eval.exception.TimeoutException) { return failed(DerivativeEval.TIMEOUT)
        } catch (_: Exception) {
            if (canceled()) throw CancellationException("Superseded derivative")
            return failed(if (System.nanoTime() >= deadline) DerivativeEval.TIMEOUT else DerivativeEval.UNSUPPORTED)
        } finally { EvalEngine.remove() }
    }

    private fun map(node: IExpr, transform: (IAST, List<IExpr>) -> IExpr?): IExpr {
        if (node !is IAST) return node
        val args = (1 until node.size()).map { map(node.get(it), transform) }
        transform(node, args)?.let { return it }
        val rebuilt = F.ast(node.head(), args.size)
        args.forEach(rebuilt::append)
        return rebuilt
    }

    private fun absAsRoot(node: IExpr): IExpr = map(node) { ast, args ->
        if (ast.head() == S.Abs && args.size == 1) F.Sqrt(F.Sqr(args[0])) else null
    }

    /** (u²)^(k/2) back to |u|^k, so |x| prints as |x| and not as √(x²). */
    private fun absBack(node: IExpr): IExpr = map(node) { ast, args ->
        val inner = args.getOrNull(0)
        val exponent = args.getOrNull(1)
        if (ast.head() == S.Power && args.size == 2 && exponent is IRational && inner is IAST && inner.head() == S.Power &&
            inner.size() == 3 && inner.get(2).isInteger && (inner.get(2) as IInteger).toBigNumerator() == BigTwo &&
            exponent.toBigDenominator() == BigTwo) {
            val k = exponent.toBigNumerator().toInt()
            if (k == 1) F.Abs(inner.get(1)) else F.Power(F.Abs(inner.get(1)), F.ZZ(k.toLong()))
        } else null
    }

    /** lhs − rhs of every comparison in the function's piecewise conditions: zero on a boundary. */
    private fun pieceBoundaries(node: IExpr): List<IExpr> {
        val found = mutableListOf<IExpr>()
        fun visit(n: IExpr, inCondition: Boolean) {
            if (n !is IAST) return
            if (n.head() == S.Piecewise) {
                val rows = n.get(1)
                if (rows is IAST) for (i in 1 until rows.size()) {
                    val row = rows.get(i) as? IAST ?: continue
                    if (row.size() == 3) { visit(row.get(1), false); visit(row.get(2), true) }
                }
                if (n.size() == 3) visit(n.get(2), false)
                return
            }
            if (inCondition && n.head() in setOf(S.Less, S.LessEqual, S.Greater, S.GreaterEqual) && n.size() == 3)
                found.add(F.Subtract(n.get(1), n.get(2)))
            for (i in 1 until n.size()) visit(n.get(i), inCondition)
        }
        visit(node, false)
        return found
    }

    /** The derivative as dialect text, if parsing it again gives the same function. */
    private fun printChecked(derivative: IExpr, function: MathGraphEvaluator.ParsedFunction, defaultVariable: String,
        engine: EvalEngine, context: MathGeometryEvaluator.Context): String? {
        val text = DialectPrinter(function.variable).top(derivative)
        if (text.length > MathProtocol.MAX_INPUT_CHARS - 2) return null
        val left = if (function.orientation == GraphResult.X_OF_Y) "x=" else "y="
        val reparsed = MathGraphEvaluator.parseFunction(left + text, defaultVariable, engine)
        if (reparsed.variableName != function.variableName || reparsed.orientation != function.orientation) return null
        val expected = MathGraphEvaluator.evaluatorFor(derivative, function.variable, engine)
        for (point in CHECK_POINTS) {
            context.check()
            val a = runCatching { expected.value(point) }.getOrDefault(Double.NaN)
            val b = runCatching { reparsed.evaluator.value(point) }.getOrDefault(Double.NaN)
            if (a.isFinite() != b.isFinite()) return null
            if (a.isFinite() && abs(a - b) > 1e-9 * max(1.0, abs(a))) return null
        }
        return text
    }

    /**
     * Core expressions in the raw function dialect (the subset the host preview also shows): `\frac`,
     * `\sqrt`, `^{}`, `\sin(…)`, `\left|…\right|`, `\begin{cases}`. Anything else throws.
     */
    private class DialectPrinter(private val variable: ISymbol) {
        private class Out(val text: String, val precedence: Int, val negative: Boolean = false)
        private companion object {
            const val SUM = 1; const val PRODUCT = 2; const val POWER = 3; const val ATOM = 4
            val FUNCTIONS = mapOf(S.Sin to "\\sin", S.Cos to "\\cos", S.Tan to "\\tan", S.Sec to "\\sec", S.Csc to "\\csc",
                S.Cot to "\\cot", S.ArcSin to "\\asin", S.ArcCos to "\\acos", S.ArcTan to "\\atan", S.Sinh to "\\sinh",
                S.Cosh to "\\cosh", S.Tanh to "\\tanh", S.Floor to "floor", S.Ceiling to "ceil", S.Round to "round")
            val COMPARISONS = mapOf(S.Less to "<", S.LessEqual to "\\le", S.Greater to ">", S.GreaterEqual to "\\ge")
        }

        fun top(expr: IExpr): String {
            if (expr is IAST && expr.head() == S.Piecewise) return cases(expr)
            return print(expr).text
        }

        private fun cases(piecewise: IAST): String {
            val rows = piecewise.get(1) as? IAST ?: throw IllegalArgumentException("Piecewise rows")
            val lines = (1 until rows.size()).map { i ->
                val row = rows.get(i) as? IAST ?: throw IllegalArgumentException("Piecewise row")
                require(row.size() == 3) { "Piecewise row" }
                "${print(row.get(1)).text} & ${condition(row.get(2))}"
            }.toMutableList()
            val default = if (piecewise.size() == 3) piecewise.get(2) else S.Indeterminate
            if (!default.isIndeterminate) lines += "${print(default).text} & \\text{otherwise}"
            return "\\begin{cases} ${lines.joinToString(" \\\\ ")} \\end{cases}"
        }

        private fun condition(expr: IExpr): String {
            require(expr is IAST) { "Condition" }
            if (expr.head() == S.And) return (1 until expr.size()).joinToString(", ") { condition(expr.get(it)) }
            if (expr.head() == S.Inequality) {
                // a, op, b, op, c …
                return (1 until expr.size()).joinToString(" ") { i ->
                    val part = expr.get(i)
                    if (i % 2 == 0) COMPARISONS[part] ?: throw IllegalArgumentException("Comparison") else print(part).text
                }
            }
            val op = COMPARISONS[expr.head()] ?: throw IllegalArgumentException("Comparison")
            require(expr.size() == 3)
            return "${print(expr.get(1)).text} $op ${print(expr.get(2)).text}"
        }

        private fun wrap(out: Out, minimum: Int) = if (out.precedence < minimum) "\\left(${out.text}\\right)" else out.text

        private fun print(expr: IExpr): Out = when {
            expr is IInteger -> expr.toBigNumerator().let { Out(it.toString(), if (it.signum() < 0) SUM else ATOM, it.signum() < 0) }
            expr is IRational -> {
                val p = expr.toBigNumerator(); val q = expr.toBigDenominator()
                if (p.signum() < 0) Out("-\\frac{${p.negate()}}{$q}", SUM, true) else Out("\\frac{$p}{$q}", ATOM)
            }
            expr.isInexactNumber && expr is org.matheclipse.core.interfaces.IReal -> {
                val value = expr.doubleValue()
                require(value.isFinite())
                val text = java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
                Out(text, if (value < 0) SUM else ATOM, value < 0)
            }
            expr == variable -> Out(variable.toString(), ATOM)
            expr == S.Pi -> Out("\\pi", ATOM)
            expr == S.E -> Out("e", ATOM)
            expr is IAST -> apply(expr)
            else -> throw IllegalArgumentException("Unsupported atom: $expr")
        }

        private fun apply(expr: IAST): Out {
            val args = (1 until expr.size()).map { expr.get(it) }
            return when (expr.head()) {
                S.Plus -> {
                    // Core orders constants first ("-2+3*x^2"); the highest terms read first.
                    val terms = args.reversed().map(::print)
                    val text = StringBuilder(terms.first().text)
                    for (term in terms.drop(1)) {
                        if (term.negative) text.append(" - ").append(term.text.removePrefix("-"))
                        else text.append(" + ").append(term.text)
                    }
                    Out(text.toString(), SUM, terms.first().negative)
                }
                S.Times -> product(args)
                S.Power -> power(args[0], args[1])
                S.Log -> if (args.size == 1) Out("\\ln\\left(${print(args[0]).text}\\right)", ATOM)
                    else Out("\\frac{\\ln\\left(${print(args[1]).text}\\right)}{\\ln\\left(${print(args[0]).text}\\right)}", ATOM)
                S.Abs -> Out("\\left|${print(args.single()).text}\\right|", ATOM)
                S.Surd -> {
                    val n = args[1] as? IInteger ?: throw IllegalArgumentException("Root index")
                    Out("\\sqrt[${n.toBigNumerator()}]{${print(args[0]).text}}", ATOM)
                }
                else -> {
                    val name = FUNCTIONS[expr.head()] ?: throw IllegalArgumentException("Unsupported head: ${expr.head()}")
                    Out("$name\\left(${print(args.single()).text}\\right)", ATOM)
                }
            }
        }

        /** Coefficient, numerator factors and denominator factors as one `\frac` (or a plain product). */
        private fun product(args: List<IExpr>): Out {
            var sign = false
            var numeratorCoefficient = java.math.BigInteger.ONE
            var denominatorCoefficient = java.math.BigInteger.ONE
            val numerator = mutableListOf<IExpr>()
            val denominator = mutableListOf<IExpr>()
            for (arg in args) when {
                arg is IInteger -> { numeratorCoefficient = numeratorCoefficient.multiply(arg.toBigNumerator()) }
                arg is IRational -> {
                    numeratorCoefficient = numeratorCoefficient.multiply(arg.toBigNumerator())
                    denominatorCoefficient = denominatorCoefficient.multiply(arg.toBigDenominator())
                }
                arg is IAST && arg.head() == S.Power && arg.size() == 3 && arg.get(2).isNumber && arg.get(2).isNegative ->
                    denominator.add(if (arg.get(2).negate().isOne) arg.get(1) else F.Power(arg.get(1), arg.get(2).negate()))
                else -> numerator.add(arg)
            }
            if (numeratorCoefficient.signum() < 0) { sign = true; numeratorCoefficient = numeratorCoefficient.negate() }
            fun join(coefficient: java.math.BigInteger, factors: List<IExpr>, alone: Boolean): String {
                val bare = alone && factors.size == 1 && coefficient == java.math.BigInteger.ONE
                val printed = factors.map { if (bare) print(it).text else wrap(print(it), PRODUCT) }
                val head = if (coefficient == java.math.BigInteger.ONE && printed.isNotEmpty()) "" else coefficient.toString()
                if (printed.isEmpty()) return head
                // A digit may only stand next to the variable or a bracket: "2x", "2\left(…"; otherwise \cdot.
                val first = printed.first()
                val glue = if (head.isEmpty()) "" else if (first.startsWith(variable.toString()) || first.startsWith("\\left(")) "" else " \\cdot "
                return head + glue + printed.joinToString(" \\cdot ")
            }
            val prefix = if (sign) "-" else ""
            if (denominator.isEmpty() && denominatorCoefficient == java.math.BigInteger.ONE) {
                val text = join(numeratorCoefficient, numerator, alone = false)
                return Out(prefix + text, if (sign) SUM else PRODUCT, sign)
            }
            val top = join(numeratorCoefficient, numerator, alone = true)
            val bottom = join(denominatorCoefficient, denominator, alone = true)
            return Out("$prefix\\frac{$top}{$bottom}", if (sign) SUM else ATOM, sign)
        }

        private fun power(base: IExpr, exponent: IExpr): Out {
            if (exponent.isNumber && exponent.isNegative) return product(listOf(F.Power(base, exponent)))
            if (exponent is IRational && exponent.toBigNumerator() == java.math.BigInteger.ONE &&
                exponent.toBigDenominator() == BigTwo) return Out("\\sqrt{${print(base).text}}", ATOM)
            val shownBase = if (base == S.E) "e" else wrap(print(base), ATOM)
            return Out("$shownBase^{${print(exponent).text}}", POWER)
        }
    }
}
