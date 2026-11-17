// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import org.matheclipse.core.basic.Config
import org.matheclipse.core.builtin.*
import org.matheclipse.core.expression.F
import org.matheclipse.core.expression.S
import org.matheclipse.core.interfaces.IAST
import org.matheclipse.core.interfaces.IExpr
import org.matheclipse.core.interfaces.IInteger
import org.matheclipse.core.interfaces.IRational
import org.matheclipse.core.interfaces.IReal

internal object CoreRuntime {
    const val ENGINE = "symja-core-3.2.0/scalar-input-6/graph-input-5/analysis-2/curve-2/derivative-1"

    /**
     * Full-width ASCII (U+FF01..U+FF5E, as a Chinese-mode keyboard or pasted text gives brackets,
     * commas and digits) and the ideographic space read as their ASCII forms. Only the interpretation
     * changes: the raw input, and the hash results are matched by, stay as typed.
     */
    fun foldFullWidth(input: String): String {
        if (input.none { it in '\uFF01'..'\uFF5E' || it == '\u3000' }) return input
        return buildString(input.length) {
            input.forEach { c ->
                append(when (c) { in '\uFF01'..'\uFF5E' -> c - 0xFEE0; '\u3000' -> ' '; else -> c })
            }
        }
    }
    private val initialized by lazy {
        Config.DISABLE_JMX = true
        Config.MAX_INPUT_LEAVES = 512
        Config.MAX_AST_SIZE = 4096
        Config.MAX_BIT_LENGTH = 16_384
        Config.MAX_OUTPUT_SIZE = 16_384
        Config.BUILTIN_FUNCTION_INIT = java.util.function.BooleanSupplier {
            Arithmetic.initialize(); PredicateQ.initialize(); AttributeFunctions.initialize()
            ConstantDefinitions.initialize(); ExpTrigsFunctions.initialize()
            IntegerFunctions.initialize(); BooleanFunctions.initialize()
            // P6-3 function analysis: Together/Cancel/Numerator, PolynomialQ/Exponent/CoefficientList, Roots.
            Algebra.initialize(); PolynomialFunctions.initialize(); RootsFunctions.initialize()
            // P7-A piecewise functions.
            PiecewiseFunctions.initialize()
            // P7-C2 derivatives: D and Derivative with their rules; the rules return pure functions
            // (Cos(#1)&), which need Function (StructureFunctions). Inputs still pass validate().
            StructureFunctions.initialize()
            S.D.setEvaluator(org.matheclipse.core.reflection.system.D())
            S.Derivative.setEvaluator(org.matheclipse.core.reflection.system.Derivative())
            org.matheclipse.core.reflection.system.rules.DRules.RULES
            org.matheclipse.core.reflection.system.rules.DerivativeRules.RULES
            org.matheclipse.core.reflection.system.rules.AbsRules.RULES
            org.matheclipse.core.reflection.system.rules.PowerRules.RULES
            org.matheclipse.core.reflection.system.rules.LogRules.RULES
            org.matheclipse.core.reflection.system.rules.SinRules.RULES
            org.matheclipse.core.reflection.system.rules.CosRules.RULES
            org.matheclipse.core.reflection.system.rules.TanRules.RULES
            // P7-C2: special values of sec, csc and cot (sec(π/4)² = 2 is a slope of tan).
            org.matheclipse.core.reflection.system.rules.SecRules.RULES
            org.matheclipse.core.reflection.system.rules.CscRules.RULES
            org.matheclipse.core.reflection.system.rules.CotRules.RULES
            org.matheclipse.core.reflection.system.rules.ArcSinRules.RULES
            org.matheclipse.core.reflection.system.rules.ArcCosRules.RULES
            org.matheclipse.core.reflection.system.rules.ArcTanRules.RULES
            true
        }
        F.initSymja()
    }
    fun initialize() { initialized }
    /** Heads of a piecewise function: rows are {value, condition} lists of comparisons joined by And. */
    private val PIECEWISE = setOf(S.Piecewise, S.List, S.Less, S.LessEqual, S.Greater, S.GreaterEqual, S.And)
    /** [others]: further variables (P7-B3 implicit curves have x and y). */
    fun validate(expr: IExpr, variable: IExpr, depth: Int = 0, extended: Boolean = false, others: Set<IExpr> = emptySet()) {
        require(depth <= 32) { "Expression too deep" }
        if (expr.isNumber || expr == variable || expr in others || expr == S.Pi || expr == S.E) return
        // P7-A piecewise functions: the default value and an always-true condition.
        if (extended && (expr == S.True || expr == S.Indeterminate)) return
        require(expr.isAST) { "Unsupported symbol: $expr" }
        val ast = expr as IAST
        if (extended && ast.head() in PIECEWISE) {
            val n = ast.size() - 1
            require(when (ast.head()) {
                S.Piecewise -> n in 1..2
                S.List -> n in 1..16
                S.And -> n in 2..8
                else -> n == 2
            }) { "Invalid piecewise arity" }
            for (i in 1 until ast.size()) validate(ast.get(i), variable, depth + 1, extended, others)
            return
        }
        val basic = setOf(S.Plus, S.Times, S.Power, S.Sin, S.Cos, S.Tan, S.Exp, S.Log, S.Abs, S.Sqrt)
        val scalar = setOf(S.ArcSin, S.ArcCos, S.ArcTan, S.Sinh, S.Cosh, S.Tanh, S.Sec, S.Csc, S.Cot,
            S.Floor, S.Ceiling, S.Round, S.Min, S.Max, S.Surd)
        require(ast.head() in basic || (extended && ast.head() in scalar)) {
            "Unsupported function: ${ast.head()}"
        }
        val n = ast.size() - 1
        require(when (ast.head()) {
            S.Plus, S.Times -> n in 2..64
            S.Min, S.Max -> n in 1..64
            S.Power, S.Surd -> n == 2
            S.Log -> n in 1..2
            else -> n == 1
        }) { "Invalid function arity" }
        for (i in 1 until ast.size()) validate(ast.get(i), variable, depth + 1, extended, others)
    }
    fun guardExactPowers(node: IExpr, allowInexact: Boolean = false, engine: org.matheclipse.core.eval.EvalEngine? = null) {
        if (node is IAST) {
            for (i in 1 until node.size()) guardExactPowers(node.get(i), allowInexact, engine)
            if (node.head() == S.Surd) {
                val index = node.get(2)
                require(index is IInteger && index.toBigNumerator().signum() > 0 && index.toBigNumerator().bitLength() <= 9) { "Root index exceeds exact budget" }
                fun smallRootArg(arg: IExpr) {
                    if (arg is IInteger) require(arg.toBigNumerator().abs().toString().length <= 12) { "Root argument exceeds exact budget" }
                    if (arg is IAST) for (i in 1 until arg.size()) smallRootArg(arg.get(i))
                }
                smallRootArg(node.get(1))
            }
            if (node.head() == S.Power) {
                val exponent = engine?.evaluate(node.get(2)) ?: node.get(2)
                val approximateExponent = if (allowInexact && engine != null) runCatching { engine.evalDouble(exponent) }.getOrNull() else null
                require((exponent is IRational && exponent.toBigNumerator().abs().bitLength() <= 9 && exponent.toBigDenominator().bitLength() <= 9) ||
                    (allowInexact && exponent is IReal && exponent.isInexactNumber && exponent.doubleValue().isFinite() && kotlin.math.abs(exponent.doubleValue()) <= 511) ||
                    (exponent !is IRational && approximateExponent != null && approximateExponent.isFinite() && kotlin.math.abs(approximateExponent) <= 511)) { "Power exceeds exact budget" }
                if (!exponent.isInteger) {
                    fun smallRootArg(arg: IExpr) {
                        if (arg is IInteger) require(arg.toBigNumerator().abs().toString().length <= 12) { "Root argument exceeds exact budget" }
                        if (arg is IAST) for (i in 1 until arg.size()) smallRootArg(arg.get(i))
                    }
                    smallRootArg(node.get(1))
                }
            }
        }
    }
}
