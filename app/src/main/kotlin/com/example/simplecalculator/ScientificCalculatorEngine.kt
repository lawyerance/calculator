package com.example.simplecalculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.E
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Expression-based scientific calculator engine.
 *
 * The scientific mode deliberately uses a small recursive-descent expression
 * parser instead of the immediate-execution [CalculatorEngine] used by the
 * standard mode. This allows precedence, parentheses and functions such as
 * sin(30) + 2.
 */
class ScientificCalculatorEngine {

    enum class AngleUnit(val label: String) {
        DEGREES("DEG"),
        RADIANS("RAD")
    }

    data class Snapshot(
        val expression: String,
        val result: String,
        val angleUnit: AngleUnit,
        val evaluated: Boolean,
        val isError: Boolean,
        val errorMessage: String
    )

    var expression: String = ""
        private set

    var result: String = ""
        private set

    var angleUnit: AngleUnit = AngleUnit.DEGREES
        private set

    var evaluated: Boolean = false
        private set

    var isError: Boolean = false
        private set

    var errorMessage: String = ""
        private set

    /** Text shown in the large display: the expression while editing, or the result. */
    val displayText: String
        get() = when {
            isError -> ERROR_DISPLAY
            evaluated -> result
            expression.isEmpty() -> "0"
            else -> expression
        }

    fun inputDigit(digit: Char) {
        require(digit in '0'..'9') { "Not a digit: $digit" }
        recoverFromError()
        if (evaluated) startFreshExpression()
        if (expression.length >= MAX_EXPRESSION_LENGTH) return
        expression += digit
    }

    fun inputDecimal() {
        recoverFromError()
        if (evaluated) startFreshExpression()
        if (expression.length >= MAX_EXPRESSION_LENGTH) return

        when {
            expression.isEmpty() -> expression = "0."
            expression.last().isDigit() -> {
                if (!currentNumberHasDecimal()) expression += "."
            }
            expression.last() in OPERATOR_OR_OPEN -> expression += "0."
        }
    }

    fun insertFunction(function: String) {
        require(function.isNotBlank())
        recoverFromError()
        if (evaluated) startFreshExpression()
        if (expression.length + function.length + 1 > MAX_EXPRESSION_LENGTH) return
        expression += "$function("
    }

    fun insertConstant(constant: String) {
        require(constant == "π" || constant == "e")
        recoverFromError()
        if (evaluated) startFreshExpression()
        if (expression.length >= MAX_EXPRESSION_LENGTH) return
        expression += constant
    }

    fun insertOperator(operator: String) {
        require(operator in setOf("+", "−", "×", "÷", "^"))
        recoverFromError()

        if (evaluated) {
            expression = result + operator
            result = ""
            evaluated = false
            return
        }

        if (expression.isEmpty()) {
            if (operator == "−") expression = "−"
            return
        }
        if (expression.length >= MAX_EXPRESSION_LENGTH) return

        val last = expression.last()
        when {
            last in TRAILING_OPERATORS -> {
                if (operator == "−" && last in OPERATORS_ALLOWING_UNARY_MINUS) {
                    expression += operator
                } else {
                    expression = expression.dropLast(1) + operator
                }
            }
            last == '(' -> if (operator == "−") expression += operator
            else -> expression += operator
        }
    }

    fun insertLeftParenthesis() {
        recoverFromError()
        if (evaluated) startFreshExpression()
        if (expression.length >= MAX_EXPRESSION_LENGTH) return
        expression += "("
    }

    fun insertRightParenthesis() {
        if (isError) return
        if (evaluated) return
        if (openParenthesisCount() <= 0) return
        if (expression.isEmpty()) return
        if (expression.last() in OPERATOR_OR_OPEN) return
        if (expression.length >= MAX_EXPRESSION_LENGTH) return
        expression += ")"
    }

    fun appendSquare() {
        appendPostfix("^2", requiresValue = true)
    }

    fun appendPercent() {
        appendPostfix("%", requiresValue = true)
    }

    fun reciprocal() {
        recoverFromError()
        if (evaluated) {
            if (result.isEmpty()) return
            expression = "1/($result)"
            result = ""
            evaluated = false
            return
        }
        if (expression.isEmpty()) {
            expression = "1/("
        } else {
            expression = "1/($expression)"
        }
    }

    fun toggleAngleUnit() {
        angleUnit = if (angleUnit == AngleUnit.DEGREES) AngleUnit.RADIANS else AngleUnit.DEGREES
    }

    fun setAngleUnit(unit: AngleUnit) {
        angleUnit = unit
    }

    fun backspace() {
        if (isError) {
            clear()
            return
        }
        if (evaluated) {
            expression = result
            result = ""
            evaluated = false
        }

        val functionPrefix = FUNCTION_PREFIXES.firstOrNull { expression.endsWith(it) }
        expression = when {
            functionPrefix != null -> expression.dropLast(functionPrefix.length)
            expression.isNotEmpty() -> expression.dropLast(1)
            else -> ""
        }
    }

