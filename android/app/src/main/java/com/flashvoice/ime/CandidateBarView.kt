package com.flashvoice.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 候选栏：与顶部工具栏共用同一顶栏高度区域（48dp）。
 * 输入拼音时分两行：
 * - 上行左侧：小字号、无背景色的拼音预编辑串；
 * - 下行：横向滚动候选词（支持左滑流式加载后续候选词）+ 立体分隔渐变线 + 垂直居中对齐的展开箭头按钮。
 */
class CandidateBarView(context: Context) : LinearLayout(context) {

    var onCandidateClick: ((index: Int) -> Unit)? = null
    var onExpandToggle: (() -> Unit)? = null
    var onLoadMore: (() -> Unit)? = null

    private lateinit var palette: ImeTheme.Palette
    private val preeditView = TextView(context)
    private val scroll = HorizontalScrollView(context)
    private val candidateRow = LinearLayout(context)
    private val dividerView = CandidateDividerView()
    private val expandBtn = ExpandChevronButton()

    private val candidates = mutableListOf<String>()
    private val viewPool = ArrayList<TextView>(32)
    private var highlighted = 0
    private var expanded = false
    private var customHint: String? = null
    private var hasMore = false
    private var loadingMore = false
    private var suppressScrollLoad = false

    init {
        orientation = VERTICAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(FlashVoiceImeService.HEADER_HEIGHT_DP))

        // 上行：小字号、无背景的拼音回显（左对齐，与下行候选紧密贴合）
        preeditView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        preeditView.typeface = Typeface.DEFAULT
        preeditView.includeFontPadding = false
        preeditView.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        preeditView.setPadding(dp(12), dp(1), dp(12), 0)
        preeditView.background = null
        preeditView.maxLines = 1
        preeditView.ellipsize = TextUtils.TruncateAt.END
        preeditView.visibility = View.GONE
        addView(
            preeditView,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
        )

