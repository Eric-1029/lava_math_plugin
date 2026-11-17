// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.CurveBatch
import com.lavacrafter.plugin.math.CurveResult
import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.expression.F
import org.matheclipse.core.generic.BinaryNumerical
import org.matheclipse.core.interfaces.IAST
import org.matheclipse.core.interfaces.IExpr
import org.matheclipse.core.interfaces.ISymbol
import java.util.PriorityQueue
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * P7-B3 (math2/7): recognizes the kind of curve in a raw input and samples it for a view.
 *
 * - Parametric `(x(t), y(t))` and polar `r = f(θ)` are sampled adaptively in the parameter, in screen
 *   space (each axis's own pixel size), and broken where the curve jumps or is undefined.
 * - Implicit `F(x, y) = G(x, y)` is traced with marching squares on a bounded grid; crossings are
 *   refined by bisection along cell edges, sign changes across a pole are rejected, saddle cells are
 *   resolved by their centre value, and crossings are joined into runs and closed loops.
 */
internal object MathCurveEvaluator {
    internal class ParsedCurve(val kind: Int, val parameter: String, val point: ((Double) -> DoubleArray?)?,
        val implicit: ((Double, Double) -> Double)?)

    fun evaluate(input: String, revision: Long, parameterMin: Double, parameterMax: Double, minX: Double, maxX: Double,
        minY: Double, maxY: Double, unitsPerPixelX: Double, unitsPerPixelY: Double, maxPoints: Int, budgetMillis: Int,
        canceled: () -> Boolean): CurveResult {
        CurveResult.validateRequest(input, parameterMin, parameterMax, minX, maxX, minY, maxY, unitsPerPixelX, unitsPerPixelY, maxPoints, budgetMillis)
        require(revision >= 0)
        val started = System.nanoTime()
        var kind = CurveResult.UNKNOWN
        var parameter = ""
        fun result(status: Int, points: List<CurveBatch.Point> = emptyList()) = CurveResult(revision, CurveResult.hashInput(input),
            CoreRuntime.ENGINE, status, if (status == CurveResult.READY) kind else CurveResult.UNKNOWN,
            if (status == CurveResult.READY) parameter else "", parameterMin, parameterMax, minX, maxX, minY, maxY,
            System.nanoTime() - started, points)
        if (canceled()) throw CancellationException("Superseded curve")
        if (budgetMillis == 0) return result(CurveResult.TIMEOUT)
        CoreRuntime.initialize()
        val deadline = System.nanoTime() + budgetMillis * 1_000_000L
        fun checkBudget() {
            if (canceled()) throw CancellationException("Superseded curve")
            if (System.nanoTime() >= deadline) throw TimeoutException()
        }
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            engine.setIterationLimit(10_000); engine.setRecursionLimit(128); engine.setOutputSizeLimit(16_384)
            engine.setTimeConstrainedMillis(System.currentTimeMillis() + budgetMillis)
            val curve = parse(input, engine) ?: return result(CurveResult.UNSUPPORTED)
            kind = curve.kind; parameter = curve.parameter
            checkBudget()
            val points = if (curve.implicit != null) {
                ImplicitTracer({ x, y -> checkBudget(); curve.implicit.invoke(x, y) }, minX, maxX, minY, maxY,
                    unitsPerPixelX, unitsPerPixelY, maxPoints).trace()
            } else {
                ParametricSampler({ t -> checkBudget(); curve.point!!.invoke(t) }, parameterMin, parameterMax, minX, maxX, minY, maxY,
                    unitsPerPixelX, unitsPerPixelY, maxPoints).sample()
            }
            checkBudget()
            return result(CurveResult.READY, points)
        } catch (cancel: CancellationException) { throw cancel
        } catch (_: TimeoutException) { return result(CurveResult.TIMEOUT)
        } catch (_: org.matheclipse.core.eval.exception.TimeoutException) { return result(CurveResult.TIMEOUT)
        } catch (_: Exception) {
            if (canceled()) throw CancellationException("Superseded curve")
            return result(if (System.nanoTime() >= deadline) CurveResult.TIMEOUT else CurveResult.UNSUPPORTED)
        } finally { EvalEngine.remove() }
    }

    private fun stripDelimiters(input: String): String {
        val text = CoreRuntime.foldFullWidth(input).trim()
        return when {
            text.length > 1 && text.startsWith("$") && text.endsWith("$") -> text.substring(1, text.lastIndex).trim()
            (text.startsWith("\\(") && text.endsWith("\\)")) || (text.startsWith("\\[") && text.endsWith("\\]")) -> text.substring(2, text.length - 2).trim()
            else -> text
        }
    }

    /** Top-level split of [text] at [separator] (outside (), [], {}). */
    private fun splitTopLevel(text: String, separator: Char): List<String> {
        val parts = mutableListOf<String>(); var depth = 0; var start = 0
        text.forEachIndexed { i, ch ->
            when (ch) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> depth--
                else -> if (ch == separator && depth == 0) { parts += text.substring(start, i); start = i + 1 }
            }
        }
        parts += text.substring(start)
        return parts
    }

    /** One variable's expression: normalized like a function body, validated, guarded, evaluable. */
    private fun expression(text: String, variable: ISymbol, engine: EvalEngine, others: Set<ISymbol> = emptySet()): IExpr {
        val parsed = engine.parse(ScalarInput(engine).normalizeMathExpression(text, variable.symbolName))
        CoreRuntime.validate(parsed, variable, extended = true, others = others)
        fun guard(node: IExpr): Boolean {
            val children = if (node is IAST) (1 until node.size()).map { guard(node.get(it)) } else emptyList()
            val hasVariable = node == variable || node in others || children.any { it }
            if (!hasVariable) CoreRuntime.guardExactPowers(node, allowInexact = true, engine = engine)
            return hasVariable
        }
        guard(parsed)
        return parsed
    }

    private fun contains(node: IExpr, symbol: IExpr): Boolean =
        node == symbol || (node is IAST && (1 until node.size()).any { contains(node.get(it), symbol) })

    /** The kind of curve in [input], or null when it is none of them (an explicit function is implicit here). */
    internal fun parse(input: String, engine: EvalEngine): ParsedCurve? {
        val text = stripDelimiters(input)
        if (text.isEmpty()) return null
        // Parametric: one parenthesized pair at top level.
        val pair = Regex("^(?:\\\\left)?\\((.*)(?:\\\\right)?\\)$", RegexOption.DOT_MATCHES_ALL).find(text)
            ?.groupValues?.get(1)?.removeSuffix("\\right")?.let { splitTopLevel(it, ',') }?.takeIf { it.size == 2 }
        if (pair != null && splitTopLevel(text, '=').size == 1) {
            val t = F.symbol("t", engine)
            val x = MathGraphEvaluator.evaluatorFor(expression(pair[0], t, engine), t, engine)
            val y = MathGraphEvaluator.evaluatorFor(expression(pair[1], t, engine), t, engine)
            return ParsedCurve(CurveResult.PARAMETRIC, "t", { v ->
                val px = x.value(v); val py = y.value(v)
                if (px.isFinite() && py.isFinite()) doubleArrayOf(px, py) else null
            }, null)
        }
        val sides = splitTopLevel(text, '=')
        if (sides.size != 2 || sides.any { it.isBlank() }) return null
        val left = sides[0].replace(Regex("\\s+"), "")
        // Polar: r = f(θ) (θ typed as \theta, θ or theta).
        if (Regex("^r(\\((\\\\theta|θ|theta)\\))?$").matches(left)) {
            val theta = F.symbol("theta", engine)
            val body = sides[1].replace("\\theta", " theta ").replace("θ", " theta ")
            val r = MathGraphEvaluator.evaluatorFor(expression(body, theta, engine), theta, engine)
            return ParsedCurve(CurveResult.POLAR, "θ", { v ->
                val radius = r.value(v)
                if (radius.isFinite()) doubleArrayOf(radius * cos(v), radius * sin(v)) else null
            }, null)
        }
        // Implicit: both sides in x and y; "xy" is x·y.
        val x = F.symbol("x", engine); val y = F.symbol("y", engine)
        fun split(side: String) = Regex("(?<![A-Za-z\\\\])([xy]{2,4})(?![A-Za-z])").replace(side) { it.value.toList().joinToString("*") }
        val lhs = expression(split(sides[0]), x, engine, setOf(y))
        val rhs = expression(split(sides[1]), x, engine, setOf(y))
        val difference = F.Subtract(lhs, rhs)
        if (!contains(difference, y) && !contains(difference, x)) return null
        val compiled = FastRealFunction.compile(difference, listOf(x, y), engine)
        val f = if (compiled != null) { val point = DoubleArray(2); { a: Double, b: Double -> point[0] = a; point[1] = b; compiled.v(point) } }
        else if (MathGraphEvaluator.hasPiecewise(difference)) { a: Double, b: Double ->
            try { engine.evalDouble(difference.replaceAll(F.list(F.Rule(x, F.num(a)), F.Rule(y, F.num(b)))).orElse(difference)) }
            catch (_: org.matheclipse.core.eval.exception.ArgumentTypeException) { Double.NaN }
        } else BinaryNumerical(difference, x, y, engine).let { b -> { a: Double, c: Double -> b.value(a, c) } }
        return ParsedCurve(CurveResult.IMPLICIT, "", null) { a, b -> f(a, b).takeIf(Double::isFinite) ?: Double.NaN }
    }
}

