package com.example.simplecalculator

enum class CalculatorMode {
    STANDARD,
    SCIENTIFIC
}

data class HistoryEntry(
    val id: Long,
    val mode: CalculatorMode,
    val expression: String,
    val result: String,
    val angleUnit: ScientificCalculatorEngine.AngleUnit = ScientificCalculatorEngine.AngleUnit.DEGREES
)
