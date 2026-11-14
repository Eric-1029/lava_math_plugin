// SPDX-License-Identifier: GPL-3.0-only
package com.lavacrafter.math.plugin

import com.lavacrafter.plugin.math.MathValue
import com.lavacrafter.plugin.math.MathValue.Kind
import com.lavacrafter.plugin.math.MathValue.Operator
import java.math.BigInteger

/**
 * P6-2: the usual simplest form of an exact result. Every part of the value that is a sum of rational
 * multiples of square roots of integers is rewritten as such a sum, with rationalized denominators,
 * combined radicals and simple nested roots denested; other factors (π, e, sin, log, …) are kept.
 * Only value-preserving rewrites are made; anything outside the bounds is left as Core gave it.
 */
internal object ExactNormalForm {
    private const val MAX_DIGITS = 200
    private const val MAX_TERMS = 16
    private const val MAX_POWER = 16
    private val TRIAL_LIMIT = BigInteger.valueOf(1_000_000)
    // BigInteger's TWO constant and sqrt() are API 33; the plugin runs from API 24.
    private val TWO = BigInteger.valueOf(2)

    /** ⌊√n⌋ for n ≥ 0 by Newton's method. */
    internal fun isqrt(n: BigInteger): BigInteger {
        require(n.signum() >= 0)
        if (n.signum() == 0) return n
        var x = BigInteger.ONE.shiftLeft((n.bitLength() + 1) / 2)
        while (true) {
            val next = (x + n / x).shiftRight(1)
            if (next >= x) return x
            x = next
        }
    }

    fun normalize(value: MathValue): MathValue {
        val normalized = runCatching { rewrite(value) }.getOrNull() ?: return value
        val before = runCatching { value.evaluateDouble() }.getOrNull()
        val after = runCatching { normalized.evaluateDouble() }.getOrNull()
        // A guard against a wrong rewrite; a value without a finite double keeps Core's form.
        if (before == null || after == null || !before.isFinite() || !after.isFinite()) return value
        val scale = maxOf(1.0, kotlin.math.abs(before))
        return if (kotlin.math.abs(before - after) <= 1e-9 * scale) normalized else value
    }

    private fun rewrite(value: MathValue): MathValue {
        radicals(value)?.let { return it.toValue() }
        if (value.kind != Kind.APPLY) return value
        if (value.operator == Operator.SQRT) radicals(value.arguments[0])?.let { inner -> outOfRoot(inner)?.let { return it } }
        val children = value.arguments.map(::rewrite)
        if (value.operator == Operator.TIMES) {
            // Representable factors multiply into one coefficient; the others follow it.
            var coefficient = Radicals.ONE
            val others = mutableListOf<MathValue>()
            for (child in value.arguments) {
                val r = radicals(child)
                if (r != null) coefficient = coefficient.times(r) ?: return MathValue.apply(Operator.TIMES, children)
                else others += rewrite(child)
            }
            if (coefficient.isZero()) return MathValue.integer("0")
            if (others.isEmpty()) return coefficient.toValue()
            val head = coefficient.factors()
            return if (head.isEmpty() && others.size == 1) others.single() else MathValue.apply(Operator.TIMES, head + others)
        }
        return MathValue.apply(value.operator, children)
    }

    /**
     * √r for an r that does not denest: its rational content leaves the root, keeping integer
     * coefficients inside: √((5 − √5)/8) = √(10 − 2√5)/4.
     */
    private fun outOfRoot(inner: Radicals): MathValue? {
        if (inner.terms.size < 2) return null
        val content = inner.content()
        val root = Radicals.rational(content).sqrt() ?: return null
        val (m, q) = root.terms.entries.single()
        val rest = inner.times(Radicals.rational(content.inverse()))?.times(Radicals.rational(Q(m, BigInteger.ONE))) ?: return null
        val sqrt = MathValue.apply(Operator.SQRT, listOf(rest.toValue(factorContent = false)))
        return if (q == Q.ONE) sqrt else MathValue.apply(Operator.TIMES, listOf(q.toValue(), sqrt))
    }

