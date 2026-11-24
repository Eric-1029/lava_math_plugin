// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.CurveBatch
import com.lavacrafter.plugin.math.GraphResult
import com.lavacrafter.plugin.math.GraphSolve
import org.matheclipse.core.eval.EvalEngine
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Numerical candidates for host constructions (zeros, extrema and crossings). These are the same
 * bounded sampling/bisection rules the host previously ran with exp4j, now evaluated by Core; every
 * returned point is approximate. Range selection, representation filters and picking the candidate
 * nearest to a user's guess stay in the host.
 */
internal object MathGraphSolver {
    private const val ROOT_TOLERANCE = 1e-6
    private const val MIN_SAMPLES = 512
    private const val MAX_SAMPLES = 16_384
    private const val EXTREMUM_SAMPLES = 240
    private const val DIRECTION_EPSILON = 1e-9

    private class Exhausted : RuntimeException()
    private class TooMany : RuntimeException()

    fun solve(request: GraphSolve.Request, revision: Long, budgetMillis: Int, canceled: () -> Boolean): GraphSolve.Result {
        require(revision >= 0 && budgetMillis in 0..2000)
        val started = System.nanoTime()
        if (canceled()) throw CancellationException("Superseded solve")
        val solutions = ArrayList<GraphSolve.Solution>(request.problems.size)
        fun failed(problem: GraphSolve.Problem, status: Int) = GraphSolve.Solution(status, problem.hash(), 0, emptyList())
        if (budgetMillis == 0) {
            request.problems.forEach { solutions += failed(it, GraphSolve.TIMEOUT) }
            return GraphSolve.Result(revision, CoreRuntime.ENGINE, System.nanoTime() - started, solutions)
        }
        CoreRuntime.initialize()
        // One budget for the whole batch; problems after it expires report Timeout.
        val deadline = System.nanoTime() + budgetMillis * 1_000_000L
        var remainingPoints = GraphSolve.MAX_TOTAL_POINTS
        for (problem in request.problems) {
            if (canceled()) throw CancellationException("Superseded solve")
            if (System.nanoTime() >= deadline) { solutions += failed(problem, GraphSolve.TIMEOUT); continue }
            val solution = solveOne(problem, deadline, canceled, minOf(remainingPoints, GraphSolve.MAX_POINTS))
            remainingPoints -= solution.points.size
            solutions += solution
        }
        return GraphSolve.Result(revision, CoreRuntime.ENGINE, System.nanoTime() - started, solutions)
    }

