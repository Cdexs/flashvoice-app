package com.flashvoice.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/** Shift 三态（方案 §4.2） */
enum class ShiftState { OFF, SINGLE, LOCK }

class KeyboardView(context: Context, private val rowHeightDp: Int = SettingsStore.DEFAULT_ROW_HEIGHT_DP) : LinearLayout(context) {

    enum class KeyAction { LETTER, SHIFT, BACKSPACE, SPACE, ENTER, SYM_TOGGLE, BACK_TO_MAIN, MIC, CHAR }

    var onKey: ((action: KeyAction, label: String) -> Unit)? = null
    var onShiftStateChange: ((ShiftState) -> Unit)? = null

    var hapticsEnabled = true
    var soundEnabled = false

    private lateinit var palette: ImeTheme.Palette
    private lateinit var mainRows: JSONArray
    private lateinit var secondaryRows: JSONArray
    private var showingSecondary = false

    var shiftState: ShiftState = ShiftState.OFF
        private set

    private val keys = mutableListOf<KeyView>()
    private val spaceKeyViews = mutableListOf<KeyView>()
    private var micActive = false

    private val handler = Handler(Looper.getMainLooper())

    init {
        orientation = VERTICAL
        val json = context.assets.open("ime-config/keyboard-layout.json")
            .bufferedReader().use { it.readText() }
        val root = JSONObject(json)
        mainRows = root.getJSONArray("rows")
        secondaryRows = root.getJSONObject("secondary").getJSONArray("rows")
    }

    fun applyTheme(p: ImeTheme.Palette) {
        palette = p
        setBackgroundColor(p.keyboardBackground)
        rebuild()
    }

    fun cycleShift() {
        shiftState = when (shiftState) {
            ShiftState.OFF -> ShiftState.SINGLE
            ShiftState.SINGLE -> ShiftState.LOCK
            ShiftState.LOCK -> ShiftState.OFF
        }
        refreshCaseLabels()
        onShiftStateChange?.invoke(shiftState)
    }

    fun resetShift() {
        if (shiftState != ShiftState.OFF) {
            shiftState = ShiftState.OFF
            refreshCaseLabels()
        }
    }

    /** 空格键文案：组合中显示首选候选 */
    fun setSpaceLabel(label: String) {
        spaceKeyViews.forEach {
            it.label = label
            it.updateAccessibilityLabel()
            it.invalidate()
        }
    }

    /** 语音键激活态（聆听中高亮） */
    fun setMicActive(active: Boolean) {
        micActive = active
        keys.forEach {
            if (it.action == KeyAction.MIC) {
                it.updateAccessibilityLabel()
                it.invalidate()
            }
        }
    }

    fun toggleSecondary() {
        showingSecondary = !showingSecondary
        rebuild()
    }

    private fun activeRows(): JSONArray = if (showingSecondary) secondaryRows else mainRows

