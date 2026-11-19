package com.flashvoice.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.SparseArray
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import org.json.JSONArray
import org.json.JSONObject

/** Shift 三态（英文模式） */
enum class ShiftState { OFF, SINGLE, LOCK }

/** 键帽大小写显示设置（仅影响键盘视觉显示，不影响中文拼音输入行为） */
enum class LetterCaseMode { AUTO, UPPER, LOWER }

/** 输入语言：中文（拼音） vs 英文 */
enum class InputLanguage { CHINESE, ENGLISH }

/** 键盘面板模式：主字母键盘、符号键盘、九宫格数字键盘 */
enum class KeyboardMode { QWERTY, SYMBOLS, NUMERIC }

class KeyboardView(
    context: Context,
    rowHeightDp: Int = SettingsStore.DEFAULT_ROW_HEIGHT_DP,
    private val letterCase: LetterCaseMode = LetterCaseMode.AUTO,
) : LinearLayout(context) {

    enum class KeyAction {
        LETTER,
        SHIFT,
        SPLIT_SYLLABLE,
        BACKSPACE,
        SPACE,
        ENTER,
        SYM_TOGGLE,
        NUM_TOGGLE,
        LANG_TOGGLE,
        BACK_TO_MAIN,
        MIC,
        CHAR
    }

    var onKey: ((action: KeyAction, label: String) -> Unit)? = null
    var onShiftStateChange: ((ShiftState) -> Unit)? = null
    var onLanguageChange: ((InputLanguage) -> Unit)? = null

    var hapticsEnabled = true
    var hapticStrength = SettingsStore.HAPTIC_STRONG
    var soundEnabled = false
        set(value) {
            field = value
            if (value) soundPlayer.preload()
        }

    private val soundPlayer = KeySoundPlayer(context.applicationContext)

    var rowHeightDp: Int = rowHeightDp
        private set

    val visibleRowCount: Int
        get() = 4

    var inputLanguage: InputLanguage = InputLanguage.CHINESE
        private set

    var currentMode: KeyboardMode = KeyboardMode.QWERTY
        private set

    var shiftState: ShiftState = ShiftState.OFF
        private set

    var pinyinSplittingMode: Boolean = false
        private set

    private lateinit var palette: ImeTheme.Palette
    private lateinit var mainRows: JSONArray
    private lateinit var secondaryRows: JSONArray

    private data class KeyHitBox(
        val key: KeyView,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    )

    private data class PointerTrack(
        var key: KeyView?,
        var hasFiredRepeatBackspace: Boolean = false,
    )

    private val keys = mutableListOf<KeyView>()
    private val spaceKeyViews = mutableListOf<KeyView>()
    private val hitBoxes = ArrayList<KeyHitBox>(40)
    private val activePointers = SparseArray<PointerTrack>()
    private val repeatHandler = Handler(Looper.getMainLooper())
    private var activeBackspacePointerId: Int = -1
    private var micActive = false

    private val repeatRunnable = object : Runnable {
        override fun run() {
            val pid = activeBackspacePointerId
            if (pid < 0) return
            val track = activePointers[pid]
            val key = track?.key
            if (key == null || key.currentAction != KeyAction.BACKSPACE) {
                activeBackspacePointerId = -1
                return
            }
            track.hasFiredRepeatBackspace = true
            feedback(isFuncKey = true)
            onKey?.invoke(KeyAction.BACKSPACE, "")
            repeatHandler.postDelayed(this, 50L)
        }
    }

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

    fun setLanguage(lang: InputLanguage) {
        if (inputLanguage == lang) return
        inputLanguage = lang
        if (lang == InputLanguage.CHINESE) {
            shiftState = ShiftState.OFF
        }
        rebuild()
        onLanguageChange?.invoke(inputLanguage)
    }

    fun toggleLanguage() {
        setLanguage(if (inputLanguage == InputLanguage.CHINESE) InputLanguage.ENGLISH else InputLanguage.CHINESE)
    }

    fun setPinyinSplitting(active: Boolean) {
        if (pinyinSplittingMode == active) return
        pinyinSplittingMode = active
        refreshShiftKeys()
    }

    fun cycleShift() {
        shiftState = when (shiftState) {
            ShiftState.OFF -> ShiftState.SINGLE
            ShiftState.SINGLE -> ShiftState.LOCK
            ShiftState.LOCK -> ShiftState.OFF
        }
        refreshCaseLabels()
        refreshShiftKeys()
        onShiftStateChange?.invoke(shiftState)
    }

    fun resetShift() {
        if (shiftState != ShiftState.OFF) {
            shiftState = ShiftState.OFF
            refreshCaseLabels()
            refreshShiftKeys()
        }
    }

    fun setSpaceLabel(label: String) {
        spaceKeyViews.forEach {
            if (it.label == label) return@forEach
            it.label = label
            it.updateAccessibilityLabel()
            it.invalidate()
        }
    }

    fun setMicActive(active: Boolean) {
        micActive = active
        keys.forEach {
            if (it.action == KeyAction.MIC) {
                it.updateAccessibilityLabel()
                it.invalidate()
            }
        }
    }

    fun switchToMode(mode: KeyboardMode) {
        if (currentMode == mode) return
        currentMode = mode
        rebuild()
    }

    fun toggleSecondary() {
        val next = if (currentMode == KeyboardMode.SYMBOLS) KeyboardMode.QWERTY else KeyboardMode.SYMBOLS
        switchToMode(next)
    }

    fun toggleNumeric() {
        val next = if (currentMode == KeyboardMode.NUMERIC) KeyboardMode.QWERTY else KeyboardMode.NUMERIC
        switchToMode(next)
    }

    fun setRowHeightDp(value: Int) {
        val v = value.coerceIn(32, 64)
        if (v == rowHeightDp) return
        rowHeightDp = v
        for (i in 0 until childCount) {
            val row = getChildAt(i)
            val targetH = if (currentMode == KeyboardMode.NUMERIC) dp(v * 4) else dp(v)
            row.layoutParams = row.layoutParams.apply { height = targetH }
        }
        requestLayout()
    }

    private fun rebuild() {
        stopBackspaceRepeat()
        activePointers.clear()
        hitBoxes.clear()
        removeAllViews()
        keys.clear()
        spaceKeyViews.clear()

        when (currentMode) {
            KeyboardMode.NUMERIC -> buildNumericPad()
            KeyboardMode.SYMBOLS -> buildRowLayout(secondaryRows)
            KeyboardMode.QWERTY -> buildRowLayout(mainRows)
        }
        refreshCaseLabels()
        refreshShiftKeys()
        refreshPunctuationLabels()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        rebuildHitBoxes()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val pointerId = event.getPointerId(idx)
                val target = findKeyAt(event.getX(idx), event.getY(idx))
                if (target != null) {
                    // 双指快打 Rollover：若前一手指仍按住非切页键，立刻按序提前提交，避免高速交替输入丢字
                    settleOpenPointersBefore(pointerId)
                    val track = PointerTrack(target)
                    activePointers.put(pointerId, track)
                    refreshPressedVisuals()
                    // 按下瞬间零延迟异步触发震动/音效，消除抬手反馈延迟导致的迟缓感
                    feedback(target.isSpecial)
                    if (target.currentAction == KeyAction.BACKSPACE) {
                        startBackspaceRepeat(pointerId)
                    }
                } else {
                    activePointers.put(pointerId, PointerTrack(null))
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                var pressedChanged = false
                for (i in 0 until event.pointerCount) {
                    val pointerId = event.getPointerId(i)
                    val track = activePointers[pointerId] ?: continue
                    val prevKey = track.key ?: continue
                    val nextKey = findKeyAt(event.getX(i), event.getY(i))
                    if (nextKey != null && nextKey !== prevKey) {
                        if (activeBackspacePointerId == pointerId) {
                            stopBackspaceRepeat()
                        }
                        track.key = nextKey
                        track.hasFiredRepeatBackspace = false
                        if (nextKey.currentAction == KeyAction.BACKSPACE) {
                            startBackspaceRepeat(pointerId)
                        }
                        pressedChanged = true
                    }
                }
                if (pressedChanged) {
                    refreshPressedVisuals()
                }
                return true
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val idx = event.actionIndex
                val pointerId = event.getPointerId(idx)
                val track = activePointers[pointerId]
                activePointers.remove(pointerId)
                if (activeBackspacePointerId == pointerId) {
                    stopBackspaceRepeat()
                }
                val releasedKey = track?.key
                val firedRepeat = track?.hasFiredRepeatBackspace == true
                refreshPressedVisuals()
                if (releasedKey != null && !firedRepeat) {
                    fireKey(releasedKey)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                stopBackspaceRepeat()
                activePointers.clear()
                refreshPressedVisuals()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun settleOpenPointersBefore(newPointerId: Int) {
        val toFire = mutableListOf<KeyView>()
        for (i in 0 until activePointers.size()) {
            val pid = activePointers.keyAt(i)
            if (pid == newPointerId) continue
            val track = activePointers.valueAt(i)
            val prevKey = track.key ?: continue
            if (isLayoutSwitchAction(prevKey.currentAction)) continue
            track.key = null
            if (activeBackspacePointerId == pid) {
                stopBackspaceRepeat()
            }
            if (!track.hasFiredRepeatBackspace) {
                toFire.add(prevKey)
            }
        }
        for (k in toFire) {
            fireKey(k)
        }
    }

    private fun isLayoutSwitchAction(action: KeyAction): Boolean =
        action == KeyAction.SYM_TOGGLE ||
            action == KeyAction.NUM_TOGGLE ||
            action == KeyAction.LANG_TOGGLE ||
            action == KeyAction.BACK_TO_MAIN

    private fun startBackspaceRepeat(pointerId: Int) {
        repeatHandler.removeCallbacks(repeatRunnable)
        activeBackspacePointerId = pointerId
        repeatHandler.postDelayed(repeatRunnable, 380L)
    }

    private fun stopBackspaceRepeat() {
        activeBackspacePointerId = -1
        repeatHandler.removeCallbacks(repeatRunnable)
    }

    private fun rebuildHitBoxes() {
        hitBoxes.clear()
        for (key in keys) {
            if (key.visibility != View.VISIBLE || !key.isEnabled || key.width <= 0 || key.height <= 0) {
                continue
            }
            var x = key.left
            var y = key.top
            var p = key.parent
            while (p is View && p !== this) {
                x += p.left
                y += p.top
                p = p.parent
            }
            hitBoxes.add(KeyHitBox(key, x, y, x + key.width, y + key.height))
        }
    }

    private fun findKeyAt(x: Float, y: Float): KeyView? {
        if (hitBoxes.isEmpty()) rebuildHitBoxes()
        for (i in 0 until hitBoxes.size) {
            val box = hitBoxes[i]
            if (x >= box.left && x < box.right && y >= box.top && y < box.bottom) {
                return box.key
            }
        }
        // 落在键缝隙（4dp/6dp）或 Row 2 左右缩进边界时，在 14dp 容差内吸附最近按键
        val maxDist = dpF(14f)
        val maxDistSq = maxDist * maxDist
        var best: KeyView? = null
        var bestDistSq = Float.MAX_VALUE
        for (i in 0 until hitBoxes.size) {
            val box = hitBoxes[i]
            val dx = when {
                x < box.left -> box.left - x
                x >= box.right -> x - box.right
                else -> 0f
            }
            val dy = when {
                y < box.top -> box.top - y
                y >= box.bottom -> y - box.bottom
                else -> 0f
            }
            val dSq = dx * dx + dy * dy
            if (dSq < bestDistSq && dSq <= maxDistSq) {
                bestDistSq = dSq
                best = box.key
            }
        }
        return best
    }

    private fun refreshPressedVisuals() {
        for (i in 0 until keys.size) {
            val key = keys[i]
            var held = false
            for (j in 0 until activePointers.size()) {
                if (activePointers.valueAt(j).key === key) {
                    held = true
                    break
                }
            }
            key.setVisualPressed(held)
        }
    }

    private fun buildRowLayout(rows: JSONArray) {
        for (r in 0 until rows.length()) {
            val rowLayout = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(rowHeightDp)
                )
                setPadding(dp(2), 0, dp(2), 0)
            }
            val row = rows.getJSONArray(r)
            val isNineLetterMiddleRow = row.length() == 9 &&
                row.getJSONObject(0).optString("type", "char") == "char" &&
                row.getJSONObject(8).optString("type", "char") == "char"
            val isNineKeyBottomAlphaRow = row.length() == 9 &&
                !isNineLetterMiddleRow &&
                row.getJSONObject(0).optDouble("w", 1.0) >= 1.4 &&
                row.getJSONObject(8).optDouble("w", 1.0) >= 1.4

            if (isNineLetterMiddleRow) {
                rowLayout.addView(View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.5f))
            }

            for (c in 0 until row.length()) {
                val spec = row.getJSONObject(c)
                var weightOverride: Float? = null
                if (isNineKeyBottomAlphaRow && (c == 0 || c == row.length() - 1)) {
                    weightOverride = 1.35f
                }
                if (isNineKeyBottomAlphaRow && c == row.length() - 1) {
                    rowLayout.addView(View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.15f))
                }
                val key = KeyView(
                    spec,
                    horizontalWeightOverride = weightOverride,
                    topMarginDp = if (r == 0) 1 else 3,
                )
                keys.add(key)
                if (key.action == KeyAction.SPACE) spaceKeyViews.add(key)
                rowLayout.addView(key)
                if (isNineKeyBottomAlphaRow && c == 0) {
                    rowLayout.addView(View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.15f))
                }
            }

            if (isNineLetterMiddleRow) {
                rowLayout.addView(View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.5f))
            }
            addView(rowLayout)
        }
    }

    /**
     * 构建附件 3 数字九宫格键盘：
     * - 左列（宽度 1.15）：5 键均分（%，+，-，*，符号）
     * - 中间 3 列（宽度 3.1）：4 行（1-9, 返回, 0, .）
     * - 右列（宽度 1.15）：退格、空格、跨两行大换行键
     */
    private fun buildNumericPad() {
        val totalHeightDp = rowHeightDp * 4
        val rootLayout = LinearLayout(context).apply {
            orientation = HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(totalHeightDp)
            )
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }

        // 1. 左侧列：5 个功能/运算键
        val leftCol = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.15f)
        }
        val leftKeys = listOf(
            JSONObject().put("k", "%").put("label", "%").put("special", true),
            JSONObject().put("k", "+").put("label", "+").put("special", true),
            JSONObject().put("k", "-").put("label", "-").put("special", true),
            JSONObject().put("k", "*").put("label", "*").put("special", true),
            JSONObject().put("k", "sym").put("type", "sym").put("label", "符号").put("special", true)
        )
        for (spec in leftKeys) {
            val key = KeyView(spec, verticalWeight = 1f)
            keys.add(key)
            leftCol.addView(key)
        }
        rootLayout.addView(leftCol)

        // 2. 中间 3 列：4 行数字区域（全部使用前景色）
        val centerCol = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 3.1f)
        }
        val centerRows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("返回", "0", ".")
        )
        for (r in centerRows) {
            val rowLayout = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            for (item in r) {
                val spec = when (item) {
                    "返回" -> JSONObject().put("k", "back").put("type", "backToMain").put("label", "返回").put("special", false)
                    else -> JSONObject().put("k", item).put("label", item).put("special", false)
                }
                val key = KeyView(spec)
                keys.add(key)
                rowLayout.addView(key)
            }
            centerCol.addView(rowLayout)
        }
        rootLayout.addView(centerCol)

        // 3. 右侧列：退格、空格、大换行键（功能键灰显）
        val rightCol = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.15f)
        }
        val backspaceKey = KeyView(
            JSONObject().put("k", "backspace").put("type", "backspace").put("label", "⌫").put("special", true),
            verticalWeight = 1f
        )
        keys.add(backspaceKey)
        rightCol.addView(backspaceKey)

        val spaceKey = KeyView(
            JSONObject().put("k", "space").put("type", "space").put("label", "空格").put("special", true),
            verticalWeight = 1f
        )
        keys.add(spaceKey)
        spaceKeyViews.add(spaceKey)
        rightCol.addView(spaceKey)

        val enterKey = KeyView(
            JSONObject().put("k", "enter").put("type", "enter").put("label", "⏎").put("special", true),
            verticalWeight = 2f
        )
        keys.add(enterKey)
        rightCol.addView(enterKey)

        rootLayout.addView(rightCol)
        addView(rootLayout)
    }

    private fun refreshCaseLabels() {
        val showUpper = when {
            inputLanguage == InputLanguage.ENGLISH -> shiftState != ShiftState.OFF
            letterCase == LetterCaseMode.UPPER -> true
            letterCase == LetterCaseMode.LOWER -> false
            else -> false
        }
        for (k in keys) {
            if (k.action == KeyAction.LETTER) {
                k.label = if (showUpper) k.baseLabel.uppercase() else k.baseLabel.lowercase()
                k.updateAccessibilityLabel()
                k.invalidate()
            }
        }
    }

    private fun refreshShiftKeys() {
        for (k in keys) {
            if (k.action == KeyAction.SHIFT || k.action == KeyAction.SPLIT_SYLLABLE) {
                if (inputLanguage == InputLanguage.CHINESE && pinyinSplittingMode) {
                    k.currentAction = KeyAction.SPLIT_SYLLABLE
                    k.label = "分"
                } else {
                    k.currentAction = KeyAction.SHIFT
                    k.label = "⇧"
                    k.shiftVisual = if (inputLanguage == InputLanguage.ENGLISH) shiftState else ShiftState.OFF
                }
                k.updateAccessibilityLabel()
                k.invalidate()
            }
        }
    }

    private fun refreshPunctuationLabels() {
        if (currentMode == KeyboardMode.NUMERIC) return
        for (k in keys) {
            if (k.action != KeyAction.CHAR) continue
            val rawK = k.spec.optString("k", "")
            when {
                rawK == "," && k.baseLabel == "，" -> {
                    k.label = if (inputLanguage == InputLanguage.ENGLISH) "," else "，"
                    k.updateAccessibilityLabel()
                    k.invalidate()
                }
                rawK == "." && k.baseLabel == "。" -> {
                    k.label = if (inputLanguage == InputLanguage.ENGLISH) "." else "。"
                    k.updateAccessibilityLabel()
                    k.invalidate()
                }
            }
        }
    }

    private fun fireKey(key: KeyView) {
        when (key.currentAction) {
            KeyAction.LETTER -> {
                if (inputLanguage == InputLanguage.ENGLISH) {
                    if (shiftState == ShiftState.SINGLE) {
                        onKey?.invoke(KeyAction.LETTER, key.baseLabel.uppercase())
                        resetShift()
                    } else if (shiftState == ShiftState.LOCK) {
                        onKey?.invoke(KeyAction.LETTER, key.baseLabel.uppercase())
                    } else {
                        onKey?.invoke(KeyAction.LETTER, key.baseLabel.lowercase())
                    }
                } else {
                    // 中文模式：无论键帽显示大写还是小写，送入 RIME 的一律为小写英文字母
                    onKey?.invoke(KeyAction.LETTER, key.baseLabel.lowercase())
                }
            }
            KeyAction.SHIFT -> {
                if (inputLanguage == InputLanguage.ENGLISH) {
                    cycleShift()
                }
            }
            KeyAction.SPLIT_SYLLABLE -> {
                onKey?.invoke(KeyAction.SPLIT_SYLLABLE, "'")
            }
            KeyAction.LANG_TOGGLE -> {
                toggleLanguage()
            }
            KeyAction.SYM_TOGGLE -> {
                toggleSecondary()
            }
            KeyAction.NUM_TOGGLE -> {
                toggleNumeric()
            }
            KeyAction.BACK_TO_MAIN -> {
                switchToMode(KeyboardMode.QWERTY)
            }
            else -> {
                onKey?.invoke(key.currentAction, key.label)
            }
        }
    }

    private fun feedback(isFuncKey: Boolean = false) {
        if (hapticsEnabled) {
            triggerHaptic()
        }
        if (soundEnabled) {
            soundPlayer.playClick(isFuncKey)
        }
    }

    private fun triggerHaptic() {
        HapticFeedbackHelper.trigger(context, this, hapticStrength)
    }

    override fun onDetachedFromWindow() {
        stopBackspaceRepeat()
        activePointers.clear()
        soundPlayer.release()
        super.onDetachedFromWindow()
    }

    private inner class KeyView(
        val spec: JSONObject,
        verticalWeight: Float = 0f,
        horizontalWeightOverride: Float? = null,
        topMarginDp: Int = 3,
    ) : View(context) {
        val baseLabel: String
        var label: String
        val action: KeyAction
        var currentAction: KeyAction
        val isSpecial: Boolean
        var shiftVisual: ShiftState = ShiftState.OFF
        private var visualPressed = false

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
        private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
        private val rect = RectF()
        private val textBounds = Rect()
        private val shiftPath = Path()
        private val shiftPaint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun setVisualPressed(pressed: Boolean) {
            if (visualPressed != pressed) {
                visualPressed = pressed
                invalidate()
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
                "num" -> KeyAction.NUM_TOGGLE
                "lang" -> KeyAction.LANG_TOGGLE
                "backToMain" -> KeyAction.BACK_TO_MAIN
                "mic" -> KeyAction.MIC
                else ->
                    if (k.length == 1 && k[0] in 'a'..'z') KeyAction.LETTER
                    else KeyAction.CHAR
            }
            currentAction = action
            // 优先遵循布局配置中的 special 显式声明，否则字母、字符与空格键使用前景色，功能键使用灰显底色
            isSpecial = if (spec.has("special")) {
                spec.optBoolean("special")
            } else {
                action != KeyAction.LETTER && action != KeyAction.CHAR && action != KeyAction.SPACE
            }

            val hidden = spec.optBoolean("hidden", false)
            isClickable = false
            isFocusable = false
            if (hidden) {
                visibility = View.INVISIBLE
                isEnabled = false
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            } else {
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
                updateAccessibilityLabel()
            }

            val weight = horizontalWeightOverride ?: spec.optDouble("w", 1.0).toFloat()
            if (verticalWeight > 0f) {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, verticalWeight
                ).apply {
                    setMargins(dp(2), dp(topMarginDp), dp(2), dp(3))
                }
            } else {
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.MATCH_PARENT, weight
                ).apply {
                    setMargins(dp(2), dp(topMarginDp), dp(2), dp(3))
                }
            }
        }

        fun updateAccessibilityLabel() {
            contentDescription = when (currentAction) {
                KeyAction.SHIFT -> when (shiftState) {
                    ShiftState.OFF -> "大写字母切换"
                    ShiftState.SINGLE -> "单次大写，已开启"
                    ShiftState.LOCK -> "大写锁定，已开启"
                }
                KeyAction.SPLIT_SYLLABLE -> "拼音分词"
                KeyAction.BACKSPACE -> "删除"
                KeyAction.SPACE -> if (label == baseLabel) "空格" else "空格，首选候选 $label"
                KeyAction.ENTER -> "回车"
                KeyAction.MIC -> if (micActive) "语音输入，聆听中" else "语音输入"
                KeyAction.SYM_TOGGLE -> "符号键盘"
                KeyAction.NUM_TOGGLE -> "数字键盘"
                KeyAction.LANG_TOGGLE -> if (inputLanguage == InputLanguage.CHINESE) "切换为英文输入" else "切换为中文拼音输入"
                KeyAction.BACK_TO_MAIN -> "返回字母键盘"
                KeyAction.LETTER, KeyAction.CHAR -> label
            }
        }

        override fun onDraw(canvas: Canvas) {
            if (!::palette.isInitialized) return
            val w = width.toFloat()
            val h = height.toFloat()
            val corner = dp(6).toFloat()
            val shadowH = dpF(1.2f)

            val isPressedNow = visualPressed
            val isKeySpecial = if (spec.has("special")) {
                spec.optBoolean("special")
            } else {
                isSpecial || currentAction == KeyAction.SYM_TOGGLE ||
                    currentAction == KeyAction.NUM_TOGGLE || currentAction == KeyAction.LANG_TOGGLE ||
                    currentAction == KeyAction.ENTER || currentAction == KeyAction.BACKSPACE ||
                    currentAction == KeyAction.SHIFT || currentAction == KeyAction.SPLIT_SYLLABLE ||
                    currentAction == KeyAction.BACK_TO_MAIN
            }

            val baseBgColor = when {
                currentAction == KeyAction.MIC && micActive -> palette.candidateHighlighted
                isKeySpecial -> palette.specialKeyBackground
                else -> palette.keyBackground
            }

            val shadowColor = if (isKeySpecial) palette.specialKeyShadow else palette.keyShadow

            // 1. 底层立体阴影
            shadowPaint.color = shadowColor
            rect.set(0f, shadowH, w, h)
            canvas.drawRoundRect(rect, corner, corner, shadowPaint)

            // 2. 表层按键主体（按下时向下偏移 shadowH * 0.75f，产生真实机械下压触感）
            val topOffset = if (isPressedNow) shadowH * 0.75f else 0f
            bgPaint.color = if (isPressedNow) palette.keyBackgroundPressed else baseBgColor
            rect.set(0f, topOffset, w, h - shadowH + topOffset)
            canvas.drawRoundRect(rect, corner, corner, bgPaint)

            // 3. 文字/图标绘制
            val centerY = (h - shadowH) / 2f + topOffset

            if (currentAction == KeyAction.SHIFT) {
                textPaint.color = when (shiftVisual) {
                    ShiftState.OFF -> palette.keySecondaryText
                    else -> palette.candidateHighlighted
                }
            } else if (currentAction == KeyAction.MIC && micActive) {
                textPaint.color = palette.candidateBarBackground
            } else {
                textPaint.color = if (isKeySpecial) palette.specialKeyText else palette.keyText
            }

            when (currentAction) {
                KeyAction.SPLIT_SYLLABLE -> {
                    textPaint.textSize = sp(17f)
                    textPaint.typeface = Typeface.DEFAULT_BOLD
                    textPaint.color = palette.candidateHighlighted
                    drawVisuallyCentered(canvas, "分", w / 2f, centerY, textPaint)
                }
                KeyAction.SHIFT -> {
                    drawShiftIcon(canvas, w / 2f, centerY, shiftVisual)
                }
                KeyAction.BACKSPACE -> {
                    textPaint.textSize = sp(20f)
                    textPaint.typeface = Typeface.DEFAULT_BOLD
                    drawVisuallyCentered(canvas, "⌫", w / 2f, centerY, textPaint)
                }
                KeyAction.ENTER -> {
                    textPaint.textSize = sp(20f)
                    textPaint.typeface = Typeface.DEFAULT_BOLD
                    drawVisuallyCentered(canvas, "⏎", w / 2f, centerY, textPaint)
                }
                KeyAction.SPACE -> {
                    var spaceSp = 16.5f
                    textPaint.typeface = Typeface.DEFAULT
                    textPaint.textSize = sp(spaceSp)
                    val maxTextW = (w - dp(12)).coerceAtLeast(dp(20).toFloat())
                    while (spaceSp > 11.5f && textPaint.measureText(label) > maxTextW) {
                        spaceSp -= 1f
                        textPaint.textSize = sp(spaceSp)
                    }
                    drawHorizontallyCentered(canvas, label, w / 2f, centerY, textPaint)
                }
                KeyAction.LANG_TOGGLE -> {
                    // 中/英 切换按键：放大字号并在键帽内对称居中
                    textPaint.textSize = sp(18f)
                    textPaint.typeface = Typeface.DEFAULT_BOLD
                    subTextPaint.textSize = sp(12.5f)
                    subTextPaint.typeface = Typeface.DEFAULT
                    textPaint.color = palette.keyText
                    subTextPaint.color = palette.keySecondaryText
                    val mainLang = if (inputLanguage == InputLanguage.CHINESE) "中" else "英"
                    val subLang = if (inputLanguage == InputLanguage.CHINESE) "/英" else "/中"
                    drawVisuallyCentered(canvas, mainLang, w / 2f - dp(7), centerY - dp(3), textPaint)
                    drawVisuallyCentered(canvas, subLang, w / 2f + dp(7), centerY + dp(6), subTextPaint)
                }
                KeyAction.NUM_TOGGLE -> {
                    textPaint.textSize = sp(18f)
                    textPaint.typeface = Typeface.DEFAULT
                    drawVisuallyCentered(canvas, "123", w / 2f, centerY, textPaint)
                }
                KeyAction.SYM_TOGGLE -> {
                    textPaint.textSize = sp(17f)
                    textPaint.typeface = Typeface.DEFAULT
                    drawVisuallyCentered(canvas, "符号", w / 2f, centerY, textPaint)
                }
                KeyAction.BACK_TO_MAIN -> {
                    textPaint.textSize = sp(16.5f)
                    textPaint.typeface = Typeface.DEFAULT
                    drawVisuallyCentered(canvas, "返回", w / 2f, centerY, textPaint)
                }
                KeyAction.LETTER -> {
                    textPaint.textSize = sp(21.5f)
                    textPaint.typeface = Typeface.DEFAULT
                    drawHorizontallyCentered(canvas, label, w / 2f, centerY, textPaint)
                }
                else -> {
                    val isBottomPunct = spec.optString("k", "") in listOf(",", "，", "。", ".")
                    textPaint.textSize = sp(if (isBottomPunct) 22f else 18f)
                    textPaint.typeface = Typeface.DEFAULT
                    drawVisuallyCentered(canvas, label, w / 2f, centerY, textPaint)
                }
            }
        }

        private fun drawShiftIcon(canvas: Canvas, cx: Float, cy: Float, state: ShiftState) {
            val arrowCy = if (state == ShiftState.LOCK) cy - dpF(1.8f) else cy
            val topY = arrowCy - dpF(8.0f)
            val wingY = arrowCy + dpF(0.5f)
            val bottomY = arrowCy + dpF(6.5f)
            val halfWing = dpF(8.5f)
            val halfStem = dpF(4.0f)

            shiftPath.reset()
            shiftPath.moveTo(cx, topY)
            shiftPath.lineTo(cx - halfWing, wingY)
            shiftPath.lineTo(cx - halfStem, wingY)
            shiftPath.lineTo(cx - halfStem, bottomY)
            shiftPath.lineTo(cx + halfStem, bottomY)
            shiftPath.lineTo(cx + halfStem, wingY)
            shiftPath.lineTo(cx + halfWing, wingY)
            shiftPath.close()

            shiftPaint.strokeCap = Paint.Cap.ROUND
            shiftPaint.strokeJoin = Paint.Join.ROUND
            if (state == ShiftState.OFF) {
                // 空心符号
                shiftPaint.style = Paint.Style.STROKE
                shiftPaint.strokeWidth = dpF(1.75f)
                shiftPaint.color = palette.specialKeyText
                canvas.drawPath(shiftPath, shiftPaint)
            } else {
                // 实心黑色符号（亮色主题为深黑 keyText）
                shiftPaint.style = Paint.Style.FILL_AND_STROKE
                shiftPaint.strokeWidth = dpF(1.2f)
                shiftPaint.color = palette.keyText
                canvas.drawPath(shiftPath, shiftPaint)
                if (state == ShiftState.LOCK) {
                    // 实心黑色符号下加短横线（与方向符号底部等宽）
                    val barY = bottomY + dpF(3.6f)
                    shiftPaint.style = Paint.Style.STROKE
                    shiftPaint.strokeWidth = dpF(2.2f)
                    shiftPaint.strokeCap = Paint.Cap.BUTT
                    canvas.drawLine(cx - halfStem, barY, cx + halfStem, barY, shiftPaint)
                    shiftPaint.strokeCap = Paint.Cap.ROUND
                }
            }
        }

        private fun drawVisuallyCentered(canvas: Canvas, text: String, cx: Float, cy: Float, paint: Paint) {
            if (text.isEmpty()) return
            paint.getTextBounds(text, 0, text.length, textBounds)
            val prevAlign = paint.textAlign
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(text, cx - textBounds.exactCenterX(), cy - textBounds.exactCenterY(), paint)
            paint.textAlign = prevAlign
        }

        private fun drawHorizontallyCentered(canvas: Canvas, text: String, cx: Float, cy: Float, paint: Paint) {
            if (text.isEmpty()) return
            paint.getTextBounds(text, 0, text.length, textBounds)
            val prevAlign = paint.textAlign
            paint.textAlign = Paint.Align.LEFT
            canvas.drawText(text, cx - textBounds.exactCenterX(), cy - (paint.ascent() + paint.descent()) / 2f, paint)
            paint.textAlign = prevAlign
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun dpF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun sp(v: Float) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
}
