package com.flashvoice.ime

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 候选栏：左侧拼音回显（组合中显示），右侧候选词横排可滑动，两端翻页按钮。
 */
class CandidateBarView(context: Context) : LinearLayout(context) {

    var onCandidateClick: ((index: Int) -> Unit)? = null
    var onPage: ((backward: Boolean) -> Unit)? = null

    private lateinit var palette: ImeTheme.Palette
    private val preeditView = TextView(context)
    private val scroll = HorizontalScrollView(context)
    private val row = LinearLayout(context)
    private val prevBtn = TextView(context)
    private val nextBtn = TextView(context)
    private var candidates: List<String> = emptyList()
    private var highlighted = 0

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(46))
        scroll.isHorizontalScrollBarEnabled = false
        scroll.addView(
            row,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        preeditView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        preeditView.gravity = Gravity.CENTER_VERTICAL
        preeditView.setPadding(dp(12), 0, dp(8), 0)
        preeditView.visibility = View.GONE
        prevBtn.text = "‹"
        nextBtn.text = "›"
        prevBtn.contentDescription = "上一页"
        nextBtn.contentDescription = "下一页"
        prevBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        nextBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        prevBtn.gravity = Gravity.CENTER
        nextBtn.gravity = Gravity.CENTER
        prevBtn.setOnClickListener { onPage?.invoke(true) }
        nextBtn.setOnClickListener { onPage?.invoke(false) }
        prevBtn.visibility = View.GONE
        nextBtn.visibility = View.GONE
        // 顺序：拼音回显 | 上一页 | 候选滚动区 | 下一页
        addView(preeditView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        addView(prevBtn, LayoutParams(dp(32), LayoutParams.MATCH_PARENT))
        addView(scroll, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(nextBtn, LayoutParams(dp(32), LayoutParams.MATCH_PARENT))
    }

    fun applyTheme(p: ImeTheme.Palette) {
        palette = p
        setBackgroundColor(p.candidateBarBackground)
        preeditView.setTextColor(p.composingText)
        prevBtn.setTextColor(p.keySecondaryText)
        nextBtn.setTextColor(p.keySecondaryText)
        rebuild()
    }

    fun update(
        input: String,
        candidates: List<String>,
        highlighted: Int,
        pageNo: Int,
        isLastPage: Boolean,
        composing: Boolean,
    ) {
        this.candidates = candidates
        this.highlighted = highlighted
        if (composing && input.isNotEmpty()) {
            preeditView.visibility = View.VISIBLE
            preeditView.text = input
        } else {
            preeditView.visibility = View.GONE
        }
        prevBtn.visibility = if (pageNo > 0) View.VISIBLE else View.GONE
        nextBtn.visibility = if (!isLastPage && candidates.isNotEmpty()) View.VISIBLE else View.GONE
        rebuild()
    }

    fun clear() {
        candidates = emptyList()
        preeditView.visibility = View.GONE
        prevBtn.visibility = View.GONE
        nextBtn.visibility = View.GONE
        rebuild()
    }

    /** 显示非候选提示（如部署中） */
    fun showHint(text: String) {
        candidates = listOf(text)
        highlighted = -1
        preeditView.visibility = View.GONE
        prevBtn.visibility = View.GONE
        nextBtn.visibility = View.GONE
        rebuild()
    }

    private fun rebuild() {
        // applyTheme 之前（如构造后立刻 clear/showHint）还没有调色板，直接跳过绘制
        if (!::palette.isInitialized) return
        row.removeAllViews()
        row.orientation = HORIZONTAL
        row.setPadding(0, 0, 0, 0)
        if (candidates.isEmpty()) return
        candidates.forEachIndexed { i, text ->
            val tv = TextView(context)
            tv.text = text
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (i == 0) 17f else 16f)
            tv.setTypeface(null, if (i == 0) Typeface.BOLD else Typeface.NORMAL)
            tv.setTextColor(
                if (i == highlighted && highlighted >= 0) palette.candidateHighlighted
                else palette.candidateText
            )
            tv.gravity = Gravity.CENTER_VERTICAL
            tv.setPadding(dp(14), 0, dp(14), 0)
            tv.minWidth = dp(if (text.length <= 2) 44 else 56)
            if (highlighted >= 0) {
                tv.setOnClickListener { onCandidateClick?.invoke(i) }
            }
            row.addView(
                tv,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            if (i < candidates.size - 1) {
                val divider = View(context)
                divider.setBackgroundColor(palette.divider)
                divider.layoutParams = LinearLayout.LayoutParams(dp(1), dp(24)).also {
                    it.gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(divider)
            }
        }
    }

    private fun dp(v: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
