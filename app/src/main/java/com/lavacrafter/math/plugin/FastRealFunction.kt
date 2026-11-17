// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.expression.S
import org.matheclipse.core.interfaces.IAST
import org.matheclipse.core.interfaces.IExpr
import org.matheclipse.core.interfaces.IInteger
import org.matheclipse.core.interfaces.ISymbol
import kotlin.math.*

/**
 * Machine-real evaluation of a validated function tree, compiled once instead of evaluating the Core
 * expression for every sample (UnaryNumerical runs the full evaluator per value: 50–200 µs on a
 * phone, so a view of a complicated function took up to 0.7 s).
 *
 * Same values as Core's machine evaluation in the real plane: wherever Core's value is not a finite
 * real (a pole, a complex value, 0^0, a root of a negative number, an undecided piece) the value is
 * NaN, and that propagates. Only the heads [CoreRuntime.validate] admits are compiled; anything else
 * returns null from [compile] and the caller keeps Core's evaluator. MathFastRealTest compares the
 * two over a corpus of inputs and points.
 */
internal object FastRealFunction {
    abstract class Node { abstract fun v(x: DoubleArray): Double }

    private fun real(d: Double) = if (d.isFinite()) d else Double.NaN
    /** Core takes a machine real this close to 0 as 0: dividing by it has no value (csc(π) is undefined). */
    private val zero = org.matheclipse.core.basic.Config.DOUBLE_TOLERANCE
    private fun inverse(d: Double) = if (abs(d) < zero) Double.NaN else real(1 / d)

    private class Const(val c: Double) : Node() { override fun v(x: DoubleArray) = c }
    private class Var(val i: Int) : Node() { override fun v(x: DoubleArray) = x[i] }
    private class Sum(val a: Array<Node>) : Node() {
        override fun v(x: DoubleArray): Double { var s = 0.0; for (n in a) s += n.v(x); return real(s) }
    }
    private class Product(val a: Array<Node>) : Node() {
        override fun v(x: DoubleArray): Double { var p = 1.0; for (n in a) p *= n.v(x); return real(p) }
    }
    private class Unary(val a: Node, val f: (Double) -> Double) : Node() {
        override fun v(x: DoubleArray): Double { val u = a.v(x); return if (u.isNaN()) u else real(f(u)) }
    }
    private class Pow(val a: Node, val b: Node) : Node() {
        override fun v(x: DoubleArray): Double {
            val base = a.v(x); val exponent = b.v(x)
            if (base.isNaN() || exponent.isNaN() || (base == 0.0 && exponent <= 0.0) || (exponent < 0 && abs(base) < zero)) return Double.NaN
            return real(base.pow(exponent))
        }
    }
    /** An integer power: exact products for small exponents, as Core does for a real base. */
    private class IntPow(val a: Node, val n: Int) : Node() {
        override fun v(x: DoubleArray): Double {
            val base = a.v(x)
            if (base.isNaN() || (base == 0.0 && n <= 0) || (n < 0 && abs(base) < zero)) return Double.NaN
            return real(base.pow(n))
        }
    }
    private class Root(val a: Node, val n: Int) : Node() {
        override fun v(x: DoubleArray): Double {
            val u = a.v(x)
            if (u.isNaN() || (u < 0 && n % 2 == 0)) return Double.NaN
            return real(if (u < 0) -(-u).pow(1.0 / n) else u.pow(1.0 / n))
        }
    }
    private class Extreme(val a: Array<Node>, val max: Boolean) : Node() {
        override fun v(x: DoubleArray): Double {
            var r = if (max) Double.NEGATIVE_INFINITY else Double.POSITIVE_INFINITY
            for (n in a) { val u = n.v(x); if (u.isNaN()) return u; r = if (max) max(r, u) else min(r, u) }
            return r
        }
    }
    private class Compare(val a: Node, val b: Node, val op: IExpr) : Node() {
        override fun v(x: DoubleArray): Double {
            val l = a.v(x); val r = b.v(x)
            if (l.isNaN() || r.isNaN()) return Double.NaN
            val holds = when (op) { S.Less -> l < r; S.LessEqual -> l <= r; S.Greater -> l > r; else -> l >= r }
            return if (holds) 1.0 else 0.0
        }
    }
    private class All(val a: Array<Node>) : Node() {
        override fun v(x: DoubleArray): Double {
            for (n in a) { val u = n.v(x); if (u.isNaN()) return u; if (u == 0.0) return 0.0 }
            return 1.0
        }
    }
    /** Rows of (value, condition): the first row whose condition holds; a NaN condition is undecided. */
    private class Pieces(val values: Array<Node>, val conditions: Array<Node>, val otherwise: Node) : Node() {
        override fun v(x: DoubleArray): Double {
            for (i in values.indices) {
                val c = conditions[i].v(x)
                if (c.isNaN()) return c
                if (c != 0.0) return values[i].v(x)
            }
            return otherwise.v(x)
        }
    }