    /** The value as Σ qᵢ√sᵢ, or null when it is not one (or exceeds the bounds). */
    private fun radicals(value: MathValue): Radicals? {
        return when (value.kind) {
        Kind.INTEGER -> Radicals.rational(Q(BigInteger(value.text), BigInteger.ONE))
        Kind.RATIONAL -> Radicals.rational(Q(BigInteger(value.text), BigInteger(value.denominator)))
        Kind.APPLY -> when (value.operator) {
            Operator.PLUS -> value.arguments.fold(Radicals.ZERO as Radicals?) { sum, term -> sum?.plus(radicals(term) ?: return null) }
            Operator.TIMES -> value.arguments.fold(Radicals.ONE as Radicals?) { product, factor -> product?.times(radicals(factor) ?: return null) }
            Operator.SQRT -> radicals(value.arguments[0])?.sqrt()
            Operator.POWER -> {
                val base = radicals(value.arguments[0])
                val exponent = value.arguments[1]
                when {
                    base == null -> null
                    exponent.kind == Kind.INTEGER -> base.pow(exponent.text.toIntOrNull() ?: return null)
                    exponent.kind == Kind.RATIONAL && exponent.denominator == "2" ->
                        base.sqrt()?.pow(exponent.text.toIntOrNull() ?: return null)
                    else -> null
                }
            }
            else -> null
        }
        else -> null
    }
    }

    /** A rational number in lowest terms with a positive denominator. */
    private class Q(n: BigInteger, d: BigInteger) {
        val num: BigInteger; val den: BigInteger
        init {
            require(d.signum() != 0)
            val g = n.gcd(d).let { if (it.signum() == 0) BigInteger.ONE else it }
            val sign = if (d.signum() < 0) -1 else 1
            num = n.divide(g).multiply(BigInteger.valueOf(sign.toLong())); den = d.divide(g).abs()
            require(num.toString().length <= MAX_DIGITS && den.toString().length <= MAX_DIGITS)
        }
        operator fun plus(o: Q) = Q(num * o.den + o.num * den, den * o.den)
        operator fun times(o: Q) = Q(num * o.num, den * o.den)
        operator fun unaryMinus() = Q(num.negate(), den)
        fun inverse() = Q(den, num)
        fun isZero() = num.signum() == 0
        fun signum() = num.signum()
        override fun equals(other: Any?) = other is Q && num == other.num && den == other.den
        override fun hashCode() = num.hashCode() * 31 + den.hashCode()
        fun toValue(): MathValue = if (den == BigInteger.ONE) MathValue.integer(num.toString()) else MathValue.rational(num.toString(), den.toString())
        companion object { val ZERO = Q(BigInteger.ZERO, BigInteger.ONE); val ONE = Q(BigInteger.ONE, BigInteger.ONE) }
    }

