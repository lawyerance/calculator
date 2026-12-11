package com.example.simplecalculator

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * A small, UI-independent calculator engine.
 *
 * All arithmetic is done with [BigDecimal] so that common decimal calculations
 * (for example 0.1 + 0.2) produce the result a person expects instead of a
 * binary floating point artefact.
 */
class CalculatorEngine {

    enum class Operator(val symbol: String) {
        ADD("+"),
        SUBTRACT("−"),
        MULTIPLY("×"),
        DIVIDE("÷")
    }

    /** Immutable state used to survive configuration changes and process recreation. */
    data class Snapshot(
        val display: String,
        val expression: String,
        val accumulator: String?,
        val pendingOperator: Operator?,
        val waitingForOperand: Boolean,
        val lastOperator: Operator?,
        val lastOperand: String?,
        val isError: Boolean
    )

    var display: String = ZERO
        private set

    var expression: String = ""
        private set

    var isError: Boolean = false
        private set

    var pendingOperator: Operator? = null
        private set

    private var accumulator: BigDecimal? = null
    private var waitingForOperand = false
    private var lastOperator: Operator? = null
    private var lastOperand: BigDecimal? = null

    fun inputDigit(digit: Char) {
        require(digit in '0'..'9') { "Not a digit: $digit" }
        recoverFromErrorIfNeeded()

        if (waitingForOperand) {
            display = digit.toString()
            waitingForOperand = false
            clearRepeatState()
            return
        }

        if (display.count(Char::isDigit) >= MAX_INPUT_DIGITS) return

        display = when {
            display == ZERO -> digit.toString()
            display == "-$ZERO" -> "-$digit"
            else -> display + digit
        }
    }

    fun inputDecimal() {
        recoverFromErrorIfNeeded()

        if (waitingForOperand) {
            display = "$ZERO."
            waitingForOperand = false
            clearRepeatState()
        } else if (!display.contains('.')) {
            display += "."
        }
    }

    fun toggleSign() {
        if (isError) return

        if (waitingForOperand && pendingOperator != null) {
            // After an operator, sign toggling starts a fresh negative operand.
            display = "-$ZERO"
            waitingForOperand = false
            clearRepeatState()
            return
        }

        display = when {
            display.startsWith("-") -> display.drop(1)
            display == ZERO || display == "$ZERO." -> display
            else -> "-$display"
        }
        // Make sure a subsequent operator uses the value currently on screen.
        waitingForOperand = false
        clearRepeatState()
    }

    fun percent() {
        if (isError) return

        if (waitingForOperand && pendingOperator != null) {
            display = ZERO
            waitingForOperand = false
            clearRepeatState()
            return
        }

        val current = parseEntry()
        val value = if (pendingOperator != null && accumulator != null) {
            // 200 + 10 % is interpreted as 200 + 10 % of 200.
            accumulator!!.multiply(current).divide(ONE_HUNDRED, CALCULATION_CONTEXT)
        } else {
            current.divide(ONE_HUNDRED, CALCULATION_CONTEXT)
        }
        display = format(value)
        waitingForOperand = false
        clearRepeatState()
    }

    fun inputOperator(operator: Operator) {
        if (isError) return

        val pending = pendingOperator
        val left = accumulator

        if (pending != null && left != null && !waitingForOperand) {
            val result = calculate(left, pending, parseEntry()) ?: return
            accumulator = result
            display = format(result)
        } else if (left == null || pending == null) {
            // Covers the first operand, a fresh calculation after "=", and a
            // result that was edited (for example sign-toggled) before the
            // next operator.
            accumulator = parseEntry()
        }

        pendingOperator = operator
        waitingForOperand = true
        clearRepeatState()
        expression = "${format(accumulator!!)} ${operator.symbol}"
    }

    fun equals(): Boolean {
        if (isError) return false

        val operator = pendingOperator
        val left = accumulator

        if (operator != null && left != null) {
            val right = if (waitingForOperand) left else parseEntry()
            val result = calculate(left, operator, right) ?: return false
            expression = "${format(left)} ${operator.symbol} ${format(right)} ="
            display = format(result)
            accumulator = result
            pendingOperator = null
            lastOperator = operator
            lastOperand = right
            waitingForOperand = true
            return true
        }

        val repeatOperator = lastOperator ?: return false
        val repeatOperand = lastOperand ?: return false
        val current = parseEntry()
        val result = calculate(current, repeatOperator, repeatOperand) ?: return false
        expression = "${format(current)} ${repeatOperator.symbol} ${format(repeatOperand)} ="
        display = format(result)
        accumulator = result
        waitingForOperand = true
        return true
    }

