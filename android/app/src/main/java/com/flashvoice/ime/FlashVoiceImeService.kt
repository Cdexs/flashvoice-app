package com.flashvoice.ime

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.core.content.ContextCompat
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
    private var panel: LinearLayout? = null
    private var toolbar: ToolbarView? = null
    private var sizePopup: PopupWindow? = null
    private var rootView: android.widget.FrameLayout? = null
    private var candidateBar: CandidateBarView? = null
    private var keyboard: KeyboardView? = null

    private var cachedConfigVersion = -1
    private var cachedUiSig = ""

    override fun onEvaluateFullscreenMode(): Boolean = false

    /** 影响输入视图整体重建的设置指纹（主题/尺寸/反馈） */
    private fun uiSignature(): String {
        val p = SettingsStore.prefs(this)
        return listOf(
            p.getString(SettingsStore.KEY_THEME_MODE, ImeTheme.MODE_SYSTEM),
            SettingsStore.keyboardRowHeight(this),
            SettingsStore.keyboardWidthPct(this),
            p.getBoolean(SettingsStore.KEY_HAPTICS, true),
            p.getBoolean(SettingsStore.KEY_SOUND, false),
        ).joinToString("|")
    }

    override fun onCreateInputView(): View {
        val palette = ImeTheme.resolve(this)
        val rowHeightDp = SettingsStore.keyboardRowHeight(this)
        val widthPct = SettingsStore.keyboardWidthPct(this)

        val toolbar = ToolbarView(this).apply {
            applyTheme(palette, ImeTheme.isDark(this@FlashVoiceImeService))
            setTraditional(SettingsStore.traditionalEnabled(this@FlashVoiceImeService))
            callbacks = object : ToolbarView.Callbacks {
                override fun onThemeToggle() = toggleTheme()
                override fun onSettings() = openAppSettings()
                override fun onTraditionalToggle() = toggleTraditional()
                override fun onSizeSettings() = showSizePopup()
            }
        }

        val bar = CandidateBarView(this)
        val kb = KeyboardView(this, rowHeightDp)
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

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(toolbar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)))
            addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(46)))
            addView(kb, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        // 键盘宽度可调：面板按占屏百分比水平居中（FrameLayout 包裹）
        val screenW = resources.displayMetrics.widthPixels
        val root = android.widget.FrameLayout(this)
        val panelParams = if (widthPct >= 100) {
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            )
        } else {
            android.widget.FrameLayout.LayoutParams(
                (screenW * widthPct / 100),
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.CENTER_HORIZONTAL,
            )
        }
        panelParams.gravity = android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL
        root.addView(panel, panelParams)

        candidateBar = bar
        keyboard = kb
        this.toolbar = toolbar
        this.panel = panel
        rootView = root
        cachedUiSig = uiSignature()
        return root
    }

    // ---- 工具栏动作 ----

    private fun toggleTheme() {
        val nowDark = ImeTheme.isDark(this)
        // 写显式模式（覆盖跟随系统），主题纯 UI 变更即时重建
        SettingsStore.setThemeMode(this, if (nowDark) ImeTheme.MODE_LIGHT else ImeTheme.MODE_DARK)
        rebuildInputView()
    }

    private fun toggleTraditional() {
        val v = !SettingsStore.traditionalEnabled(this)
        SettingsStore.setTraditional(this, v)
        if (RimeEngine.ready) {
            RimeEngine.setOption("traditionalization", v)
        }
        toolbar?.setTraditional(v)
    }

    private fun openAppSettings() {
        startActivity(
            Intent(this, com.flashvoice.MainActivity::class.java)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
                .putExtra(EXTRA_LAUNCH_SCREEN, "settings"),
        )
    }

    /** 键盘大小即时调节弹窗（window 定位，重建输入视图后仍存活） */
    private fun showSizePopup() {
        val anchor = rootView ?: return
        val context = this
        val palette = ImeTheme.resolve(context)
        val valueViews = mutableListOf<TextView>()
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            setBackgroundColor(palette.popupBackground)
        }

        fun refresh() {
            valueViews.getOrNull(0)?.text = "${SettingsStore.keyboardRowHeight(context)}dp"
            valueViews.getOrNull(1)?.text = "${SettingsStore.keyboardWidthPct(context)}%"
            rebuildInputView()
        }

        fun row(label: String, minus: () -> Unit, plus: () -> Unit): LinearLayout {
            val l = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            fun btn(text: String, onClick: () -> Unit) = TextView(context).apply {
                this.text = text
                textSize = 18f
                setTextColor(palette.keyText)
                setPadding(dp(14), dp(6), dp(14), dp(6))
                setOnClickListener { onClick(); refresh() }
            }
            val value = TextView(context).apply {
                textSize = 14f
                gravity = Gravity.CENTER_VERTICAL
                minWidth = dp(56)
                setTextColor(palette.keyText)
            }
            valueViews.add(value)
            l.addView(TextView(context).apply {
                text = label; textSize = 14f
                setTextColor(palette.keySecondaryText)
                gravity = Gravity.CENTER_VERTICAL
            })
            l.addView(btn("  －  ") { minus() })
            l.addView(value)
            l.addView(btn("  ＋  ") { plus() })
            return l
        }
        content.addView(row("高度",
            { SettingsStore.setKeyboardHeight(context, SettingsStore.keyboardRowHeight(context) - 2) },
            { SettingsStore.setKeyboardHeight(context, SettingsStore.keyboardRowHeight(context) + 2) }))
        content.addView(row("宽度",
            { SettingsStore.setKeyboardWidth(context, SettingsStore.keyboardWidthPct(context) - 5) },
            { SettingsStore.setKeyboardWidth(context, SettingsStore.keyboardWidthPct(context) + 5) }))

        sizePopup?.dismiss()
        val popup = PopupWindow(
            content,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        )
        popup.isOutsideTouchable = true
        popup.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        sizePopup = popup
        refresh() // 初始化标签 + 立即生效（弹窗为 window 定位，不受输入视图重建影响）
        popup.showAtLocation(anchor, android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL, 0, dp(38))
    }

    private fun rebuildInputView() {
        setInputView(onCreateInputView())
        if (RimeEngine.ready) refreshState()
    }

    override fun onStartInputView(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // 设置（主题/尺寸/反馈）变化时整棵重建输入视图
        val sig = uiSignature()
        if (sig != cachedUiSig) {
            cachedUiSig = sig
            setInputView(onCreateInputView())
        }
        keyboard?.resetShift()
        ensureEngineAsync()
        if (RimeEngine.ready) {
            // 恢复用户运行时选项（简繁）
            RimeEngine.setOption("traditionalization", SettingsStore.traditionalEnabled(this))
            toolbar?.setTraditional(SettingsStore.traditionalEnabled(this))
            RimeEngine.clearComposition()
            refreshState()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        voiceController?.stop()
        RimeEngine.clearComposition()
        candidateBar?.clear()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        voiceController?.release()
        voiceController = null
        super.onDestroy()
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

    // ---- 语音输入（第二阶段：LiveKit → ASR 网关）----

    private var voiceController: VoiceInputController? = null

    private fun getVoiceController(): VoiceInputController {
        voiceController?.let { return it }
        val controller = VoiceInputController(applicationContext)
        controller.onPartial = { text ->
            mainHandler.post { candidateBar?.showHint("🎤 $text") }
        }
        controller.onFinal = { text ->
            mainHandler.post {
                currentInputConnection?.commitText(text, 1)
                refreshState()
            }
        }
        controller.onStateChanged = { state, error ->
            mainHandler.post {
                keyboard?.setMicActive(state == VoiceInputController.State.LISTENING)
                when (state) {
                    VoiceInputController.State.CONNECTING ->
                        candidateBar?.showHint("语音连接中…")
                    VoiceInputController.State.LISTENING ->
                        candidateBar?.showHint("🎤 聆听中，再说一句…")
                    VoiceInputController.State.IDLE -> {
                        if (error != null) {
                            candidateBar?.showHint(error)
                            mainHandler.postDelayed({ refreshState() }, 3000)
                        } else {
                            refreshState()
                        }
                    }
                }
            }
        }
        voiceController = controller
        return controller
    }

    private fun onMicKey() {
        val controller = getVoiceController()
        if (controller.isBusy) {
            controller.stop()
            return
        }
        if (!SettingsStore.voiceConfigured(this)) {
            candidateBar?.showHint("未配置语音网关：请打开 FlashVoice 应用设置")
            mainHandler.postDelayed({ refreshState() }, 3000)
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            startActivity(
                Intent(this, VoicePermissionActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        controller.start(SettingsStore.voiceGateway(this), SettingsStore.voiceToken(this))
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
            KeyboardView.KeyAction.MIC -> onMicKey()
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
            // 只有单次大写需要回落；LOCK 态必须保持（否则按一次就退出锁定）
            if (keyboard?.shiftState == ShiftState.SINGLE) keyboard?.resetShift()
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

    companion object {
        /** 工具栏设置键跳转主 App 时携带的初始屏标记 */
        const val EXTRA_LAUNCH_SCREEN = "launch_screen"
    }
}