        // 下行：候选词横滑列表 + 立体间隔组件 + 展开箭头按钮（保证按钮与候选文字同一水平中线垂直居中）
        val bottomRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 0)
        }

        scroll.isHorizontalScrollBarEnabled = false
        scroll.setOnScrollChangeListener { _, scrollX, _, _, _ ->
            if (!suppressScrollLoad && hasMore && !loadingMore && scroll.width > 0 && candidateRow.width > 0) {
                if (scrollX + scroll.width >= candidateRow.width - dp(100)) {
                    loadingMore = true
                    onLoadMore?.invoke()
                }
            }
        }
        candidateRow.orientation = HORIZONTAL
        candidateRow.gravity = Gravity.CENTER_VERTICAL
        candidateRow.setPadding(dp(4), 0, dp(4), 0)
        scroll.addView(
            candidateRow,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        bottomRow.addView(scroll, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))

        dividerView.visibility = View.GONE
        bottomRow.addView(dividerView, LayoutParams(dp(12), LayoutParams.MATCH_PARENT))

        expandBtn.visibility = View.GONE
        expandBtn.setOnClickListener { onExpandToggle?.invoke() }
        bottomRow.addView(expandBtn, LayoutParams(dp(40), LayoutParams.MATCH_PARENT))

        addView(
            bottomRow,
            LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = -dp(2)
            },
        )
    }

    fun applyTheme(p: ImeTheme.Palette) {
        palette = p
        setBackgroundColor(p.keyboardBackground)
        preeditView.setTextColor(p.composingText)
        preeditView.background = null
        dividerView.refreshColors()
        dividerView.invalidate()
        expandBtn.invalidate()
        rebuild()
    }

    fun update(
        input: String,
        candidates: List<String>,
        highlighted: Int,
        composing: Boolean,
        hasMore: Boolean = false,
    ) {
        customHint = null
        this.candidates.clear()
        this.candidates.addAll(candidates)
        this.highlighted = highlighted
        this.hasMore = hasMore
        this.loadingMore = false
        if (composing && input.isNotEmpty()) {
            preeditView.visibility = View.VISIBLE
            preeditView.text = input
        } else {
            preeditView.visibility = View.GONE
        }
        val showExpand = candidates.size > 1
        dividerView.visibility = if (showExpand) View.VISIBLE else View.GONE
        expandBtn.visibility = if (showExpand) View.VISIBLE else View.GONE
        rebuild()
    }

    /** 拖动靠近尾部或空闲预取时追加新候选词，复用视图池并保持当前滚动位置 */
    fun appendCandidates(more: List<String>, moreAvailable: Boolean) {
        loadingMore = false
        hasMore = moreAvailable
        if (more.isEmpty() || !::palette.isInitialized) return
        val startIdx = candidates.size
        candidates.addAll(more)
        more.forEachIndexed { offset, text ->
            val idx = startIdx + offset
            val tv = obtainCandidateView(idx)
            bindCandidateView(tv, idx, text)
        }
        val showExpand = candidates.size > 1
        if (showExpand && expandBtn.visibility != View.VISIBLE) {
            dividerView.visibility = View.VISIBLE
            expandBtn.visibility = View.VISIBLE
        }
    }

    fun clear() {
        customHint = null
        candidates.clear()
        hasMore = false
        loadingMore = false
        preeditView.visibility = View.GONE
        setExpanded(false)
        dividerView.visibility = View.GONE
        expandBtn.visibility = View.GONE
        rebuild()
    }

    fun hasCustomHint(): Boolean = customHint != null

    fun showHint(text: String) {
        customHint = text
        candidates.clear()
        candidates.add(text)
        highlighted = -1
        hasMore = false
        loadingMore = false
        preeditView.visibility = View.GONE
        setExpanded(false)
        dividerView.visibility = View.GONE
        expandBtn.visibility = View.GONE
        rebuild()
    }

    fun setExpanded(value: Boolean) {
        expanded = value
        expandBtn.contentDescription = if (value) "收起候选面板" else "展开候选面板"
        expandBtn.invalidate()
    }

    private fun rebuild() {
        if (!::palette.isInitialized) return
        val count = candidates.size
        for (i in 0 until count) {
            val tv = obtainCandidateView(i)
            bindCandidateView(tv, i, candidates[i])
        }
        for (i in count until viewPool.size) {
            val tv = viewPool[i]
            if (tv.visibility != View.GONE) {
                tv.visibility = View.GONE
            }
        }
        if (scroll.scrollX != 0) {
            suppressScrollLoad = true
            try {
                scroll.scrollTo(0, 0)
            } finally {
                suppressScrollLoad = false
            }
        }
    }

    private fun obtainCandidateView(poolIndex: Int): TextView {
        if (poolIndex < viewPool.size) return viewPool[poolIndex]
        val tv = TextView(context).apply {
            includeFontPadding = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22.5f)
            setTypeface(null, Typeface.NORMAL)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(9), dp(2), dp(13), 0)
            setOnClickListener { view ->
                val idx = view.tag as? Int ?: return@setOnClickListener
                if (highlighted >= 0) {
                    onCandidateClick?.invoke(idx)
                }
            }
        }
        viewPool.add(tv)
        candidateRow.addView(
            tv,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT),
        )
        return tv
    }

    private fun bindCandidateView(tv: TextView, index: Int, text: String) {
        tv.tag = index
        if (tv.text != text) {
            tv.text = text
        }
        val textColor = if (index == highlighted && highlighted >= 0) {
            palette.candidateHighlighted
        } else {
            palette.candidateText
        }
        tv.setTextColor(textColor)
        val targetMinW = dp(if (text.length <= 2) 44 else 58)
        if (tv.minimumWidth != targetMinW) {
            tv.minWidth = targetMinW
        }
        val clickable = highlighted >= 0
        if (tv.isClickable != clickable) {
            tv.isClickable = clickable
        }
        if (tv.visibility != View.VISIBLE) {
            tv.visibility = View.VISIBLE
        }
    }

    /** 候选栏右侧立体间隔组件：左侧渐隐落差投影 + 右侧双色凹凸竖棱 */
    private inner class CandidateDividerView : View(context) {
        private val shadowGradientPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val darkLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = dpF(1f)
        }
        private val lightLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = dpF(1f)
        }
        private var cachedWidth = 0

        fun refreshColors() {
            val isDark = if (::palette.isInitialized) {
                Color.luminance(palette.keyboardBackground) < 0.5f
            } else {
                false
            }
            darkLinePaint.color = if (isDark) Color.parseColor("#181A20") else Color.parseColor("#C3C9D4")
            lightLinePaint.color = if (isDark) Color.parseColor("#474C56") else Color.parseColor("#F8F9FB")
            cachedWidth = 0
        }

        override fun onDraw(canvas: Canvas) {
            if (width <= 0 || height <= 0) return
            val w = width.toFloat()
            val h = height.toFloat()
            val grooveX = w - dpF(2.5f)
            if (cachedWidth != width) {
                cachedWidth = width
                val isDark = if (::palette.isInitialized) {
                    Color.luminance(palette.keyboardBackground) < 0.5f
                } else {
                    false
                }
                val edgeAlpha = if (isDark) 68 else 24
                shadowGradientPaint.shader = LinearGradient(
                    0f, 0f, grooveX, 0f,
                    Color.TRANSPARENT,
                    Color.argb(edgeAlpha, 0, 0, 0),
                    Shader.TileMode.CLAMP,
                )
            }
            val top = dpF(4f)
            val bot = h - dpF(4f)
            if (bot <= top) return
            canvas.drawRect(0f, top, grooveX, bot, shadowGradientPaint)
            canvas.drawLine(grooveX, top + dpF(1f), grooveX, bot - dpF(1f), darkLinePaint)
            canvas.drawLine(grooveX + dpF(1f), top + dpF(1f), grooveX + dpF(1f), bot - dpF(1f), lightLinePaint)
        }
    }

    private inner class ExpandChevronButton : View(context) {
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dpF(2.0f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        init {
            isClickable = true
            isFocusable = true
            contentDescription = "展开候选面板"
        }

        override fun onDraw(canvas: Canvas) {
            val normalColor = if (::palette.isInitialized) palette.toolbarIcon else Color.parseColor("#666B73")
            val activeColor = if (::palette.isInitialized) palette.candidateHighlighted else Color.parseColor("#1A73E8")
            iconPaint.color = if (expanded) activeColor else normalColor
            val icon = if (expanded) ImeIcons.Icon.CHEVRON_UP else ImeIcons.Icon.CHEVRON_DOWN
            ImeIcons.draw(canvas, icon, width / 2f, height / 2f, dpF(19f), iconPaint)
        }

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            alpha = if (isPressed) 0.55f else 1f
            invalidate()
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun dpF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
}