    fun clear() {
        expression = ""
        result = ""
        evaluated = false
        isError = false
        errorMessage = ""
    }

    /**
     * Evaluates the current expression. Returns true only when a new calculation
     * was completed (which is exactly when a history entry should be added).
     */
    fun equals(): Boolean {
        if (isError || expression.isBlank() || evaluated) return false

        val completeExpression = closeParentheses(expression)
        return try {
            val value = ExpressionParser(completeExpression, angleUnit == AngleUnit.DEGREES).parse()
            expression = completeExpression
            result = format(value)
            evaluated = true
            isError = false
            errorMessage = ""
            true
        } catch (error: EvaluationException) {
            showError(error.message ?: CALCULATION_ERROR)
            false
        } catch (_: ArithmeticException) {
            showError(CALCULATION_ERROR)
            false
        }
    }

    fun snapshot(): Snapshot = Snapshot(
        expression = expression,
        result = result,
        angleUnit = angleUnit,
        evaluated = evaluated,
        isError = isError,
        errorMessage = errorMessage
    )

    fun restore(snapshot: Snapshot) {
        expression = snapshot.expression
        result = snapshot.result
        angleUnit = snapshot.angleUnit
        evaluated = snapshot.evaluated
        isError = snapshot.isError
        errorMessage = snapshot.errorMessage
    }

    private fun startFreshExpression() {
        expression = ""
        result = ""
        evaluated = false
    }

    private fun recoverFromError() {
        if (isError) clear()
    }

    private fun currentNumberHasDecimal(): Boolean {
        var index = expression.lastIndex
        while (index >= 0 && (expression[index].isDigit() || expression[index] == '.')) {
            if (expression[index] == '.') return true
            index--
        }
        return false
    }

    private fun appendPostfix(postfix: String, requiresValue: Boolean) {
        recoverFromError()
        if (evaluated) {
            if (result.isEmpty()) return
            expression = result + postfix
            result = ""
            evaluated = false
            return
        }
        if (requiresValue && expression.isEmpty()) return
        if (expression.isNotEmpty() && expression.last() in OPERATOR_OR_OPEN) return
        if (expression.length + postfix.length > MAX_EXPRESSION_LENGTH) return
        expression += postfix
    }

    private fun openParenthesisCount(): Int {
        var count = 0
        expression.forEach { character ->
            if (character == '(') count++
            if (character == ')') count--
        }
        return count
    }

    private fun closeParentheses(source: String): String {
        val missing = source.count { it == '(' } - source.count { it == ')' }
        if (missing <= 0) return source
        return source + ")".repeat(missing)
    }

    private fun showError(message: String) {
        isError = true
        errorMessage = message
        result = ""
        evaluated = false
    }

    private class EvaluationException(message: String) : Exception(message)