/**
 * Adaptive sampling of a parametric curve in screen space: a quarter of the points (at most 256) form a
 * uniform grid in the parameter; intervals are split where the curve leaves its chord by more than half
 * a pixel inside the view or meets an undefined stretch, until the point budget or a minimum width.
 * Neighbours are connected when the chord is close or bisection shows their gap vanishing.
 */
internal class ParametricSampler(
    private val point: (Double) -> DoubleArray?,
    private val t0: Double, private val t1: Double,
    minX: Double, maxX: Double, minY: Double, maxY: Double,
    private val upx: Double, private val upy: Double,
    private val maxPoints: Int,
) {
    private val lowX = minX - 2 * upx; private val highX = maxX + 2 * upx
    private val lowY = minY - 2 * upy; private val highY = maxY + 2 * upy
    private val tolerance = .5
    private val minWidth = (t1 - t0) / (1 shl 24)
    private var checks = 0
    private val checkBudget = 8 * maxPoints + 2_000

    private class Node(val t: Double, val p: DoubleArray?) { var next: Node? = null }
    private inner class Interval(val left: Node, val right: Node) {
        val mid = left.t + (right.t - left.t) / 2
        val midPoint = point(mid)
        val error: Double
        val tier: Int
        init {
            val a = left.p; val b = right.p
            val splittable = mid > left.t && mid < right.t && right.t - left.t > minWidth
            when {
                !splittable -> { tier = -1; error = 0.0 }
                a == null && b == null -> { tier = if (midPoint != null) 2 else -1; error = 0.0 }
                a == null || b == null || midPoint == null -> { tier = 2; error = 0.0 }
                else -> { error = deviation(a, b, midPoint); tier = if (error > tolerance) 1 else -1 }
            }
        }
    }

    private fun clipX(v: Double) = v.coerceIn(lowX, highX)
    private fun clipY(v: Double) = v.coerceIn(lowY, highY)
    /** Pixel distance from the curve's middle to the chord's middle, as drawn (larger of two clippings). */
    private fun deviation(a: DoubleArray, b: DoubleArray, m: DoubleArray): Double {
        val mx = clipX(m[0]); val my = clipY(m[1])
        val d1 = hypot((mx - clipX(a[0] / 2 + b[0] / 2)) / upx, (my - clipY(a[1] / 2 + b[1] / 2)) / upy)
        val d2 = hypot((mx - (clipX(a[0]) + clipX(b[0])) / 2) / upx, (my - (clipY(a[1]) + clipY(b[1])) / 2) / upy)
        return max(d1, d2)
    }
    private fun gapPx(a: DoubleArray, b: DoubleArray) = hypot((clipX(a[0]) - clipX(b[0])) / upx, (clipY(a[1]) - clipY(b[1])) / upy)

    fun sample(): List<CurveBatch.Point> {
        val base = min(256, max(2, maxPoints / 4))
        val nodes = (0 until base).map { i -> val t = if (i == base - 1) t1 else t0 + (t1 - t0) * i / (base - 1); Node(t, point(t)) }
        for (i in 0 until nodes.size - 1) nodes[i].next = nodes[i + 1]
        val queue = PriorityQueue<Interval>(compareByDescending<Interval> { it.tier }.thenByDescending { it.error })
        val leaves = HashMap<Node, Interval>()
        for (i in 0 until nodes.size - 1) Interval(nodes[i], nodes[i + 1]).also { queue += it; leaves[it.left] = it }
        var size = nodes.size
        while (size < maxPoints) {
            val interval = queue.poll() ?: break
            if (interval.tier < 0) break
            val middle = Node(interval.mid, interval.midPoint)
            middle.next = interval.right; interval.left.next = middle
            for (part in listOf(Interval(interval.left, middle), Interval(middle, interval.right))) { queue += part; leaves[part.left] = part }
            size++
        }
        val out = ArrayList<CurveBatch.Point>(size)
        var previous: Node? = null
        var node: Node? = nodes.first()
        while (node != null) {
            val p = node.p
            if (p != null) {
                val before = previous?.p
                val linked = before != null && previous!!.next === node && connected(previous, node, leaves[previous])
                out += CurveBatch.Point(p[0], p[1], linked)
            }
            previous = node
            node = node.next
        }
        return out
    }

    private fun connected(a: Node, b: Node, interval: Interval?): Boolean {
        val pa = a.p ?: return false; val pb = b.p ?: return false
        val mid = interval?.takeIf { it.right === b }?.midPoint ?: point(a.t + (b.t - a.t) / 2) ?: return false
        if (deviation(pa, pb, mid) <= tolerance) return true
        // Follow the larger gap down: a continuous curve's gap vanishes, a jump's does not.
        var lt = a.t; var lp = pa; var rt = b.t; var rp = pb
        repeat(48) {
            if (gapPx(lp, rp) <= tolerance) return true
            if (checks++ > checkBudget) return gapPx(pa, pb) < 64
            val mt = lt + (rt - lt) / 2
            if (mt <= lt || mt >= rt) return gapPx(lp, rp) <= tolerance
            val mp = point(mt) ?: return false
            if (gapPx(lp, mp) >= gapPx(mp, rp)) { rt = mt; rp = mp } else { lt = mt; lp = mp }
        }
        return gapPx(lp, rp) <= tolerance
    }
}

