package com.example.simplecalculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CalculatorEngineTest {

    private lateinit var engine: CalculatorEngine

    @Before
    fun setUp() {
        engine = CalculatorEngine()
    }

    @Test
    fun startsAtZero() {
        assertEquals("0", engine.display)
        assertEquals("", engine.expression)
    }

    @Test
    fun addsDecimalNumbersWithoutFloatingPointNoise() {
        enter("0.1")
        operator(CalculatorEngine.Operator.ADD)
        enter("0.2")
        engine.equals()

        assertEquals("0.3", engine.display)
        assertEquals("0.1 + 0.2 =", engine.expression)
    }

    @Test
    fun chainsOperationsSequentially() {
        enter("12")
        operator(CalculatorEngine.Operator.ADD)
        enter("8")
        operator(CalculatorEngine.Operator.MULTIPLY)
        enter("3")
        engine.equals()

        assertEquals("60", engine.display)
    }

    @Test
    fun dividesWithReasonablePrecision() {
        enter("10")
        operator(CalculatorEngine.Operator.DIVIDE)
        enter("4")
        engine.equals()

        assertEquals("2.5", engine.display)
    }

    @Test
    fun reportsDivisionByZeroAndRecovers() {
        enter("9")
        operator(CalculatorEngine.Operator.DIVIDE)
        enter("0")
        engine.equals()

        assertTrue(engine.isError)
        assertEquals(CalculatorEngine.ERROR_DISPLAY, engine.display)
        assertEquals(CalculatorEngine.DIVISION_BY_ZERO_MESSAGE, engine.expression)

        engine.inputDigit('7')
        assertFalse(engine.isError)
        assertEquals("7", engine.display)
    }

    @Test
    fun repeatsLastOperationOnRepeatedEquals() {
        enter("5")
        operator(CalculatorEngine.Operator.ADD)
        enter("2")
        engine.equals()
        engine.equals()

        assertEquals("9", engine.display)
        assertEquals("7 + 2 =", engine.expression)
    }

    @Test
    fun startsFreshAfterEqualsWhenTypingANewNumber() {
        enter("2")
        operator(CalculatorEngine.Operator.ADD)
        enter("3")
        engine.equals()

        enter("7")
        operator(CalculatorEngine.Operator.ADD)
        enter("1")
        engine.equals()

        assertEquals("8", engine.display)
    }

    @Test
    fun signToggledResultIsUsedByNextOperator() {
        enter("7")
        operator(CalculatorEngine.Operator.ADD)
        enter("2")
        engine.equals()
        engine.toggleSign()
        operator(CalculatorEngine.Operator.ADD)
        enter("3")
        engine.equals()

        assertEquals("-6", engine.display)
    }

    @Test
    fun togglingSignAfterOperatorStartsNegativeOperand() {
        enter("5")
        operator(CalculatorEngine.Operator.ADD)
        engine.toggleSign()
        enter("3")
        engine.equals()

        assertEquals("2", engine.display)
    }

    @Test
    fun computesPercentOfLeftOperand() {
        enter("200")
        operator(CalculatorEngine.Operator.ADD)
        enter("10")
        engine.percent()
        engine.equals()

        assertEquals("220", engine.display)
    }

    @Test
    fun togglesSignAndSubtracts() {
        enter("5")
        engine.toggleSign()
        operator(CalculatorEngine.Operator.SUBTRACT)
        enter("2")
        engine.equals()

        assertEquals("-7", engine.display)
    }

    @Test
    fun supportsDecimalPointAndBackspace() {
        enter("12.")
        engine.backspace()
        engine.backspace()

        assertEquals("1", engine.display)

        engine.inputDecimal()
        engine.inputDigit('5')
        assertEquals("1.5", engine.display)
    }

    @Test
    fun clearsEverything() {
        enter("123")
        operator(CalculatorEngine.Operator.MULTIPLY)
        engine.clear()

        assertEquals("0", engine.display)
        assertEquals("", engine.expression)
        assertNull(engine.pendingOperator)
        assertFalse(engine.isError)
    }

    @Test
    fun snapshotRestoresCalculationState() {
        enter("7")
        operator(CalculatorEngine.Operator.ADD)
        enter("8")

        val restored = CalculatorEngine()
        restored.restore(engine.snapshot())
        restored.equals()

        assertEquals("15", restored.display)
    }

    @Test
    fun formatsVeryLargeValuesInScientificNotation() {
        val formatted = CalculatorEngine.format(java.math.BigDecimal("123456789012345678901234567890"))

        assertTrue(formatted.contains("E"))
    }

    private fun enter(text: String) {
        text.forEach { character ->
            if (character == '.') engine.inputDecimal() else engine.inputDigit(character)
        }
    }

    private fun operator(operator: CalculatorEngine.Operator) {
        engine.inputOperator(operator)
    }
}
