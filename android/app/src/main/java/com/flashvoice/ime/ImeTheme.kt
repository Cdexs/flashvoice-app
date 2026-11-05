package com.flashvoice.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

/**
 * 键盘主题。色板单一事实源 = shared/ime-config/theme.json（随包 assets/ime-config/，
 * iOS 侧读同一份文件），解析优先级：用户手动覆盖 > 系统深浅色。
 */
object ImeTheme {
    const val MODE_SYSTEM = "system"
    const val MODE_LIGHT = "light"
    const val MODE_DARK = "dark"

    data class Palette(
        val keyboardBackground: Int,
        val keyBackground: Int,
        val keyBackgroundPressed: Int,
        val keyText: Int,
        val keySecondaryText: Int,
        val specialKeyBackground: Int,
        val specialKeyText: Int,
        val candidateBarBackground: Int,
        val candidateText: Int,
        val candidateHighlighted: Int,
        val composingText: Int,
        val divider: Int,
        val popupBackground: Int,
    )

    fun isDark(context: Context): Boolean {
        val mode = SettingsStore.prefs(context).getString(SettingsStore.KEY_THEME_MODE, MODE_SYSTEM)
            ?: MODE_SYSTEM
        return when (mode) {
            MODE_DARK -> true
            MODE_LIGHT -> false
            else -> (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
    }

    fun resolve(context: Context): Palette {
        val dark = isDark(context)
        val key = if (dark) "dark" else "light"
        val json = context.assets.open("ime-config/theme.json").bufferedReader().use { it.readText() }
        val o = org.json.JSONObject(json).getJSONObject(key)
        fun c(name: String) = Color.parseColor(o.getString(name))
        return Palette(
            keyboardBackground = c("keyboardBackground"),
            keyBackground = c("keyBackground"),
            keyBackgroundPressed = c("keyBackgroundPressed"),
            keyText = c("keyText"),
            keySecondaryText = c("keySecondaryText"),
            specialKeyBackground = c("specialKeyBackground"),
            specialKeyText = c("specialKeyText"),
            candidateBarBackground = c("candidateBarBackground"),
            candidateText = c("candidateText"),
            candidateHighlighted = c("candidateHighlighted"),
            composingText = c("composingText"),
            divider = c("divider"),
            popupBackground = c("popupBackground"),
        )
    }
}
