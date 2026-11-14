// SPDX-License-Identifier: Apache-2.0
// Adapted from lava_note MathExpressions.kt, Copyright 2026 Muchen Jiang (lava-crafter).
package com.lavacrafter.math.plugin

import org.matheclipse.core.eval.EvalEngine

internal class ScalarInput(private val engine: EvalEngine) {
    private var normalizations = 0
    var approximateInput = false
        private set
    private val builtInFunctionNames = setOf(
        "sin",
        "cos",
        "tan",
        "asin",
        "acos",
        "atan",
        "sinh",
        "cosh",
        "tanh",
        "abs",
        "sqrt",
        "log",
        "ln",
        "exp",
        "floor",
        "ceil",
        "round",
        "min",
        "max"
    )

    private val knownFunctions = builtInFunctionNames + setOf("sec", "csc", "cot", "surd")

    fun normalizeMathExpression(rawInput: String, variableName: String = "__constant__"): String {
        require(++normalizations <= 64) { "Input nesting exceeds budget" }
        require(rawInput.length <= 16384) { "Expanded input exceeds budget" }
        var expression = stripMathDelimiters(CoreRuntime.foldFullWidth(rawInput).trim())
        var nesting = 0
        for (character in expression) {
            when (character) {
                '(', '{', '[' -> require(++nesting <= 32) { "Input nesting exceeds budget" }
                ')', '}', ']' -> require(--nesting >= 0) { "Unbalanced input" }
            }
        }
        require(nesting == 0) { "Unbalanced input" }
        if (expression.isEmpty()) {
            return "0"
        }
        piecewise(expression, variableName)?.let { return it }

        expression = replaceLatexOperatorNames(expression)
        expression = replaceLatexAbsoluteValue(expression)
        expression = replaceLatexFiniteSums(expression, variableName)
        expression = replaceLatexLogWithBase(expression, variableName)
        expression = replaceLatexFractions(expression)
        expression = replaceLatexSqrt(expression)
        expression = expression.replace("\\left", "")
        expression = expression.replace("\\right", "")
        expression = expression.replace("\\cdot", "*")
        expression = expression.replace("\\times", "*")
        expression = expression.replace("\\div", "/")
        expression = expression.replace('×', '*')
        expression = expression.replace('·', '*')
        expression = expression.replace('÷', '/')
        expression = expression.replace("\\pi", "pi")
        expression = expression.replace("\\e", "e")
        expression = expression.replace("\\ln", "ln")
        expression = expression.replace("\\sin", "sin")
        expression = expression.replace("\\cos", "cos")
        expression = expression.replace("\\tan", "tan")
        expression = expression.replace("\\cot", "cot")
        expression = expression.replace("\\sec", "sec")
        expression = expression.replace("\\csc", "csc")
        expression = expression.replace("\\asin", "asin")
        expression = expression.replace("\\acos", "acos")
        expression = expression.replace("\\atan", "atan")
        expression = expression.replace("\\abs", "abs")
        expression = expression.replace("\\log", "log")
        expression = expression.replace("\\exp", "exp")
        expression = expression.replace('{', '(')
        expression = expression.replace('}', ')')
        expression = expression.replace(Regex("\\s+"), "")
        expression = insertImplicitMultiplication(expression, variableName)
        expression = normalizeConstants(expression)
        val aliases = mapOf("ln" to "Log", "ceil" to "Ceiling", "asin" to "ArcSin", "acos" to "ArcCos", "atan" to "ArcTan")
        expression = Regex("[A-Za-z_][A-Za-z0-9_]*").replace(expression) { aliases[it.value] ?: it.value }
        require(expression.length <= 16384) { "Expanded input exceeds budget" }
        return expression.ifBlank { "0" }
    }

