// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.CurveBatch
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * P7-A: places exactly [count] samples of f on [minAxis, maxAxis] where they matter on screen.
 *
 * A pixel is taken as half the uniform spacing (the host asks for about one sample per two screen
 * pixels) and the value axis is assumed to share the axis scale. Half the samples form a uniform grid;
 * the rest go first to domain boundaries and to intervals whose chord is more than half a pixel from
 * the function inside the view, then to the widest intervals. Two finite neighbours are connected when
 * the chord is close or when bisection (evaluations only) shows the change vanishing; a jump or pole
 * keeps a finite change and is broken. Oscillation that the samples cannot resolve is drawn as the
 * column's lower and upper envelope instead of arbitrary chords.
 */
internal class AdaptiveSampler(
    private val f: (Double) -> Double,
    private val minAxis: Double, private val maxAxis: Double,
    minValue: Double, maxValue: Double,
    private val count: Int,
    forced: List<Double> = emptyList(),
) {
    private val spacing = (maxAxis - minAxis) / (count - 1)
    private val pixel = spacing / 2
    private val tolerance = pixel / 2
    private val minWidth = spacing / 64
    private val boundaryWidth = spacing / 1024
    private val low = minValue - 2 * pixel
    private val high = maxValue + 2 * pixel
    private val forced = forced.filter { it > minAxis && it < maxAxis }.distinct().sorted()
    /** Evaluations spent on continuity checks and on envelopes, beyond about two per sample. */
    private var checks = 0
    private val checkBudget = 6 * count + 2_000
    private var probes = 0
    private val leaves = HashMap<Node, Interval>()
    private val probeBudget = 8 * count

    private class Node(var x: Double, var y: Double) { var next: Node? = null }
    private inner class Interval(val left: Node, val right: Node) {
        val mid = left.x + (right.x - left.x) / 2
        val midValue = f(mid)
        val width get() = right.x - left.x
        /** 2: boundary or island, 1: visible chord error, 0: only width. */
        val tier: Int
        val key: Double
        init {
            val a = left.y; val b = right.y
            val splittable = mid > left.x && mid < right.x
            when {
                !splittable -> { tier = -1; key = 0.0 }
                a.isNaN() && b.isNaN() -> { tier = if (midValue.isFinite() && width > minWidth) 2 else 0; key = width }
                a.isNaN() || b.isNaN() || midValue.isNaN() -> { tier = if (width > boundaryWidth) 2 else 0; key = width }
                else -> {
                    val error = deviation(a, b, midValue)
                    // Error times width: evenly bad stretches (aliasing) are refined evenly, while a
                    // pole's huge error still wins.
                    if (error > tolerance && width > minWidth) { tier = 1; key = error * width } else { tier = 0; key = width }
                }
            }
        }
    }

    private fun clip(v: Double) = v.coerceIn(low, high)
    /** How far the function is from the chord at the middle, as drawn (both clipped to the view). */
    private fun deviation(a: Double, b: Double, m: Double): Double {
        // Clipping the chord's middle misses a chord that leaves the view early (near a pole);
        // averaging the clipped ends misses one that enters it late. Take the larger.
        val cm = clip(m)
        return max(abs(cm - clip(a / 2 + b / 2)), abs(cm - (clip(a) + clip(b)) / 2))
    }

    fun sample(): List<CurveBatch.Point> {
        if (count == 2) return connect(listOf(Node(minAxis, f(minAxis)), Node(maxAxis, f(maxAxis))))
        // Uniform base grid, with domain endpoints as exact samples while the budget allows.
        val base = max(2, min(count - forced.size.coerceAtMost(count - 2), (count + 1) / 2))
        val xs = (0 until base).map { if (it == base - 1) maxAxis else minAxis + (maxAxis - minAxis) * it / (base - 1) }
            .plus(forced.take(count - base)).distinct().sorted()
        val nodes = xs.map { Node(it, f(it)) }
        for (i in 0 until nodes.size - 1) nodes[i].next = nodes[i + 1]
        val queue = PriorityQueue<Interval>(compareByDescending<Interval> { it.tier }.thenByDescending { it.key })
        for (i in 0 until nodes.size - 1) Interval(nodes[i], nodes[i + 1]).also { queue += it; leaves[it.left] = it }
        var size = nodes.size
        while (size < count) {
            val interval = queue.poll() ?: break
            if (interval.tier < 0) continue
            val middle = Node(interval.mid, interval.midValue)
            middle.next = interval.right; interval.left.next = middle
            for (part in listOf(Interval(interval.left, middle), Interval(middle, interval.right))) { queue += part; leaves[part.left] = part }
            size++
        }
        val ordered = generateSequence(nodes.first()) { it.next }.toList()
        return connect(ordered)
    }

    private fun connect(nodes: List<Node>): List<CurveBatch.Point> {
        val linked = BooleanArray(nodes.size)
        val coarse = BooleanArray(nodes.size)
        for (i in 1 until nodes.size) {
            val a = nodes[i - 1]; val b = nodes[i]
            if (!a.y.isFinite() || !b.y.isFinite()) continue
            // The refinement already evaluated each final interval's middle.
            val m = leaves[a]?.takeIf { it.right === b }?.midValue ?: f(a.x + (b.x - a.x) / 2)
            if (!m.isFinite()) continue
            if (deviation(a.y, b.y, m) <= tolerance) { linked[i] = true; continue }
            val continuous = continuous(a.x, a.y, b.x, b.y) ?: (abs(b.y - a.y) <= (high - low) * 1.5 &&
                abs(m - (a.y + b.y) / 2) <= (high - low) / 2)
            linked[i] = continuous
            coarse[i] = continuous
        }
        envelope(nodes, linked, coarse)
        return nodes.mapIndexed { i, node -> CurveBatch.Point(node.x, if (node.y.isFinite()) node.y else Double.NaN, linked[i]) }
    }

    /**
     * Follows the steeper half down to a tiny interval: a continuous function's change vanishes there,
     * a jump or pole's does not. Null when the evaluation budget is spent (the caller falls back).
     */
    private fun continuous(start: Double, startValue: Double, end: Double, endValue: Double): Boolean? {
        var a = start; var fa = startValue; var b = end; var fb = endValue
        fun settled() = abs(fb - fa) <= max(tolerance, 1e-9 * max(abs(fa), abs(fb)))
        repeat(48) {
            if (settled()) return true
            if (checks > checkBudget) return null
            val m = a + (b - a) / 2
            if (m <= a || m >= b) return settled()
            val fm = f(m); checks++
            if (!fm.isFinite()) return false
            if (abs(fm - fa) >= abs(fb - fm)) { b = m; fb = fm } else { a = m; fa = fm }
        }
        return settled()
    }

    /**
     * Where a chord next to a sample stays far from a continuous function and the sample's column holds
     * a turn, the sample moves to the column's extreme, upper and lower alternately along a run, so the
     * drawn zigzag follows peaks. With several turns (more oscillation than samples) the edge is the
     * extreme over two aliased columns either side as well, since the probes alone miss the peaks: there
     * the points mark the band the function covers, not values of f at their own position.
     */
    private fun envelope(nodes: List<Node>, linked: BooleanArray, coarse: BooleanArray) {
        val perColumn = 8
        // A chord's middle can match an aliased function by chance: samples within two columns of a
        // coarse interval are candidates.
        val near = BooleanArray(nodes.size)
        for (j in 1 until nodes.size) if (coarse[j]) for (k in j - 2..j + 1) if (k in near.indices) near[k] = true
        val banded = (1 until nodes.size - 1).filter { near[it] && linked[it] && linked[it + 1] }
        if (banded.isEmpty()) return
        val lowest = HashMap<Int, Double>(); val highest = HashMap<Int, Double>()
        val aliased = HashSet<Int>()
        for (i in banded) {
            if (probes + perColumn > probeBudget) break
            val from = (nodes[i - 1].x + nodes[i].x) / 2
            val to = (nodes[i].x + nodes[i + 1].x) / 2
            val values = (0 until perColumn).map { k -> f(from + (to - from) * (k + .5) / perColumn).also { probes++ } }
            if (values.any { !it.isFinite() }) continue
            // Aliased only when the column holds more than one extremum: under-resolved but smooth
            // stretches keep their samples on the curve.
            val turns = (1 until values.size - 1).count { k -> (values[k] - values[k - 1]) * (values[k + 1] - values[k]) < 0 }
            if (turns < 1) continue
            lowest[i] = min(values.min(), nodes[i].y); highest[i] = max(values.max(), nodes[i].y)
            if (turns >= 2) aliased += i
        }
        // Upper and lower edges alternate within each run of consecutive aliased samples.
        var upper = true; var previous = -2
        for (i in banded) {
            if (i !in lowest) continue
            upper = if (i == previous + 1) !upper else true
            previous = i
            // One turn in a column: its own extreme (a sample at the peak). Several: the band, with
            // neighbouring aliased columns, since the probes alone miss the extremes there.
            val around = if (i in aliased) (i - 2..i + 2).filter { it in aliased } else listOf(i)
            nodes[i].y = if (upper) around.maxOf { highest.getValue(it) } else around.minOf { lowest.getValue(it) }
        }
    }
}
