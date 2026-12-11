package com.example.simplecalculator

import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

class MainActivity : Activity() {

    private val standardEngine = CalculatorEngine()
    private val scientificEngine = ScientificCalculatorEngine()
    private var mode = CalculatorMode.STANDARD

    private lateinit var prefs: SharedPreferences
    private val history = mutableListOf<HistoryEntry>()
    private var nextHistoryId = 1L

    private lateinit var expressionView: TextView
    private lateinit var resultView: TextView
    private lateinit var modeTitleView: TextView
    private lateinit var displayPanel: View
    private lateinit var keypadHost: FrameLayout
    private lateinit var bodyLayout: LinearLayout
    private val keyButtons = LinkedHashMap<String, Button>()
    private var angleUnitButton: Button? = null

    private var historyDialog: Dialog? = null
    private var modeDialog: Dialog? = null
    private var displayedTextForCopy = "0"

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
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        mode = savedInstanceState?.getString(KEY_MODE)?.toCalculatorMode()
            ?: prefs.getString(PREF_MODE, null)?.toCalculatorMode()
            ?: CalculatorMode.STANDARD
        loadHistory()
        prefs.getString(PREF_ANGLE_UNIT, null)?.let { name ->
            runCatching { ScientificCalculatorEngine.AngleUnit.valueOf(name) }
                .getOrNull()
                ?.let(scientificEngine::setAngleUnit)
        }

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
            restoreStandardEngine(savedInstanceState)
            restoreScientificEngine(savedInstanceState)
        }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_MODE, mode.name)

        val standard = standardEngine.snapshot()
        outState.putString(KEY_STANDARD_DISPLAY, standard.display)
        outState.putString(KEY_STANDARD_EXPRESSION, standard.expression)
        outState.putString(KEY_STANDARD_ACCUMULATOR, standard.accumulator)
        outState.putString(KEY_STANDARD_PENDING_OPERATOR, standard.pendingOperator?.name)
        outState.putBoolean(KEY_STANDARD_WAITING, standard.waitingForOperand)
        outState.putString(KEY_STANDARD_LAST_OPERATOR, standard.lastOperator?.name)
        outState.putString(KEY_STANDARD_LAST_OPERAND, standard.lastOperand)
        outState.putBoolean(KEY_STANDARD_ERROR, standard.isError)

        val scientific = scientificEngine.snapshot()
        outState.putString(KEY_SCIENTIFIC_EXPRESSION, scientific.expression)
        outState.putString(KEY_SCIENTIFIC_RESULT, scientific.result)
        outState.putString(KEY_SCIENTIFIC_ANGLE_UNIT, scientific.angleUnit.name)
        outState.putBoolean(KEY_SCIENTIFIC_EVALUATED, scientific.evaluated)
        outState.putBoolean(KEY_SCIENTIFIC_ERROR, scientific.isError)
        outState.putString(KEY_SCIENTIFIC_ERROR_MESSAGE, scientific.errorMessage)
    }

    override fun onDestroy() {
        historyDialog?.dismiss()
        modeDialog?.dismiss()
        super.onDestroy()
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

        val isLandscape = isLandscape()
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

        bodyLayout = LinearLayout(this).apply {
            orientation = if (isLandscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        }
        displayPanel = createDisplay()
        keypadHost = FrameLayout(this).apply {
            addView(
                createKeypad(),
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        if (isLandscape) {
            bodyLayout.setPadding(0, dp(8), 0, 0)
            bodyLayout.addView(
                displayPanel,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    rightMargin = dp(10)
                }
            )
            bodyLayout.addView(
                keypadHost,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, keypadWidthWeight())
            )
        } else {
            bodyLayout.addView(
                displayPanel,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, displayWeight())
            )
            bodyLayout.addView(
                keypadHost,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, keypadWeight())
            )
        }

        content.addView(
            bodyLayout,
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

        val historyButton = createIconButton(
            R.drawable.ic_history,
            getString(R.string.history_open)
        ) { showHistoryDialog() }

        modeTitleView = TextView(this).apply {
            text = modeTitle()
            setTextColor(color(R.color.text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                showModePicker()
            }
        }

        val modeButton = createIconButton(
            R.drawable.ic_calculator,
            getString(R.string.mode_open)
        ) { showModePicker() }

        header.addView(
            historyButton,
            LinearLayout.LayoutParams(dp(44), dp(44))
        )
        header.addView(
            modeTitleView,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(
            modeButton,
            LinearLayout.LayoutParams(dp(44), dp(44))
        )
        return header
    }

    private fun createIconButton(
        iconResource: Int,
        description: String,
        onClick: () -> Unit
    ): ImageButton = ImageButton(this).apply {
        setImageResource(iconResource)
        imageTintList = ColorStateList.valueOf(color(R.color.text_primary))
        background = iconButtonBackground()
        setPadding(dp(10), dp(10), dp(10), dp(10))
        scaleType = ImageView.ScaleType.FIT_CENTER
        contentDescription = description
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }

    private fun createDisplay(): View {
        val isLandscape = isLandscape()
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
            ellipsize = TextUtils.TruncateAt.START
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
            ellipsize = TextUtils.TruncateAt.START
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
        keyButtons.clear()
        angleUnitButton = null
        return if (mode == CalculatorMode.STANDARD) {
            createStandardKeypad()
        } else {
            createScientificKeypad()
        }
    }

    private fun createStandardKeypad(): View {
        val keypad = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, 0)
        }

        val rows = listOf(
            listOf("AC", "⌫", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("±", "0", ".", "=")
        )

        rows.forEach { labels ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            labels.forEach { label ->
                val button = createButton(
                    label = label,
                    kind = standardKeyKind(label),
                    compact = false
                ) { onStandardKeyPressed(label) }
                keyButtons[label] = button
                row.addView(
                    button,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        setMargins(dp(4), dp(4), dp(4), dp(4))
                    }
                )
            }
            keypad.addView(
                row,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            )
        }
        return keypad
    }

    private fun createScientificKeypad(): View {
        val keypad = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, 0)
        }

        val angleLabel = scientificEngine.angleUnit.label
        val rows = listOf(
            listOf(angleLabel to 1f, "sin" to 1f, "cos" to 1f, "tan" to 1f, "ln" to 1f),
            listOf("π" to 1f, "e" to 1f, "√" to 1f, "x²" to 1f, "log" to 1f),
            listOf("AC" to 1f, "⌫" to 1f, "(" to 1f, ")" to 1f, "÷" to 1f),
            listOf("7" to 1f, "8" to 1f, "9" to 1f, "%" to 1f, "×" to 1f),
            listOf("4" to 1f, "5" to 1f, "6" to 1f, "1/x" to 1f, "−" to 1f),
            listOf("1" to 1f, "2" to 1f, "3" to 1f, "xʸ" to 1f, "+" to 1f),
            listOf("0" to 2f, "." to 1f, "=" to 2f)
        )

        rows.forEach { entries ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            entries.forEach { (label, weight) ->
                val button = createButton(
                    label = label,
                    kind = scientificKeyKind(label),
                    compact = true
                ) { onScientificKeyPressed(label) }
                if (label == angleLabel) {
                    angleUnitButton = button
                }
                keyButtons[label] = button
                row.addView(
                    button,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight).apply {
                        setMargins(dp(3), dp(3), dp(3), dp(3))
                    }
                )
            }
            keypad.addView(
                row,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            )
        }
        return keypad
    }

    private fun createButton(
        label: String,
        kind: KeyKind,
        compact: Boolean,
        onClick: () -> Unit
    ): Button {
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
        val textSize = when {
            kind == KeyKind.DIGIT -> if (compact) 23f else 27f
            kind == KeyKind.EQUALS -> if (compact) 26f else 28f
            kind == KeyKind.OPERATOR -> if (compact) 21f else 25f
            label == "AC" -> 20f
            label.length >= 3 -> 15f
            label.length == 2 -> 20f
            else -> 22f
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize)
            typeface = Typeface.create(
                "sans-serif",
                if (kind == KeyKind.EQUALS) Typeface.BOLD else Typeface.NORMAL
            )
            contentDescription = contentDescriptionFor(label)
            background = keyBackground(fillColor, kind, cornerRadius = if (compact) 18 else 24)
            setOnClickListener { pressed ->
                pressed.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick()
            }
        }
    }

    private fun keyBackground(
        fill: Int,
        kind: KeyKind,
        active: Boolean = false,
        cornerRadius: Int = 24
    ): RippleDrawable {
        val fillColor = if (active) color(R.color.key_operator_active) else fill
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            this.cornerRadius = dp(cornerRadius).toFloat()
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

    private fun onStandardKeyPressed(label: String) {
        when (label) {
            "AC" -> standardEngine.clear()
            "⌫" -> standardEngine.backspace()
            "%" -> standardEngine.percent()
            "=" -> {
                if (standardEngine.equals()) {
                    recordStandardHistory()
                }
            }
            "." -> standardEngine.inputDecimal()
            "±" -> standardEngine.toggleSign()
            "+", "−", "×", "÷" -> standardEngine.inputOperator(operatorByLabel.getValue(label))
            else -> {
                val digit = label.singleOrNull()
                if (digit != null && digit.isDigit()) {
                    standardEngine.inputDigit(digit)
                }
            }
        }
        render()
    }

    private fun onScientificKeyPressed(label: String) {
        when (label) {
            "AC" -> scientificEngine.clear()
            "⌫" -> scientificEngine.backspace()
            "=" -> {
                if (scientificEngine.equals()) {
                    recordScientificHistory()
                }
            }
            "." -> scientificEngine.inputDecimal()
            "DEG", "RAD" -> {
                scientificEngine.toggleAngleUnit()
                prefs.edit()
                    .putString(PREF_ANGLE_UNIT, scientificEngine.angleUnit.name)
                    .apply()
            }
            "x²" -> scientificEngine.appendSquare()
            "xʸ" -> scientificEngine.insertOperator("^")
            "1/x" -> scientificEngine.reciprocal()
            "%" -> scientificEngine.appendPercent()
            "√", "sin", "cos", "tan", "ln", "log" -> scientificEngine.insertFunction(label)
            "π", "e" -> scientificEngine.insertConstant(label)
            "(" -> scientificEngine.insertLeftParenthesis()
            ")" -> scientificEngine.insertRightParenthesis()
            "+", "−", "×", "÷" -> scientificEngine.insertOperator(label)
            else -> {
                val digit = label.singleOrNull()
                if (digit != null && digit.isDigit()) {
                    scientificEngine.inputDigit(digit)
                }
            }
        }
        render()
    }

    private fun render() {
        when (mode) {
            CalculatorMode.STANDARD -> {
                expressionView.text = standardEngine.expression
                expressionView.setTextColor(
                    if (standardEngine.isError) color(R.color.error) else color(R.color.text_secondary)
                )
                val displayText = standardEngine.display
                displayedTextForCopy = displayText
                updateResultView(displayText, standardEngine.isError)
                updateOperatorHighlight()
            }
            CalculatorMode.SCIENTIFIC -> {
                val secondaryText = when {
                    scientificEngine.isError -> scientificEngine.errorMessage
                    scientificEngine.evaluated -> "${scientificEngine.expression} ="
                    else -> getString(R.string.scientific_hint, scientificEngine.angleUnit.label)
                }
                expressionView.text = secondaryText
                expressionView.setTextColor(
                    if (scientificEngine.isError) color(R.color.error) else color(R.color.text_secondary)
                )
                val displayText = scientificEngine.displayText
                displayedTextForCopy = displayText
                updateResultView(displayText, scientificEngine.isError)

                angleUnitButton?.apply {
                    text = scientificEngine.angleUnit.label
                    contentDescription = if (
                        scientificEngine.angleUnit == ScientificCalculatorEngine.AngleUnit.DEGREES
                    ) {
                        getString(R.string.key_angle_degrees)
                    } else {
                        getString(R.string.key_angle_radians)
                    }
                }
            }
        }
    }

    private fun updateResultView(text: String, isError: Boolean) {
        resultView.text = text
        resultView.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeFor(text.length))
        resultView.setTextColor(
            if (isError) color(R.color.error) else color(R.color.text_primary)
        )
        resultView.contentDescription = getString(R.string.result_description, text)
    }

    private fun updateOperatorHighlight() {
        val activeOperator = standardEngine.pendingOperator?.symbol
        operatorLabels.forEach { label ->
            val button = keyButtons[label] ?: return@forEach
            val active = label == activeOperator && !standardEngine.isError
            button.background = keyBackground(
                fill = color(R.color.key_operator),
                kind = KeyKind.OPERATOR,
                active = active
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
        length <= 24 -> 32f
        length <= 32 -> 27f
        else -> 23f
    }

    private fun copyResult() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText(getString(R.string.app_name), displayedTextForCopy)
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.result_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showModePicker() {
        modeDialog?.dismiss()

        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(18))
            background = panelBackground()
            elevation = dp(16).toFloat()
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = getString(R.string.mode_title)
            setTextColor(color(R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val closeButton = createIconButton(
            R.drawable.ic_close,
            getString(R.string.close)
        ) { dialog.dismiss() }
        titleRow.addView(
            title,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        titleRow.addView(closeButton, LinearLayout.LayoutParams(dp(40), dp(40)))
        panel.addView(titleRow)

        panel.addView(createDialogSubtitle(getString(R.string.mode_subtitle)))

        panel.addView(
            createModeOption(CalculatorMode.STANDARD, dialog),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(14) }
        )
        panel.addView(
            createModeOption(CalculatorMode.SCIENTIFIC, dialog),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        )

        dialog.setContentView(panel)
        dialog.setOnDismissListener { if (modeDialog === dialog) modeDialog = null }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.65f)
            val width = min(resources.displayMetrics.widthPixels - dp(32), dp(460))
            setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
        }
        modeDialog = dialog
    }

    private fun createModeOption(optionMode: CalculatorMode, dialog: Dialog): View {
        val selected = mode == optionMode
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = modeOptionBackground(selected)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                dialog.dismiss()
                setMode(optionMode)
            }
        }

        val iconFrame = FrameLayout(this).apply {
            background = circleBackground(color(R.color.key_function))
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(46))
        }
        if (optionMode == CalculatorMode.STANDARD) {
            val icon = ImageView(this).apply {
                setImageResource(R.drawable.ic_calculator)
                imageTintList = ColorStateList.valueOf(color(R.color.accent))
                setPadding(dp(11), dp(11), dp(11), dp(11))
            }
            iconFrame.addView(
                icon,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        } else {
            val symbol = TextView(this).apply {
                text = "ƒx"
                setTextColor(color(R.color.accent))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.ITALIC)
            }
            iconFrame.addView(
                symbol,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        row.addView(iconFrame)

        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
        }
        val optionTitle = TextView(this).apply {
            text = getString(
                if (optionMode == CalculatorMode.STANDARD) {
                    R.string.mode_standard_title
                } else {
                    R.string.mode_scientific_title
                }
            )
            setTextColor(color(R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val optionDescription = TextView(this).apply {
            text = getString(
                if (optionMode == CalculatorMode.STANDARD) {
                    R.string.mode_standard_description
                } else {
                    R.string.mode_scientific_description
                }
            )
            setTextColor(color(R.color.text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(3), 0, 0)
        }
        textColumn.addView(optionTitle)
        textColumn.addView(optionDescription)
        row.addView(
            textColumn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        val status = TextView(this).apply {
            text = getString(if (selected) R.string.mode_current else R.string.mode_select)
            setTextColor(if (selected) color(R.color.accent) else color(R.color.text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            setPadding(dp(9), dp(5), dp(9), dp(5))
            background = pillBackground(
                if (selected) color(R.color.badge_background) else color(R.color.chip_background)
            )
        }
        row.addView(status)
        return row
    }

    private fun showHistoryDialog() {
        historyDialog?.dismiss()

        val dialog = Dialog(this, android.R.style.Theme_Translucent_NoTitleBar)
        val selectedIds = linkedSetOf<Long>()
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
            background = panelBackground()
            elevation = dp(16).toFloat()
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = getString(R.string.history_title)
            setTextColor(color(R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val closeButton = createIconButton(
            R.drawable.ic_close,
            getString(R.string.close)
        ) { dialog.dismiss() }
        titleRow.addView(
            title,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        titleRow.addView(closeButton, LinearLayout.LayoutParams(dp(40), dp(40)))
        panel.addView(titleRow)
        panel.addView(createDialogSubtitle(getString(R.string.history_subtitle)))

        val scrollView = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            setPadding(0, dp(8), 0, 0)
        }
        val listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollView.addView(
            listContainer,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        )
        panel.addView(
            scrollView,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        val selectAllButton = createDialogActionButton(getString(R.string.history_select_all))
        val deleteButton = createDialogActionButton(getString(R.string.history_delete))
        actionRow.addView(
            selectAllButton,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(5)
            }
        )
        actionRow.addView(
            deleteButton,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f).apply {
                leftMargin = dp(5)
            }
        )
        panel.addView(
            actionRow,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        var refreshActions: () -> Unit = {}
        var renderList: () -> Unit = {}

        refreshActions = {
            val count = selectedIds.size
            deleteButton.isEnabled = count > 0
            deleteButton.alpha = if (count > 0) 1f else 0.45f
            deleteButton.text = if (count > 0) {
                getString(R.string.history_delete_count, count)
            } else {
                getString(R.string.history_delete)
            }
            deleteButton.background = dialogActionBackground(accent = count > 0, enabled = count > 0)
            deleteButton.setTextColor(
                if (count > 0) color(R.color.key_operator_text) else color(R.color.text_secondary)
            )
            selectAllButton.isEnabled = history.isNotEmpty()
            selectAllButton.alpha = if (history.isNotEmpty()) 1f else 0.45f
            selectAllButton.text = if (history.isNotEmpty() && count == history.size) {
                getString(R.string.history_deselect_all)
            } else {
                getString(R.string.history_select_all)
            }
        }

        renderList = {
            val scrollY = scrollView.scrollY
            listContainer.removeAllViews()
            if (history.isEmpty()) {
                listContainer.addView(
                    createHistoryEmptyView(),
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = dp(48) }
                )
            } else {
                history.forEach { entry ->
                    val row = createHistoryRow(
                        entry = entry,
                        selectedIds = selectedIds,
                        onSelectionChanged = { refreshActions() },
                        onRestore = {
                            dialog.dismiss()
                            restoreHistoryEntry(entry)
                        }
                    )
                    listContainer.addView(
                        row,
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = dp(8) }
                    )
                }
            }
            refreshActions()
            scrollView.post { scrollView.scrollTo(0, scrollY) }
        }

        selectAllButton.setOnClickListener {
            if (history.isNotEmpty() && selectedIds.size == history.size) {
                selectedIds.clear()
            } else {
                selectedIds.clear()
                history.forEach { selectedIds.add(it.id) }
            }
            renderList()
        }
        deleteButton.setOnClickListener {
            val count = selectedIds.size
            if (count == 0) return@setOnClickListener
            history.removeAll { it.id in selectedIds }
            selectedIds.clear()
            saveHistory()
            renderList()
            Toast.makeText(
                this,
                getString(R.string.history_deleted, count),
                Toast.LENGTH_SHORT
            ).show()
        }

        renderList()
        dialog.setContentView(panel)
        dialog.setOnDismissListener { if (historyDialog === dialog) historyDialog = null }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.65f)
            val width = min(resources.displayMetrics.widthPixels - dp(32), dp(560))
            val height = min(
                (resources.displayMetrics.heightPixels * 0.78f).toInt(),
                dp(780)
            )
            setLayout(width, height)
        }
        historyDialog = dialog
    }

    private fun createHistoryRow(
        entry: HistoryEntry,
        selectedIds: MutableSet<Long>,
        onSelectionChanged: () -> Unit,
        onRestore: () -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(11), dp(12), dp(11))
            isClickable = true
            isFocusable = true
            background = historyRowBackground(entry.id in selectedIds)
        }

        val checkBox = CheckBox(this).apply {
            isChecked = entry.id in selectedIds
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            buttonTintList = ColorStateList(
                arrayOf(
                    intArrayOf(android.R.attr.state_checked),
                    intArrayOf(-android.R.attr.state_checked)
                ),
                intArrayOf(color(R.color.accent), color(R.color.text_secondary))
            )
        }
        row.addView(checkBox, LinearLayout.LayoutParams(dp(38), dp(38)))

        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), 0, 0, 0)
        }
        val firstLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val expression = TextView(this).apply {
            text = entry.expression
            setTextColor(color(R.color.text_history))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val badge = TextView(this).apply {
            text = getString(
                if (entry.mode == CalculatorMode.STANDARD) {
                    R.string.history_mode_standard
                } else {
                    R.string.history_mode_scientific
                }
            )
            setTextColor(color(R.color.accent))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            gravity = Gravity.CENTER
            setPadding(dp(7), dp(2), dp(7), dp(2))
            background = pillBackground(color(R.color.badge_background))
        }
        firstLine.addView(
            expression,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )
        firstLine.addView(
            badge,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(8) }
        )
        val result = TextView(this).apply {
            text = entry.result
            setTextColor(color(R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, 0)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        textColumn.addView(firstLine)
        textColumn.addView(result)
        row.addView(
            textColumn,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        )

        row.contentDescription = getString(
            R.string.history_entry_description,
            entry.expression,
            entry.result
        )

        fun toggleSelection() {
            val selected = entry.id !in selectedIds
            if (selected) selectedIds.add(entry.id) else selectedIds.remove(entry.id)
            checkBox.isChecked = selected
            row.background = historyRowBackground(selected)
            row.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onSelectionChanged()
        }

        var lastTapAt = 0L
        row.setOnClickListener {
            val now = SystemClock.elapsedRealtime()
            if (now - lastTapAt <= DOUBLE_TAP_TIMEOUT_MS) {
                lastTapAt = 0L
                row.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onRestore()
            } else {
                lastTapAt = now
                toggleSelection()
            }
        }
        return row
    }

    private fun createHistoryEmptyView(): View {
        val empty = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(28), dp(16), dp(28))
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_history)
            imageTintList = ColorStateList.valueOf(color(R.color.text_secondary))
            alpha = 0.55f
        }
        empty.addView(icon, LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        val title = TextView(this).apply {
            text = getString(R.string.history_empty)
            setTextColor(color(R.color.text_history))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }
        val hint = TextView(this).apply {
            text = getString(R.string.history_empty_hint)
            setTextColor(color(R.color.text_secondary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        }
        empty.addView(title)
        empty.addView(hint)
        return empty
    }

    private fun createDialogSubtitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(color(R.color.text_secondary))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setPadding(0, dp(5), 0, 0)
    }

    private fun createDialogActionButton(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextColor(color(R.color.text_primary))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(12), dp(12), dp(12))
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        background = dialogActionBackground(accent = false, enabled = true)
        isClickable = true
        isFocusable = true
    }

    private fun restoreHistoryEntry(entry: HistoryEntry) {
        if (mode != entry.mode) {
            setMode(entry.mode)
        }

        when (entry.mode) {
            CalculatorMode.STANDARD -> {
                val resultValue = entry.result.toBigDecimalOrNull()
                standardEngine.restore(
                    CalculatorEngine.Snapshot(
                        display = entry.result,
                        expression = if (entry.expression.endsWith("=")) {
                            entry.expression
                        } else {
                            "${entry.expression} ="
                        },
                        accumulator = resultValue?.toPlainString(),
                        pendingOperator = null,
                        waitingForOperand = true,
                        lastOperator = null,
                        lastOperand = null,
                        isError = false
                    )
                )
            }
            CalculatorMode.SCIENTIFIC -> {
                scientificEngine.restore(
                    ScientificCalculatorEngine.Snapshot(
                        expression = entry.expression,
                        result = entry.result,
                        angleUnit = entry.angleUnit,
                        evaluated = true,
                        isError = false,
                        errorMessage = ""
                    )
                )
                prefs.edit()
                    .putString(PREF_ANGLE_UNIT, scientificEngine.angleUnit.name)
                    .apply()
            }
        }
        render()
        Toast.makeText(this, R.string.history_restored, Toast.LENGTH_SHORT).show()
    }

    private fun setMode(newMode: CalculatorMode) {
        if (mode == newMode) return
        mode = newMode
        prefs.edit().putString(PREF_MODE, mode.name).apply()
        modeTitleView.text = modeTitle()
        keypadHost.removeAllViews()
        keypadHost.addView(
            createKeypad(),
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        updateBodyWeights()
        render()
    }

    private fun updateBodyWeights() {
        val displayParams = displayPanel.layoutParams as? LinearLayout.LayoutParams ?: return
        val keypadParams = keypadHost.layoutParams as? LinearLayout.LayoutParams ?: return
        if (isLandscape()) {
            displayParams.weight = 1f
            keypadParams.weight = keypadWidthWeight()
        } else {
            displayParams.weight = displayWeight()
            keypadParams.weight = keypadWeight()
        }
        displayPanel.layoutParams = displayParams
        keypadHost.layoutParams = keypadParams
    }

    private fun displayWeight(): Float =
        if (mode == CalculatorMode.SCIENTIFIC) 1.8f else 2.2f

    private fun keypadWeight(): Float =
        if (mode == CalculatorMode.SCIENTIFIC) 5.4f else 5.0f

    private fun keypadWidthWeight(): Float =
        if (mode == CalculatorMode.SCIENTIFIC) 1.35f else 1.25f

    private fun modeTitle(): String = getString(
        if (mode == CalculatorMode.STANDARD) {
            R.string.calculator_standard
        } else {
            R.string.calculator_scientific
        }
    )

    private fun recordStandardHistory() {
        if (standardEngine.isError) return
        val expression = standardEngine.expression.removeSuffix("=").trim()
        if (expression.isEmpty()) return
        addHistoryEntry(
            HistoryEntry(
                id = nextHistoryId++,
                mode = CalculatorMode.STANDARD,
                expression = expression,
                result = standardEngine.display
            )
        )
    }

    private fun recordScientificHistory() {
        if (scientificEngine.isError) return
        val expression = scientificEngine.expression.trim()
        if (expression.isEmpty() || scientificEngine.result.isEmpty()) return
        addHistoryEntry(
            HistoryEntry(
                id = nextHistoryId++,
                mode = CalculatorMode.SCIENTIFIC,
                expression = expression,
                result = scientificEngine.result,
                angleUnit = scientificEngine.angleUnit
            )
        )
    }

    private fun addHistoryEntry(entry: HistoryEntry) {
        history.add(0, entry)
        while (history.size > MAX_HISTORY_ENTRIES) {
            history.removeAt(history.lastIndex)
        }
        saveHistory()
    }

    private fun loadHistory() {
        history.clear()
        val raw = prefs.getString(PREF_HISTORY, null)
        if (raw.isNullOrBlank()) {
            nextHistoryId = 1L
            return
        }
        try {
            val array = JSONArray(raw)
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val entryMode = item.optString("mode")
                    .toCalculatorMode()
                    ?: CalculatorMode.STANDARD
                val expression = item.optString("expression")
                val result = item.optString("result")
                if (expression.isBlank() || result.isBlank()) continue
                val angleUnit = item.optString("angleUnit")
                    .let { name ->
                        runCatching {
                            ScientificCalculatorEngine.AngleUnit.valueOf(name)
                        }.getOrDefault(ScientificCalculatorEngine.AngleUnit.DEGREES)
                    }
                val id = item.optLong("id", 0L)
                if (id > 0L) {
                    history.add(
                        HistoryEntry(
                            id = id,
                            mode = entryMode,
                            expression = expression,
                            result = result,
                            angleUnit = angleUnit
                        )
                    )
                }
            }
        } catch (_: Exception) {
            history.clear()
        }
        nextHistoryId = (history.maxOfOrNull { it.id } ?: 0L) + 1L
    }

    private fun saveHistory() {
        val array = JSONArray()
        history.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("mode", entry.mode.name)
                    put("expression", entry.expression)
                    put("result", entry.result)
                    put("angleUnit", entry.angleUnit.name)
                }
            )
        }
        prefs.edit().putString(PREF_HISTORY, array.toString()).apply()
    }

    private fun restoreStandardEngine(bundle: Bundle) {
        val display = bundle.getString(KEY_STANDARD_DISPLAY) ?: return
        standardEngine.restore(
            CalculatorEngine.Snapshot(
                display = display,
                expression = bundle.getString(KEY_STANDARD_EXPRESSION).orEmpty(),
                accumulator = bundle.getString(KEY_STANDARD_ACCUMULATOR),
                pendingOperator = bundle.getString(KEY_STANDARD_PENDING_OPERATOR)?.let {
                    runCatching { CalculatorEngine.Operator.valueOf(it) }.getOrNull()
                },
                waitingForOperand = bundle.getBoolean(KEY_STANDARD_WAITING),
                lastOperator = bundle.getString(KEY_STANDARD_LAST_OPERATOR)?.let {
                    runCatching { CalculatorEngine.Operator.valueOf(it) }.getOrNull()
                },
                lastOperand = bundle.getString(KEY_STANDARD_LAST_OPERAND),
                isError = bundle.getBoolean(KEY_STANDARD_ERROR)
            )
        )
    }

    private fun restoreScientificEngine(bundle: Bundle) {
        val expression = bundle.getString(KEY_SCIENTIFIC_EXPRESSION) ?: return
        scientificEngine.restore(
            ScientificCalculatorEngine.Snapshot(
                expression = expression,
                result = bundle.getString(KEY_SCIENTIFIC_RESULT).orEmpty(),
                angleUnit = bundle.getString(KEY_SCIENTIFIC_ANGLE_UNIT)?.let {
                    runCatching { ScientificCalculatorEngine.AngleUnit.valueOf(it) }.getOrNull()
                } ?: ScientificCalculatorEngine.AngleUnit.DEGREES,
                evaluated = bundle.getBoolean(KEY_SCIENTIFIC_EVALUATED),
                isError = bundle.getBoolean(KEY_SCIENTIFIC_ERROR),
                errorMessage = bundle.getString(KEY_SCIENTIFIC_ERROR_MESSAGE).orEmpty()
            )
        )
        prefs.edit()
            .putString(PREF_ANGLE_UNIT, scientificEngine.angleUnit.name)
            .apply()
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
        "±" -> getString(R.string.key_sign)
        "(" -> getString(R.string.key_left_parenthesis)
        ")" -> getString(R.string.key_right_parenthesis)
        "x²" -> getString(R.string.key_square)
        "xʸ" -> getString(R.string.key_power)
        "1/x" -> getString(R.string.key_reciprocal)
        "π" -> getString(R.string.key_pi)
        "e" -> getString(R.string.key_e)
        "sin" -> getString(R.string.key_sin)
        "cos" -> getString(R.string.key_cos)
        "tan" -> getString(R.string.key_tan)
        "ln" -> getString(R.string.key_ln)
        "log" -> getString(R.string.key_log)
        "√" -> getString(R.string.key_sqrt)
        "DEG" -> getString(R.string.key_angle_degrees)
        "RAD" -> getString(R.string.key_angle_radians)
        else -> label
    }

    private fun standardKeyKind(label: String): KeyKind = when (label) {
        "AC", "⌫", "%", "±" -> KeyKind.FUNCTION
        "=" -> KeyKind.EQUALS
        "+", "−", "×", "÷" -> KeyKind.OPERATOR
        else -> KeyKind.DIGIT
    }

    private fun scientificKeyKind(label: String): KeyKind = when (label) {
        "+", "−", "×", "÷" -> KeyKind.OPERATOR
        "=" -> KeyKind.EQUALS
        "AC", "⌫", "%", "(", ")", "sin", "cos", "tan", "ln", "log", "√",
        "x²", "xʸ", "1/x", "π", "e", "DEG", "RAD" -> KeyKind.FUNCTION
        else -> KeyKind.DIGIT
    }

    private fun iconButtonBackground(): RippleDrawable {
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color(R.color.icon_button_background))
            setStroke(dp(1), color(R.color.key_stroke))
        }
        return RippleDrawable(
            ColorStateList.valueOf(Color.argb(36, 255, 255, 255)),
            shape,
            null
        )
    }

    private fun circleBackground(fill: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
    }

    private fun pillBackground(fill: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(20).toFloat()
        setColor(fill)
    }

    private fun panelBackground(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(26).toFloat()
        setColor(color(R.color.dialog_background))
        setStroke(dp(1), color(R.color.dialog_stroke))
    }

    private fun historyRowBackground(selected: Boolean): RippleDrawable {
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(
                color(if (selected) R.color.history_row_selected else R.color.history_row)
            )
            setStroke(
                dp(1),
                if (selected) color(R.color.badge_stroke) else color(R.color.key_stroke)
            )
        }
        return RippleDrawable(
            ColorStateList.valueOf(Color.argb(36, 255, 255, 255)),
            shape,
            null
        )
    }

    private fun modeOptionBackground(selected: Boolean): RippleDrawable {
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(
                color(if (selected) R.color.mode_option_selected else R.color.history_row)
            )
            setStroke(
                dp(1),
                if (selected) color(R.color.accent) else color(R.color.key_stroke)
            )
        }
        return RippleDrawable(
            ColorStateList.valueOf(Color.argb(36, 255, 255, 255)),
            shape,
            null
        )
    }

    private fun dialogActionBackground(accent: Boolean, enabled: Boolean): RippleDrawable {
        val fill = when {
            !enabled -> color(R.color.key_function)
            accent -> color(R.color.key_operator)
            else -> color(R.color.key_function)
        }
        val shape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(14).toFloat()
            setColor(fill)
            if (!accent) setStroke(dp(1), color(R.color.key_stroke))
        }
        val rippleColor = if (accent && enabled) {
            ColorStateList.valueOf(Color.argb(45, 0, 0, 0))
        } else {
            ColorStateList.valueOf(Color.argb(36, 255, 255, 255))
        }
        return RippleDrawable(rippleColor, shape, null)
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun String?.toCalculatorMode(): CalculatorMode? = this?.let {
        runCatching { CalculatorMode.valueOf(it) }.getOrNull()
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
        private const val PREFS_NAME = "simple_calculator"
        private const val PREF_MODE = "mode"
        private const val PREF_HISTORY = "history"
        private const val PREF_ANGLE_UNIT = "angle_unit"
        private const val MAX_HISTORY_ENTRIES = 100
        private const val DOUBLE_TAP_TIMEOUT_MS = 450L

        private const val KEY_MODE = "calculator.mode"

        private const val KEY_STANDARD_DISPLAY = "standard.display"
        private const val KEY_STANDARD_EXPRESSION = "standard.expression"
        private const val KEY_STANDARD_ACCUMULATOR = "standard.accumulator"
        private const val KEY_STANDARD_PENDING_OPERATOR = "standard.pendingOperator"
        private const val KEY_STANDARD_WAITING = "standard.waiting"
        private const val KEY_STANDARD_LAST_OPERATOR = "standard.lastOperator"
        private const val KEY_STANDARD_LAST_OPERAND = "standard.lastOperand"
        private const val KEY_STANDARD_ERROR = "standard.error"

        private const val KEY_SCIENTIFIC_EXPRESSION = "scientific.expression"
        private const val KEY_SCIENTIFIC_RESULT = "scientific.result"
        private const val KEY_SCIENTIFIC_ANGLE_UNIT = "scientific.angleUnit"
        private const val KEY_SCIENTIFIC_EVALUATED = "scientific.evaluated"
        private const val KEY_SCIENTIFIC_ERROR = "scientific.error"
        private const val KEY_SCIENTIFIC_ERROR_MESSAGE = "scientific.errorMessage"
    }
}