    fun backspace() {
        if (isError) {
            clear()
            return
        }
        if (waitingForOperand) return

        display = when {
            display.length <= 1 -> ZERO
            display.length == 2 && display.startsWith("-") -> ZERO
            else -> display.dropLast(1)
        }
        clearRepeatState()
    }

    fun clear() {
        display = ZERO
        expression = ""
        isError = false
        pendingOperator = null
        accumulator = null
        waitingForOperand = false
        lastOperator = null
        lastOperand = null
    }

    fun snapshot(): Snapshot = Snapshot(
        display = display,
        expression = expression,
        accumulator = accumulator?.toPlainString(),
        pendingOperator = pendingOperator,
        waitingForOperand = waitingForOperand,
        lastOperator = lastOperator,
        lastOperand = lastOperand?.toPlainString(),
        isError = isError
    )

    fun restore(snapshot: Snapshot) {
        display = snapshot.display
        expression = snapshot.expression
        accumulator = snapshot.accumulator?.toBigDecimalOrNull()
        pendingOperator = snapshot.pendingOperator
        waitingForOperand = snapshot.waitingForOperand
        lastOperator = snapshot.lastOperator
        lastOperand = snapshot.lastOperand?.toBigDecimalOrNull()
        isError = snapshot.isError
    }

    private fun calculate(left: BigDecimal, operator: Operator, right: BigDecimal): BigDecimal? {
        val result = try {
            when (operator) {
                Operator.ADD -> left.add(right, CALCULATION_CONTEXT)
                Operator.SUBTRACT -> left.subtract(right, CALCULATION_CONTEXT)
                Operator.MULTIPLY -> left.multiply(right, CALCULATION_CONTEXT)
                Operator.DIVIDE -> {
                    if (right.compareTo(BigDecimal.ZERO) == 0) {
                        showError(DIVISION_BY_ZERO_MESSAGE)
                        return null
                    }
                    left.divide(right, CALCULATION_CONTEXT)
                }
            }
        } catch (_: ArithmeticException) {
            showError(CALCULATION_ERROR_MESSAGE)
            return null
        }

        if (result.abs() > MAX_VALUE) {
            showError(OVERFLOW_MESSAGE)
            return null
        }
        return result
    }

    private fun parseEntry(): BigDecimal {
        val normalized = when {
            display == "-" || display.isEmpty() -> ZERO
            display.endsWith(".") -> display.dropLast(1)
            else -> display
        }
        return normalized.toBigDecimalOrNull() ?: BigDecimal.ZERO
    }

    private fun recoverFromErrorIfNeeded() {
        if (isError) clear()
    }

    private fun clearRepeatState() {
        lastOperator = null
        lastOperand = null
    }

    private fun showError(message: String) {
        display = ERROR_DISPLAY
        expression = message
        isError = true
        pendingOperator = null
        accumulator = null
        waitingForOperand = true
        lastOperator = null
        lastOperand = null
    }

    companion object {
        const val ERROR_DISPLAY = "错误"
        const val DIVISION_BY_ZERO_MESSAGE = "不能除以零"
        const val CALCULATION_ERROR_MESSAGE = "计算错误"
        const val OVERFLOW_MESSAGE = "数值超出范围"

        private const val ZERO = "0"
        private const val MAX_INPUT_DIGITS = 15
        private val ONE_HUNDRED = BigDecimal(100)
        private val MAX_VALUE = BigDecimal("1E100")
        private val SCIENTIFIC_UPPER = BigDecimal("1E12")
        private val SCIENTIFIC_LOWER = BigDecimal("1E-9")
        private val CALCULATION_CONTEXT = MathContext(24, RoundingMode.HALF_UP)
        private val DISPLAY_CONTEXT = MathContext(15, RoundingMode.HALF_UP)

        /**
         * Formats a value for the display. Ordinary values are shown in full
         * decimal notation; very large and very small values use scientific
         * notation so the display stays readable.
         */
        fun format(value: BigDecimal): String {
            if (value.compareTo(BigDecimal.ZERO) == 0) return ZERO

            val rounded = value.round(DISPLAY_CONTEXT).stripTrailingZeros()
            val absolute = rounded.abs()
            if (absolute >= SCIENTIFIC_UPPER || absolute < SCIENTIFIC_LOWER) {
                return rounded.toString().replace("E+", "E")
            }

            val plain = rounded.toPlainString()
            if (plain.length <= 19) return plain

            return rounded.round(MathContext(12, RoundingMode.HALF_UP))
                .stripTrailingZeros()
                .toString()
                .replace("E+", "E")
        }
    }
}
