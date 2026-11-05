package com.flashvoice.ime

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 输入面板顶部工具栏：日夜切换 / 设置 / 简繁切换 / 键盘大小，小图标按钮。
 */
class ToolbarView(context: Context) : HorizontalScrollView(context) {

    interface Callbacks {
        fun onThemeToggle()
        fun onSettings()
        fun onTraditionalToggle()
        fun onSizeSettings()
    }

    var callbacks: Callbacks? = null

    private val themeBtn = TextView(context)
    private val settingsBtn = TextView(context)
    private val tradBtn = TextView(context)
    private val sizeBtn = TextView(context)
    private val buttons = listOf(themeBtn, settingsBtn, tradBtn, sizeBtn)

    private var palette: ImeTheme.Palette? = null
    private var dark = false
    private var traditional = false

    init {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(34))
        isHorizontalScrollBarEnabled = false
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        buttons.forEach { btn ->
            btn.gravity = Gravity.CENTER
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            btn.setPadding(dp(12), 0, dp(12), 0)
            btn.setOnClickListener { v ->
                when (v) {
                    themeBtn -> callbacks?.onThemeToggle()
                    settingsBtn -> callbacks?.onSettings()
                    tradBtn -> callbacks?.onTraditionalToggle()
                    sizeBtn -> callbacks?.onSizeSettings()
                }
            }
            row.addView(btn)
        }
        addView(row)
        update()
    }

    fun applyTheme(p: ImeTheme.Palette, isDark: Boolean) {
        palette = p
        dark = isDark
        setBackgroundColor(p.candidateBarBackground)
        update()
    }

    /** 简繁状态高亮（在传统输出时高亮"繁"） */
    fun setTraditional(on: Boolean) {
        traditional = on
        update()
    }

    private fun update() {
        val p = palette
        themeBtn.text = if (dark) "☀️" else "🌙"
        themeBtn.contentDescription = if (dark) "切换白天模式" else "切换黑夜模式"
        settingsBtn.text = "⚙️"
        settingsBtn.contentDescription = "设置"
        tradBtn.text = if (traditional) "繁" else "简"
        tradBtn.contentDescription = if (traditional) "切换为简体输出" else "切换为繁体输出"
        sizeBtn.text = "⤢"
        sizeBtn.contentDescription = "键盘大小"
        buttons.forEach { btn ->
            btn.typeface = if (btn === tradBtn) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            btn.setTextSize(
                TypedValue.COMPLEX_UNIT_SP,
                if (btn === tradBtn) 14f else 18f,
            )
            btn.setTextColor(
                when {
                    btn === tradBtn && traditional && p != null -> p.candidateHighlighted
                    p != null -> p.keySecondaryText
                    else -> Color.GRAY
                }
            )
        }
    }

    private fun dp(v: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