    /**
     * P7-A: a whole-input `\begin{cases} value & condition \\ … \end{cases}` as Core
     * `Piecewise({{value, condition}, …}, default)`. Conditions are comparisons (`<`, `\le`, `≥`, …),
     * possibly chained (`0 \le x < 1`) or joined by `\land`/`and`/`,`; a last row `otherwise`/`else`
     * is the default. Without one the function is undefined where no condition holds (not 0).
     */
    private fun piecewise(expression: String, variableName: String): String? {
        val match = Regex("^\\\\begin\\{cases\\}(.*)\\\\end\\{cases\\}$", RegexOption.DOT_MATCHES_ALL).find(expression) ?: return null
        val rows = match.groupValues[1].split("\\\\").map { it.trim() }.filter { it.isNotEmpty() }
        require(rows.size in 1..16) { "Piecewise row budget exceeded" }
        val cases = mutableListOf<String>()
        var default = "Indeterminate"
        rows.forEachIndexed { index, row ->
            val amp = row.indexOf('&')
            require(amp > 0) { "Piecewise row needs a condition" }
            val value = normalizeMathExpression(row.substring(0, amp), variableName)
            val condition = Regex("\\\\(text|mathrm|textrm)\\{([^{}]*)\\}").replace(row.substring(amp + 1)) { it.groupValues[2] }
                .trim().removePrefix("if").removePrefix("for").trim()
            if (condition.lowercase() in setOf("otherwise", "else", "sonst")) {
                require(index == rows.lastIndex) { "Only the last piecewise row may be otherwise" }
                default = value
            } else cases += "{$value,${condition(condition, variableName)}}"
        }
        require(cases.isNotEmpty()) { "Piecewise needs a condition" }
        return "Piecewise({${cases.joinToString(",")}},$default)"
    }

    private fun condition(text: String, variableName: String): String {
        var normalized = text.replace("≤", "<=").replace("≥", ">=")
        // Whole macro names only: \le must not match inside \left.
        for ((macro, to) in listOf("leqslant" to "<=", "geqslant" to ">=", "leq" to "<=", "geq" to ">=", "le" to "<=", "ge" to ">=",
            "lt" to "<", "gt" to ">", "land" to ",", "wedge" to ","))
            normalized = Regex("\\\\$macro(?![A-Za-z])").replace(normalized, to)
        normalized = Regex("(?i)\\band\\b").replace(normalized, ",")
        // Conditions are joined by top-level commas only (\min(x,1) keeps its own).
        val parts = mutableListOf<String>(); var depth = 0; var start = 0
        normalized.forEachIndexed { i, ch ->
            when (ch) { '(', '{', '[' -> depth++; ')', '}', ']' -> depth--; ',' -> if (depth == 0) { parts += normalized.substring(start, i); start = i + 1 } }
        }
        parts += normalized.substring(start)
        parts.replaceAll { it.trim() }; parts.removeAll { it.isEmpty() }
        require(parts.size in 1..4) { "Piecewise condition budget exceeded" }
        val comparisons = parts.flatMap { part ->
            val pieces = Regex("<=|>=|<|>").split(part)
            val operators = Regex("<=|>=|<|>").findAll(part).map { it.value }.toList()
            require(operators.size in 1..2 && pieces.size == operators.size + 1) { "Unsupported piecewise condition" }
            val operands = pieces.map { normalizeMathExpression(it, variableName) }
            operators.indices.map { "(${operands[it]})${operators[it]}(${operands[it + 1]})" }
        }
        return if (comparisons.size == 1) comparisons.single() else "And(${comparisons.joinToString(",")})"
    }

    private fun stripMathDelimiters(input: String): String {
        var result = input.trim()
        if (result.startsWith("$") && result.endsWith("$") && result.length > 1) {
            result = result.substring(1, result.lastIndex)
        }
        if (result.startsWith("\\(") && result.endsWith("\\)")) {
            result = result.substring(2, result.length - 2)
        }
        if (result.startsWith("\\[") && result.endsWith("\\]")) {
            result = result.substring(2, result.length - 2)
        }
        return result.trim()
    }

    private fun normalizeConstants(input: String): String {
        return input
            .replace(Regex("(?<![A-Za-z_])pi(?![A-Za-z_])"), "Pi")
            .replace(Regex("(?<![A-Za-z_])e(?![A-Za-z_])"), "E")
    }

    private fun insertImplicitMultiplication(input: String, variableName: String): String {
        val tokens = tokenizeExpression(input)
        require(tokens.size <= 1024 && tokens.count { it in setOf("+", "-", "*", "/", "^") } <= 128) { "Input token budget exceeded" }
        if (tokens.isEmpty()) {
            return input
        }

        val builder = StringBuilder()
        tokens.forEachIndexed { index, token ->
            if (index > 0 && needsImplicitMultiplication(tokens[index - 1], token, variableName)) {
                builder.append('*')
            }
            builder.append(normalizeNumericToken(token, variableName))
        }
        return builder.toString()
    }

    private fun normalizeNumericToken(token: String, variableName: String): String {
        if (classifyToken(token, variableName) == TokenType.NUMBER && ('.' in token || 'e' in token.lowercase())) {
            approximateInput = true
        }
        if (classifyToken(token, variableName) != TokenType.NUMBER || (!token.contains('e') && !token.contains('E'))) {
            return token
        }
        val decimal = java.math.BigDecimal(token)
        require(kotlin.math.abs(decimal.scale().toLong()) <= 400 && decimal.precision() <= 2048) { "Numeric literal exceeds budget" }
        val plain = decimal.toPlainString()
        return if ('.' in plain) plain else "$plain.0"
    }