    private class Unsupported : Exception(null, null, false, false)

    /** A compiled function of [variables] (in order), or null when [expr] has a node outside the compiled set. */
    fun compile(expr: IExpr, variables: List<ISymbol>, engine: EvalEngine): Node? = try {
        node(expr, variables, engine, 0)
    } catch (_: Unsupported) { null }

    /**
     * The machine value of a constant real expression (a root's closed form), computed by the same
     * nodes instead of Core's evaluation (slow for nested radicals on a phone). NaN where it is not real
     * (a root of a negative number, Core's principal complex value); null when it holds another head.
     */
    fun constant(expr: IExpr, engine: EvalEngine): Double? = try {
        foldConstants.set(false)
        node(expr, emptyList(), engine, 0).v(DoubleArray(0))
    } catch (_: Unsupported) { null } finally { foldConstants.set(true) }

    private val foldConstants = ThreadLocal.withInitial { true }

    fun compile1(expr: IExpr, variable: ISymbol, engine: EvalEngine): MathGraphEvaluator.RealFunction? =
        compile(expr, listOf(variable), engine)?.let { node ->
            val arguments = DoubleArray(1)
            // One evaluation at a time per function (the sampler is single-threaded per request).
            MathGraphEvaluator.RealFunction { x -> arguments[0] = x; node.v(arguments) }
        }

    private fun contains(node: IExpr, variables: List<ISymbol>): Boolean =
        node in variables || (node is IAST && (1 until node.size()).any { contains(node.get(it), variables) })

