package com.flashvoice.ime

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * 键盘设置存取（SharedPreferences）。
 * RN 主应用通过 KeyboardSettingsModule 读写同一个 prefs；
 * iOS 对应 App Group UserDefaults。改动 configVersion 会自增，
 * 键盘 onStartInputView 时据此检测变更并重部署。
 */
object SettingsStore {
    private const val PREFS = "flashvoice_settings"

    const val KEY_THEME_MODE = "themeMode"          // system | light | dark
    const val KEY_FUZZY_ENABLED = "fuzzyEnabled"    // Set<String> pair id
    const val KEY_PREDICT = "predictEnabled"        // 智能联想开关
    const val KEY_TRADITIONAL = "traditionalEnabled" // 简繁切换（RIME traditionalization 运行时选项）
    const val KEY_KEYBOARD_HEIGHT = "keyboardHeightDp" // 键区行高 36-64dp
    const val KEY_KEYBOARD_WIDTH = "keyboardWidthPct"  // 面板宽度占屏 80-100%
    const val KEY_HAPTICS = "haptics"
    const val KEY_SOUND = "sound"
    const val KEY_CONFIG_VERSION = "configVersion"
    const val KEY_DATA_VERSION = "dataVersion"      // 已部署的 rime-ice 版本

    const val DEFAULT_ROW_HEIGHT_DP = 46
    const val DEFAULT_WIDTH_PCT = 100

    fun keyboardRowHeight(context: Context): Int {
        val h = prefs(context).getInt(KEY_KEYBOARD_HEIGHT, DEFAULT_ROW_HEIGHT_DP)
        return h.coerceIn(36, 64)
    }

    fun keyboardWidthPct(context: Context): Int {
        val w = prefs(context).getInt(KEY_KEYBOARD_WIDTH, DEFAULT_WIDTH_PCT)
        return w.coerceIn(80, 100)
    }

    data class FuzzyPair(val id: String, val label: String, val rules: List<String>)

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 读全部设置（供 RN 模块/键盘使用） */
    fun snapshot(context: Context): Map<String, Any> {
        val p = prefs(context)
        return mapOf(
            KEY_THEME_MODE to (p.getString(KEY_THEME_MODE, "system") ?: "system"),
            KEY_FUZZY_ENABLED to (p.getStringSet(KEY_FUZZY_ENABLED, emptySet())?.toSet() ?: emptySet<String>()),
            KEY_PREDICT to p.getBoolean(KEY_PREDICT, true),
            KEY_KEYBOARD_HEIGHT to p.getInt(KEY_KEYBOARD_HEIGHT, DEFAULT_ROW_HEIGHT_DP),
            KEY_KEYBOARD_WIDTH to p.getInt(KEY_KEYBOARD_WIDTH, DEFAULT_WIDTH_PCT),
            KEY_HAPTICS to p.getBoolean(KEY_HAPTICS, true),
            KEY_SOUND to p.getBoolean(KEY_SOUND, false),
            KEY_CONFIG_VERSION to p.getInt(KEY_CONFIG_VERSION, 0),
            KEY_DATA_VERSION to (p.getString(KEY_DATA_VERSION, "") ?: ""),
        )
    }

    /**
     * 主题为纯 UI 变更：不 bump configVersion（不触发 RIME 重部署）。
     * 写显式 light/dark（覆盖跟随系统），"system" 仅作为初始默认。
     */
    fun setThemeMode(context: Context, mode: String) = edit(context) {
        putString(KEY_THEME_MODE, mode)
    }

    /** 简繁切换为 RIME 运行时选项（traditionalization），同样不触发重部署 */
    fun setTraditional(context: Context, value: Boolean) = edit(context) {
        putBoolean(KEY_TRADITIONAL, value)
    }

    fun traditionalEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_TRADITIONAL, false)

    fun setFuzzyEnabled(context: Context, ids: Set<String>) = editAndBump(context) {
        putStringSet(KEY_FUZZY_ENABLED, ids)
    }

    fun setPredict(context: Context, value: Boolean) = editAndBump(context) {
        putBoolean(KEY_PREDICT, value)
    }

    /** 键盘尺寸为纯 UI 变更：不 bump configVersion（不触发 RIME 重部署） */
    fun setKeyboardHeight(context: Context, dp: Int) = edit(context) {
        putInt(KEY_KEYBOARD_HEIGHT, dp.coerceIn(36, 64))
    }

    fun setKeyboardWidth(context: Context, pct: Int) = edit(context) {
        putInt(KEY_KEYBOARD_WIDTH, pct.coerceIn(80, 100))
    }

    // ---- 语音输入（第二阶段）----
    // Token 属运行时凭据：仅存设备本地 prefs，不进 snapshot（防外泄），不入仓库
    const val KEY_VOICE_GATEWAY_URL = "voiceGatewayUrl"
    const val KEY_VOICE_TOKEN = "voiceToken"

    fun setVoiceGateway(context: Context, url: String) = edit(context) {
        putString(KEY_VOICE_GATEWAY_URL, url.trim())
    }

    fun setVoiceToken(context: Context, token: String) = edit(context) {
        putString(KEY_VOICE_TOKEN, token.trim())
    }

    fun voiceConfigured(context: Context): Boolean {
        val p = prefs(context)
        return !p.getString(KEY_VOICE_GATEWAY_URL, "").isNullOrBlank() &&
            !p.getString(KEY_VOICE_TOKEN, "").isNullOrBlank()
    }

    fun voiceGateway(context: Context): String =
        prefs(context).getString(KEY_VOICE_GATEWAY_URL, "") ?: ""

    fun voiceToken(context: Context): String =
        prefs(context).getString(KEY_VOICE_TOKEN, "") ?: ""

    fun setHaptics(context: Context, value: Boolean) = edit(context) {
        putBoolean(KEY_HAPTICS, value)
    }

    fun setSound(context: Context, value: Boolean) = edit(context) {
        putBoolean(KEY_SOUND, value)
    }

    private fun edit(context: Context, block: SharedPreferences.Editor.() -> Unit) {
        val p = prefs(context)
        p.edit().also(block).apply()
    }

    /** 触发重部署类的改动：额外自增 configVersion */
    private fun editAndBump(context: Context, block: SharedPreferences.Editor.() -> Unit) {
        val p = prefs(context)
        p.edit().also(block).putInt(KEY_CONFIG_VERSION, p.getInt(KEY_CONFIG_VERSION, 0) + 1).apply()
    }

    /** 模糊音对定义（单一事实源在 shared/ime-config/settings-defaults.json，随包 assets） */
    fun fuzzyPairs(context: Context): List<FuzzyPair> {
        val json = context.assets.open("ime-config/settings-defaults.json")
            .bufferedReader().use { it.readText() }
        val arr = JSONObject(json).getJSONArray("fuzzyPairs")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val rules = mutableListOf<String>()
            val r = o.getJSONArray("rules")
            for (j in 0 until r.length()) rules.add(r.getString(j))
            FuzzyPair(o.getString("id"), o.getString("label"), rules)
        }
    }

    fun enabledFuzzyRules(context: Context): List<String> {
        val enabled = prefs(context).getStringSet(KEY_FUZZY_ENABLED, emptySet()) ?: emptySet()
        return fuzzyPairs(context).filter { it.id in enabled }.flatMap { it.rules }
    }
}