    private fun needsImplicitMultiplication(previousToken: String, nextToken: String, variableName: String): Boolean {
        val previousType = classifyToken(previousToken, variableName)
        val nextType = classifyToken(nextToken, variableName)
        if (previousType == TokenType.FUNCTION && nextType == TokenType.OPEN_PAREN) {
            return false
        }
        return when (previousType) {
            TokenType.NUMBER, TokenType.IDENTIFIER, TokenType.CLOSE_PAREN -> nextType == TokenType.NUMBER || nextType == TokenType.IDENTIFIER || nextType == TokenType.OPEN_PAREN
            TokenType.FUNCTION -> nextType == TokenType.NUMBER || nextType == TokenType.IDENTIFIER
            else -> false
        }
    }

    private enum class TokenType {
        NUMBER,
        IDENTIFIER,
        FUNCTION,
        OPEN_PAREN,
        CLOSE_PAREN,
        OPERATOR,
        COMMA,
        OTHER
    }

    private fun classifyToken(token: String, variableName: String): TokenType {
        return when {
            token == "(" -> TokenType.OPEN_PAREN
            token == ")" -> TokenType.CLOSE_PAREN
            token == "," -> TokenType.COMMA
            token in listOf("+", "-", "*", "/", "^") -> TokenType.OPERATOR
            token.matches(Regex("^(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?$")) -> TokenType.NUMBER
            token.matches(Regex("^[A-Za-z_][A-Za-z0-9_]*$")) && token.lowercase() in knownFunctions -> TokenType.FUNCTION
            token.matches(Regex("^[A-Za-z_][A-Za-z0-9_]*$")) || token == variableName -> TokenType.IDENTIFIER
            else -> TokenType.OTHER
        }
    }

    private fun tokenizeExpression(input: String): List<String> {
        val tokens = mutableListOf<String>()
        var index = 0
        while (index < input.length) {
            val current = input[index]
            when {
                current.isWhitespace() -> index += 1
                current.isDigit() || current == '.' -> {
                    val start = index
                    index += 1
                    while (index < input.length) {
                        val next = input[index]
                        if (next.isDigit() || next == '.') {
                            index += 1
                        } else {
                            break
                        }
                    }
                    if (index < input.length && (input[index] == 'e' || input[index] == 'E')) {
                        var exponentEnd = index + 1
                        if (exponentEnd < input.length && (input[exponentEnd] == '+' || input[exponentEnd] == '-')) {
                            exponentEnd += 1
                        }
                        val exponentDigitsStart = exponentEnd
                        while (exponentEnd < input.length && input[exponentEnd].isDigit()) {
                            exponentEnd += 1
                        }
                        if (exponentEnd > exponentDigitsStart) {
                            index = exponentEnd
                        }
                    }
                    tokens += input.substring(start, index)
                }
                current.isLetter() || current == '_' -> {
                    val start = index
                    index += 1
                    while (index < input.length) {
                        val next = input[index]
                        if (next.isLetterOrDigit() || next == '_') {
                            index += 1
                        } else {
                            break
                        }
                    }
                    tokens += input.substring(start, index)
                }
                current == '(' || current == ')' || current == ',' || current == '+' || current == '-' || current == '*' || current == '/' || current == '^' -> {
                    tokens += current.toString()
                    index += 1
                }
                else -> {
                    tokens += current.toString()
                    index += 1
                }
            }
        }
        return tokens
    }

    private fun replaceLatexFractions(input: String): String {
        var result = input
        while (true) {
            val fractionIndex = result.indexOf("\\frac")
            if (fractionIndex < 0) {
                return result
            }
            val numeratorStart = fractionIndex + 5
            val numerator = readBracedBlock(result, numeratorStart) ?: return result
            val denominator = readBracedBlock(result, numerator.nextIndex) ?: return result
            val replacement = "((${numerator.content})/(${denominator.content}))"
            result = result.substring(0, fractionIndex) + replacement + result.substring(denominator.nextIndex)
        }
    }

