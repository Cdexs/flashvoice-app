package com.flashvoice.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 展开的候选面板（参考图 3）：覆盖键盘区域，6 列跨度自适应居中网格 + 行间细分割线 + 右下角退格键。
 * 点击任意候选上屏；点击右下角退格键回退拼音。
 */
class CandidatePanelView(context: Context) : FrameLayout(context) {

    var onCandidateClick: ((index: Int) -> Unit)? = null
    var onBackspaceClick: (() -> Unit)? = null

    private lateinit var palette: ImeTheme.Palette
    private val scrollView = ScrollView(context)
    private val grid = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), dp(2), dp(4), dp(52))
    }
    private val backspaceBtn = BackspaceKeyButton()
    private val rippleBase: Drawable? = context.obtainStyledAttributes(
        intArrayOf(android.R.attr.selectableItemBackground),
    ).let { ta ->
        val d = ta.getDrawable(0)
        ta.recycle()
        d
    }

    init {
        isClickable = true
        isFocusable = true
        scrollView.isFillViewport = true
        scrollView.isVerticalScrollBarEnabled = true
        scrollView.addView(
            grid,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
        )
        addView(scrollView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        backspaceBtn.setOnClickListener { onBackspaceClick?.invoke() }
        val btnLp = LayoutParams(dp(56), dp(44)).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            marginEnd = dp(4)
            bottomMargin = dp(4)
        }
        addView(backspaceBtn, btnLp)
    }

    fun applyTheme(p: ImeTheme.Palette) {
        palette = p
        setBackgroundColor(p.candidateBarBackground)
        backspaceBtn.invalidate()
    }

    /** 重新绑定候选列表（全局序号，跨页），按 6 列跨度自适应排布 */
    fun bind(entries: List<CandidateEntry>) {
        grid.removeAllViews()
        if (entries.isEmpty()) return

        var currentRow = newRowLayout()
        var usedSpan = 0

        entries.forEach { entry ->
            val span = spanFor(entry.text)
            if (usedSpan > 0 && usedSpan + span > MAX_COLS) {
                if (usedSpan < MAX_COLS) {
                    currentRow.addView(View(context), LinearLayout.LayoutParams(0, dp(46), (MAX_COLS - usedSpan).toFloat()))
                }
                grid.addView(currentRow)
                grid.addView(createDivider())
                currentRow = newRowLayout()
                usedSpan = 0
            }
            currentRow.addView(createCell(entry, span))
            usedSpan += span
        }

        if (usedSpan > 0) {
            if (usedSpan < MAX_COLS) {
                currentRow.addView(View(context), LinearLayout.LayoutParams(0, dp(46), (MAX_COLS - usedSpan).toFloat()))
            }
            grid.addView(currentRow)
        }
        scrollView.post { scrollView.scrollTo(0, 0) }
    }

    private fun spanFor(text: String): Int = when {
        text.length <= 2 -> 1
        text.length <= 4 -> 2
        else -> 3
    }

    private fun newRowLayout(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun createDivider(): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
        setBackgroundColor(
            if (::palette.isInitialized) palette.divider else Color.parseColor("#C4C9D3"),
        )
    }

    private fun createCell(entry: CandidateEntry, span: Int): TextView {
        return TextView(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(46), span.toFloat())
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(4), 0, dp(4), 0)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20.5f)
            typeface = Typeface.DEFAULT
            text = entry.text
            setTextColor(
                if (::palette.isInitialized) palette.candidateText
                else Color.DKGRAY,
            )
            background = rippleBase?.constantState?.newDrawable()?.mutate()
            isClickable = true
            contentDescription = "候选 ${entry.text}"
            setOnClickListener { onCandidateClick?.invoke(entry.index) }
        }
    }

    private inner class BackspaceKeyButton : View(context) {
        private val rect = RectF()
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = spF(20f)
            typeface = Typeface.DEFAULT_BOLD
        }

        init {
            isClickable = true
            isFocusable = true
            contentDescription = "删除"
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val corner = dpF(6f)
            val shadowH = dpF(1.2f)
            val pressOffset = if (isPressed) shadowH * 0.75f else 0f

            val hasP = ::palette.isInitialized
            shadowPaint.color = if (hasP) palette.specialKeyShadow else Color.parseColor("#9BA2AE")
            rect.set(0f, shadowH, w, h)
            canvas.drawRoundRect(rect, corner, corner, shadowPaint)

            bgPaint.color = when {
                isPressed && hasP -> palette.keyBackgroundPressed
                hasP -> palette.specialKeyBackground
                else -> Color.parseColor("#B2B8C3")
            }
            rect.set(0f, pressOffset, w, h - shadowH + pressOffset)
            canvas.drawRoundRect(rect, corner, corner, bgPaint)

            textPaint.color = if (hasP) palette.specialKeyText else Color.parseColor("#1A1D23")
            ImeIcons.drawCenteredText(canvas, "⌫", w / 2f, (h - shadowH) / 2f + pressOffset, textPaint)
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

    private companion object {
        const val MAX_COLS = 6
    }
}