    private class ExpressionParser(
        private val source: String,
        private val degrees: Boolean
    ) {
        private var position = 0

        fun parse(): Double {
            if (source.isBlank()) throw EvaluationException(INCOMPLETE_EXPRESSION)
            val value = parseExpression()
            skipSpaces()
            if (position != source.length) throw EvaluationException(INCOMPLETE_EXPRESSION)
            return ensureFinite(value)
        }

        private fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                skipSpaces()
                when {
                    match('+') -> value += parseTerm()
                    matchAny('−', '-') -> value -= parseTerm()
                    else -> return value
                }
            }
        }

        private fun parseTerm(): Double {
            var value = parseUnary()
            while (true) {
                skipSpaces()
                when {
                    matchAny('×', '*') -> value *= parseUnary()
                    matchAny('÷', '/') -> {
                        val divisor = parseUnary()
                        if (divisor == 0.0) throw EvaluationException(DIVISION_BY_ZERO)
                        value /= divisor
                    }
                    match('%') -> value /= 100.0
                    isImplicitFactorStart() -> value *= parseUnary()
                    else -> return value
                }
            }
        }

        private fun parseUnary(): Double {
            skipSpaces()
            if (matchAny('−', '-')) return -parseUnary()
            if (match('+')) return parseUnary()
            return parsePower()
        }

        private fun parsePower(): Double {
            var base = parsePrimary()
            skipSpaces()
            if (match('^')) {
                val exponent = parseUnary()
                base = checkedPower(base, exponent)
            }
            return base
        }

        private fun parsePrimary(): Double {
            skipSpaces()
            if (position >= source.length) throw EvaluationException(INCOMPLETE_EXPRESSION)
            if (match('(')) {
                val value = parseExpression()
                expect(')')
                return value
            }

            if (source.startsWith("sin", position)) return parseFunction("sin") { sin(angleToRadians(it)) }
            if (source.startsWith("cos", position)) return parseFunction("cos") { cos(angleToRadians(it)) }
            if (source.startsWith("tan", position)) return parseFunction("tan") { tanChecked(it) }
            if (source.startsWith("ln", position)) return parseFunction("ln") { checkedLn(it) }
            if (source.startsWith("log", position)) return parseFunction("log") { checkedLog10(it) }
            if (source.startsWith("√", position)) return parseFunction("√") { checkedSqrt(it) }

            if (source[position] == 'π') {
                position++
                return PI
            }
            if (source[position] == 'e') {
                position++
                return E
            }
            if (source[position].isDigit() || source[position] == '.') return parseNumber()

            throw EvaluationException(INCOMPLETE_EXPRESSION)
        }

        private fun parseFunction(name: String, operation: (Double) -> Double): Double {
            position += name.length
            skipSpaces()
            expect('(')
            val argument = parseExpression()
            expect(')')
            return ensureFinite(operation(argument))
        }

        private fun parseNumber(): Double {
            val start = position
            var hasDecimal = false
            while (position < source.length) {
                val character = source[position]
                if (character.isDigit()) {
                    position++
                } else if (character == '.') {
                    if (hasDecimal) throw EvaluationException(INVALID_NUMBER)
                    hasDecimal = true
                    position++
                } else {
                    break
                }
            }
            val token = source.substring(start, position)
            if (token == ".") throw EvaluationException(INVALID_NUMBER)
            return token.toDoubleOrNull() ?: throw EvaluationException(INVALID_NUMBER)
        }

        private fun isImplicitFactorStart(): Boolean {
            skipSpaces()
            if (position >= source.length) return false
            val character = source[position]
            return character.isDigit() ||
                character == '.' ||
                character == '(' ||
                character == 'π' ||
                character == 'e' ||
                character == '√' ||
                source.startsWith("sin", position) ||
                source.startsWith("cos", position) ||
                source.startsWith("tan", position) ||
                source.startsWith("ln", position) ||
                source.startsWith("log", position)
        }

        private fun match(character: Char): Boolean {
            if (position < source.length && source[position] == character) {
                position++
                return true
            }
            return false
        }

        private fun matchAny(vararg characters: Char): Boolean {
            if (position >= source.length) return false
            if (source[position] in characters) {
                position++
                return true
            }
            return false
        }

        private fun expect(character: Char) {
            skipSpaces()
            if (!match(character)) throw EvaluationException(INCOMPLETE_EXPRESSION)
        }

        private fun skipSpaces() {
            while (position < source.length && source[position].isWhitespace()) position++
        }

        private fun angleToRadians(value: Double): Double =
            if (degrees) Math.toRadians(value) else value

        private fun tanChecked(value: Double): Double {
            val radians = angleToRadians(value)
            if (abs(cos(radians)) < 1e-12) throw EvaluationException(DOMAIN_ERROR)
            return tan(radians)
        }

        private fun checkedSqrt(value: Double): Double {
            if (value < 0.0) throw EvaluationException(DOMAIN_ERROR)
            return sqrt(value)
        }

        private fun checkedLn(value: Double): Double {
            if (value <= 0.0) throw EvaluationException(DOMAIN_ERROR)
            return ln(value)
        }

        private fun checkedLog10(value: Double): Double {
            if (value <= 0.0) throw EvaluationException(DOMAIN_ERROR)
            return log10(value)
        }

        private fun checkedPower(base: Double, exponent: Double): Double {
            val value = base.pow(exponent)
            return ensureFinite(value)
        }

        private fun ensureFinite(value: Double): Double {
            if (!value.isFinite()) throw EvaluationException(OVERFLOW)
            return value
        }
    }

    companion object {
        const val ERROR_DISPLAY = "错误"
        private const val DIVISION_BY_ZERO = "不能除以零"
        private const val DOMAIN_ERROR = "数学定义域错误"
        private const val OVERFLOW = "数值超出范围"
        private const val INCOMPLETE_EXPRESSION = "表达式不完整"
        private const val INVALID_NUMBER = "数字格式错误"
        private const val CALCULATION_ERROR = "计算错误"
        private const val MAX_EXPRESSION_LENGTH = 120

        private val OPERATOR_OR_OPEN = setOf('+', '−', '×', '÷', '^', '(')
        private val TRAILING_OPERATORS = setOf('+', '−', '×', '÷', '^')
        private val OPERATORS_ALLOWING_UNARY_MINUS = setOf('×', '÷', '^')
        private val FUNCTION_PREFIXES = listOf("sin(", "cos(", "tan(", "ln(", "log(", "√(")
        private val DISPLAY_CONTEXT = MathContext(12, RoundingMode.HALF_UP)
        private val SCIENTIFIC_UPPER = BigDecimal("1E12")
        private val SCIENTIFIC_LOWER = BigDecimal("1E-9")

        fun format(value: Double): String {
            if (!value.isFinite()) return ERROR_DISPLAY
            if (abs(value) < 1e-12) return "0"

            val rounded = BigDecimal.valueOf(value)
                .round(DISPLAY_CONTEXT)
                .stripTrailingZeros()
            val absolute = rounded.abs()
            return if (absolute >= SCIENTIFIC_UPPER || absolute < SCIENTIFIC_LOWER) {
                rounded.toString().replace("E+", "e").replace("E", "e")
            } else {
                rounded.toPlainString()
            }
        }
    }
}
