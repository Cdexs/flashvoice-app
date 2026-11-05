package com.flashvoice.ime

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import kotlin.concurrent.thread

/**
 * FlashVoice 输入法服务（Android 端入口，manifest 中注册为 InputMethod）。
 *
 * 交互规格见 docs/phase1-plan.md §4：
 * - 小写字母进 RIME 组词；单次大写/锁定大写直出英文
 * - 组合中：空格上屏首候选、回车上屏原始拼音、⌫回退；空闲时：常规字符行为
 * - 标点优先 processKey（rime punctuator 转全角），未消费则直接上屏
 */
class FlashVoiceImeService : InputMethodService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    private var root: LinearLayout? = null
    private var candidateBar: CandidateBarView? = null
    private var keyboard: KeyboardView? = null

    private var cachedConfigVersion = -1

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val palette = ImeTheme.resolve(this)
        val bar = CandidateBarView(this)
        val kb = KeyboardView(this)
        bar.applyTheme(palette)
        kb.applyTheme(palette)
        kb.hapticsEnabled =
            SettingsStore.prefs(this).getBoolean(SettingsStore.KEY_HAPTICS, true)
        kb.soundEnabled =
            SettingsStore.prefs(this).getBoolean(SettingsStore.KEY_SOUND, false)

        bar.onCandidateClick = { index ->
            if (RimeEngine.selectCandidate(index)) refreshState()
        }
        bar.onPage = { backward ->
            if (if (backward) RimeEngine.pageBackward() else RimeEngine.pageForward()) refreshState()
        }
        kb.onKey = { action, label -> handleKey(action, label) }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)))
            addView(kb, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        candidateBar = bar
        keyboard = kb
        root = container
        return container
    }

    override fun onStartInputView(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        keyboard?.resetShift()
        applyThemeIfChanged()
        ensureEngineAsync()
        if (RimeEngine.ready) {
            RimeEngine.clearComposition()
            refreshState()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        RimeEngine.clearComposition()
        candidateBar?.clear()
        super.onFinishInputView(finishingInput)
    }

    // ---- 引擎就绪/配置同步 ----

    private fun ensureEngineAsync() {
        val currentVersion = SettingsStore.prefs(this).getInt(SettingsStore.KEY_CONFIG_VERSION, 0)
        if (RimeEngine.ready) {
            if (currentVersion != cachedConfigVersion) applyConfigChangeAsync()
            return
        }
        candidateBar?.showHint("正在初始化词库…")
        thread(name = "fv-deploy") {
            try {
                RimeDeployer.syncFromAssets(this)
                RimeDeployer.applyUserOverrides(this)
                RimeEngine.initIfNeeded(this)
                RimeEngine.resetSession()
                cachedConfigVersion =
                    SettingsStore.prefs(this).getInt(SettingsStore.KEY_CONFIG_VERSION, 0)
                mainHandler.post { refreshState() }
            } catch (e: Exception) {
                mainHandler.post {
                    candidateBar?.showHint("初始化失败：${e.message}")
                }
            }
        }
    }

    private fun applyConfigChangeAsync() {
        thread(name = "fv-config") {
            try {
                val overrideChanged = RimeDeployer.applyUserOverrides(this)
                if (overrideChanged) RimeEngine.applyConfigChange()
                cachedConfigVersion =
                    SettingsStore.prefs(this).getInt(SettingsStore.KEY_CONFIG_VERSION, 0)
                mainHandler.post { refreshState() }
            } catch (e: Exception) {
                mainHandler.post {
                    candidateBar?.showHint("配置应用失败：${e.message}")
                }
            }
        }
    }

    private fun applyThemeIfChanged() {
        val palette = ImeTheme.resolve(this)
        candidateBar?.applyTheme(palette)
        keyboard?.applyTheme(palette)
        keyboard?.hapticsEnabled =
            SettingsStore.prefs(this).getBoolean(SettingsStore.KEY_HAPTICS, true)
        keyboard?.soundEnabled =
            SettingsStore.prefs(this).getBoolean(SettingsStore.KEY_SOUND, false)
    }

    // ---- 按键处理 ----

    private fun handleKey(action: KeyboardView.KeyAction, label: String) {
        val state = RimeEngine.snapshot()
        when (action) {
            KeyboardView.KeyAction.LETTER -> onLetter(label)
            KeyboardView.KeyAction.SPACE -> {
                when {
                    state.composing -> RimeEngine.processKey(Keysym.SPACE)
                    // 联想态（无拼音串但有候选）：空格上屏首选联想词
                    state.candidates.isNotEmpty() -> RimeEngine.selectCandidate(0)
                    else -> currentInputConnection?.commitText(" ", 1)
                }
            }
            KeyboardView.KeyAction.BACKSPACE -> {
                when {
                    state.composing -> RimeEngine.processKey(Keysym.BACK_SPACE)
                    // 联想态：回退清除联想候选，不删已上屏文字
                    state.candidates.isNotEmpty() -> RimeEngine.clearComposition()
                    else -> currentInputConnection?.deleteSurroundingText(1, 0)
                }
            }
            KeyboardView.KeyAction.ENTER -> {
                when {
                    state.composing -> RimeEngine.processKey(Keysym.RETURN)
                    // 联想态：回车取消联想，按应用自己的回车语义
                    state.candidates.isNotEmpty() -> RimeEngine.clearComposition()
                    else -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                }
            }
            KeyboardView.KeyAction.SYM_TOGGLE -> keyboard?.toggleSecondary()
            KeyboardView.KeyAction.BACK_TO_MAIN -> keyboard?.toggleSecondary()
            KeyboardView.KeyAction.SHIFT -> {
                // 三态循环由 KeyboardView 内部处理；这里只需刷新（空格键文案不变）
            }
            KeyboardView.KeyAction.CHAR -> onChar(label)
        }
        refreshState()
    }

    private fun onLetter(label: String) {
        val c = label.firstOrNull() ?: return
        // 大写（单次/锁定）：直出英文，不进 RIME（方案 §4.2）
        if (c.isUpperCase()) {
            currentInputConnection?.commitText(c.toString(), 1)
            keyboard?.resetShift()
            return
        }
        val accepted = RimeEngine.processKey(Keysym.fromAscii(c))
        if (!accepted) currentInputConnection?.commitText(c.toString(), 1)
    }

    private fun onChar(label: String) {
        val c = label.firstOrNull() ?: return
        val accepted = RimeEngine.processKey(Keysym.fromAscii(c))
        if (!accepted) currentInputConnection?.commitText(label, 1)
    }

    /** 上屏 commit buffer + 刷新候选栏/空格键文案 */
    private fun refreshState() {
        RimeEngine.consumeCommit()?.let { text ->
            currentInputConnection?.commitText(text, 1)
        }
        val state = RimeEngine.snapshot()
        candidateBar?.update(
            state.input, state.candidates, state.highlighted,
            state.pageNo, state.isLastPage, state.composing,
        )
        keyboard?.setSpaceLabel(if (state.candidates.isNotEmpty()) state.candidates[0] else "空格")
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
