// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.GraphSolve
import com.lavacrafter.plugin.math.MathResult
import com.lavacrafter.plugin.math.MathValue
import com.lavacrafter.plugin.math.SolveEval
import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.expression.F
import org.matheclipse.core.expression.S
import org.matheclipse.core.interfaces.IAST
import org.matheclipse.core.interfaces.IExpr
import org.matheclipse.core.interfaces.IInteger
import org.matheclipse.core.interfaces.ISymbol
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Exact solution sets of zero, extremum and crossing constructions (math2/9 solveExact).
 *
 * Only equations that are rational in the function's variable as written (sums, products and integer
 * powers of the variable, exact constants) are reduced: there the real domain is exactly where no
 * denominator vanishes, so Core's simplification (which would turn (x²−1)/(x−1) into x+1) cannot hide
 * a hole. The equation becomes the numerator of one fraction; every real root of each irreducible
 * factor is found numerically (Aberth–Ehrlich, polished by Newton steps), and for degree ≤ 4 the root's
 * Core `Roots` closed form, where it is written without i, makes it exact. Roots where a denominator of the original vanishes are not
 * solutions and are listed as excluded. Extrema are the critical points where f′ changes sign.
 * Anything else (a transcendental function, an approximate operand) is Unsupported: the host keeps
 * its numerical candidates.
 */
internal object MathSolutionSetEvaluator {
    private const val MAX_DEGREE = 24

    private class Unsupported(message: String) : RuntimeException(message)

    /** A real root: its exact form when it has one, and its machine value. */
    private class Root(val exact: IExpr?, val value: Double)