    private fun replaceLatexSqrt(input: String): String {
        var result = input
        while (true) {
            val sqrtIndex = result.indexOf("\\sqrt")
            if (sqrtIndex < 0) {
                return result
            }
            var cursor = sqrtIndex + 5
            while (cursor < result.length && result[cursor].isWhitespace()) {
                cursor += 1
            }
            val degree = if (cursor < result.length && result[cursor] == '[') {
                val block = readDelimitedBlock(result, cursor, '[', ']') ?: return result
                cursor = block.nextIndex
                block.content
            } else {
                null
            }
            val argument = readBracedBlock(result, cursor) ?: return result
            val replacement = if (degree.isNullOrBlank()) {
                "sqrt(${argument.content})"
            } else {
                val index = evaluateConstantInteger(degree, "__constant__")
                require(index != null && index in 1..511) { "Root index exceeds exact budget" }
                "Surd(${argument.content},$index)"
            }
            result = result.substring(0, sqrtIndex) + replacement + result.substring(argument.nextIndex)
        }
    }

    private fun replaceLatexOperatorNames(input: String): String {
        return Regex("""\\operatorname\s*\{([A-Za-z]+)\}""").replace(input) { match ->
            match.groupValues[1]
        }
    }

    private fun replaceLatexAbsoluteValue(input: String): String {
        var result = input
        val pairedBars = listOf("\\left|", "\\right|")
        while (true) {
            val start = result.indexOf(pairedBars[0])
            if (start < 0) {
                return result
            }
            val end = result.indexOf(pairedBars[1], start + pairedBars[0].length)
            if (end < 0) {
                return result
            }
            val content = result.substring(start + pairedBars[0].length, end)
            result = result.substring(0, start) + "abs($content)" + result.substring(end + pairedBars[1].length)
        }
    }

    private fun replaceLatexLogWithBase(input: String, variableName: String): String {
        var result = input
        var searchStart = 0
        while (searchStart < result.length) {
            val match = Regex("""\\?log_""").find(result, searchStart) ?: return result
            val base = readBlockOrToken(result, match.range.last + 1) ?: run {
                searchStart = match.range.last + 1
                continue
            }
            val argument = readBlockOrToken(result, base.nextIndex) ?: run {
                searchStart = base.nextIndex
                continue
            }
            val normalizedBase = normalizeMathExpression(base.content, variableName)
            val normalizedArgument = normalizeMathExpression(argument.content, variableName)
            val replacement = "((ln($normalizedArgument))/(ln($normalizedBase)))"
            result = result.substring(0, match.range.first) + replacement + result.substring(argument.nextIndex)
            searchStart = match.range.first + replacement.length
        }
        return result
    }

    private fun replaceLatexFiniteSums(input: String, variableName: String): String {
        var result = input
        var searchStart = 0
        while (searchStart < result.length) {
            val match = Regex("""\\sum_|sum_""").find(result, searchStart) ?: return result
            val lower = readBlockOrToken(result, match.range.last + 1) ?: run {
                searchStart = match.range.last + 1
                continue
            }
            val lowerSpec = parseSummationLowerBound(lower.content) ?: run {
                searchStart = lower.nextIndex
                continue
            }
            var cursor = lower.nextIndex
            while (cursor < result.length && result[cursor].isWhitespace()) {
                cursor += 1
            }
            if (cursor >= result.length || result[cursor] != '^') {
                searchStart = lower.nextIndex
                continue
            }
            val upper = readBlockOrToken(result, cursor + 1) ?: run {
                searchStart = cursor + 1
                continue
            }
            val body = readBlockOrToken(result, upper.nextIndex) ?: run {
                searchStart = upper.nextIndex
                continue
            }

            val startValue = evaluateConstantInteger(lowerSpec.startExpression, variableName) ?: run {
                searchStart = body.nextIndex
                continue
            }
            val endValue = evaluateConstantInteger(upper.content, variableName) ?: run {
                searchStart = body.nextIndex
                continue
            }
            val expanded = expandFiniteSum(
                indexName = lowerSpec.indexName,
                startValue = startValue,
                endValue = endValue,
                body = body.content,
                variableName = variableName
            ) ?: run {
                searchStart = body.nextIndex
                continue
            }
            result = result.substring(0, match.range.first) + expanded + result.substring(body.nextIndex)
            searchStart = match.range.first + expanded.length
        }
        return result
    }

    private data class BracedBlock(
        val content: String,
        val nextIndex: Int
    )

    private data class SummationLowerBound(
        val indexName: String,
        val startExpression: String
    )

