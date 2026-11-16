// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.GeometryEval
import com.lavacrafter.plugin.math.GeometryEval.Kind
import com.lavacrafter.plugin.math.MathResult
import com.lavacrafter.plugin.math.MathValue
import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.expression.F
import org.matheclipse.core.expression.S
import org.matheclipse.core.interfaces.IExpr
import org.matheclipse.core.interfaces.IRational
import java.math.BigInteger
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import kotlin.math.abs
import kotlin.math.max

/**
 * Exact constructions and measurements (math2/5 evaluateGeometry). Each kind follows the host's
 * own geometric definition, including its degenerate fallbacks, so an exact answer always describes
 * the same object the host draws. Any approximate operand, or a radicand too large to factor within
 * budget, makes the affected outputs explicitly Approximate; nothing is guessed into an exact number.
 */
internal object MathGeometryEvaluator {
    private const val GEOMETRY_EPSILON = 1e-9
    private const val INTERSECTION_EPSILON = 1e-12
    private const val MAX_EXACT_RADICAND_DIGITS = 24

    internal class Exhausted : RuntimeException()

    fun evaluate(request: GeometryEval.Request, revision: Long, budgetMillis: Int, canceled: () -> Boolean): GeometryEval.Result {
        require(revision >= 0 && budgetMillis in 0..2000)
        if (canceled()) throw CancellationException("Superseded geometry")
        if (budgetMillis > 0) CoreRuntime.initialize()
        val deadline = System.nanoTime() + budgetMillis * 1_000_000L
        val solutions = request.items.map { item ->
            if (canceled()) throw CancellationException("Superseded geometry")
            if (budgetMillis == 0 || System.nanoTime() >= deadline) GeometryEval.Solution(item.hash(), GeometryEval.TIMEOUT, emptyList())
            else solve(item, revision, deadline, canceled)
        }
        return GeometryEval.Result(revision, CoreRuntime.ENGINE, solutions)
    }

