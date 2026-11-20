package com.flashvoice.ime

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * FlashVoice 主输入法服务。
 *
 * 视图层级结构：
 * [root: FrameLayout]（背景为 keyboardBackground，四周与屏幕间留白自然呈现键盘背景空白）
 *   ├─ [panel: LinearLayout]（headerContainer + keyboard）
 *   ├─ [candidatePanel: CandidatePanelView]（展开候选时覆盖在键盘按键区上方）
 *   ├─ [moreOptionsPanel: MoreOptionsPanelView]（更多选项面板，覆盖键盘主区域）
 *   ├─ [emojiPanel: EmojiPanelView]（Emoji 输入面板，覆盖键盘主区域）
 *   └─ [resizeOverlay: ResizeOverlayView]（灰色半透明尺寸与位置调整覆盖层）
 */
class FlashVoiceImeService : InputMethodService() {

    private var candidateBar: CandidateBarView? = null
    private var toolbar: ToolbarView? = null
    private var keyboard: KeyboardView? = null
    private var candidatePanel: CandidatePanelView? = null
    private var moreOptionsPanel: MoreOptionsPanelView? = null
    private var emojiPanel: EmojiPanelView? = null
    private var resizeOverlay: ResizeOverlayView? = null
    private var panel: LinearLayout? = null
    private var root: FrameLayout? = null

    private var cachedConfigVersion = -1
    private var candidatePanelExpanded = false
    private var moreOptionsOpen = false
    private var emojiPanelOpen = false
    private var resizeActive = false
    private var rowHeightDp = SettingsStore.DEFAULT_ROW_HEIGHT_DP
    private var bottomPadDp = SettingsStore.DEFAULT_BOTTOM_PAD_DP
    private var leftInsetDp = SettingsStore.DEFAULT_LEFT_INSET_DP
    private var rightInsetDp = SettingsStore.DEFAULT_RIGHT_INSET_DP

    // 进入调整模式前的备份快照（用于点击「取消」恢复）
    private var savedRowHeightDp = SettingsStore.DEFAULT_ROW_HEIGHT_DP
    private var savedBottomPadDp = SettingsStore.DEFAULT_BOTTOM_PAD_DP
    private var savedLeftInsetDp = SettingsStore.DEFAULT_LEFT_INSET_DP
    private var savedRightInsetDp = SettingsStore.DEFAULT_RIGHT_INSET_DP

    // 单次拖拽起始参数
    private var dragStartRowHeightDp = SettingsStore.DEFAULT_ROW_HEIGHT_DP
    private var dragStartBottomPadDp = SettingsStore.DEFAULT_BOTTOM_PAD_DP
    private var dragStartLeftInsetDp = 0
    private var dragStartRightInsetDp = 0

    private var cachedUiSig = ""
    private var loadedCandidateCount = 0
    private var loadInFlight = false
    private var pendingLoadMoreAfterInFlight = false
    private var currentHasMore = false