    private fun readBracedBlock(input: String, startIndex: Int): BracedBlock? {
        var index = startIndex
        while (index < input.length && input[index].isWhitespace()) {
            index += 1
        }
        if (index >= input.length || input[index] != '{') {
            return null
        }

        var depth = 0
        val contentStart = index + 1
        var cursor = contentStart
        while (cursor < input.length) {
            when (input[cursor]) {
                '{' -> depth += 1
                '}' -> {
                    if (depth == 0) {
                        return BracedBlock(
                            content = input.substring(contentStart, cursor),
                            nextIndex = cursor + 1
                        )
                    }
                    depth -= 1
                }
            }
            cursor += 1
        }
        return null
    }

    private fun readDelimitedBlock(input: String, startIndex: Int, openChar: Char, closeChar: Char): BracedBlock? {
        var index = startIndex
        while (index < input.length && input[index].isWhitespace()) {
            index += 1
        }
        if (index >= input.length || input[index] != openChar) {
            return null
        }

        var depth = 0
        val contentStart = index + 1
        var cursor = contentStart
        while (cursor < input.length) {
            when (input[cursor]) {
                openChar -> depth += 1
                closeChar -> {
                    if (depth == 0) {
                        return BracedBlock(
                            content = input.substring(contentStart, cursor),
                            nextIndex = cursor + 1
                        )
                    }
                    depth -= 1
                }
            }
            cursor += 1
        }
        return null
    }

    private fun readBlockOrToken(input: String, startIndex: Int): BracedBlock? {
        var index = startIndex
        while (index < input.length && input[index].isWhitespace()) {
            index += 1
        }
        if (index >= input.length) {
            return null
        }
        return when (input[index]) {
            '{' -> readBracedBlock(input, index)
            '(' -> readDelimitedBlock(input, index, '(', ')')
            '[' -> readDelimitedBlock(input, index, '[', ']')
            else -> {
                val tokenStart = index
                if (input[index].isLetter() || input[index] == '_') {
                    index += 1
                    while (index < input.length && (input[index].isLetterOrDigit() || input[index] == '_')) {
                        index += 1
                    }
                } else if (input[index].isDigit() || input[index] == '.' || input[index] == '-') {
                    index += 1
                    while (index < input.length && (input[index].isDigit() || input[index] == '.')) {
                        index += 1
                    }
                } else {
                    return null
                }
                BracedBlock(input.substring(tokenStart, index), index)
            }
        }
    }

    private fun parseSummationLowerBound(input: String): SummationLowerBound? {
        val separatorIndex = input.indexOf('=')
        if (separatorIndex <= 0 || separatorIndex >= input.lastIndex) {
            return null
        }
        val indexName = input.substring(0, separatorIndex).trim()
        val startExpression = input.substring(separatorIndex + 1).trim()
        if (!indexName.matches(Regex("^[A-Za-z_][A-Za-z0-9_]*$")) || startExpression.isBlank()) {
            return null
        }
        return SummationLowerBound(indexName, startExpression)
    }

    private fun evaluateConstantInteger(input: String, variableName: String): Int? = runCatching {
        val parsed = engine.parse(normalizeMathExpression(input, variableName))
        CoreRuntime.validate(parsed, org.matheclipse.core.expression.F.symbol("__constant__", engine), extended = true)
        CoreRuntime.guardExactPowers(parsed, allowInexact = true, engine = engine)
        val value = engine.evaluate(parsed)
        if (value is org.matheclipse.core.interfaces.IInteger) value.toBigNumerator().toString().toInt()
        else {
            require(value is org.matheclipse.core.interfaces.IReal && value.isInexactNumber)
            val number = value.doubleValue()
            require(number.isFinite() && number == kotlin.math.round(number) && number >= Int.MIN_VALUE && number <= Int.MAX_VALUE)
            number.toInt()
        }
    }.getOrNull()

    private fun expandFiniteSum(
        indexName: String,
        startValue: Int,
        endValue: Int,
        body: String,
        variableName: String
    ): String? {
        if (endValue < startValue) {
            return "0"
        }
        val termCount = endValue.toLong() - startValue.toLong() + 1
        if (termCount > 512) {
            return null
        }
        val normalizedBody = normalizeMathExpression(body, variableName)
        val indexRegex = Regex("(?<![A-Za-z0-9_])${Regex.escape(indexName)}(?![A-Za-z0-9_])")
        return buildString {
            append('(')
            for (current in startValue..endValue) {
                val substituted = indexRegex.replace(normalizedBody, "($current)")
                require(length + substituted.length + 4 <= 16384) { "Expanded sum exceeds budget" }
                if (current != startValue) append('+')
                append('(').append(substituted).append(')')
            }
            append(')')
        }
    }

}
