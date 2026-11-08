// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.MathProtocol
import com.lavacrafter.plugin.math.CurveBatch
import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.expression.F
import org.matheclipse.core.generic.UnaryNumerical
import java.util.concurrent.CancellationException
import kotlin.math.abs

internal object MathCurveSampler {
    const val ENGINE = CoreRuntime.ENGINE

    fun sample(expression: String, revision: Long, minX: Double, maxX: Double,
        minY: Double, maxY: Double, count: Int, canceled: () -> Boolean): CurveBatch {
        CurveBatch.validateViewport(minX, maxX, minY, maxY)
        require(count in 2..MathProtocol.MAX_SAMPLES)
        val started = System.nanoTime()
        CoreRuntime.initialize()
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            engine.setIterationLimit(10_000)
            engine.setRecursionLimit(128)
            val variable = F.symbol("x", engine)
            val parsed = engine.parse(expression)
            CoreRuntime.validate(parsed, variable)
            val evaluator = UnaryNumerical(parsed, variable, false, false, engine)
            fun value(x: Double): Double = evaluator.value(x).let { if (it.isFinite()) it else Double.NaN }
            val points = ArrayList<CurveBatch.Point>(count)
            val span = maxY - minY
            repeat(count) { index ->
                if (canceled()) throw CancellationException("Superseded curve")
                val x = if (index == count - 1) maxX else minX + (maxX - minX) * index / (count - 1)
                val y = value(x)
                val previous = points.lastOrNull()
                var connected = previous != null && previous.y.isFinite() && y.isFinite()
                if (connected) {
                    val middle = value(previous!!.x + (x - previous.x) * .5)
                    connected = middle.isFinite() && abs(y - previous.y) <= span * 1.5 &&
                        abs(middle - (previous.y * .5 + y * .5)) <= span * .5
                }
                points += CurveBatch.Point(x, y, connected)
            }
            return CurveBatch(revision, CurveBatch.hashExpression(expression), ENGINE,
                minX, maxX, minY, maxY, System.nanoTime() - started, points)
        } finally { EvalEngine.remove() }
    }
}