    private fun solveOne(problem: GraphSolve.Problem, deadline: Long, canceled: () -> Boolean, pointLimit: Int): GraphSolve.Solution {
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            engine.setIterationLimit(10_000); engine.setRecursionLimit(128); engine.setOutputSizeLimit(16_384)
            engine.setTimeConstrainedMillis(System.currentTimeMillis() + max(1L, (deadline - System.nanoTime()) / 1_000_000L))
            fun checkBudget() {
                if (canceled()) throw CancellationException("Superseded solve")
                if (System.nanoTime() >= deadline) throw Exhausted()
            }
            val first = MathGraphEvaluator.parseFunction(problem.input, problem.variable, engine)
            val second = if (problem.kind == GraphSolve.FUNCTION) MathGraphEvaluator.parseFunction(problem.secondInput, problem.secondVariable, engine) else null
            fun evaluator(function: MathGraphEvaluator.ParsedFunction): (Double) -> Double? = { axis ->
                checkBudget()
                try { function.evaluator.value(axis).takeIf(Double::isFinite) }
                catch (timeout: org.matheclipse.core.eval.exception.TimeoutException) { throw timeout }
                catch (stop: CancellationException) { throw stop }
                catch (_: RuntimeException) { null }
            }
            val f = evaluator(first)
            val yOfX = first.orientation == GraphResult.Y_OF_X
            fun point(axis: Double, value: Double) = if (yOfX) Point(axis, value) else Point(value, axis)
            val points: List<Point> = when (problem.kind) {
                GraphSolve.ZEROS -> roots(problem.minAxis, problem.maxAxis, ROOT_TOLERANCE, f) { axis -> f(axis)?.let { point(axis, it) } }
                GraphSolve.MINIMA, GraphSolve.MAXIMA -> extrema(problem.minAxis, problem.maxAxis, problem.kind == GraphSolve.MAXIMA, f, ::point)
                GraphSolve.LINE -> {
                    val (x0, y0, dx, dy) = problem.params.toList()
                    val axisStart = if (yOfX) x0 else y0
                    val valueStart = if (yOfX) y0 else x0
                    val axisDirection = if (yOfX) dx else dy
                    val valueDirection = if (yOfX) dy else dx
                    if (abs(axisDirection) <= DIRECTION_EPSILON) {
                        // A line parallel to the dependent axis crosses the graph at one axis value.
                        if (axisStart in problem.minAxis - ROOT_TOLERANCE..problem.maxAxis + ROOT_TOLERANCE)
                            listOfNotNull(f(axisStart)?.let { point(axisStart, it) })
                        else emptyList()
                    } else roots(problem.minAxis, problem.maxAxis, ROOT_TOLERANCE,
                        { axis -> f(axis)?.let { it - (valueStart + (axis - axisStart) / axisDirection * valueDirection) } },
                        { axis -> f(axis)?.let { point(axis, it) } })
                }
                GraphSolve.CIRCLE -> {
                    val (cx, cy, radius) = problem.params.toList()
                    val tolerance = max(ROOT_TOLERANCE, radius.coerceAtLeast(1.0) * 0.02)
                    roots(problem.minAxis, problem.maxAxis, tolerance, { axis ->
                        f(axis)?.let { value ->
                            val p = point(axis, value)
                            (p.x - cx) * (p.x - cx) + (p.y - cy) * (p.y - cy) - radius * radius
                        }
                    }, { axis -> f(axis)?.let { point(axis, it) } })
                        .filter { abs(hypot(it.x - cx, it.y - cy) - radius) <= max(0.05, radius * 0.001) }
                }
                GraphSolve.FUNCTION -> {
                    val other = checkNotNull(second)
                    val g = evaluator(other)
                    if (other.orientation == first.orientation) {
                        roots(problem.minAxis, problem.maxAxis, ROOT_TOLERANCE,
                            { axis -> f(axis)?.let { a -> g(axis)?.let { b -> a - b } } },
                            { axis -> f(axis)?.let { point(axis, it) } })
                    } else {
                        // f gives y(x); g gives x(y), only on g's own axis gate.
                        require(yOfX) { "Crossing requires the y(x) function first" }
                        val (gateMin, gateMax) = problem.params.toList()
                        roots(problem.minAxis, problem.maxAxis, ROOT_TOLERANCE, { x ->
                            val y = f(x) ?: return@roots null
                            if (y !in gateMin - ROOT_TOLERANCE..gateMax + ROOT_TOLERANCE) return@roots null
                            g(y)?.let { it - x }
                        }, { x -> f(x)?.let { Point(x, it) } })
                    }
                }
                GraphSolve.VALUES -> problem.params.map { axis -> Point(axis, f(axis) ?: Double.NaN) }
                else -> throw IllegalArgumentException("Unknown solve kind")
            }
            checkBudget()
            if (points.size > pointLimit) throw TooMany()
            // The host rejects a whole batch holding a point beyond ±MAX_COORDINATE (requireMatches): such
            // points are left out, and a problem left with none of the points it found is not answered.
            val bounded = if (problem.kind == GraphSolve.VALUES) points
                else points.filter { abs(it.x) <= GraphSolve.MAX_COORDINATE && abs(it.y) <= GraphSolve.MAX_COORDINATE }
            if (bounded.isEmpty() && points.isNotEmpty()) return GraphSolve.Solution(GraphSolve.UNSUPPORTED, problem.hash(), 0, emptyList())
            return GraphSolve.Solution(GraphSolve.READY, problem.hash(), first.orientation,
                bounded.map { CurveBatch.Point(it.x, it.y, false) })
        } catch (cancel: CancellationException) { throw cancel
        } catch (_: Exhausted) { return GraphSolve.Solution(GraphSolve.TIMEOUT, problem.hash(), 0, emptyList())
        } catch (_: TimeoutException) { return GraphSolve.Solution(GraphSolve.TIMEOUT, problem.hash(), 0, emptyList())
        } catch (_: org.matheclipse.core.eval.exception.TimeoutException) { return GraphSolve.Solution(GraphSolve.TIMEOUT, problem.hash(), 0, emptyList())
        } catch (_: Exception) {
            if (canceled()) throw CancellationException("Superseded solve")
            val status = if (System.nanoTime() >= deadline) GraphSolve.TIMEOUT else GraphSolve.UNSUPPORTED
            return GraphSolve.Solution(status, problem.hash(), 0, emptyList())
        } finally { EvalEngine.remove() }
    }

    private data class Point(val x: Double, val y: Double) {
        fun distanceTo(other: Point) = hypot(x - other.x, y - other.y)
        val finite get() = x.isFinite() && y.isFinite()
    }

    private fun extrema(start: Double, end: Double, findMax: Boolean, f: (Double) -> Double?,
        point: (Double, Double) -> Point): List<Point> {
        val step = ((end - start) / EXTREMUM_SAMPLES).coerceAtLeast(1e-9)
        val samples = ArrayList<Pair<Double, Double>>()
        var axis = start
        while (axis <= end + ROOT_TOLERANCE) {
            // Never past the range asked about (the last step may overshoot end by the tolerance).
            val at = axis.coerceAtMost(end)
            f(at)?.let { samples += at to it }
            axis += step
        }
        if (samples.isEmpty()) return emptyList()
        fun refine(guess: Double): Double {
            var bestAxis = guess
            var bestValue = f(guess) ?: return guess
            var probe = guess - step
            while (probe <= guess + step + ROOT_TOLERANCE) {
                val at = probe.coerceIn(start, end)
                f(at)?.let { value ->
                    if (if (findMax) value > bestValue else value < bestValue) { bestValue = value; bestAxis = at }
                }
                probe += step / 8.0
            }
            return bestAxis
        }
        val candidates = ArrayList<Point>()
        fun add(sampleAxis: Double, alwaysAdd: Boolean = false) {
            val refined = refine(sampleAxis)
            val value = f(refined) ?: return
            val candidate = point(refined, value)
            if (alwaysAdd || candidates.none { it.distanceTo(candidate) <= 0.25 }) candidates += candidate
        }
        add(samples.first().first, alwaysAdd = true)
        add(samples.last().first)
        for (index in 1 until samples.lastIndex) {
            val previous = samples[index - 1].second
            val current = samples[index].second
            val next = samples[index + 1].second
            val isCandidate = if (findMax) current >= previous && current >= next else current <= previous && current <= next
            if (isCandidate) add(samples[index].first)
        }
        return candidates
    }

    /** Crossing and tangent roots without conflating sign and residual tolerances. */
    private fun roots(start: Double, end: Double, valueTolerance: Double, residual: (Double) -> Double?,
        pointAt: (Double) -> Point?): List<Point> {
        if (!start.isFinite() || !end.isFinite() || end < start) return emptyList()
        if (start == end) {
            val value = residual(start)?.takeIf(Double::isFinite) ?: return emptyList()
            if (abs(value) > valueTolerance) return emptyList()
            return listOfNotNull(pointAt(start)?.takeIf { it.finite })
        }
        val width = end - start
        val sampleCount = width.coerceAtMost(MAX_SAMPLES.toDouble()).toInt().coerceIn(MIN_SAMPLES, MAX_SAMPLES)
        val step = width / sampleCount.toDouble()
        val axes = DoubleArray(sampleCount + 1) { index -> if (index == sampleCount) end else start + step * index }
        val values = arrayOfNulls<Double>(sampleCount + 1)
        for (index in axes.indices) values[index] = residual(axes[index])?.takeIf(Double::isFinite)
        val roots = ArrayList<Point>()
        val mergeTolerance = max(ROOT_TOLERANCE * 8.0, 1e-12)
        fun addRoot(axis: Double) {
            val point = pointAt(axis)?.takeIf { it.finite } ?: return
            if (roots.none { it.distanceTo(point) <= mergeTolerance }) roots += point
            if (roots.size > GraphSolve.MAX_POINTS) throw TooMany()
        }
        for (index in axes.indices) values[index]?.let { if (abs(it) <= valueTolerance) addRoot(axes[index]) }
        for (index in 1 until axes.size) {
            val left = values[index - 1] ?: continue
            val right = values[index] ?: continue
            if (oppositeSigns(left, right)) bisect(residual, axes[index - 1], axes[index])?.let(::addRoot)
        }
        for (index in 1 until axes.lastIndex) {
            val previous = values[index - 1] ?: continue
            val current = values[index] ?: continue
            val next = values[index + 1] ?: continue
            if (abs(current) <= abs(previous) && abs(current) <= abs(next)) {
                val axis = minimizeAbs(residual, axes[index - 1], axes[index + 1])
                val value = residual(axis)?.takeIf(Double::isFinite) ?: continue
                if (abs(value) <= valueTolerance) addRoot(axis)
            }
        }
        return roots
    }

    private fun bisect(residual: (Double) -> Double?, start: Double, end: Double): Double? {
        var left = start
        var right = end
        var leftValue = residual(left)?.takeIf(Double::isFinite) ?: return null
        val rightValue = residual(right)?.takeIf(Double::isFinite) ?: return null
        if (leftValue == 0.0) return left
        if (rightValue == 0.0) return right
        if (!oppositeSigns(leftValue, rightValue)) return null
        repeat(128) {
            if (right - left <= ROOT_TOLERANCE) return (left + right) * 0.5
            val middle = left + (right - left) * 0.5
            val middleValue = residual(middle)?.takeIf(Double::isFinite) ?: return null
            if (middleValue == 0.0) return middle
            if (oppositeSigns(leftValue, middleValue)) right = middle else { left = middle; leftValue = middleValue }
        }
        return (left + right) * 0.5
    }

    private fun minimizeAbs(residual: (Double) -> Double?, start: Double, end: Double): Double {
        var left = start
        var right = end
        repeat(96) {
            if (right - left <= ROOT_TOLERANCE) return (left + right) * 0.5
            val first = left + (right - left) / 3.0
            val second = right - (right - left) / 3.0
            val firstValue = residual(first)?.takeIf(Double::isFinite)?.let(::abs) ?: Double.POSITIVE_INFINITY
            val secondValue = residual(second)?.takeIf(Double::isFinite)?.let(::abs) ?: Double.POSITIVE_INFINITY
            if (firstValue <= secondValue) right = second else left = first
        }
        return (left + right) * 0.5
    }

    private fun oppositeSigns(first: Double, second: Double) = (first < 0.0 && second > 0.0) || (first > 0.0 && second < 0.0)
}