    private fun rebuild() {
        removeAllViews()
        keys.clear()
        spaceKeyViews.clear()
        val rows = activeRows()
        for (r in 0 until rows.length()) {
            val rowLayout = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(rowHeightDp))
            }
            val row = rows.getJSONArray(r)
            for (c in 0 until row.length()) {
                val spec = row.getJSONObject(c)
                val key = KeyView(spec)
                keys.add(key)
                rowLayout.addView(key)
            }
            addView(rowLayout)
        }
        refreshCaseLabels()
    }

    private fun refreshCaseLabels() {
        val upper = shiftState != ShiftState.OFF
        for (k in keys) {
            if (k.action == KeyAction.LETTER) {
                k.label = if (upper) k.baseLabel.uppercase() else k.baseLabel
            }
            if (k.action == KeyAction.SHIFT) k.shiftVisual = shiftState
            k.updateAccessibilityLabel()
            k.invalidate()
        }
    }

    private fun fireKey(key: KeyView) {
        feedback()
        if (key.action == KeyAction.LETTER && shiftState == ShiftState.SINGLE) {
            // 单次大写：直出大写字母后回落（服务层处理回落语义，这里传大写 label）
            onKey?.invoke(KeyAction.LETTER, key.baseLabel.uppercase())
        } else {
            onKey?.invoke(key.action, key.label)
        }
        if (key.action == KeyAction.SHIFT) {
            cycleShift()
        }
    }

    private fun feedback() {
        if (hapticsEnabled) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        if (soundEnabled) playSoundEffect(SoundEffectConstants.CLICK)
    }

    private inner class KeyView(val spec: JSONObject) : View(context) {
        val baseLabel: String
        var label: String
        val action: KeyAction
        val isSpecial: Boolean
        var shiftVisual: ShiftState = ShiftState.OFF

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
        private val rect = RectF()
        private val repeatHandler = Handler(Looper.getMainLooper())
        private var repeating = false

        private val repeatRunnable = object : Runnable {
            override fun run() {
                if (!repeating) return
                if (action == KeyAction.BACKSPACE) {
                    feedback()
                    onKey?.invoke(KeyAction.BACKSPACE, "")
                }
                repeatHandler.postDelayed(this, 50)
            }
        }

        init {
            val k = spec.optString("k", "")
            val type = spec.optString("type", "char")
            baseLabel = spec.optString("label", k)
            label = baseLabel
            action = when (type) {
                "shift" -> KeyAction.SHIFT
                "backspace" -> KeyAction.BACKSPACE
                "space" -> KeyAction.SPACE
                "enter" -> KeyAction.ENTER
                "sym" -> KeyAction.SYM_TOGGLE
                "backToMain" -> KeyAction.BACK_TO_MAIN
                "mic" -> KeyAction.MIC
                else ->
                    if (k.length == 1 && k[0] in 'a'..'z') KeyAction.LETTER
                    else KeyAction.CHAR
            }
            isSpecial = action != KeyAction.LETTER
            isClickable = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            updateAccessibilityLabel()
            val weight = spec.optDouble("w", 1.0)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, weight.toFloat(),
            ).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            }
        }

        /** TalkBack 等无障碍服务读取的按键名称；随 Shift / 空格候选 / 聆听状态刷新 */
        fun updateAccessibilityLabel() {
            contentDescription = when (action) {
                KeyAction.SHIFT -> when (shiftState) {
                    ShiftState.OFF -> "大写字母"
                    ShiftState.SINGLE -> "单次大写，已开启"
                    ShiftState.LOCK -> "大写锁定，已开启"
                }
                KeyAction.BACKSPACE -> "删除"
                KeyAction.SPACE ->
                    if (label == baseLabel) "空格" else "空格，首选候选 $label"
                KeyAction.ENTER -> "回车"
                KeyAction.MIC -> if (micActive) "语音输入，聆听中" else "语音输入"
                KeyAction.SYM_TOGGLE -> "符号"
                KeyAction.BACK_TO_MAIN -> "返回字母键盘"
                KeyAction.LETTER, KeyAction.CHAR -> label
            }
        }

        override fun performClick(): Boolean {
            super.performClick()
            // 触摸与无障碍点击共用同一入口，避免 TalkBack 点击无响应
            fireKey(this)
            return true
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            rect.set(0f, 0f, w, h - dp(2))
            bgPaint.color = when {
                isPressed -> palette.keyBackgroundPressed
                action == KeyAction.MIC && micActive -> palette.candidateHighlighted
                isSpecial -> palette.specialKeyBackground
                else -> palette.keyBackground
            }
            canvas.drawRoundRect(rect, dp(6).toFloat(), dp(6).toFloat(), bgPaint)

            if (action == KeyAction.SHIFT) {
                textPaint.color = when (shiftVisual) {
                    ShiftState.OFF -> palette.keySecondaryText
                    else -> palette.candidateHighlighted
                }
            } else if (action == KeyAction.MIC && micActive) {
                textPaint.color = palette.candidateBarBackground
            } else {
                textPaint.color =
                    if (isSpecial) palette.specialKeyText else palette.keyText
            }
            when (action) {
                KeyAction.SHIFT -> {
                    textPaint.textSize = sp(20f)
                    textPaint.typeface = Typeface.DEFAULT_BOLD
                    canvas.drawText("⇧", w / 2, h / 2 - (textPaint.ascent() + textPaint.descent()) / 2 - dp(2), textPaint)
                    if (shiftVisual == ShiftState.LOCK) {
                        bgPaint.color = textPaint.color
                        canvas.drawRect(w / 2 - dp(10), h - dp(8), w / 2 + dp(10), h - dp(6), bgPaint)
                    }
                }
                KeyAction.BACKSPACE -> {
                    textPaint.textSize = sp(18f)
                    textPaint.typeface = Typeface.DEFAULT_BOLD
                    canvas.drawText("⌫", w / 2, h / 2 - (textPaint.ascent() + textPaint.descent()) / 2 - dp(2), textPaint)
                }
                KeyAction.ENTER -> {
                    textPaint.textSize = sp(15f)
                    textPaint.typeface = Typeface.DEFAULT_BOLD
                    canvas.drawText("回车", w / 2, h / 2 - (textPaint.ascent() + textPaint.descent()) / 2 - dp(2), textPaint)
                }
                KeyAction.SPACE -> {
                    textPaint.textSize = sp(14f)
                    textPaint.typeface = Typeface.DEFAULT
                    canvas.drawText(label, w / 2, h / 2 - (textPaint.ascent() + textPaint.descent()) / 2 - dp(2), textPaint)
                }
                else -> {
                    textPaint.textSize =
                        sp(if (action == KeyAction.LETTER) 22f else 16f)
                    textPaint.typeface =
                        if (action == KeyAction.LETTER) Typeface.DEFAULT else Typeface.DEFAULT_BOLD
                    canvas.drawText(label, w / 2, h / 2 - (textPaint.ascent() + textPaint.descent()) / 2 - dp(2), textPaint)
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isPressed = true
                    invalidate()
                    if (action == KeyAction.BACKSPACE) {
                        repeating = true
                        repeatHandler.postDelayed(repeatRunnable, 400)
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
                    isPressed = false
                    invalidate()
                    repeating = false
                    repeatHandler.removeCallbacks(repeatRunnable)
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics)
            .toInt()

    private fun sp(v: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
}
