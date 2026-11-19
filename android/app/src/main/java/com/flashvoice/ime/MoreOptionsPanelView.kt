package com.flashvoice.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/**
 * 更多选项面板（需求 10）：
 * - 尺寸刚好覆盖整个键盘面板区域；
 * - 顶部一行工具栏区域，左侧为圆形返回按钮（隐藏面板，恢复之前的键盘）；
 * - 中央水平与垂直居中排列大圆角白底黑字黑图标方形按钮：主题切换 / 键盘尺寸 / 更多选项。
 */
class MoreOptionsPanelView(context: Context) : LinearLayout(context) {

    interface Callbacks {
        fun onBack()
        fun onThemeToggle()
        fun onSizeSettings()
        fun onOpenSettings()
    }

    var callbacks: Callbacks? = null

    private val backBtn = BackCircleButton()
    private val themeCard = OptionCardButton(ImeIcons.Icon.MOON, "主题切换", "切换日间或夜间主题")
    private val sizeCard = OptionCardButton(ImeIcons.Icon.RESIZE, "键盘尺寸", "调整键盘尺寸")
    private val settingsCard = OptionCardButton(ImeIcons.Icon.GEAR, "更多选项", "打开输入法选项设置")
    private val cards = listOf(themeCard, sizeCard, settingsCard)

    private var palette: ImeTheme.Palette? = null
    private var dark = false

    init {
        orientation = VERTICAL
        isClickable = true
        isFocusable = true
        setPadding(0, 0, 0, 0)

        // 顶部工具栏行：左侧圆形返回按钮
        val topRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        backBtn.setOnClickListener { callbacks?.onBack() }
        topRow.addView(backBtn, LayoutParams(dp(36), dp(36)))
        addView(
            topRow,
            LayoutParams(LayoutParams.MATCH_PARENT, dp(FlashVoiceImeService.HEADER_HEIGHT_DP)),
        )

        // 中央水平、垂直居中的卡片行
        val centerArea = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        themeCard.setOnClickListener { callbacks?.onThemeToggle() }
        sizeCard.setOnClickListener { callbacks?.onSizeSettings() }
        settingsCard.setOnClickListener { callbacks?.onOpenSettings() }

        cards.forEachIndexed { idx, card ->
            val lp = LayoutParams(dp(92), dp(92)).apply {
                if (idx < cards.lastIndex) marginEnd = dp(12)
            }
            centerArea.addView(card, lp)
        }

        addView(centerArea, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0) return
        val maxCardSize = ((w - dp(48)) / 3).coerceIn(dp(64), dp(92))
        val gap = if (maxCardSize < dp(82)) dp(8) else dp(12)
        cards.forEachIndexed { idx, card ->
            val lp = card.layoutParams as LayoutParams
            if (lp.width != maxCardSize || lp.height != maxCardSize) {
                lp.width = maxCardSize
                lp.height = maxCardSize
                lp.marginEnd = if (idx < cards.lastIndex) gap else 0
                card.layoutParams = lp
            }
        }
    }

    fun applyTheme(p: ImeTheme.Palette, isDark: Boolean) {
        palette = p
        dark = isDark
        setBackgroundColor(p.keyboardBackground)
        themeCard.icon = if (isDark) ImeIcons.Icon.SUN else ImeIcons.Icon.MOON
        backBtn.invalidate()
        themeCard.invalidate()
        sizeCard.invalidate()
        settingsCard.invalidate()
    }

    private inner class BackCircleButton : View(context) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(1f)
        }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(1.85f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        init {
            isClickable = true
            isFocusable = true
            contentDescription = "返回输入键盘"
        }

        override fun onDraw(canvas: Canvas) {
            val p = palette
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(width, height) / 2f - dpF(1f)

            bgPaint.color = when {
                isPressed -> p?.keyBackgroundPressed ?: Color.parseColor("#E0E4EC")
                else -> p?.toolbarButtonBg ?: Color.parseColor("#F5F6F8")
            }
            canvas.drawCircle(cx, cy, r, bgPaint)

            borderPaint.color = p?.toolbarButtonBorder ?: Color.parseColor("#E1E4EB")
            canvas.drawCircle(cx, cy, r, borderPaint)

            iconPaint.color = p?.toolbarIcon ?: Color.parseColor("#666B73")
            ImeIcons.draw(canvas, ImeIcons.Icon.BACK_ARROW, cx, cy, minOf(width, height) * 0.56f, iconPaint)
        }

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            invalidate()
        }
    }

    private inner class OptionCardButton(
        var icon: ImeIcons.Icon,
        private val title: String,
        desc: String,
    ) : View(context) {

        private val rect = RectF()
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(2.0f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.parseColor("#1A1D23")
        }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1A1D23")
            textSize = spF(13f)
            typeface = Typeface.DEFAULT_BOLD
        }

        init {
            isClickable = true
            isFocusable = true
            contentDescription = desc
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val corner = dpF(16f)
            val shadowH = dpF(2f)
            val pressOffset = if (isPressed) shadowH * 0.75f else 0f

            // 轻微立体底影
            shadowPaint.color = if (dark) Color.parseColor("#0F1115") else Color.parseColor("#C5CAD4")
            rect.set(0f, shadowH, w, h)
            canvas.drawRoundRect(rect, corner, corner, shadowPaint)

            // 白色圆角方形背景
            cardPaint.color = if (isPressed) Color.parseColor("#ECEEF2") else Color.WHITE
            rect.set(0f, pressOffset, w, h - shadowH + pressOffset)
            canvas.drawRoundRect(rect, corner, corner, cardPaint)

            val contentCy = (h - shadowH) / 2f + pressOffset
            val iconCy = contentCy - dpF(11f)
            val labelCy = contentCy + dpF(20f)
            val iconSize = dpF(28f)

            ImeIcons.draw(canvas, icon, w / 2f, iconCy, iconSize, iconPaint)
            ImeIcons.drawCenteredText(canvas, title, w / 2f, labelCy, labelPaint)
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
