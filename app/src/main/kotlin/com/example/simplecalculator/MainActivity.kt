package com.example.simplecalculator

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.min

class MainActivity : Activity() {

    private lateinit var engine: CalculatorEngine
    private lateinit var expressionView: TextView
    private lateinit var resultView: TextView
    private val keyButtons = LinkedHashMap<String, Button>()

    private val operatorLabels = listOf("÷", "×", "−", "+")
    private val operatorByLabel = mapOf(
        "÷" to CalculatorEngine.Operator.DIVIDE,
        "×" to CalculatorEngine.Operator.MULTIPLY,
        "−" to CalculatorEngine.Operator.SUBTRACT,
        "+" to CalculatorEngine.Operator.ADD
    )

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        engine = CalculatorEngine()

        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }

        setContentView(createContentView())

        if (savedInstanceState != null) {
            restoreEngine(savedInstanceState)
        }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val snapshot = engine.snapshot()
        outState.putString(KEY_DISPLAY, snapshot.display)
        outState.putString(KEY_EXPRESSION, snapshot.expression)
        outState.putString(KEY_ACCUMULATOR, snapshot.accumulator)
        outState.putString(KEY_PENDING_OPERATOR, snapshot.pendingOperator?.name)
        outState.putBoolean(KEY_WAITING, snapshot.waitingForOperand)
        outState.putString(KEY_LAST_OPERATOR, snapshot.lastOperator?.name)
        outState.putString(KEY_LAST_OPERAND, snapshot.lastOperand)
        outState.putBoolean(KEY_ERROR, snapshot.isError)
    }

    private fun createContentView(): View {
        val root = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.bg_app)
            setOnApplyWindowInsetsListener { view, insets ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                    )
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    view.setPadding(
                        insets.systemWindowInsetLeft,
                        insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight,
                        insets.systemWindowInsetBottom
                    )
                }
                insets
            }
        }

        val isLandscape =
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val screenWidth = resources.displayMetrics.widthPixels
        val contentWidth = min(screenWidth, dp(if (isLandscape) 880 else 520))
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            layoutParams = FrameLayout.LayoutParams(contentWidth, FrameLayout.LayoutParams.MATCH_PARENT).apply {
                gravity = Gravity.CENTER
            }
        }

        content.addView(
            createHeader(),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val body = LinearLayout(this).apply {
            orientation = if (isLandscape) {
                LinearLayout.HORIZONTAL
            } else {
                LinearLayout.VERTICAL
            }
        }
        val display = createDisplay()
        val keypad = createKeypad()

        if (isLandscape) {
            body.setPadding(0, dp(8), 0, 0)
            body.addView(
                display,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    rightMargin = dp(10)
                }
            )
            body.addView(
                keypad,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.25f)
            )
        } else {
            body.addView(
                display,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 2.2f)
            )
            body.addView(
                keypad,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 5.0f)
            )
        }

        content.addView(
            body,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        root.addView(content)
        return root
    }

    private fun createHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }

        val title = TextView(this).apply {
            text = getString(R.string.app_name)
            setTextColor(color(R.color.text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        val badge = TextView(this).apply {
            text = getString(R.string.app_badge)
            setTextColor(color(R.color.accent))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            letterSpacing = 0.16f
            gravity = Gravity.CENTER
            setPadding(dp(9), dp(4), dp(9), dp(4))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(color(R.color.badge_background))
                setStroke(dp(1), color(R.color.badge_stroke))
            }
        }

        header.addView(
            title,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(
            badge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        return header
    }

    private fun createDisplay(): View {
        val isLandscape =
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val horizontalGravity = if (isLandscape) Gravity.START else Gravity.END
        val display = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM or horizontalGravity
            setPadding(
                if (isLandscape) dp(10) else dp(4),
                0,
                if (isLandscape) dp(16) else dp(4),
                dp(12)
            )
        }

        expressionView = TextView(this).apply {
            text = ""
            setTextColor(color(R.color.text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            gravity = Gravity.BOTTOM or horizontalGravity
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.START
            includeFontPadding = false
            minHeight = dp(28)
        }

        resultView = TextView(this).apply {
            text = "0"
            setTextColor(color(R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.BOTTOM or horizontalGravity
            maxLines = 1
            includeFontPadding = false
            setPadding(0, dp(6), 0, 0)
            isLongClickable = true
            setOnLongClickListener {
                copyResult()
                true
            }
        }

        display.addView(
            expressionView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        display.addView(
            resultView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        return display
    }

    private fun createKeypad(): View {
        val keypad = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }

        val rows = listOf(
            listOf("AC", "⌫", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("0", ".", "=")
        )

        rows.forEach { labels ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            labels.forEach { label ->
                val weight = if (label == "0") 2f else 1f
                val button = createKey(label)
                keyButtons[label] = button
                row.addView(
                    button,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight).apply {
                        setMargins(dp(4), dp(4), dp(4), dp(4))
                    }
                )
            }
            keypad.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )
        }
        return keypad
    }

    private fun createKey(label: String): Button {
        val kind = kindOf(label)
        val fillColor = when (kind) {
            KeyKind.FUNCTION -> color(R.color.key_function)
            KeyKind.DIGIT -> color(R.color.key_digit)
            KeyKind.OPERATOR, KeyKind.EQUALS -> color(R.color.key_operator)
        }
        val foreground = when (kind) {
            KeyKind.FUNCTION -> color(R.color.text_secondary)
            KeyKind.DIGIT -> color(R.color.text_primary)
            KeyKind.OPERATOR, KeyKind.EQUALS -> color(R.color.key_operator_text)
        }

        return Button(this).apply {
            text = label
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            stateListAnimator = null
            elevation = 0f
            backgroundTintList = null
            includeFontPadding = false
            setTextColor(foreground)
            setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                when {
                    kind == KeyKind.DIGIT -> 27f
                    kind == KeyKind.FUNCTION && label == "AC" -> 22f
                    kind == KeyKind.FUNCTION -> 24f
                    kind == KeyKind.EQUALS -> 28f
                    else -> 25f
                }
            )
            typeface = Typeface.create(
                "sans-serif",
                if (kind == KeyKind.EQUALS) Typeface.BOLD else Typeface.NORMAL
            )
            contentDescription = contentDescriptionFor(label)
            background = keyBackground(fillColor, kind)
            setOnClickListener { pressed ->
                pressed.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onKeyPressed(label)
            }
        }
    }

    private fun keyBackground(fill: Int, kind: KeyKind, active: Boolean = false): RippleDrawable {
        val fillColor = when {
            active -> color(R.color.key_operator_active)
            else -> fill
        }
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(24).toFloat()
            setColor(fillColor)
            if (kind == KeyKind.DIGIT || kind == KeyKind.FUNCTION) {
                setStroke(dp(1), color(R.color.key_stroke))
            }
            if (active) {
                setStroke(dp(1), color(R.color.accent))
            }
        }
        val rippleColor = if (kind == KeyKind.OPERATOR || kind == KeyKind.EQUALS) {
            ColorStateList.valueOf(Color.argb(45, 0, 0, 0))
        } else {
            ColorStateList.valueOf(Color.argb(36, 255, 255, 255))
        }
        return RippleDrawable(rippleColor, shape, null)
    }

    private fun onKeyPressed(label: String) {
        when (label) {
            "AC" -> engine.clear()
            "⌫" -> engine.backspace()
            "%" -> engine.percent()
            "=" -> engine.equals()
            "." -> engine.inputDecimal()
            "+", "−", "×", "÷" -> engine.inputOperator(operatorByLabel.getValue(label))
            else -> {
                val digit = label.singleOrNull()
                if (digit != null && digit.isDigit()) {
                    engine.inputDigit(digit)
                }
            }
        }
        render()
    }

    private fun render() {
        expressionView.text = engine.expression
        expressionView.setTextColor(
            if (engine.isError) color(R.color.error) else color(R.color.text_secondary)
        )

        val displayText = engine.display
        resultView.text = displayText
        resultView.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeFor(displayText.length))
        resultView.setTextColor(
            if (engine.isError) color(R.color.error) else color(R.color.text_primary)
        )
        resultView.contentDescription = getString(R.string.result_description, displayText)

        val activeOperator = engine.pendingOperator?.symbol
        operatorLabels.forEach { label ->
            val button = keyButtons[label] ?: return@forEach
            val active = label == activeOperator && !engine.isError
            button.background = keyBackground(
                color(R.color.key_operator),
                KeyKind.OPERATOR,
                active
            )
            button.setTextColor(
                if (active) color(R.color.accent) else color(R.color.key_operator_text)
            )
        }
    }

    private fun textSizeFor(length: Int): Float = when {
        length <= 8 -> 64f
        length <= 11 -> 56f
        length <= 14 -> 47f
        length <= 18 -> 38f
        else -> 32f
    }

    private fun copyResult() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), engine.display))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.result_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun restoreEngine(bundle: Bundle) {
        val display = bundle.getString(KEY_DISPLAY) ?: return
        engine.restore(
            CalculatorEngine.Snapshot(
                display = display,
                expression = bundle.getString(KEY_EXPRESSION).orEmpty(),
                accumulator = bundle.getString(KEY_ACCUMULATOR),
                pendingOperator = bundle.getString(KEY_PENDING_OPERATOR)?.let {
                    runCatching { CalculatorEngine.Operator.valueOf(it) }.getOrNull()
                },
                waitingForOperand = bundle.getBoolean(KEY_WAITING),
                lastOperator = bundle.getString(KEY_LAST_OPERATOR)?.let {
                    runCatching { CalculatorEngine.Operator.valueOf(it) }.getOrNull()
                },
                lastOperand = bundle.getString(KEY_LAST_OPERAND),
                isError = bundle.getBoolean(KEY_ERROR)
            )
        )
    }

    private fun contentDescriptionFor(label: String): String = when (label) {
        "AC" -> getString(R.string.key_clear)
        "⌫" -> getString(R.string.key_backspace)
        "%" -> getString(R.string.key_percent)
        "=" -> getString(R.string.key_equals)
        "+" -> getString(R.string.key_add)
        "−" -> getString(R.string.key_subtract)
        "×" -> getString(R.string.key_multiply)
        "÷" -> getString(R.string.key_divide)
        "." -> getString(R.string.key_decimal)
        else -> label
    }

    private fun kindOf(label: String): KeyKind = when (label) {
        "AC", "⌫", "%" -> KeyKind.FUNCTION
        "=" -> KeyKind.EQUALS
        "+", "−", "×", "÷" -> KeyKind.OPERATOR
        else -> KeyKind.DIGIT
    }

    private fun color(resource: Int): Int = getColor(resource)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private enum class KeyKind {
        DIGIT,
        FUNCTION,
        OPERATOR,
        EQUALS
    }

    companion object {
        private const val KEY_DISPLAY = "calculator.display"
        private const val KEY_EXPRESSION = "calculator.expression"
        private const val KEY_ACCUMULATOR = "calculator.accumulator"
        private const val KEY_PENDING_OPERATOR = "calculator.pendingOperator"
        private const val KEY_WAITING = "calculator.waiting"
        private const val KEY_LAST_OPERATOR = "calculator.lastOperator"
        private const val KEY_LAST_OPERAND = "calculator.lastOperand"
        private const val KEY_ERROR = "calculator.error"
    }
}