    private fun solve(item: GeometryEval.Item, revision: Long, deadline: Long, canceled: () -> Boolean): GeometryEval.Solution {
        val hash = item.hash()
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            engine.setIterationLimit(10_000); engine.setRecursionLimit(128); engine.setOutputSizeLimit(16_384)
            engine.setTimeConstrainedMillis(System.currentTimeMillis() + max(1L, (deadline - System.nanoTime()) / 1_000_000L))
            val context = Context(engine, deadline, canceled)
            val operands = item.operands.map(context::operand)
            val candidates = construct(item.kind, operands, context)
            val outputs = candidates.mapNotNull { candidate ->
                val results = candidate.map { context.result(it, hash, revision) }
                // A candidate with no real value (complex root) is not a crossing.
                results.takeIf { list -> list.none { it.status == MathResult.Status.UNDEFINED } }
            }
            context.check()
            return GeometryEval.Solution(hash, GeometryEval.READY, outputs.take(item.kind.maxCandidates))
        } catch (cancel: CancellationException) { throw cancel
        } catch (_: Exhausted) { return GeometryEval.Solution(hash, GeometryEval.TIMEOUT, emptyList())
        } catch (_: TimeoutException) { return GeometryEval.Solution(hash, GeometryEval.TIMEOUT, emptyList())
        } catch (_: org.matheclipse.core.eval.exception.TimeoutException) { return GeometryEval.Solution(hash, GeometryEval.TIMEOUT, emptyList())
        } catch (_: Exception) {
            if (canceled()) throw CancellationException("Superseded geometry")
            return GeometryEval.Solution(hash, if (System.nanoTime() >= deadline) GeometryEval.TIMEOUT else GeometryEval.UNSUPPORTED, emptyList())
        } finally { EvalEngine.remove() }
    }

    internal class Context(val engine: EvalEngine, val deadline: Long, val canceled: () -> Boolean) {
        /** Set once any operand or intermediate value is approximate; every output is then Approximate. */
        var approximate = false

        fun check() {
            if (canceled()) throw CancellationException("Superseded geometry")
            if (System.nanoTime() >= deadline) throw Exhausted()
        }

        fun ev(expr: IExpr): IExpr { check(); return engine.evaluate(expr).also { check() } }
        fun num(expr: IExpr): Double = engine.evalDouble(ev(expr))

        fun operand(operand: GeometryEval.Operand): IExpr = when (operand.tag) {
            GeometryEval.Operand.RAW -> {
                val normalizer = ScalarInput(engine)
                val parsed = engine.parse(normalizer.normalizeMathExpression(operand.raw))
                CoreRuntime.validate(parsed, F.symbol("__constant__", engine), extended = true)
                CoreRuntime.guardExactPowers(parsed, allowInexact = true, engine = engine)
                fun inexact(node: IExpr): Boolean = node.isInexactNumber ||
                    (node is org.matheclipse.core.interfaces.IAST && (1 until node.size()).any { inexact(node.get(it)) })
                if (normalizer.approximateInput || inexact(parsed)) approximate = true
                // Same real-domain rule as a typed scalar input (P6-1).
                if (!MathExactEvaluator.hasRealSubterms(engine, parsed)) S.Indeterminate else ev(parsed)
            }
            GeometryEval.Operand.VALUE -> ev(expression(operand.value))
            else -> { approximate = true; F.num(operand.approximate) }
        }

        /** Square root that stays exact only while the radicand is small enough to factor in budget. */
        fun sqrt(value: IExpr): IExpr {
            val radicand = ev(value)
            if (approximate || radicand !is IRational) return ev(F.Sqrt(radicand))
            val small = radicand.toBigNumerator().abs().toString().length <= MAX_EXACT_RADICAND_DIGITS &&
                radicand.toBigDenominator().toString().length <= MAX_EXACT_RADICAND_DIGITS
            if (small) return ev(F.Sqrt(radicand))
            // Simplifying the root would need factoring a large integer: keep the value, say it is approximate.
            approximate = true
            return F.num(kotlin.math.sqrt(engine.evalDouble(radicand)))
        }

        fun nearZero(value: IExpr, tolerance: Double): Boolean {
            val evaluated = ev(value)
            if (evaluated.isZero) return true
            return abs(engine.evalDouble(evaluated)) <= tolerance
        }

        fun result(expr: IExpr, hash: String, revision: Long): MathResult {
            val value = ev(expr)
            fun make(status: MathResult.Status, tree: MathValue?, approx: String?) = MathResult(revision, hash, CoreRuntime.ENGINE,
                status, tree, approx, if (approx == null) 0 else 53, "real", emptyList(), "")
            if (value.isIndeterminate || value.isInfinity || value.isNegativeInfinity || value.isComplexInfinity || value.isComplex || value.isComplexNumeric)
                return make(MathResult.Status.UNDEFINED, null, null)
            val decimal = runCatching { engine.evalDouble(value).takeIf(Double::isFinite)?.toString() }.getOrNull()
                ?: return make(MathResult.Status.UNDEFINED, null, null)
            if (approximate) return make(MathResult.Status.APPROXIMATE, MathValue.decimalValue(decimal), decimal)
            val tree = try { MathExactEvaluator.convert(value) } catch (_: IllegalArgumentException) {
                // Exact but outside the closed result format 1 node set (e.g. ArcTan): approximate, never a new node.
                return make(MathResult.Status.APPROXIMATE, MathValue.decimalValue(decimal), decimal)
            }
            return if (tree.hasDecimal()) make(MathResult.Status.APPROXIMATE, tree, decimal)
                else make(MathResult.Status.EXACT, ExactNormalForm.normalize(tree), decimal)
        }

        private fun expression(value: MathValue): IExpr = when (value.kind) {
            MathValue.Kind.INTEGER -> F.ZZ(BigInteger(value.text))
            MathValue.Kind.RATIONAL -> F.QQ(BigInteger(value.text), BigInteger(value.denominator))
            MathValue.Kind.SYMBOL -> when (value.text) { "Pi" -> S.Pi; "E" -> S.E; else -> throw IllegalArgumentException("Variable operand") }
            MathValue.Kind.DECIMAL -> throw IllegalArgumentException("Decimal exact operand")
            MathValue.Kind.APPLY -> {
                val args = value.arguments.map(::expression)
                when (value.operator!!) {
                    MathValue.Operator.PLUS -> args.reduce { a, b -> F.Plus(a, b) }
                    MathValue.Operator.TIMES -> args.reduce { a, b -> F.Times(a, b) }
                    MathValue.Operator.POWER -> F.Power(args[0], args[1])
                    MathValue.Operator.SQRT -> F.Sqrt(args[0])
                    MathValue.Operator.SIN -> F.Sin(args[0])
                    MathValue.Operator.COS -> F.Cos(args[0])
                    MathValue.Operator.TAN -> F.Tan(args[0])
                    MathValue.Operator.EXP -> F.Exp(args[0])
                    MathValue.Operator.LOG -> if (args.size == 2) F.Log(args[0], args[1]) else F.Log(args[0])
                    MathValue.Operator.ABS -> F.Abs(args[0])
                }
            }
        }
    }

    private data class P(val x: IExpr, val y: IExpr)

    private fun construct(kind: Kind, o: List<IExpr>, c: Context): List<List<IExpr>> {
        fun add(a: IExpr, b: IExpr) = c.ev(F.Plus(a, b))
        fun sub(a: IExpr, b: IExpr) = c.ev(F.Subtract(a, b))
        fun mul(a: IExpr, b: IExpr) = c.ev(F.Times(a, b))
        fun div(a: IExpr, b: IExpr) = c.ev(F.Divide(a, b))
        fun sq(a: IExpr) = mul(a, a)
        fun half(a: IExpr) = div(a, F.C2)
        fun cross(ax: IExpr, ay: IExpr, bx: IExpr, by: IExpr) = sub(mul(ax, by), mul(ay, bx))
        fun pt(i: Int) = P(o[i], o[i + 1])
        fun mid(a: P, b: P) = P(half(add(a.x, b.x)), half(add(a.y, b.y)))
        /** Unit direction from a to b, (1, 0) when degenerate, as the host's normalizedDirection. */
        fun direction(dx: IExpr, dy: IExpr): P {
            val length = c.sqrt(add(sq(dx), sq(dy)))
            return if (c.nearZero(length, GEOMETRY_EPSILON)) P(F.C1, F.C0) else P(div(dx, length), div(dy, length))
        }
        fun lineThrough(through: P, d: P, length: IExpr): List<IExpr> {
            val h = half(length)
            return listOf(sub(through.x, mul(d.x, h)), sub(through.y, mul(d.y, h)), add(through.x, mul(d.x, h)), add(through.y, mul(d.y, h)))
        }
        return when (kind) {
            Kind.MIDPOINT -> mid(pt(0), pt(2)).let { listOf(listOf(it.x, it.y)) }
            Kind.DIVISION -> {
                val fraction = div(o[4], o[5])
                listOf(listOf(add(o[0], mul(sub(o[2], o[0]), fraction)), add(o[1], mul(sub(o[3], o[1]), fraction))))
            }
            Kind.LINE_LINE -> {
                val (a1, a2, b1, b2) = listOf(pt(0), pt(2), pt(4), pt(6))
                val d1 = P(sub(a2.x, a1.x), sub(a2.y, a1.y)); val d2 = P(sub(b2.x, b1.x), sub(b2.y, b1.y))
                val denominator = cross(d1.x, d1.y, d2.x, d2.y)
                val scale = max(1.0, c.num(c.sqrt(add(sq(d1.x), sq(d1.y)))) * c.num(c.sqrt(add(sq(d2.x), sq(d2.y)))))
                if (c.nearZero(denominator, INTERSECTION_EPSILON * scale)) emptyList() else {
                    val t = div(cross(sub(b1.x, a1.x), sub(b1.y, a1.y), d2.x, d2.y), denominator)
                    listOf(listOf(add(a1.x, mul(t, d1.x)), add(a1.y, mul(t, d1.y))))
                }
            }
            Kind.CIRCLE_3P -> {
                val (a, b, d) = listOf(pt(0), pt(2), pt(4))
                val bx = sub(b.x, a.x); val by = sub(b.y, a.y); val cx = sub(d.x, a.x); val cy = sub(d.y, a.y)
                val determinant = mul(F.C2, cross(bx, by, cx, cy))
                if (c.nearZero(determinant, 1e-10)) emptyList() else {
                    val b2 = add(sq(bx), sq(by)); val c2 = add(sq(cx), sq(cy))
                    val centerX = add(a.x, div(sub(mul(b2, cy), mul(c2, by)), determinant))
                    val centerY = add(a.y, div(sub(mul(bx, c2), mul(cx, b2)), determinant))
                    val radius = c.sqrt(add(sq(sub(centerX, a.x)), sq(sub(centerY, a.y))))
                    if (c.nearZero(radius, GEOMETRY_EPSILON)) emptyList() else listOf(listOf(centerX, centerY, radius))
                }
            }
            Kind.LINE_CIRCLE -> {
                val (s, e) = listOf(pt(0), pt(2)); val center = pt(4); val r = o[6]
                val dx = sub(e.x, s.x); val dy = sub(e.y, s.y); val fx = sub(s.x, center.x); val fy = sub(s.y, center.y)
                val a = add(sq(dx), sq(dy))
                if (c.nearZero(a, INTERSECTION_EPSILON)) emptyList() else {
                    val b = mul(F.C2, add(mul(fx, dx), mul(fy, dy)))
                    val cc = sub(add(sq(fx), sq(fy)), sq(r))
                    val disc = sub(sq(b), mul(F.C4, mul(a, cc)))
                    val tolerance = INTERSECTION_EPSILON * max(1.0, abs(c.num(sq(b))) + abs(c.num(mul(F.C4, mul(a, cc)))))
                    val discValue = c.num(disc)
                    when {
                        discValue < -tolerance -> emptyList()
                        c.nearZero(disc, tolerance) -> {
                            val t = div(F.Negate(b), mul(F.C2, a))
                            listOf(listOf(add(s.x, mul(t, dx)), add(s.y, mul(t, dy))))
                        }
                        else -> {
                            val root = c.sqrt(disc)
                            listOf(sub(F.Negate(b), root), add(F.Negate(b), root)).map { numerator ->
                                val t = div(numerator, mul(F.C2, a))
                                listOf(add(s.x, mul(t, dx)), add(s.y, mul(t, dy)))
                            }
                        }
                    }
                }
            }
            Kind.CIRCLE_CIRCLE -> {
                val c1 = pt(0); val r1 = o[2]; val c2 = pt(3); val r2 = o[5]
                val dx = sub(c2.x, c1.x); val dy = sub(c2.y, c1.y)
                val distance = c.sqrt(add(sq(dx), sq(dy)))
                if (c.nearZero(distance, INTERSECTION_EPSILON)) emptyList() else {
                    val along = div(add(sub(sq(r1), sq(r2)), sq(distance)), mul(F.C2, distance))
                    val heightSquared = sub(sq(r1), sq(along))
                    val tolerance = INTERSECTION_EPSILON * max(1.0, c.num(sq(r1)))
                    val base = P(add(c1.x, div(mul(along, dx), distance)), add(c1.y, div(mul(along, dy), distance)))
                    when {
                        c.num(heightSquared) < -tolerance -> emptyList()
                        c.nearZero(heightSquared, tolerance) -> listOf(listOf(base.x, base.y))
                        else -> {
                            val height = c.sqrt(heightSquared)
                            val ox = div(mul(F.Negate(dy), height), distance); val oy = div(mul(dx, height), distance)
                            listOf(listOf(add(base.x, ox), add(base.y, oy)), listOf(sub(base.x, ox), sub(base.y, oy)))
                        }
                    }
                }
            }
            Kind.ROTATE -> {
                val p = pt(0); val pivot = pt(2)
                val radians = div(mul(o[4], S.Pi), F.ZZ(180))
                val cos = c.ev(F.Cos(radians)); val sin = c.ev(F.Sin(radians))
                val tx = sub(p.x, pivot.x); val ty = sub(p.y, pivot.y)
                listOf(listOf(add(pivot.x, sub(mul(tx, cos), mul(ty, sin))), add(pivot.y, add(mul(tx, sin), mul(ty, cos)))))
            }
            Kind.MIRROR_LINE, Kind.PROJECT -> {
                val p = pt(0); val s = pt(2); val e = pt(4)
                val dx = sub(e.x, s.x); val dy = sub(e.y, s.y)
                val lengthSquared = add(sq(dx), sq(dy))
                // Host fallbacks: mirroring across a degenerate axis keeps the point; projection returns the start.
                if (c.nearZero(lengthSquared, if (kind == Kind.MIRROR_LINE) 1e-18 else GEOMETRY_EPSILON)) {
                    listOf(if (kind == Kind.MIRROR_LINE) listOf(p.x, p.y) else listOf(s.x, s.y))
                } else {
                    val t = div(add(mul(sub(p.x, s.x), dx), mul(sub(p.y, s.y), dy)), lengthSquared)
                    val foot = P(add(s.x, mul(t, dx)), add(s.y, mul(t, dy)))
                    if (kind == Kind.PROJECT) listOf(listOf(foot.x, foot.y))
                    else listOf(listOf(sub(mul(F.C2, foot.x), p.x), sub(mul(F.C2, foot.y), p.y)))
                }
            }
            Kind.PARALLEL, Kind.PERPENDICULAR -> {
                val d = direction(sub(o[2], o[0]), sub(o[3], o[1]))
                val along = if (kind == Kind.PARALLEL) d else P(c.ev(F.Negate(d.y)), d.x)
                listOf(lineThrough(pt(4), along, o[6]))
            }
            Kind.PERPENDICULAR_BISECTOR -> {
                val d = direction(sub(o[2], o[0]), sub(o[3], o[1]))
                listOf(lineThrough(mid(pt(0), pt(2)), P(c.ev(F.Negate(d.y)), d.x), o[4]))
            }
            Kind.EXTEND -> listOf(lineThrough(mid(pt(0), pt(2)), direction(sub(o[2], o[0]), sub(o[3], o[1])), o[4]))
            Kind.TANGENT -> {
                val center = pt(0); val r = o[2]; val through = pt(3)
                val radial = direction(sub(through.x, center.x), sub(through.y, center.y))
                val atCenter = c.nearZero(c.sqrt(add(sq(sub(through.x, center.x)), sq(sub(through.y, center.y)))), GEOMETRY_EPSILON)
                val anchor = if (atCenter) P(add(center.x, r), center.y) else P(add(center.x, mul(radial.x, r)), add(center.y, mul(radial.y, r)))
                listOf(lineThrough(anchor, P(c.ev(F.Negate(radial.y)), radial.x), o[5]))
            }
            Kind.ANGLE_BISECTOR -> {
                val first = pt(0); val vertex = pt(2); val second = pt(4)
                val a = direction(sub(first.x, vertex.x), sub(first.y, vertex.y))
                val b = direction(sub(second.x, vertex.x), sub(second.y, vertex.y))
                var bx = add(a.x, b.x); var by = add(a.y, b.y)
                if (c.nearZero(bx, GEOMETRY_EPSILON) && c.nearZero(by, GEOMETRY_EPSILON)) { bx = c.ev(F.Negate(a.y)); by = a.x }
                listOf(lineThrough(vertex, direction(bx, by), o[6]))
            }
            Kind.LENGTH -> listOf(listOf(c.sqrt(add(sq(sub(o[2], o[0])), sq(sub(o[3], o[1]))))))
            Kind.ANGLE -> {
                val dx = sub(o[2], o[0]); val dy = sub(o[3], o[1])
                // The host's atan2 convention, with atan2(0, 0) = 0. Quadrants are chosen here because the
                // two-argument ArcTan expands to conditionals that the restricted Core does not evaluate.
                val xSign = if (c.nearZero(dx, 0.0)) 0 else if (c.num(dx) > 0) 1 else -1
                val ySign = if (c.nearZero(dy, 0.0)) 0 else if (c.num(dy) > 0) 1 else -1
                val radians: IExpr = when {
                    xSign > 0 -> c.ev(F.ArcTan(div(dy, dx)))
                    xSign < 0 && ySign >= 0 -> add(c.ev(F.ArcTan(div(dy, dx))), S.Pi)
                    xSign < 0 -> sub(c.ev(F.ArcTan(div(dy, dx))), S.Pi)
                    ySign > 0 -> half(S.Pi)
                    ySign < 0 -> c.ev(F.Negate(half(S.Pi)))
                    else -> F.C0
                }
                listOf(listOf(div(mul(radians, F.ZZ(180)), S.Pi)))
            }
            Kind.CIRCLE_MEASURES -> {
                val r = o[0]
                listOf(listOf(mul(F.C2, r), mul(mul(F.C2, S.Pi), r), mul(S.Pi, sq(r))))
            }
        }
    }
}
