package com.flashvoice.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout

/**
 * 输入面板顶部工具栏：
 * 左侧从左至右依次为：更多选项 / 配色方案切换 / 简繁切换 / 语音输入 / 翻译 / Emoji输入 / 调整键盘尺寸，
 * 最右侧固定为收起键盘向下箭头按钮。统一采用深灰大号居中矢量图标。
 */
class ToolbarView(context: Context) : LinearLayout(context) {

    interface Callbacks {
        fun onMoreOptions()
        fun onThemeToggle()
        fun onTraditionalToggle()
        fun onMic()
        fun onTranslate() {}
        fun onEmoji()
        fun onSizeSettings()
        fun onHideKeyboard()
    }

    var callbacks: Callbacks? = null

    private val moreBtn = ToolCircleButton(ImeIcons.Icon.MORE_GRID, "更多选项")
    private val themeBtn = ToolCircleButton(ImeIcons.Icon.MOON, "切换配色方案")
    private val tradBtn = ToolCircleButton(ImeIcons.Icon.TRAD_SIMP, "简繁切换")
    private val micBtn = ToolCircleButton(ImeIcons.Icon.MIC, "语音输入")
    private val translateBtn = ToolCircleButton(ImeIcons.Icon.TRANSLATE, "翻译")
    private val emojiBtn = ToolCircleButton(ImeIcons.Icon.EMOJI_SMILE, "Emoji表情")
    private val sizeBtn = ToolCircleButton(ImeIcons.Icon.RESIZE, "调整键盘大小")
    private val hideBtn = ToolCircleButton(ImeIcons.Icon.CHEVRON_DOWN, "隐藏键盘")

    private val leftButtons = listOf(moreBtn, themeBtn, tradBtn, micBtn, translateBtn, emojiBtn, sizeBtn)

    private var palette: ImeTheme.Palette? = null
    private var dark = false
    private var traditional = false
    private var micActive = false
    private var resizeActive = false

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LayoutParams(
            LayoutParams.MATCH_PARENT,
            dp(FlashVoiceImeService.HEADER_HEIGHT_DP),
        )
        setPadding(dp(8), dp(4), dp(8), dp(4))

        val leftScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        val leftRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        leftButtons.forEachIndexed { index, btn ->
            val lp = LayoutParams(dp(33), dp(33)).apply {
                if (index < leftButtons.lastIndex) marginEnd = Math.round(dpF(7.5f))
            }
            btn.setOnClickListener {
                when (btn) {
                    moreBtn -> callbacks?.onMoreOptions()
                    themeBtn -> callbacks?.onThemeToggle()
                    tradBtn -> callbacks?.onTraditionalToggle()
                    micBtn -> callbacks?.onMic()
                    translateBtn -> callbacks?.onTranslate()
                    emojiBtn -> callbacks?.onEmoji()
                    sizeBtn -> callbacks?.onSizeSettings()
                }
            }
            leftRow.addView(btn, lp)
        }
        leftScroll.addView(
            leftRow,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        addView(leftScroll, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        hideBtn.setOnClickListener { callbacks?.onHideKeyboard() }
        addView(
            hideBtn,
            LayoutParams(dp(34), dp(34)).apply {
                marginStart = dp(9)
            },
        )
        update()
    }

    fun applyTheme(p: ImeTheme.Palette, isDark: Boolean) {
        palette = p
        dark = isDark
        setBackgroundColor(p.keyboardBackground)
        update()
    }

    fun setTraditional(on: Boolean) {
        traditional = on
        update()
    }

    fun setMicActive(active: Boolean) {
        if (micActive == active) return
        micActive = active
        update()
    }

    fun setResizeActive(active: Boolean) {
        if (resizeActive == active) return
        resizeActive = active
        update()
    }

    private fun update() {
        themeBtn.icon = if (dark) ImeIcons.Icon.SUN else ImeIcons.Icon.MOON
        themeBtn.contentDescription = if (dark) "切换白天模式" else "切换黑夜模式"
        tradBtn.label = if (traditional) "繁" else "简"
        tradBtn.contentDescription = if (traditional) "切换为简体输出" else "切换为繁体输出"
        sizeBtn.contentDescription = if (resizeActive) "完成键盘大小调整" else "调整键盘大小"
        micBtn.contentDescription = if (micActive) "语音输入，聆听中" else "语音输入"

        micBtn.active = micActive
        // 尺寸调整按钮点击后不使用蓝色高亮（需求 5.1）
        sizeBtn.active = false

        leftButtons.forEach { it.invalidate() }
        hideBtn.invalidate()
    }

    private inner class ToolCircleButton(
        var icon: ImeIcons.Icon,
        desc: String,
    ) : View(context) {
        var label: String = ""
        var active: Boolean = false

        private val circlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(1f)
        }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(1.75f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = spF(16f)
            typeface = Typeface.DEFAULT_BOLD
        }

        init {
            isClickable = true
            isFocusable = true
            contentDescription = desc
        }

        override fun onDraw(canvas: Canvas) {
            val p = palette
            val activeColor = p?.candidateHighlighted ?: Color.parseColor("#1A73E8")
            val normalIconColor = p?.toolbarIcon ?: Color.parseColor("#666B73")
            val normalBg = p?.toolbarButtonBg ?: Color.parseColor("#F5F6F8")
            val normalBorder = p?.toolbarButtonBorder ?: Color.parseColor("#E1E4EB")

            val cx = width / 2f
            val cy = height / 2f
            val radius = (minOf(width, height) / 2f) - dpF(1f)

            circlePaint.color = when {
                isPressed -> p?.keyBackgroundPressed ?: Color.parseColor("#E0E4EC")
                active -> if (dark) Color.parseColor("#2A3A55") else Color.parseColor("#E3EEFD")
                else -> normalBg
            }
            canvas.drawCircle(cx, cy, radius, circlePaint)

            borderPaint.color = if (active) activeColor else normalBorder
            canvas.drawCircle(cx, cy, radius, borderPaint)

            val fgColor = if (active) activeColor else normalIconColor
            iconPaint.color = fgColor
            textPaint.color = fgColor

            val iconSize = minOf(width, height) * 0.56f
            ImeIcons.draw(canvas, icon, cx, cy, iconSize, iconPaint, textPaint, label)
        }

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            invalidate()
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun dpF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun spF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
}