    /** Σ coefficient·√radicand, radicands square-free as far as trial division finds (1 is the rational part). */
    private class Radicals(val terms: Map<BigInteger, Q>) {
        fun isZero() = terms.isEmpty()
        fun plus(o: Radicals): Radicals? {
            val sum = terms.toMutableMap()
            o.terms.forEach { (s, q) -> val r = (sum[s] ?: Q.ZERO) + q; if (r.isZero()) sum.remove(s) else sum[s] = r }
            return if (sum.size > MAX_TERMS) null else Radicals(sum)
        }
        fun times(o: Radicals): Radicals? {
            var result: Radicals = ZERO
            for ((s1, q1) in terms) for ((s2, q2) in o.terms) {
                val (outside, inside) = squareFree(s1 * s2) ?: return null
                result = result.plus(Radicals(mapOf(inside to q1 * q2 * Q(outside, BigInteger.ONE)))) ?: return null
            }
            return result
        }
        fun pow(k: Int): Radicals? {
            if (k < -MAX_POWER || k > MAX_POWER) return null
            if (k < 0) return inverse()?.pow(-k)
            var result: Radicals = ONE
            repeat(k) { result = result.times(this) ?: return null }
            return result
        }
        /** 1/x when the conjugate makes the denominator rational: one or two terms. */
        fun inverse(): Radicals? {
            val list = terms.entries.toList()
            return when (list.size) {
                1 -> { val (s, q) = list[0]; Radicals(mapOf(s to (q * Q(s, BigInteger.ONE)).inverse())) }
                2 -> {
                    val conjugate = Radicals(mapOf(list[0].key to list[0].value, list[1].key to -list[1].value))
                    val norm = times(conjugate) ?: return null
                    val rational = norm.terms[BigInteger.ONE]?.takeIf { norm.terms.size == 1 } ?: return null
                    conjugate.times(rational(rational.inverse()))
                }
                else -> null
            }
        }
        fun sqrt(): Radicals? {
            if (terms.isEmpty()) return ZERO
            val list = terms.entries.toList()
            if (list.size == 1 && list[0].key == BigInteger.ONE) {
                val q = list[0].value
                if (q.signum() < 0) return null
                // √(n/d) = √(n·d)/d
                val (outside, inside) = squareFree(q.num * q.den) ?: return null
                return Radicals(mapOf(inside to Q(outside, q.den)))
            }
            // √(a + b√c) = √x + sign(b)·√y with x, y = (a ± √(a² − b²c))/2, when a² − b²c is a rational square.
            if (list.size == 2 && terms.containsKey(BigInteger.ONE)) {
                val a = terms.getValue(BigInteger.ONE)
                val (c, b) = list.first { it.key != BigInteger.ONE }
                val d = a * a + -(b * b * Q(c, BigInteger.ONE))
                val root = rationalSqrt(d)
                if (root != null && a.signum() > 0) {
                    val half = Q(BigInteger.ONE, TWO)
                    val x = rational((a + root) * half).sqrt()
                    val y = rational((a + -root) * half).sqrt()
                    if (x != null && y != null) return x.plus(if (b.signum() < 0) y.times(rational(-Q.ONE))!! else y)
                }
            }
            return null
        }

        /** [factorContent] false keeps the sum distributed (inside a root: 10 − 2√5). */
        fun toValue(factorContent: Boolean = true): MathValue {
            if (terms.isEmpty()) return MathValue.integer("0")
            if (terms.size == 1) return monomial(terms.keys.single(), terms.values.single())
            if (!factorContent) return MathValue.apply(Operator.PLUS, ordered(terms).map { (s, q) -> monomial(s, q) })
            // Common rational content outside: (√2 + √6)/4, 2(…)
            val content = content()
            val inner = terms.mapValues { (_, q) -> q * content.inverse() }
            val sum = MathValue.apply(Operator.PLUS, ordered(inner).map { (s, q) -> monomial(s, q) })
            return if (content == Q.ONE) sum else MathValue.apply(Operator.TIMES, listOf(content.toValue(), sum))
        }
        /** The coefficient's factors for a product: [q, √s] or [content, (sum)], nothing for 1. */
        fun factors(): List<MathValue> {
            if (terms.size == 1) {
                val (s, q) = terms.entries.single()
                return listOfNotNull(q.takeIf { it != Q.ONE }?.toValue(), sqrtValue(s).takeIf { s != BigInteger.ONE })
            }
            return toValue().let { if (it.kind == Kind.APPLY && it.operator == Operator.TIMES) it.arguments else listOf(it) }
        }
        fun content(): Q {
            val values = terms.values
            val numerators = values.map { it.num.abs() }.reduce(BigInteger::gcd)
            val denominators = values.map { it.den }.reduce { x, y -> x / x.gcd(y) * y }
            // All terms negative: the sign goes outside, −(725 + 9√290)/145.
            val sign = if (values.all { it.signum() < 0 }) BigInteger.ONE.negate() else BigInteger.ONE
            return Q(numerators * sign, denominators)
        }
        /** Positive terms before negative ones; within each, the rational part first when positive and
         *  last when negative, radicals by radicand: 1 + √2, √2 − 1, √3 − √2, 10 − 2√5. */
        private fun ordered(inner: Map<BigInteger, Q>): List<Pair<BigInteger, Q>> {
            val sorted = inner.toSortedMap().toList()
            val positive = sorted.filter { it.second.signum() > 0 }
            val negative = sorted.filter { it.second.signum() < 0 }
            return positive + negative.filter { it.first != BigInteger.ONE } + negative.filter { it.first == BigInteger.ONE }
        }
        private fun monomial(s: BigInteger, q: Q): MathValue = when {
            s == BigInteger.ONE -> q.toValue()
            q == Q.ONE -> sqrtValue(s)
            else -> MathValue.apply(Operator.TIMES, listOf(q.toValue(), sqrtValue(s)))
        }

