// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.api.PluginProtocol
import com.lavacrafter.plugin.api.math.CurveBatch
import org.matheclipse.core.eval.EvalEngine
import org.matheclipse.core.basic.Config
import org.matheclipse.core.builtin.Arithmetic
import org.matheclipse.core.builtin.AttributeFunctions
import org.matheclipse.core.builtin.ConstantDefinitions
import org.matheclipse.core.builtin.ExpTrigsFunctions
import org.matheclipse.core.builtin.PredicateQ
import org.matheclipse.core.expression.F
import org.matheclipse.core.expression.S
import org.matheclipse.core.generic.UnaryNumerical
import org.matheclipse.core.interfaces.IAST
import org.matheclipse.core.interfaces.IExpr
import java.util.concurrent.CancellationException
import kotlin.math.abs

internal object MathCurveSampler {
    const val ENGINE = "symja-core-3.2.0/numeric-basic-1/fixed-midpoint-1"
    private val initialized by lazy {
        Config.DISABLE_JMX = true
        Config.BUILTIN_FUNCTION_INIT = java.util.function.BooleanSupplier {
            Arithmetic.initialize()
            PredicateQ.initialize()
            AttributeFunctions.initialize()
            ConstantDefinitions.initialize()
            ExpTrigsFunctions.initialize()
            true
        }
        F.initSymja()
    }

    fun sample(expression: String, revision: Long, minX: Double, maxX: Double,
        minY: Double, maxY: Double, count: Int, canceled: () -> Boolean): CurveBatch {
        CurveBatch.validateViewport(minX, maxX, minY, maxY)
        require(count in 2..PluginProtocol.MAX_SAMPLES)
        val started = System.nanoTime()
        initialized
        val engine = EvalEngine(true)
        EvalEngine.set(engine)
        try {
            engine.setIterationLimit(10_000)
            engine.setRecursionLimit(128)
            val variable = F.symbol("x", engine)
            val parsed = engine.parse(expression)
            fun validate(expr: IExpr, depth: Int = 0) {
                require(depth <= 32) { "Expression too deep" }
                if (expr.isNumber() || expr == variable || expr == S.Pi || expr == S.E) return
                require(expr.isAST()) { "Unsupported symbol: $expr" }
                val ast = expr as IAST
                require(ast.head() in setOf(S.Plus, S.Times, S.Power, S.Sin, S.Cos, S.Tan, S.Exp, S.Log, S.Abs, S.Sqrt)) {
                    "Unsupported plot function: ${ast.head()}"
                }
                for (i in 1 until ast.size()) validate(ast.get(i), depth + 1)
            }
            validate(parsed)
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