    fun evaluate(request: SolveEval.Request, revision: Long, budgetMillis: Int, canceled: () -> Boolean): SolveEval {
        require(revision >= 0 && budgetMillis in 0..2000)
        val started = System.nanoTime()
        val hash = request.hash()
        var orientation = GraphResult.Y_OF_X
        fun failed(status: Int) = SolveEval(revision, hash, CoreRuntime.ENGINE, status, orientation, false,
            System.nanoTime() - started, emptyList(), emptyList())
        if (canceled()) throw CancellationException("Superseded solve")
        if (budgetMillis == 0) return failed(SolveEval.TIMEOUT)
        CoreRuntime.initialize()
        val deadline = System.nanoTime() + budgetMillis * 1_000_000L
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            engine.setIterationLimit(20_000); engine.setRecursionLimit(256); engine.setOutputSizeLimit(65_536)
            engine.setTimeConstrainedMillis(System.currentTimeMillis() + budgetMillis)
            val context = MathGeometryEvaluator.Context(engine, deadline, canceled)
            val function = MathGraphEvaluator.parseFunction(request.input, request.defaultVariable, engine)
            orientation = function.orientation
            val a = function.variable
            val yOfX = orientation == GraphResult.Y_OF_X
            if (!rational(function.parsed, a)) throw Unsupported("Not a rational function")
            val operands = request.operands.map(context::operand)
            if (context.approximate) throw Unsupported("Approximate operand")
            // Plane (x, y) to the function's (axis, value).
            fun axisValue(x: IExpr, y: IExpr) = if (yOfX) x to y else y to x
            var single: IExpr? = null
            val denominators = denominatorBases(function.parsed, a).toMutableList()
            val equation: IExpr = when (request.kind) {
                GraphSolve.ZEROS -> function.parsed
                GraphSolve.MINIMA, GraphSolve.MAXIMA -> context.ev(F.D(function.parsed, a))
                GraphSolve.LINE -> {
                    val (a0, v0) = axisValue(operands[0], operands[1])
                    val (a1, v1) = axisValue(operands[2], operands[3])
                    val run = context.ev(F.Subtract(a1, a0))
                    if (run.isZero) {
                        // Parallel to the value axis: the crossing is at the line's axis position.
                        if (context.ev(F.Subtract(v1, v0)).isZero) throw Unsupported("A line without direction")
                        single = context.ev(a0)
                        function.parsed
                    } else F.Subtract(function.parsed, F.Plus(v0, F.Times(F.Subtract(a, a0), F.Divide(F.Subtract(v1, v0), run))))
                }
                GraphSolve.CIRCLE -> {
                    val (ca, cv) = axisValue(operands[0], operands[1])
                    F.Subtract(F.Plus(F.Sqr(F.Subtract(a, ca)), F.Sqr(F.Subtract(function.parsed, cv))), F.Sqr(operands[2]))
                }
                GraphSolve.FUNCTION -> {
                    val other = MathGraphEvaluator.parseFunction(request.secondInput, request.secondVariable, engine)
                    if (other.orientation != orientation || other.variableName != function.variableName) throw Unsupported("Crossed orientations")
                    val second = other.parsed.replaceAll(F.Rule(other.variable, a)).orElse(other.parsed)
                    if (!rational(second, a)) throw Unsupported("Not a rational function")
                    denominators += denominatorBases(second, a)
                    F.Subtract(function.parsed, second)
                }
                else -> throw Unsupported("Unknown kind")
            }
            context.check()
            val tolerance = 1e-9 * max(1.0, max(abs(request.minAxis), abs(request.maxAxis)))
            fun inRange(value: Double) = value >= request.minAxis - tolerance && value <= request.maxAxis + tolerance
            val (found, complete) = if (single != null) {
                val value = context.num(single!!)
                listOf(Root(single, value)) to true
            } else roots(equation, a, context)
            val numerical = FastRealFunction.compile1(equation, a, engine) ?: MathGraphEvaluator.coreEvaluatorFor(equation, a, engine)
            val denominatorValues = denominators.map { FastRealFunction.compile1(it, a, engine) ?: MathGraphEvaluator.coreEvaluatorFor(it, a, engine) }
            fun nearZero(i: Int, root: Root) = abs(denominatorValues[i].value(root.value)).let { it.isNaN() || it <= 1e-9 * max(1.0, abs(root.value)) }
            // Core does not expand a substituted closed form, so a denominator that is zero there may not
            // evaluate to a literal 0: the numerical test (the approximate branch's) decides as well.
            fun excluded(root: Root): Boolean = denominators.indices.any { i ->
                if (root.exact != null) context.ev(denominators[i].replaceAll(F.Rule(a, root.exact)).orElse(denominators[i])).isZero || nearZero(i, root)
                else nearZero(i, root)
            }
            val ranged = found.filter { inRange(it.value) }.sortedBy { it.value }
            val (domain, outside) = ranged.partition { !excluded(it) }
            context.check()
            val kept = if (request.kind == GraphSolve.MINIMA || request.kind == GraphSolve.MAXIMA) {
                // A critical point is an extremum where f′ changes sign: (−, +) a minimum, (+, −) a maximum.
                val stops = (found.map { it.value } + outside.map { it.value }).sorted()
                domain.filter { root ->
                    val r = root.value
                    val gap = stops.filter { it != r }.minOfOrNull { abs(it - r) } ?: Double.POSITIVE_INFINITY
                    val delta = min(1e-3 * max(1.0, abs(r)), gap / 2).coerceAtLeast(1e-12)
                    val left = numerical.value(r - delta); val right = numerical.value(r + delta)
                    if (request.kind == GraphSolve.MINIMA) left < 0 && right > 0 else left > 0 && right < 0
                }
            } else domain
            val valueTree = function.parsed
            val valueNumerical = FastRealFunction.compile1(valueTree, a, engine) ?: MathGraphEvaluator.coreEvaluatorFor(valueTree, a, engine)
            val solutions = ArrayList<SolveEval.Solution>()
            var allListed = complete
            for (root in kept) {
                context.check()
                if (solutions.size == SolveEval.MAX_SOLUTIONS) { allListed = false; break }
                val axis = result(root.exact, root.value, context, hash, revision)
                val value = when {
                    // A zero's value is 0 by definition, also where the root itself is approximate.
                    request.kind == GraphSolve.ZEROS -> context.result(F.C0, hash, revision)
                    root.exact != null -> context.result(valueTree.replaceAll(F.Rule(a, root.exact)).orElse(valueTree), hash, revision)
                    else -> approximate(valueNumerical.value(root.value), context, hash, revision)
                }
                // A root in range and in the domain that cannot be listed leaves the set incomplete.
                if (!value.real()) { allListed = false; continue }
                // A crossing with a line parallel to the value axis is at its axis position exactly.
                val residual = if (single != null) 0.0 else abs(numerical.value(root.value))
                if (!residual.isFinite()) { allListed = false; continue }
                solutions += if (yOfX) SolveEval.Solution(axis, value, residual) else SolveEval.Solution(value, axis, residual)
            }
            val exclusions = outside.take(SolveEval.MAX_EXCLUDED).map { result(it.exact, it.value, context, hash, revision) }
            context.check()
            return SolveEval(revision, hash, CoreRuntime.ENGINE, SolveEval.READY, orientation, allListed,
                System.nanoTime() - started, solutions, exclusions)
        } catch (cancel: CancellationException) { throw cancel
        } catch (_: MathGeometryEvaluator.Exhausted) { return failed(SolveEval.TIMEOUT)
        } catch (_: TimeoutException) { return failed(SolveEval.TIMEOUT)
        } catch (_: org.matheclipse.core.eval.exception.TimeoutException) { return failed(SolveEval.TIMEOUT)
        } catch (_: Exception) {
            if (canceled()) throw CancellationException("Superseded solve")
            return failed(if (System.nanoTime() >= deadline) SolveEval.TIMEOUT else SolveEval.UNSUPPORTED)
        } finally { EvalEngine.remove() }
    }

    private fun MathResult.real() = status == MathResult.Status.EXACT || status == MathResult.Status.APPROXIMATE

    private fun result(exact: IExpr?, value: Double, context: MathGeometryEvaluator.Context, hash: String, revision: Long): MathResult =
        exact?.let { context.result(it, hash, revision).takeIf { r -> r.real() } } ?: approximate(value, context, hash, revision)

    private fun approximate(value: Double, context: MathGeometryEvaluator.Context, hash: String, revision: Long): MathResult {
        if (!value.isFinite()) return MathResult(revision, hash, CoreRuntime.ENGINE, MathResult.Status.UNDEFINED, null, null, 0, "real", emptyList(), "")
        val decimal = value.toString()
        return MathResult(revision, hash, CoreRuntime.ENGINE, MathResult.Status.APPROXIMATE, MathValue.decimalValue(decimal), decimal, 53, "real", emptyList(), "")
    }

    private fun contains(node: IExpr, variable: IExpr): Boolean =
        node == variable || (node is IAST && (1 until node.size()).any { contains(node.get(it), variable) })

    /** Written with i: Core's complex unit is a number (Complex(0, 1)), not only the symbol I. */
    private fun imaginary(node: IExpr): Boolean = node == S.I || node.isComplex || node.isComplexNumeric ||
        (node is IAST && (0 until node.size()).any { imaginary(node.get(it)) })

    private fun inexact(node: IExpr): Boolean = node.isInexactNumber || (node is IAST && (1 until node.size()).any { inexact(node.get(it)) })

    /** Sums, products and integer powers of [variable] with exact constant parts, as written. */
    private fun rational(node: IExpr, variable: ISymbol): Boolean {
        if (!contains(node, variable)) return !inexact(node) && !MathGraphEvaluator.hasPiecewise(node)
        if (node == variable) return true
        if (node !is IAST) return false
        return when (node.head()) {
            S.Plus, S.Times -> (1 until node.size()).all { rational(node.get(it), variable) }
            S.Power -> node.get(2) is IInteger && rational(node.get(1), variable)
            else -> false
        }
    }

    /** Bases of negative powers that contain [variable]: the function is undefined where one vanishes. */
    private fun denominatorBases(node: IExpr, variable: ISymbol): List<IExpr> {
        val bases = linkedSetOf<IExpr>()
        fun visit(n: IExpr) {
            if (n !is IAST) return
            if (n.head() == S.Power && n.get(2).let { it is IInteger && it.isNegative } && contains(n.get(1), variable)) bases += n.get(1)
            for (i in 1 until n.size()) visit(n.get(i))
        }
        visit(node)
        return bases.toList()
    }

    /** Real roots of the numerator of [equation]; false when a factor could not be solved within budget. */
    private fun roots(equation: IExpr, a: ISymbol, context: MathGeometryEvaluator.Context): Pair<List<Root>, Boolean> {
        val numerator = context.ev(F.Numerator(F.Together(equation)))
        if (numerator.isZero) throw Unsupported("Every value is a solution")
        if (!contains(numerator, a)) return emptyList<Root>() to true
        if (inexact(numerator) || context.ev(F.PolynomialQ(numerator, a)) != S.True) throw Unsupported("Not a polynomial equation")
        val degree = context.ev(F.Exponent(numerator, a))
        if (degree !is IInteger || degree.toIntDefault() > MAX_DEGREE) throw Unsupported("Degree exceeds budget")
        val factored = context.ev(F.Factor(numerator))
        val factors = (if (factored is IAST && factored.head() == S.Times) (1 until factored.size()).map { factored.get(it) } else listOf(factored))
            .map { if (it is IAST && it.head() == S.Power && it.get(2) is IInteger) it.get(1) else it }
            .filter { contains(it, a) }
        val roots = ArrayList<Root>()
        var complete = true
        for (factor in factors) {
            context.check()
            val order = (context.ev(F.Exponent(factor, a)) as? IInteger)?.toIntDefault() ?: throw Unsupported("No degree")
            // Every real root numerically (the factor is square-free, so its roots are simple).
            val numeric = realRoots(factor, a, context)
            if (numeric == null) { complete = false; continue }
            // Closed forms (degree ≤ 4) written without i are exact where they are one of those roots;
            // roots written with i (non-real, or Cardano's form of a real root) and higher degrees stay numerical.
            val closed = if (order <= 4) solutions(context.ev(F.Roots(F.Equal(factor, F.C0), a)), a)
                .filter { !imaginary(it) && !inexact(it) } else emptyList()
            val exact = closed.mapNotNull { value -> FastRealFunction.constant(value, context.engine)?.takeIf(Double::isFinite)?.let { Root(value, it) } }
            for (machine in numeric) {
                roots += exact.firstOrNull { abs(it.value - machine) <= 1e-9 * max(1.0, abs(machine)) } ?: Root(null, machine)
            }
        }
        // Distinct irreducible factors have no common root; the same machine value twice is one root.
        return roots.distinctBy { it.value } to complete
    }

    /** Newton steps on [factor] (square-free, so its roots are simple); null where they do not converge to a root. */
    private fun newton(factor: IExpr, a: ISymbol, context: MathGeometryEvaluator.Context): (Double) -> Double? {
        val p = FastRealFunction.compile1(factor, a, context.engine) ?: return { it }
        val dp = FastRealFunction.compile1(context.ev(F.D(factor, a)), a, context.engine) ?: return { it }
        return { start ->
            var x = start
            var converged = false
            for (step in 0 until 80) {
                val value = p.value(x)
                if (value == 0.0) { converged = true; break }
                val slope = dp.value(x)
                if (!slope.isFinite() || slope == 0.0) break
                val next = x - value / slope
                if (!next.isFinite()) break
                val done = abs(next - x) <= 4e-16 * max(1.0, abs(x))
                x = next
                if (done) { converged = true; break }
            }
            x.takeIf { converged && abs(it - start) <= 1e-3 * max(1.0, abs(start)) }
        }
    }

    /** The values in Core's Roots answer: x==a||x==b, or a single x==a. */
    private fun solutions(answer: IExpr, a: ISymbol): List<IExpr> {
        fun equal(node: IExpr): IExpr? = if (node is IAST && node.head() == S.Equal && node.get(1) == a) node.get(2) else null
        if (answer is IAST && answer.head() == S.Or) return (1 until answer.size()).map { equal(answer.get(it)) ?: throw Unsupported("Unexpected roots") }
        equal(answer)?.let { return listOf(it) }
        if (answer == S.False) return emptyList()
        throw Unsupported("Unexpected roots")
    }

    /**
     * The real roots of the square-free polynomial [factor] by Aberth–Ehrlich iteration on its machine
     * coefficients, each polished by Newton steps on the exact polynomial; null when it does not converge.
     */
    private fun realRoots(factor: IExpr, a: ISymbol, context: MathGeometryEvaluator.Context): List<Double>? {
        val list = context.ev(F.CoefficientList(factor, a))
        if (list !is IAST || list.head() != S.List) return null
        val c = (1 until list.size()).map { FastRealFunction.constant(list.get(it), context.engine) ?: return null }
        if (c.any { !it.isFinite() } || c.last() == 0.0) return null
        val n = c.size - 1
        if (n == 1) return listOf(-c[0] / c[1])
        val lead = c.last()
        val p = DoubleArray(n + 1) { c[it] / lead }
        // Initial guesses on a circle of the Cauchy bound, off the real axis.
        val bound = 1 + (0 until n).maxOf { abs(p[it]) }
        val re = DoubleArray(n) { k -> bound * kotlin.math.cos(2 * Math.PI * k / n + .4) }
        val im = DoubleArray(n) { k -> bound * kotlin.math.sin(2 * Math.PI * k / n + .4) }
        var converged = false
        for (iteration in 0 until 500) {
            context.check()
            var largest = 0.0
            for (k in 0 until n) {
                // p(z) and p'(z) by Horner, in complex arithmetic.
                var pr = 1.0; var pi = 0.0; var dr = 0.0; var di = 0.0
                for (i in n - 1 downTo 0) {
                    val ndr = dr * re[k] - di * im[k] + pr; val ndi = dr * im[k] + di * re[k] + pi
                    dr = ndr; di = ndi
                    val npr = pr * re[k] - pi * im[k] + p[i]; val npi = pr * im[k] + pi * re[k]
                    pr = npr; pi = npi
                }
                val dd = dr * dr + di * di
                if (dd == 0.0) continue
                // ratio = p / p'
                val rr = (pr * dr + pi * di) / dd; val ri = (pi * dr - pr * di) / dd
                // sum of 1 / (z_k − z_j)
                var sr = 0.0; var si = 0.0
                for (j in 0 until n) if (j != k) {
                    val xr = re[k] - re[j]; val xi = im[k] - im[j]; val xx = xr * xr + xi * xi
                    if (xx != 0.0) { sr += xr / xx; si -= xi / xx }
                }
                // w = ratio / (1 − ratio · sum)
                val denr = 1 - (rr * sr - ri * si); val deni = -(rr * si + ri * sr)
                val den = denr * denr + deni * deni
                if (den == 0.0) continue
                val wr = (rr * denr + ri * deni) / den; val wi = (ri * denr - rr * deni) / den
                re[k] -= wr; im[k] -= wi
                largest = max(largest, kotlin.math.hypot(wr, wi) / max(1.0, kotlin.math.hypot(re[k], im[k])))
            }
            if (largest <= 1e-14) { converged = true; break }
        }
        if (!converged) return null
        val polish = newton(factor, a, context)
        val found = ArrayList<Double>()
        for (k in 0 until n) {
            if (abs(im[k]) > 1e-7 * max(1.0, abs(re[k]))) continue
            val root = polish(re[k]) ?: return null
            if (found.none { abs(it - root) <= 1e-12 * max(1.0, abs(root)) }) found += root
        }
        return found
    }
}