        companion object {
            val ZERO = Radicals(emptyMap())
            val ONE = Radicals(mapOf(BigInteger.ONE to Q.ONE))
            fun rational(q: Q) = if (q.isZero()) ZERO else Radicals(mapOf(BigInteger.ONE to q))
        }
    }

    private fun sqrtValue(s: BigInteger) = MathValue.apply(Operator.SQRT, listOf(MathValue.integer(s.toString())))

    /** n = outside²·inside with inside square-free as far as trial division to 10⁶ finds; null for n ≤ 0 or too large. */
    private fun squareFree(n: BigInteger): Pair<BigInteger, BigInteger>? {
        if (n.signum() <= 0 || n.toString().length > MAX_DIGITS) return null
        var rest = n; var outside = BigInteger.ONE; var inside = BigInteger.ONE
        var p = TWO
        while (p <= TRIAL_LIMIT && p * p <= rest) {
            var count = 0
            while (rest.mod(p).signum() == 0) { rest /= p; count++ }
            outside *= p.pow(count / 2); if (count % 2 == 1) inside *= p
            p = if (p == TWO) BigInteger.valueOf(3) else p + TWO
        }
        val root = isqrt(rest)
        if (root * root == rest) outside *= root else inside *= rest
        return outside to inside
    }

    private fun rationalSqrt(q: Q): Q? {
        if (q.signum() < 0) return null
        val n = isqrt(q.num); val d = isqrt(q.den)
        return if (n * n == q.num && d * d == q.den) Q(n, d) else null
    }
}

/** A double for the value, for the normal form's guard. */
internal fun MathValue.evaluateDouble(): Double = when (kind) {
    Kind.INTEGER -> text.toBigInteger().toDouble()
    Kind.RATIONAL -> java.math.BigDecimal(text).divide(java.math.BigDecimal(denominator), java.math.MathContext.DECIMAL64).toDouble()
    Kind.DECIMAL -> text.toDouble()
    Kind.SYMBOL -> when (text) { "Pi" -> Math.PI; "E" -> Math.E; else -> error("symbol $text") }
    Kind.APPLY -> {
        val a = arguments.map { it.evaluateDouble() }
        when (operator!!) {
            Operator.PLUS -> a.sum(); Operator.TIMES -> a.fold(1.0, Double::times)
            Operator.POWER -> Math.pow(a[0], a[1]); Operator.SQRT -> kotlin.math.sqrt(a[0])
            Operator.SIN -> kotlin.math.sin(a[0]); Operator.COS -> kotlin.math.cos(a[0]); Operator.TAN -> kotlin.math.tan(a[0])
            Operator.EXP -> kotlin.math.exp(a[0]); Operator.ABS -> kotlin.math.abs(a[0])
            Operator.LOG -> if (a.size == 2) kotlin.math.ln(a[1]) / kotlin.math.ln(a[0]) else kotlin.math.ln(a[0])
        }
    }
}