    private val candidateGen = AtomicLong(0L)
    private var pendingPrefetchRunnable: Runnable? = null
    private val candidateExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(null, r, "fv-candidates", 8L * 1024 * 1024).apply { isDaemon = true }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        ensureEngineAsync()
    }

    override fun onCreateInputView(): View {
        val palette = ImeTheme.resolve(this)
        rowHeightDp = SettingsStore.keyboardRowHeight(this)
        bottomPadDp = SettingsStore.keyboardBottomPad(this)
        leftInsetDp = SettingsStore.keyboardLeftInset(this)
        rightInsetDp = SettingsStore.keyboardRightInset(this)
        val widthPct = SettingsStore.keyboardWidthPct(this)
        if (leftInsetDp == 0 && rightInsetDp == 0 && widthPct < 100) {
            val side = (screenWidthDp() * (100 - widthPct) / 200f).toInt().coerceIn(0, 120)
            leftInsetDp = side
            rightInsetDp = side
        }

        val letterCaseStr = SettingsStore.letterCase(this)
        val letterCase = if (letterCaseStr == SettingsStore.LETTER_CASE_UPPER) {
            LetterCaseMode.UPPER
        } else {
            LetterCaseMode.LOWER
        }

        val toolbar = ToolbarView(this).apply {
            applyTheme(palette, ImeTheme.isDark(this@FlashVoiceImeService))
            setTraditional(SettingsStore.traditionalEnabled(this@FlashVoiceImeService))
            callbacks = object : ToolbarView.Callbacks {
                override fun onMoreOptions() = openMoreOptions()
                override fun onThemeToggle() = toggleTheme()
                override fun onTraditionalToggle() = toggleTraditional()
                override fun onMic() = onMicKey()
                override fun onTranslate() = Unit
                override fun onEmoji() = openEmojiPanel()
                override fun onSizeSettings() = toggleResizeMode()
                override fun onHideKeyboard() = collapseAndHideKeyboard()
            }
        }

        val bar = CandidateBarView(this).apply {
            applyTheme(palette)
            visibility = View.GONE
            onCandidateClick = { index ->
                cancelPendingCandidateWork()
                if (RimeEngine.selectCandidateGlobal(index)) {
                    collapseCandidatePanel()
                    refreshState()
                }
            }
            onExpandToggle = { toggleCandidatePanel() }
            onLoadMore = { loadMoreCandidates() }
        }

        val kb = KeyboardView(this, rowHeightDp, letterCase).apply {
            applyTheme(palette)
            hapticsEnabled = SettingsStore.prefs(this@FlashVoiceImeService).getBoolean(SettingsStore.KEY_HAPTICS, true)
            hapticStrength = SettingsStore.hapticStrength(this@FlashVoiceImeService)
            soundEnabled = SettingsStore.prefs(this@FlashVoiceImeService).getBoolean(SettingsStore.KEY_SOUND, false)
            onKey = { action, label -> handleKey(action, label) }
            onLanguageChange = { lang ->
                if (lang == InputLanguage.ENGLISH) {
                    val state = RimeEngine.snapshot()
                    if (state.composing && state.input.isNotEmpty()) {
                        currentInputConnection?.commitText(state.input, 1)
                    }
                    RimeEngine.clearComposition()
                } else if (RimeEngine.ready) {
                    RimeEngine.setOption("ascii_punct", false)
                }
                refreshState()
            }
        }

        // 顶栏容器：工具栏与候选栏共用 48dp 高度区域，同层互斥切换
        val headerContainer = FrameLayout(this).apply {
            addView(
                toolbar,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
            )
            addView(
                bar,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
            )
        }

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.keyboardBackground)
            addView(
                headerContainer,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(HEADER_HEIGHT_DP)),
            )
            addView(
                kb,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(palette.keyboardBackground)
        }

        val candidatePanel = CandidatePanelView(this).apply {
            applyTheme(palette)
            visibility = View.GONE
            onCandidateClick = { index ->
                cancelPendingCandidateWork()
                if (RimeEngine.selectCandidateGlobal(index)) {
                    collapseCandidatePanel()
                    refreshState()
                }
            }
            onBackspaceClick = { handleKey(KeyboardView.KeyAction.BACKSPACE, "") }
        }

        val moreOptionsPanel = MoreOptionsPanelView(this).apply {
            applyTheme(palette, ImeTheme.isDark(this@FlashVoiceImeService))
            visibility = if (moreOptionsOpen) View.VISIBLE else View.GONE
            callbacks = object : MoreOptionsPanelView.Callbacks {
                override fun onBack() = closeMoreOptions()
                override fun onThemeToggle() = toggleTheme()
                override fun onSizeSettings() {
                    closeMoreOptions()
                    enterResizeMode()
                }
                override fun onOpenSettings() {
                    closeMoreOptions()
                    openAppSettings()
                }
            }
        }

        val emojiPanel = EmojiPanelView(this).apply {
            applyTheme(palette, ImeTheme.isDark(this@FlashVoiceImeService))
            visibility = if (emojiPanelOpen) View.VISIBLE else View.GONE
            callbacks = object : EmojiPanelView.Callbacks {
                override fun onBack() = closeEmojiPanel()
                override fun onEmojiSelect(emoji: String) = commitEmoji(emoji)
                override fun onDelete() = deleteCharOrEmoji()
            }
        }

        val resizeOverlay = ResizeOverlayView(this).apply {
            applyTheme(palette)
            visibility = if (resizeActive) View.VISIBLE else View.GONE
            onDragStart = {
                dragStartRowHeightDp = rowHeightDp
                dragStartBottomPadDp = bottomPadDp
                dragStartLeftInsetDp = leftInsetDp
                dragStartRightInsetDp = rightInsetDp
            }
            onTopDragDeltaDp = { deltaYDp ->
                val rows = (keyboard?.visibleRowCount ?: 4).coerceAtLeast(1)
                val next = (dragStartRowHeightDp - kotlin.math.round(deltaYDp / rows).toInt()).coerceIn(32, 64)
                if (next != rowHeightDp) {
                    rowHeightDp = next
                    keyboard?.setRowHeightDp(next)
                    applyPanelMetrics()
                }
            }
            onBottomDragDeltaDp = { deltaYDp ->
                val rows = (keyboard?.visibleRowCount ?: 4).coerceAtLeast(1)
                // 保持键盘顶边位置不变：从底边缩放高度，底部形成/减少的空白用键盘背景色填充
                val maxRowHeightByBottom = dragStartRowHeightDp + (dragStartBottomPadDp / rows)
                val upperBound = maxRowHeightByBottom.coerceIn(32, 64)
                val nextRowH = (dragStartRowHeightDp + kotlin.math.round(deltaYDp / rows).toInt())
                    .coerceIn(32, upperBound)
                val deltaKeyboardH = (nextRowH - dragStartRowHeightDp) * rows
                val nextBottomPad = (dragStartBottomPadDp - deltaKeyboardH).coerceIn(0, 140)
                if (nextRowH != rowHeightDp || nextBottomPad != bottomPadDp) {
                    rowHeightDp = nextRowH
                    bottomPadDp = nextBottomPad
                    keyboard?.setRowHeightDp(nextRowH)
                    applyPanelMetrics()
                }
            }
            onLeftDragDeltaDp = { deltaXDp ->
                val maxLeft = maxInsetWithOther(dragStartRightInsetDp)
                val next = (dragStartLeftInsetDp + kotlin.math.round(deltaXDp).toInt()).coerceIn(0, maxLeft)
                if (next != leftInsetDp) {
                    leftInsetDp = next
                    applyPanelMetrics()
                }
            }
            onRightDragDeltaDp = { deltaXDp ->
                val maxRight = maxInsetWithOther(dragStartLeftInsetDp)
                val next = (dragStartRightInsetDp - kotlin.math.round(deltaXDp).toInt()).coerceIn(0, maxRight)
                if (next != rightInsetDp) {
                    rightInsetDp = next
                    applyPanelMetrics()
                }
            }
            onMoveDeltaDp = { deltaXDp, deltaYDp ->
                val nextBottom = (dragStartBottomPadDp - kotlin.math.round(deltaYDp).toInt()).coerceIn(0, 140)
                val totalH = dragStartLeftInsetDp + dragStartRightInsetDp
                val nextLeft: Int
                val nextRight: Int
                if (totalH > 0) {
                    nextLeft = (dragStartLeftInsetDp + kotlin.math.round(deltaXDp).toInt()).coerceIn(0, totalH)
                    nextRight = totalH - nextLeft
                } else {
                    nextLeft = dragStartLeftInsetDp
                    nextRight = dragStartRightInsetDp
                }
                if (nextBottom != bottomPadDp || nextLeft != leftInsetDp || nextRight != rightInsetDp) {
                    bottomPadDp = nextBottom
                    leftInsetDp = nextLeft
                    rightInsetDp = nextRight
                    applyPanelMetrics()
                }
            }
            onCancel = { cancelResizeMode() }
            onConfirm = { confirmResizeMode() }
        }

        val rows = kb.visibleRowCount
        root.addView(panel, panelFrameParams(panelHeightPx(rowHeightDp, rows)))
        root.addView(candidatePanel, panelFrameParams(keyboardHeightPx(rowHeightDp, rows)))
        root.addView(moreOptionsPanel, panelFrameParams(panelHeightPx(rowHeightDp, rows)))
        root.addView(emojiPanel, panelFrameParams(panelHeightPx(rowHeightDp, rows)))
        root.addView(resizeOverlay, panelFrameParams(panelHeightPx(rowHeightDp, rows)))

        this.candidateBar = bar
        this.keyboard = kb
        this.candidatePanel = candidatePanel
        this.moreOptionsPanel = moreOptionsPanel
        this.emojiPanel = emojiPanel
        this.resizeOverlay = resizeOverlay
        this.toolbar = toolbar
        this.panel = panel
        this.root = root
        candidatePanelExpanded = false
        cachedUiSig = uiSignature()
        return root
    }

    // ---- 面板尺寸与边距定位（像素） ----

    private fun screenWidthDp(): Float =
        resources.displayMetrics.widthPixels / resources.displayMetrics.density

    private fun maxInsetWithOther(otherInsetDp: Int): Int {
        val minKbDp = (screenWidthDp() * 0.60f).toInt()
        return (screenWidthDp().toInt() - minKbDp - otherInsetDp).coerceIn(0, 120)
    }

    private fun keyboardHeightPx(rowHeight: Int, rows: Int): Int =
        dp(rowHeight) * rows.coerceAtLeast(1)

    private fun panelHeightPx(rowHeight: Int, rows: Int): Int =
        dp(HEADER_HEIGHT_DP) + keyboardHeightPx(rowHeight, rows)

    private fun panelFrameParams(heightPx: Int): FrameLayout.LayoutParams {
        return FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, heightPx).apply {
            gravity = android.view.Gravity.BOTTOM
            leftMargin = dp(leftInsetDp)
            rightMargin = dp(rightInsetDp)
            bottomMargin = dp(bottomPadDp)
        }
    }

    /** 拖拽过程中实时更新面板 / 覆盖层尺寸与四周空白边距（不重建视图） */
    private fun applyPanelMetrics() {
        val rows = keyboard?.visibleRowCount ?: return
        val panelPx = panelHeightPx(rowHeightDp, rows)
        val kbPx = keyboardHeightPx(rowHeightDp, rows)

        panel?.layoutParams = panelFrameParams(panelPx)
        candidatePanel?.layoutParams = panelFrameParams(kbPx)
        moreOptionsPanel?.layoutParams = panelFrameParams(panelPx)
        emojiPanel?.layoutParams = panelFrameParams(panelPx)
        resizeOverlay?.layoutParams = panelFrameParams(panelPx)
    }

    // ---- 尺寸与位置调整模式 ----

    private fun toggleResizeMode() {
        if (resizeActive) {
            cancelResizeMode()
        } else {
            enterResizeMode()
        }
    }

    private fun enterResizeMode() {
        collapseCandidatePanel()
        closeMoreOptions()
        closeEmojiPanel()
        savedRowHeightDp = rowHeightDp
        savedBottomPadDp = bottomPadDp
        savedLeftInsetDp = leftInsetDp
        savedRightInsetDp = rightInsetDp

        resizeActive = true
        resizeOverlay?.visibility = View.VISIBLE
        toolbar?.setResizeActive(false)
    }

    private fun cancelResizeMode() {
        if (!resizeActive) return
        resizeActive = false
        resizeOverlay?.visibility = View.GONE
        rowHeightDp = savedRowHeightDp
        bottomPadDp = savedBottomPadDp
        leftInsetDp = savedLeftInsetDp
        rightInsetDp = savedRightInsetDp
        keyboard?.setRowHeightDp(rowHeightDp)
        applyPanelMetrics()
        toolbar?.setResizeActive(false)
        refreshState()
    }

    private fun confirmResizeMode() {
        if (!resizeActive) return
        resizeActive = false
        resizeOverlay?.visibility = View.GONE
        toolbar?.setResizeActive(false)
        commitResize()
        refreshState()
    }

    /** 将调整后的键盘行高、底部空白高度及左右边距写入 SharedPreferences 持久化 */
    private fun commitResize() {
        SettingsStore.setKeyboardHeight(this, rowHeightDp)
        SettingsStore.setKeyboardBottomPad(this, bottomPadDp)
        SettingsStore.setKeyboardLeftInset(this, leftInsetDp)
        SettingsStore.setKeyboardRightInset(this, rightInsetDp)
        val sw = screenWidthDp().coerceAtLeast(1f)
        val pct = (((sw - leftInsetDp - rightInsetDp) / sw) * 100f).toInt().coerceIn(60, 100)
        SettingsStore.setKeyboardWidth(this, pct)
        cachedUiSig = uiSignature()
    }

    // ---- 工具栏动作、更多选项与 Emoji 面板 ----

    private fun openMoreOptions() {
        collapseCandidatePanel()
        closeEmojiPanel()
        if (resizeActive) cancelResizeMode()
        moreOptionsOpen = true
        moreOptionsPanel?.visibility = View.VISIBLE
    }

    private fun closeMoreOptions() {
        if (!moreOptionsOpen) return
        moreOptionsOpen = false
        moreOptionsPanel?.visibility = View.GONE
    }

    private fun openEmojiPanel() {
        collapseCandidatePanel()
        closeMoreOptions()
        if (resizeActive) cancelResizeMode()
        emojiPanelOpen = true
        emojiPanel?.visibility = View.VISIBLE
        emojiPanel?.onShown()
    }

    private fun closeEmojiPanel() {
        if (!emojiPanelOpen) return
        emojiPanelOpen = false
        emojiPanel?.visibility = View.GONE
    }

    private fun commitEmoji(emoji: String) {
        val state = RimeEngine.snapshot()
        if (state.composing && state.input.isNotEmpty()) {
            if (RimeEngine.selectCandidate(0)) {
                RimeEngine.consumeCommit()?.let { currentInputConnection?.commitText(it, 1) }
            }
            RimeEngine.clearComposition()
            refreshState()
        }
        currentInputConnection?.commitText(emoji, 1)
    }

    private fun deleteCharOrEmoji() {
        val state = RimeEngine.snapshot()
        if (state.composing) {
            RimeEngine.processKey(Keysym.BACK_SPACE)
            refreshState()
            return
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    private fun collapseAndHideKeyboard() {
        collapseCandidatePanel()
        closeMoreOptions()
        closeEmojiPanel()
        if (resizeActive) cancelResizeMode()
        val target = root
        if (target == null || target.height <= 0) {
            requestHideSelf(0)
            return
        }
        target.animate().cancel()
        target.animate()
            .translationY(target.height.toFloat())
            .setDuration(160L)
            .setInterpolator(android.view.animation.AccelerateInterpolator())
            .withEndAction { requestHideSelf(0) }
            .start()
    }

    private fun toggleTheme() {
        val nowDark = ImeTheme.isDark(this)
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

    private fun rebuildInputView() {
        setInputView(onCreateInputView())
        if (RimeEngine.ready) refreshState()
    }

    // ---- 候选展开面板 ----

    private fun toggleCandidatePanel() {
        if (candidatePanelExpanded) {
            collapseCandidatePanel(resumePrefetch = true)
            return
        }
        cancelPendingCandidateWork()
        val entries = RimeEngine.allCandidates(MAX_CANDIDATE_LIMIT)
        android.util.Log.d("FlashVoiceCand", "expandPanel count=${entries.size}")
        if (entries.isEmpty()) {
            showHint("没有更多候选")
            mainHandler.postDelayed({ refreshState() }, 1500)
            return
        }
        candidatePanelExpanded = true
        candidatePanel?.bind(entries)
        candidatePanel?.visibility = View.VISIBLE
        candidateBar?.setExpanded(true)
    }

    private fun collapseCandidatePanel(resumePrefetch: Boolean = false) {
        if (!candidatePanelExpanded) return
        candidatePanelExpanded = false
        candidatePanel?.visibility = View.GONE
        candidateBar?.setExpanded(false)
        if (resumePrefetch &&
            loadedCandidateCount <= 5 &&
            currentHasMore &&
            candidateBar?.visibility == View.VISIBLE
        ) {
            scheduleCandidatePrefetch(
                candidateGen.get(),
                (INITIAL_CANDIDATE_LIMIT - loadedCandidateCount).coerceAtLeast(1),
            )
        }
    }

    // ---- 输入生命周期 ----

    override fun onWindowShown() {
        super.onWindowShown()
        root?.animate()?.cancel()
        root?.translationY = 0f
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        root?.animate()?.cancel()
        root?.translationY = 0f
        closeMoreOptions()
        closeEmojiPanel()
    }

    override fun onStartInputView(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        root?.animate()?.cancel()
        root?.translationY = 0f
        closeMoreOptions()
        closeEmojiPanel()
        val sig = uiSignature()
        if (sig != cachedUiSig) {
            cachedUiSig = sig
            setInputView(onCreateInputView())
        }
        val prefs = SettingsStore.prefs(this)
        keyboard?.apply {
            hapticsEnabled = prefs.getBoolean(SettingsStore.KEY_HAPTICS, true)
            hapticStrength = SettingsStore.hapticStrength(this@FlashVoiceImeService)
            soundEnabled = prefs.getBoolean(SettingsStore.KEY_SOUND, false)
        }
        keyboard?.resetShift()
        ensureEngineAsync()
        if (RimeEngine.ready) {
            RimeEngine.setOption("traditionalization", SettingsStore.traditionalEnabled(this))
            toolbar?.setTraditional(SettingsStore.traditionalEnabled(this))
            RimeEngine.clearComposition()
            refreshState()
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        cancelPendingCandidateWork()
        currentHasMore = false
        loadedCandidateCount = 0
        voiceController?.stop()
        if (resizeActive) {
            cancelResizeMode()
        }
        collapseCandidatePanel()
        closeMoreOptions()
        closeEmojiPanel()
        root?.animate()?.cancel()
        root?.translationY = 0f
        RimeEngine.clearComposition()
        candidateBar?.clear()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        cancelPendingCandidateWork()
        candidateExecutor.shutdownNow()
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
        showHint("正在初始化词库…")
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
                    showHint("初始化失败：${e.message}")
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
                    showHint("配置应用失败：${e.message}")
                }
            }
        }
    }

    // ---- 语音输入 ----

    private var voiceController: VoiceInputController? = null

    private fun getVoiceController(): VoiceInputController {
        voiceController?.let { return it }
        val controller = VoiceInputController(applicationContext)
        controller.onPartial = { text ->
            mainHandler.post {
                collapseCandidatePanel()
                showHint("🎤 $text")
            }
        }
        controller.onFinal = { text ->
            mainHandler.post {
                collapseCandidatePanel()
                currentInputConnection?.commitText(text, 1)
                refreshState()
            }
        }
        controller.onStateChanged = { state, error ->
            mainHandler.post {
                val listening = state == VoiceInputController.State.LISTENING
                keyboard?.setMicActive(listening)
                toolbar?.setMicActive(listening)
                when (state) {
                    VoiceInputController.State.CONNECTING ->
                        showHint("语音连接中…")
                    VoiceInputController.State.LISTENING ->
                        showHint("🎤 聆听中，请说话…")
                    VoiceInputController.State.IDLE -> {
                        if (error != null) {
                            showHint(error)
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
            showHint("未配置语音网关：请打开应用设置")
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
        cancelPendingCandidateWork()
        when (action) {
            KeyboardView.KeyAction.LETTER -> onLetter(label)
            KeyboardView.KeyAction.SPACE -> {
                if (keyboard?.inputLanguage == InputLanguage.ENGLISH) {
                    currentInputConnection?.commitText(" ", 1)
                } else {
                    val state = RimeEngine.snapshot()
                    when {
                        state.composing -> RimeEngine.processKey(Keysym.SPACE)
                        state.candidates.isNotEmpty() -> RimeEngine.selectCandidate(0)
                        else -> currentInputConnection?.commitText(" ", 1)
                    }
                }
            }
            KeyboardView.KeyAction.BACKSPACE -> {
                if (keyboard?.inputLanguage == InputLanguage.ENGLISH) {
                    currentInputConnection?.deleteSurroundingText(1, 0)
                } else {
                    val state = RimeEngine.snapshot()
                    when {
                        state.composing -> RimeEngine.processKey(Keysym.BACK_SPACE)
                        state.candidates.isNotEmpty() -> RimeEngine.clearComposition()
                        else -> currentInputConnection?.deleteSurroundingText(1, 0)
                    }
                }
            }
            KeyboardView.KeyAction.ENTER -> {
                // 需求 5：用户输入内容时按此键直接选择第一个候选字词；未有输入则直接回车换行
                val state = RimeEngine.snapshot()
                if (state.composing || state.candidates.isNotEmpty()) {
                    RimeEngine.selectCandidate(0)
                } else {
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                }
            }
            KeyboardView.KeyAction.SPLIT_SYLLABLE -> {
                // 需求 4：分词按钮，送入 "'" 进行拼音切分
                RimeEngine.processKey(Keysym.fromAscii('\''))
            }
            KeyboardView.KeyAction.SYM_TOGGLE -> keyboard?.toggleSecondary()
            KeyboardView.KeyAction.NUM_TOGGLE -> keyboard?.toggleNumeric()
            KeyboardView.KeyAction.LANG_TOGGLE -> keyboard?.toggleLanguage()
            KeyboardView.KeyAction.BACK_TO_MAIN -> keyboard?.switchToMode(KeyboardMode.QWERTY)
            KeyboardView.KeyAction.MIC -> onMicKey()
            KeyboardView.KeyAction.SHIFT -> {
                // 由 KeyboardView 内部处理三态切换
            }
            KeyboardView.KeyAction.CHAR -> onChar(label)
        }
        refreshState()
    }

    private fun onLetter(label: String) {
        if (keyboard?.inputLanguage == InputLanguage.ENGLISH) {
            currentInputConnection?.commitText(label, 1)
            return
        }
        // 中文模式：无论键帽显示大写还是小写，送入 RIME 匹配拼音的一律是小写字符
        val c = label.firstOrNull()?.lowercaseChar() ?: return
        val accepted = RimeEngine.processKey(Keysym.fromAscii(c))
        if (!accepted) currentInputConnection?.commitText(c.toString(), 1)
    }

    private fun onChar(label: String) {
        if (keyboard?.inputLanguage == InputLanguage.ENGLISH) {
            currentInputConnection?.commitText(label, 1)
            return
        }
        val isAsciiSingle = label.length == 1 && label[0].code in 0x20..0x7E
        if (label == "，" || label == "。" || isAsciiSingle) {
            val ascii = when (label) {
                "，" -> ','
                "。" -> '.'
                else -> label[0]
            }
            val accepted = RimeEngine.processKey(Keysym.fromAscii(ascii))
            if (!accepted) currentInputConnection?.commitText(label, 1)
            return
        }
        // 多字符符号（如 "..."）或非 ASCII 中文标点直接上屏，若正在组词则先提交首词
        if (RimeEngine.snapshot().composing) {
            if (RimeEngine.selectCandidate(0)) {
                RimeEngine.consumeCommit()?.let { currentInputConnection?.commitText(it, 1) }
            }
        }
        currentInputConnection?.commitText(label, 1)
    }

    private fun cancelPendingCandidateWork(): Long {
        val gen = candidateGen.incrementAndGet()
        pendingPrefetchRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingPrefetchRunnable = null
        loadInFlight = false
        pendingLoadMoreAfterInFlight = false
        return gen
    }

    /** 后台线程增量读取 [loadedCandidateCount, loadedCandidateCount + step) 候选并防重入排期 */
    private fun fetchMoreCandidatesAsync(gen: Long, step: Int) {
        if (candidateGen.get() != gen || step <= 0) return
        if (loadInFlight) {
            pendingLoadMoreAfterInFlight = true
            return
        }
        val startIdx = loadedCandidateCount
        val remaining = MAX_CANDIDATE_LIMIT - startIdx
        if (remaining <= 0) {
            currentHasMore = false
            candidateBar?.appendCandidates(emptyList(), moreAvailable = false)
            return
        }
        val reqCount = step.coerceAtMost(remaining)
        loadInFlight = true
        candidateExecutor.execute {
            val slice = RimeEngine.candidatesFrom(startIdx, reqCount) { candidateGen.get() != gen }
            if (candidateGen.get() != gen) return@execute
            mainHandler.post {
                if (candidateGen.get() != gen) return@post
                loadInFlight = false
                val newTexts = slice.entries.map { it.text }
                loadedCandidateCount = startIdx + newTexts.size
                currentHasMore = slice.hasMore && loadedCandidateCount < MAX_CANDIDATE_LIMIT
                android.util.Log.d(
                    "FlashVoiceCand",
                    "append start=$startIdx got=${newTexts.size} total=$loadedCandidateCount hasMore=$currentHasMore",
                )
                candidateBar?.appendCandidates(newTexts, currentHasMore)
                if (pendingLoadMoreAfterInFlight && currentHasMore) {
                    pendingLoadMoreAfterInFlight = false
                    fetchMoreCandidatesAsync(gen, CANDIDATE_PAGE_STEP)
                } else {
                    pendingLoadMoreAfterInFlight = false
                }
            }
        }
    }

    /** 顶部候选栏左滑时异步增量追加加载后续候选词（不阻塞主线程） */
    private fun loadMoreCandidates() {
        pendingPrefetchRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingPrefetchRunnable = null
        fetchMoreCandidatesAsync(candidateGen.get(), CANDIDATE_PAGE_STEP)
    }

    /** 手指短暂停顿（45ms）后在后台线程预取第 1 页以外的候选词，高速连打期间零争锁 */
    private fun scheduleCandidatePrefetch(gen: Long, step: Int) {
        if (step <= 0) return
        val task = Runnable {
            pendingPrefetchRunnable = null
            fetchMoreCandidatesAsync(gen, step)
        }
        pendingPrefetchRunnable = task
        mainHandler.postDelayed(task, PREFETCH_DELAY_MS)
    }

    /** 上屏 commit buffer + 极速刷新第 0 页候选栏/分词按钮/展开面板/顶栏互斥显示 */
    private fun refreshState() {
        val gen = cancelPendingCandidateWork()

        RimeEngine.consumeCommit()?.let { text ->
            currentInputConnection?.commitText(text, 1)
        }
        val state = RimeEngine.snapshot()
        val barCandidates = state.candidates
        loadedCandidateCount = barCandidates.size
        currentHasMore = barCandidates.isNotEmpty() && !state.isLastPage
        candidateBar?.update(
            state.input, barCandidates, state.highlighted, state.composing, currentHasMore,
        )
        keyboard?.setSpaceLabel("空格")

        // 中文输入有拼音串时，Shift 键变成分词键（显示“分”）
        val isComposing = state.composing && state.input.isNotEmpty()
        keyboard?.setPinyinSplitting(isComposing)

        // 输入时隐藏顶部工具栏，用工具栏区域显示候选文字；无输入时显示工具栏
        val showCandidateBar = state.composing || state.candidates.isNotEmpty() || (candidateBar?.hasCustomHint() == true)
        if (showCandidateBar) {
            toolbar?.visibility = View.GONE
            candidateBar?.visibility = View.VISIBLE
        } else {
            toolbar?.visibility = View.VISIBLE
            candidateBar?.visibility = View.GONE
        }

        if (state.candidates.isEmpty()) {
            currentHasMore = false
            collapseCandidatePanel()
        } else if (candidatePanelExpanded) {
            candidatePanel?.bind(RimeEngine.allCandidates(MAX_CANDIDATE_LIMIT))
        } else if (currentHasMore) {
            scheduleCandidatePrefetch(gen, (INITIAL_CANDIDATE_LIMIT - barCandidates.size).coerceAtLeast(1))
        }
    }

    private fun showHint(text: String) {
        collapseCandidatePanel()
        candidateBar?.showHint(text)
        toolbar?.visibility = View.GONE
        candidateBar?.visibility = View.VISIBLE
    }

    private fun uiSignature(): String = listOf(
        ImeTheme.isDark(this),
        SettingsStore.keyboardRowHeight(this),
        SettingsStore.keyboardBottomPad(this),
        SettingsStore.keyboardLeftInset(this),
        SettingsStore.keyboardRightInset(this),
        SettingsStore.traditionalEnabled(this),
        SettingsStore.letterCase(this),
    ).joinToString(";")

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    companion object {
        const val HEADER_HEIGHT_DP = 46
        const val BOTTOM_PAD_DP = SettingsStore.DEFAULT_BOTTOM_PAD_DP
        const val EXTRA_LAUNCH_SCREEN = "launch_screen"
        private const val INITIAL_CANDIDATE_LIMIT = 24
        private const val CANDIDATE_PAGE_STEP = 36
        private const val MAX_CANDIDATE_LIMIT = 200
        private const val PREFETCH_DELAY_MS = 45L
    }
}