    private fun node(e: IExpr, vars: List<ISymbol>, engine: EvalEngine, depth: Int): Node {
        if (depth > 64) throw Unsupported()
        val index = vars.indexOf(e)
        if (index >= 0) return Var(index)
        if (!foldConstants.get()) {
            if (e.isNumber) { if (!e.isReal) throw Unsupported(); return Const(real((e as org.matheclipse.core.interfaces.INumber).reDoubleValue())) }
            if (e == S.Pi) return Const(PI)
            if (e == S.E) return Const(E)
            if (e !is IAST) throw Unsupported()
        } else if (!contains(e, vars)) {
            // A constant part: Core's own machine value, once.
            if (e == S.Indeterminate) return Const(Double.NaN)
            if (e == S.True) return Const(1.0)
            if (e == S.False) return Const(0.0)
            if (e.isNumber && !e.isReal) throw Unsupported()
            val value = try { engine.evalDouble(e) } catch (_: Exception) { Double.NaN }
            return Const(real(value))
        }
        if (e !is IAST) throw Unsupported()
        val head = e.head()
        val n = e.size() - 1
        fun arg(i: Int) = node(e.get(i), vars, engine, depth + 1)
        fun args() = Array(n) { arg(it + 1) }
        fun unary(f: (Double) -> Double): Node { if (n != 1) throw Unsupported(); return Unary(arg(1), f) }
        return when (head) {
            S.Plus -> Sum(args())
            S.Times -> Product(args())
            S.Power -> {
                if (n != 2) throw Unsupported()
                val base = e.get(1); val exponent = e.get(2)
                when {
                    base == S.E -> Unary(arg(2), ::exp)
                    exponent is IInteger && exponent.toBigNumerator().bitLength() < 31 -> IntPow(arg(1), exponent.toIntDefault())
                    exponent.isNumber && exponent.isReal && !contains(exponent, vars) &&
                        runCatching { engine.evalDouble(exponent) }.getOrNull() == .5 -> Unary(arg(1)) { if (it < 0) Double.NaN else sqrt(it) }
                    else -> Pow(arg(1), arg(2))
                }
            }
            S.Sqrt -> unary { if (it < 0) Double.NaN else sqrt(it) }
            S.Exp -> unary(::exp)
            S.Log -> when (n) {
                1 -> Unary(arg(1)) { if (it <= 0) Double.NaN else ln(it) }
                2 -> {
                    // Log(b, x) = Log(x)/Log(b).
                    val b = arg(1); val v = arg(2)
                    object : Node() {
                        override fun v(x: DoubleArray): Double {
                            val base = b.v(x); val value = v.v(x)
                            if (!(base > 0) || !(value > 0) || base == 1.0) return Double.NaN
                            return real(ln(value) / ln(base))
                        }
                    }
                }
                else -> throw Unsupported()
            }
            S.Sin -> unary(::sin)
            S.Cos -> unary(::cos)
            S.Tan -> unary(::tan)
            // Core checks a near-zero sine for csc and cot but not a cosine for sec.
            S.Sec -> unary { 1 / cos(it) }
            S.Csc -> unary { inverse(sin(it)) }
            S.Cot -> unary { cos(it) * inverse(sin(it)) }
            S.ArcSin -> unary { if (abs(it) > 1) Double.NaN else asin(it) }
            S.ArcCos -> unary { if (abs(it) > 1) Double.NaN else acos(it) }
            S.ArcTan -> unary(::atan)
            S.Sinh -> unary(::sinh)
            S.Cosh -> unary(::cosh)
            S.Tanh -> unary(::tanh)
            S.Abs -> unary(::abs)
            S.Floor -> unary(::floor)
            S.Ceiling -> unary(::ceil)
            // Core rounds a machine real half to even, as rint does.
            S.Round -> unary(Math::rint)
            S.Min -> Extreme(args(), max = false)
            S.Max -> Extreme(args(), max = true)
            S.Surd -> {
                val index = e.get(2)
                if (n != 2 || index !is IInteger || index.toBigNumerator().bitLength() > 9 || index.toIntDefault() <= 0) throw Unsupported()
                Root(arg(1), index.toIntDefault())
            }
            S.Less, S.LessEqual, S.Greater, S.GreaterEqual -> { if (n != 2) throw Unsupported(); Compare(arg(1), arg(2), head) }
            S.And -> All(args())
            S.Piecewise -> {
                val rows = e.get(1)
                if (n !in 1..2 || rows !is IAST || rows.head() != S.List) throw Unsupported()
                val values = ArrayList<Node>(); val conditions = ArrayList<Node>()
                for (i in 1 until rows.size()) {
                    val row = rows.get(i)
                    if (row !is IAST || row.head() != S.List || row.size() != 3) throw Unsupported()
                    values += node(row.get(1), vars, engine, depth + 2); conditions += node(row.get(2), vars, engine, depth + 2)
                }
                // Without a default, Core's Piecewise is 0 where no row holds; the dialect writes Indeterminate.
                Pieces(values.toTypedArray(), conditions.toTypedArray(), if (n == 2) arg(2) else Const(0.0))
            }
            else -> throw Unsupported()
        }
    }
}