/** Marching squares for F(x, y) = 0 over the view (see [MathCurveEvaluator]). */
internal class ImplicitTracer(
    private val f: (Double, Double) -> Double,
    private val minX: Double, private val maxX: Double, private val minY: Double, private val maxY: Double,
    private val upx: Double, private val upy: Double,
    private val maxPoints: Int,
) {
    fun trace(): List<CurveBatch.Point> {
        val widthPx = (maxX - minX) / upx; val heightPx = (maxY - minY) / upy
        var cellPx = max(6.0, sqrt(widthPx * heightPx / 20_000.0))
        repeat(4) {
            val points = trace(cellPx)
            if (points != null) return points
            cellPx *= 1.6
        }
        return emptyList()
    }

    /** Null when the curve needs more than [maxPoints] at this cell size. */
    private fun trace(cellPx: Double): List<CurveBatch.Point>? {
        // The grid is offset by an irrational fraction of a cell (one extra row and column keep the view
        // covered): a point like the origin then never falls exactly on a vertex, where a zero value
        // would hide a self-crossing from the saddle test.
        val dx = (maxX - minX) / max(1, ceil((maxX - minX) / upx / cellPx).toInt())
        val dy = (maxY - minY) / max(1, ceil((maxY - minY) / upy / cellPx).toInt())
        val cols = ceil((maxX - minX) / dx - 1e-9).toInt() + 1
        val rows = ceil((maxY - minY) / dy - 1e-9).toInt() + 1
        val offset = (sqrt(5.0) - 1) / 2 * .5
        fun x(i: Int) = minX + (i - offset) * dx
        fun y(j: Int) = minY + (j - offset) * dy
        val values = Array(rows + 1) { j -> DoubleArray(cols + 1) { i -> f(x(i), y(j)) } }
        // Crossing on an edge (refined by bisection), or null; keyed by edge.
        val crossings = HashMap<Long, DoubleArray?>()
        fun crossing(ax: Double, ay: Double, fa: Double, bx: Double, by: Double, fb: Double): DoubleArray? {
            if (!fa.isFinite() || !fb.isFinite() || (fa < 0) == (fb < 0)) return null
            var lx = ax; var ly = ay; var lf = fa; var rx = bx; var ry = by
            repeat(10) {
                val mx = (lx + rx) / 2; val my = (ly + ry) / 2; val mf = f(mx, my)
                if (!mf.isFinite()) return null
                if ((mf < 0) == (lf < 0)) { lx = mx; ly = my; lf = mf } else { rx = mx; ry = my }
            }
            val px = (lx + rx) / 2; val py = (ly + ry) / 2
            val residual = f(px, py)
            // A sign change across a pole leaves a large value at the "crossing".
            if (!residual.isFinite() || abs(residual) > .1 * max(abs(fa), abs(fb))) return null
            return doubleArrayOf(px, py)
        }
        fun horizontal(i: Int, j: Int): Long = 2L * (j.toLong() * (cols + 1) + i)
        fun vertical(i: Int, j: Int): Long = 2L * (j.toLong() * (cols + 1) + i) + 1
        fun edge(key: Long): DoubleArray? = if (key < 0) crossings[key] else crossings.getOrPut(key) {
            val node = key / 2; val i = (node % (cols + 1)).toInt(); val j = (node / (cols + 1)).toInt()
            if (key % 2 == 0L) crossing(x(i), y(j), values[j][i], x(i + 1), y(j), values[j][i + 1])
            else crossing(x(i), y(j), values[j][i], x(i), y(j + 1), values[j + 1][i])
        }
        val links = HashMap<Long, MutableList<Long>>()
        fun link(a: Long, b: Long) {
            if (edge(a) == null || edge(b) == null) return
            links.getOrPut(a) { ArrayList(2) } += b
            links.getOrPut(b) { ArrayList(2) } += a
        }
        /** Links one cell's crossings (two: one segment; four: a saddle, resolved by the centre's sign). */
        fun linkCell(bottom: Long, right: Long, top: Long, left: Long, cx: Double, cy: Double, corner: Double) {
            val present = listOf(bottom, right, top, left).filter { edge(it) != null }
            when (present.size) {
                2 -> link(present[0], present[1])
                4 -> {
                    val centre = f(cx, cy)
                    if (centre.isFinite() && (centre < 0) == (corner < 0)) { link(bottom, right); link(top, left) }
                    else { link(bottom, left); link(right, top) }
                }
            }
        }
        /**
         * A saddle cell (often a self-crossing, as the folium's node) is traced again on a 4×4 sub-grid so
         * branches are joined within a quarter cell. Sub-crossings on the cell's border take the cell
         * edge's own crossing (its neighbour links to that); false when that mapping is not one-to-one.
         */
        fun refine(i: Int, j: Int): Boolean {
            val k = 4
            val x0 = x(i); val y0 = y(j); val sx = (x(i + 1) - x0) / k; val sy = (y(j + 1) - y0) / k
            val v = Array(k + 1) { b -> DoubleArray(k + 1) { a ->
                if ((a == 0 || a == k) && (b == 0 || b == k)) values[j + b / k][i + a / k] else f(x0 + a * sx, y0 + b * sy) } }
            val base = -((j.toLong() * cols + i + 1) * 1000L)
            fun lid(a: Int, b: Int, vertical: Boolean) = base - (2L * (b * (k + 1) + a) + (if (vertical) 1 else 0)) - 1
            val keys = HashMap<Long, Long>()
            val points = HashMap<Long, DoubleArray>()
            for (b in 0..k) for (a in 0..k) {
                if (a < k) crossing(x0 + a * sx, y0 + b * sy, v[b][a], x0 + (a + 1) * sx, y0 + b * sy, v[b][a + 1])?.let { points[lid(a, b, false)] = it }
                if (b < k) crossing(x0 + a * sx, y0 + b * sy, v[b][a], x0 + a * sx, y0 + (b + 1) * sy, v[b + 1][a])?.let { points[lid(a, b, true)] = it }
            }
            // Border sub-edges ↔ the cell's edges.
            for ((parent, subs) in listOf(horizontal(i, j) to (0 until k).map { lid(it, 0, false) },
                horizontal(i, j + 1) to (0 until k).map { lid(it, k, false) },
                vertical(i, j) to (0 until k).map { lid(0, it, true) }, vertical(i + 1, j) to (0 until k).map { lid(k, it, true) })) {
                val hits = subs.filter { it in points }
                if (edge(parent) == null && hits.isEmpty()) continue
                if (edge(parent) == null || hits.size != 1) return false
                keys[hits.single()] = parent
            }
            for ((key, point) in points) if (key !in keys) crossings[key] = point
            fun at(key: Long) = keys[key] ?: key
            for (b in 0 until k) for (a in 0 until k)
                linkCell(at(lid(a, b, false)), at(lid(a + 1, b, true)), at(lid(a, b + 1, false)), at(lid(a, b, true)),
                    x0 + (a + .5) * sx, y0 + (b + .5) * sy, v[b][a])
            return true
        }
        for (j in 0 until rows) for (i in 0 until cols) {
            val bottom = horizontal(i, j); val top = horizontal(i, j + 1)
            val left = vertical(i, j); val right = vertical(i + 1, j)
            val saddle = listOf(bottom, right, top, left).all { edge(it) != null }
            if (saddle && refine(i, j)) continue
            linkCell(bottom, right, top, left, (x(i) + x(i + 1)) / 2, (y(j) + y(j + 1)) / 2, values[j][i])
        }
        // Walk runs from open ends first, then closed loops.
        val out = ArrayList<CurveBatch.Point>()
        val visited = HashSet<Long>()
        fun walk(start: Long) {
            var previous = -1L; var current = start; var first = true
            while (true) {
                val p = edge(current) ?: break
                if (out.size >= maxPoints) return
                out += CurveBatch.Point(p[0], p[1], !first)
                first = false
                visited += current
                val next = links[current].orEmpty().firstOrNull { it != previous && it !in visited }
                if (next == null) {
                    // Close a loop back to its start.
                    if (links[current].orEmpty().contains(start) && previous != -1L && start != current) {
                        val s = edge(start)!!; if (out.size < maxPoints) out += CurveBatch.Point(s[0], s[1], true)
                    }
                    break
                }
                previous = current; current = next
            }
        }
        for ((key, neighbours) in links) if (key !in visited && neighbours.size == 1) walk(key)
        for (key in links.keys) if (key !in visited) walk(key)
        return if (out.size >= maxPoints) null else out
    }
}
