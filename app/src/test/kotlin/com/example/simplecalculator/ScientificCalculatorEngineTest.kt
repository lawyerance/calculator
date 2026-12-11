package com.example.simplecalculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ScientificCalculatorEngineTest {

    private lateinit var engine: ScientificCalculatorEngine

    @Before
    fun setUp() {
        engine = ScientificCalculatorEngine()
    }

    @Test
    fun respectsOperatorPrecedence() {
        enterExpression("2+3×4")
        engine.equals()

        assertEquals("14", engine.result)
        assertEquals("2+3×4 =", secondaryText())
    }

    @Test
    fun evaluatesParentheses() {
        enterExpression("(2+3)×4")
        engine.equals()

        assertEquals("20", engine.result)
    }

    @Test
    fun evaluatesFunctionsInDegreeMode() {
        insertFunction("sin", "30")
        engine.equals()

        assertEquals("0.5", engine.result)
    }

    @Test
    fun evaluatesFunctionsInRadianMode() {
        engine.toggleAngleUnit()
        enterExpression("sin(π÷2)")
        engine.equals()

        assertEquals("1", engine.result)
    }

    @Test
    fun autoClosesMissingParenthesis() {
        engine.insertFunction("sin")
        enterExpression("30")
        engine.equals()

        assertEquals("0.5", engine.result)
        assertEquals("sin(30) =", secondaryText())
    }

    @Test
    fun supportsLogarithmsAndSquareRoot() {
        enterExpression("log(100)+√(9)+ln(e)")
        engine.equals()

        assertEquals("6", engine.result)
    }

    @Test
    fun supportsPowersAndPercent() {
        enterExpression("2^3+50%")
        engine.equals()

        assertEquals("8.5", engine.result)
    }

    @Test
    fun supportsImplicitMultiplication() {
        enterExpression("2π")
        engine.equals()

        assertEquals("6.28318530718", engine.result)
    }

    @Test
    fun reportsDivisionByZero() {
        enterExpression("1÷0")
        engine.equals()

        assertTrue(engine.isError)
        assertEquals(ScientificCalculatorEngine.ERROR_DISPLAY, engine.displayText)
        assertEquals("不能除以零", engine.errorMessage)
    }

    @Test
    fun reportsDomainErrorForTangent() {
        enterExpression("tan(90)")
        engine.equals()

        assertTrue(engine.isError)
        assertEquals("数学定义域错误", engine.errorMessage)
    }

    @Test
    fun inputRecoversAfterAnError() {
        enterExpression("ln(0)")
        engine.equals()
        assertTrue(engine.isError)

        engine.inputDigit('7')
        assertFalse(engine.isError)
        assertEquals("7", engine.displayText)
    }

    @Test
    fun snapshotRestoresScientificState() {
        enterExpression("cos(60)+1")
        engine.equals()

        val restored = ScientificCalculatorEngine()
        restored.restore(engine.snapshot())

        assertEquals("cos(60)+1 =", secondaryTextFor(restored))
        assertEquals("1.5", restored.result)
    }

    @Test
    fun reciprocalWrapsTheWholeExpression() {
        enterExpression("2+3")
        engine.reciprocal()
        engine.equals()

        assertEquals("0.2", engine.result)
    }

    @Test
    fun backspaceRemovesWholeFunctionPrefix() {
        engine.insertFunction("sin")
        assertEquals("sin(", engine.expression)
        engine.backspace()
        assertEquals("", engine.expression)
    }

    private fun enterExpression(text: String) {
        var index = 0
        while (index < text.length) {
            when {
                text.startsWith("sin(", index) -> {
                    engine.insertFunction("sin")
                    index += 4
                }
                text.startsWith("cos(", index) -> {
                    engine.insertFunction("cos")
                    index += 4
                }
                text.startsWith("tan(", index) -> {
                    engine.insertFunction("tan")
                    index += 4
                }
                text.startsWith("log(", index) -> {
                    engine.insertFunction("log")
                    index += 4
                }
                text.startsWith("ln(", index) -> {
                    engine.insertFunction("ln")
                    index += 3
                }
                text.startsWith("√(", index) -> {
                    engine.insertFunction("√")
                    index += 2
                }
                else -> {
                    val character = text[index]
                    when (character) {
                        '+', '−', '×', '÷', '^' -> engine.insertOperator(character.toString())
                        '%' -> engine.appendPercent()
                        '(' -> engine.insertLeftParenthesis()
                        ')' -> engine.insertRightParenthesis()
                        '.' -> engine.inputDecimal()
                        'π', 'e' -> engine.insertConstant(character.toString())
                        else -> engine.inputDigit(character)
                    }
                    index++
                }
            }
        }
    }

    private fun insertFunction(name: String, argument: String) {
        engine.insertFunction(name)
        enterExpression(argument)
    }

    private fun secondaryText(): String =
        if (engine.evaluated) "${engine.expression} =" else ""

    private fun secondaryTextFor(engine: ScientificCalculatorEngine): String =
        if (engine.evaluated) "${engine.expression} =" else ""
}
