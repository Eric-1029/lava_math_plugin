// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import org.matheclipse.core.basic.Config
import org.matheclipse.core.builtin.*
import org.matheclipse.core.expression.F
import org.matheclipse.core.expression.S
import org.matheclipse.core.interfaces.IAST
import org.matheclipse.core.interfaces.IExpr

internal object CoreRuntime {
    const val ENGINE = "symja-core-3.2.0/basic-exact-1/fixed-midpoint-1"
    private val initialized by lazy {
        Config.DISABLE_JMX = true
        Config.MAX_INPUT_LEAVES = 512
        Config.MAX_AST_SIZE = 4096
        Config.MAX_BIT_LENGTH = 16_384
        Config.MAX_OUTPUT_SIZE = 16_384
        Config.BUILTIN_FUNCTION_INIT = java.util.function.BooleanSupplier {
            Arithmetic.initialize(); PredicateQ.initialize(); AttributeFunctions.initialize()
            ConstantDefinitions.initialize(); ExpTrigsFunctions.initialize()
            org.matheclipse.core.reflection.system.rules.AbsRules.RULES
            org.matheclipse.core.reflection.system.rules.PowerRules.RULES
            org.matheclipse.core.reflection.system.rules.LogRules.RULES
            org.matheclipse.core.reflection.system.rules.SinRules.RULES
            org.matheclipse.core.reflection.system.rules.CosRules.RULES
            org.matheclipse.core.reflection.system.rules.TanRules.RULES
            true
        }
        F.initSymja()
    }
    fun initialize() { initialized }
    fun validate(expr: IExpr, variable: IExpr, depth: Int = 0) {
        require(depth <= 32) { "Expression too deep" }
        if (expr.isNumber || expr == variable || expr == S.Pi || expr == S.E) return
        require(expr.isAST) { "Unsupported symbol: $expr" }
        val ast = expr as IAST
        require(ast.head() in setOf(S.Plus, S.Times, S.Power, S.Sin, S.Cos, S.Tan, S.Exp, S.Log, S.Abs, S.Sqrt)) {
            "Unsupported function: ${ast.head()}"
        }
        val n = ast.size() - 1
        require(when (ast.head()) {
            S.Plus, S.Times -> n in 2..64
            S.Power -> n == 2
            S.Log -> n in 1..2
            else -> n == 1
        }) { "Invalid function arity" }
        for (i in 1 until ast.size()) validate(ast.get(i), variable, depth + 1)
    }
}
