package com.flashvoice.ime

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 常用 Emoji 输入面板：
 * - 覆盖整个键盘主面板区域；
 * - 顶部栏左上角固定圆形返回按钮，点击返回输入键盘；
 * - 中部网格支持上下滑动流式加载更多 Emoji；
 * - 底部左侧居左对齐风格分类 Tab 标签（支持点击切换），右侧固定删除按钮（支持点击与长按连删）。
 */
class EmojiPanelView(context: Context) : LinearLayout(context) {

    interface Callbacks {
        fun onBack()
        fun onEmojiSelect(emoji: String)
        fun onDelete()
    }

    var callbacks: Callbacks? = null

    private data class EmojiCategory(
        val id: String,
        val tabLabel: String,
        val title: String,
        val columns: Int,
        val batchSize: Int,
        val items: List<String>,
    )

    private val backBtn = BackCircleButton()
    private val categoryTitleView = TextView(context)
    private val scrollView = ScrollView(context)
    private val gridContainer = LinearLayout(context)
    private val tabRow = LinearLayout(context)
    private val bottomDeleteBtn = DeleteKeyButton()

    private val tabViews = mutableListOf<TextView>()
    private var palette: ImeTheme.Palette? = null
    private var dark = false

    private var currentCatIndex = 0
    private var loadedCount = 0
    private var pendingScrollLoad = false

    init {
        orientation = VERTICAL
        isClickable = true
        isFocusable = true

        // 1. 顶部工具栏行：左上角圆形返回按钮 + 当前风格标题（删除按钮仅保留在底部右侧）
        val topBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(4))
        }
        backBtn.setOnClickListener { callbacks?.onBack() }
        topBar.addView(backBtn, LayoutParams(dp(34), dp(34)))

        categoryTitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        categoryTitleView.typeface = Typeface.DEFAULT_BOLD
        categoryTitleView.setPadding(dp(12), 0, dp(8), 0)
        topBar.addView(categoryTitleView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        addView(topBar, LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))

        // 2. 中部可上下滑动的 Emoji 网格（滑近底部时自动追加下一批 Emoji）
        scrollView.isVerticalScrollBarEnabled = true
        scrollView.overScrollMode = View.OVER_SCROLL_ALWAYS
        scrollView.isNestedScrollingEnabled = true
        scrollView.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            if (bottom - top > 0 && loadedCount < CATEGORIES[currentCatIndex].items.size) {
                scrollView.post { ensureScrollableOrLoaded() }
            }
        }
        @SuppressLint("ClickableViewAccessibility")
        scrollView.setOnTouchListener { v, _ ->
            v.parent?.requestDisallowInterceptTouchEvent(true)
            false
        }
        scrollView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            if (!pendingScrollLoad && scrollView.height > 0 && gridContainer.height > 0) {
                if (scrollY + scrollView.height >= gridContainer.height - dp(96)) {
                    val cat = CATEGORIES[currentCatIndex]
                    if (loadedCount < cat.items.size) {
                        pendingScrollLoad = true
                        scrollView.post {
                            pendingScrollLoad = false
                            appendNextBatch()
                        }
                    }
                }
            }
        }
        gridContainer.orientation = VERTICAL
        gridContainer.setPadding(dp(6), dp(2), dp(6), dp(8))
        scrollView.addView(
            gridContainer,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        addView(scrollView, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        // 3. 底部栏：左侧居左对齐风格分类 Tab + 右侧快捷删除按钮
        val bottomBar = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        val tabScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
        }
        tabRow.orientation = HORIZONTAL
        tabRow.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        CATEGORIES.forEachIndexed { idx, cat ->
            val tab = TextView(context).apply {
                text = cat.tabLabel
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(5), dp(10), dp(5))
                isClickable = true
                setOnClickListener { selectCategory(idx) }
            }
            tabViews.add(tab)
            val lp = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(4)
            }
            tabRow.addView(tab, lp)
        }
        tabScroll.addView(
            tabRow,
            android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        bottomBar.addView(tabScroll, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))

        bottomDeleteBtn.setOnDeleteTrigger { callbacks?.onDelete() }
        bottomBar.addView(
            bottomDeleteBtn,
            LayoutParams(dp(52), dp(32)).apply { marginStart = dp(6) },
        )
        addView(bottomBar, LayoutParams(LayoutParams.MATCH_PARENT, dp(42)))

        selectCategory(0)
    }

    fun applyTheme(p: ImeTheme.Palette, isDark: Boolean) {
        palette = p
        dark = isDark
        setBackgroundColor(p.keyboardBackground)
        categoryTitleView.setTextColor(p.keySecondaryText)
        backBtn.invalidate()
        bottomDeleteBtn.invalidate()
        refreshTabStyles()
        renderCurrentCategory()
    }

    /** 面板可见时补足可滚动高度，确保超过一屏的 Emoji 可流畅上下滑动加载 */
    fun onShown() {
        scrollView.post { ensureScrollableOrLoaded() }
    }

    private fun selectCategory(index: Int) {
        currentCatIndex = index.coerceIn(0, CATEGORIES.lastIndex)
        refreshTabStyles()
        renderCurrentCategory()
    }

    private fun refreshTabStyles() {
        val p = palette
        tabViews.forEachIndexed { idx, tv ->
            val selected = idx == currentCatIndex
            tv.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            tv.setTextColor(
                when {
                    selected -> p?.keyText ?: Color.parseColor("#1A1D23")
                    else -> p?.keySecondaryText ?: Color.parseColor("#5C626D")
                },
            )
            if (selected) {
                tv.background = GradientDrawable().apply {
                    cornerRadius = dpF(12f)
                    setColor(p?.keyBackground ?: Color.WHITE)
                }
            } else {
                tv.background = null
            }
        }
    }

    private fun renderCurrentCategory() {
        val cat = CATEGORIES[currentCatIndex]
        categoryTitleView.text = cat.title
        gridContainer.removeAllViews()
        loadedCount = 0
        pendingScrollLoad = false
        appendNextBatch()
        scrollView.post {
            scrollView.scrollTo(0, 0)
            ensureScrollableOrLoaded()
        }
    }

    private fun ensureScrollableOrLoaded() {
        val cat = CATEGORIES[currentCatIndex]
        if (scrollView.height > 0 && loadedCount < cat.items.size) {
            // 保证当前已加载高度严格大于 ScrollView 可视高度，避免内容恰好小于等于一屏导致无法下滑触发加载
            while (loadedCount < cat.items.size &&
                gridContainer.measuredHeight <= scrollView.height + dp(80)
            ) {
                appendNextBatch()
                gridContainer.measure(
                    MeasureSpec.makeMeasureSpec(scrollView.width.coerceAtLeast(1), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                )
            }
        }
    }

    /** 追加渲染下一批 Emoji 行，支撑上下滑动无感加载更多 */
    private fun appendNextBatch() {
        val cat = CATEGORIES[currentCatIndex]
        if (loadedCount >= cat.items.size) return
        val end = (loadedCount + cat.batchSize).coerceAtMost(cat.items.size)
        val cols = cat.columns
        val isKaomoji = cols <= 3

        var idx = loadedCount
        while (idx < end) {
            val rowLayout = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LayoutParams(
                    LayoutParams.MATCH_PARENT,
                    dp(if (isKaomoji) 40 else 44),
                )
            }
            for (c in 0 until cols) {
                val itemIdx = idx + c
                if (itemIdx < end) {
                    val emoji = cat.items[itemIdx]
                    val cell = EmojiCellView(emoji, isKaomoji)
                    cell.setOnClickListener {
                        HapticFeedbackHelper.triggerFromSettings(context, cell)
                        callbacks?.onEmojiSelect(emoji)
                    }
                    rowLayout.addView(cell, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
                } else {
                    rowLayout.addView(View(context), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
                }
            }
            gridContainer.addView(rowLayout)
            idx += cols
        }
        loadedCount = end
    }

    private inner class EmojiCellView(
        private val emoji: String,
        private val isKaomoji: Boolean,
    ) : TextView(context) {
        init {
            text = emoji
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (isKaomoji) 14f else 24f)
            setTextColor(palette?.keyText ?: Color.parseColor("#1A1D23"))
            maxLines = 1
            isClickable = true
            isFocusable = true
        }

        override fun drawableStateChanged() {
            super.drawableStateChanged()
            if (isPressed) {
                background = GradientDrawable().apply {
                    cornerRadius = dpF(8f)
                    setColor(palette?.keyBackgroundPressed ?: Color.parseColor("#E0E4EC"))
                }
            } else {
                background = null
            }
        }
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
            bgPaint.color = if (isPressed) {
                p?.keyBackgroundPressed ?: Color.parseColor("#E0E4EC")
            } else {
                p?.toolbarButtonBg ?: Color.parseColor("#F5F6F8")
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

    private inner class DeleteKeyButton : View(context) {
        private var onTrigger: (() -> Unit)? = null
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = spF(17f)
            typeface = Typeface.DEFAULT_BOLD
        }
        private val rect = RectF()
        private val repeatHandler = Handler(Looper.getMainLooper())
        private var repeating = false

        private val repeatRunnable = object : Runnable {
            override fun run() {
                if (!repeating) return
                HapticFeedbackHelper.triggerFromSettings(context, this@DeleteKeyButton)
                onTrigger?.invoke()
                repeatHandler.postDelayed(this, 60L)
            }
        }

        init {
            isClickable = true
            isFocusable = true
            contentDescription = "删除"
        }

        fun setOnDeleteTrigger(block: () -> Unit) {
            onTrigger = block
        }

        override fun onDraw(canvas: Canvas) {
            val p = palette
            val w = width.toFloat()
            val h = height.toFloat()
            val corner = dpF(6f)
            val shadowH = dpF(1.2f)
            val topOffset = if (isPressed) shadowH * 0.75f else 0f

            shadowPaint.color = p?.specialKeyShadow ?: Color.parseColor("#9BA2AE")
            rect.set(0f, shadowH, w, h)
            canvas.drawRoundRect(rect, corner, corner, shadowPaint)

            bgPaint.color = if (isPressed) {
                p?.keyBackgroundPressed ?: Color.parseColor("#E0E4EC")
            } else {
                p?.specialKeyBackground ?: Color.parseColor("#B8BFC9")
            }
            rect.set(0f, topOffset, w, h - shadowH + topOffset)
            canvas.drawRoundRect(rect, corner, corner, bgPaint)

            textPaint.color = p?.specialKeyText ?: Color.parseColor("#1A1D23")
            ImeIcons.drawCenteredText(canvas, "⌫", w / 2f, (h - shadowH) / 2f + topOffset, textPaint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    isPressed = true
                    invalidate()
                    repeating = true
                    repeatHandler.postDelayed(repeatRunnable, 380L)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        HapticFeedbackHelper.triggerFromSettings(context, this@DeleteKeyButton)
                        onTrigger?.invoke()
                    }
                    isPressed = false
                    invalidate()
                    repeating = false
                    repeatHandler.removeCallbacks(repeatRunnable)
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun dpF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun spF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private companion object {
        val CATEGORIES = listOf(
            EmojiCategory(
                id = "smileys",
                tabLabel = "笑脸",
                title = "常用笑脸",
                columns = 8,
                batchSize = 48,
                items = listOf(
                    "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂",
                    "🙂", "🙃", "😉", "😊", "😇", "🥰", "😍", "🤩",
                    "😘", "😗", "😚", "😙", "😋", "😛", "😜", "🤪",
                    "😝", "🤑", "🤗", "🤭", "🤫", "🤔", "🤐", "🤨",
                    "😐", "😑", "😶", "😏", "😒", "🙄", "😬", "🤥",
                    "😌", "😔", "😪", "🤤", "😴", "😷", "🤒", "🤕",
                    "🤢", "🤮", "🤧", "🥵", "🥶", "🥴", "😵", "🤯",
                    "🤠", "🥳", "😎", "🤓", "🧐", "😕", "😟", "🙁",
                    "☹️", "😮", "😯", "😲", "😳", "🥺", "😦", "😧",
                    "😨", "😰", "😥", "😢", "😭", "😱", "😖", "😣",
                    "😞", "😓", "😩", "😫", "🥱", "😤", "😡", "😠",
                    "🤬", "😈", "👿", "💀", "💩", "🤡", "👻", "👽",
                ),
            ),
            EmojiCategory(
                id = "gestures",
                tabLabel = "手势",
                title = "手势人物",
                columns = 8,
                batchSize = 48,
                items = listOf(
                    "👋", "🤚", "🖐️", "✋", "🖖", "👌", "🤏", "✌️",
                    "🤞", "🤟", "🤘", "🤙", "👈", "👉", "👆", "🖕",
                    "👇", "☝️", "👍", "👎", "✊", "👊", "🤛", "🤜",
                    "👏", "🙌", "👐", "🤲", "🤝", "🙏", "✍️", "💅",
                    "💪", "🦵", "🦶", "👂", "🦻", "👃", "🧠", "👀",
                    "👶", "🧒", "👦", "👧", "🧑", "👨", "👩", "🧓",
                    "👴", "👵", "👮", "🕵️", "👷", "🤴", "👸", "👼",
                    "🎅", "🧙", "🧚", "🧛", "🧜", "🧝", "🙆", "🙅",
                    "💁", "🙋", "🙇", "🤦", "🤷", "💃", "🕺", "🏃",
                ),
            ),
            EmojiCategory(
                id = "nature",
                tabLabel = "自然",
                title = "动物与自然",
                columns = 8,
                batchSize = 48,
                items = listOf(
                    "🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼",
                    "🐨", "🐯", "🦁", "🐮", "🐷", "🐸", "🐵", "🙈",
                    "🙉", "🙊", "🐔", "🐧", "🐦", "🐤", "🐣", "🦆",
                    "🦅", "🦉", "🦇", "🐺", "🐴", "🦄", "🐝", "🦋",
                    "🐌", "🐞", "🐢", "🐍", "🦖", "🐙", "🦐", "🦀",
                    "🐠", "🐟", "🐬", "🐳", "🐋", "🦈", "🌸", "🌹",
                    "🌺", "🌻", "🌼", "🌷", "🌱", "🌲", "🌳", "🌴",
                    "🌵", "🌾", "🌿", "☘️", "🍀", "🍁", "🍂", "🍃",
                    "🌍", "🌕", "🌙", "⭐", "🌟", "✨", "☀️", "🌈",
                ),
            ),
            EmojiCategory(
                id = "food",
                tabLabel = "美食",
                title = "美食饮品",
                columns = 8,
                batchSize = 48,
                items = listOf(
                    "🍏", "🍎", "🍐", "🍊", "🍋", "🍌", "🍉", "🍇",
                    "🍓", "🍈", "🍒", "🍑", "🥭", "🍍", "🥥", "🥝",
                    "🍅", "🍆", "🥑", "🥦", "🥒", "🌶️", "🌽", "🥕",
                    "🥐", "🍞", "🥖", "🥨", "🧀", "🥚", "🍳", "🥞",
                    "🥓", "🥩", "🍗", "🍖", "🌭", "🍔", "🍟", "🍕",
                    "🥪", "🌮", "🌯", "🥗", "🍝", "🍜", "🍲", "🍛",
                    "🍣", "🍱", "🥟", "🍤", "🍙", "🍚", "🍰", "🎂",
                    "🧁", "🍮", "🍭", "🍬", "🍫", "🍿", "🍩", "🍪",
                    "☕", "🍵", "🧃", "🥛", "🍺", "🍻", "🥂", "🍷",
                ),
            ),
            EmojiCategory(
                id = "activity",
                tabLabel = "活动",
                title = "活动与物品",
                columns = 8,
                batchSize = 48,
                items = listOf(
                    "⚽", "🏀", "🏈", "⚾", "🎾", "🏐", "🎱", "🏓",
                    "🏸", "🥊", "🎯", "🎳", "🎮", "🕹️", "🎲", "🧩",
                    "🎨", "🎭", "🎤", "🎧", "🎼", "🎹", "🥁", "🎸",
                    "🎬", "🎉", "🎊", "🎈", "🎁", "🏆", "🥇", "🏅",
                    "🚗", "🚕", "🚙", "🚌", "🏎️", "🚓", "🚑", "🚀",
                    "✈️", "🚂", "🚲", "🛵", "📱", "💻", "⌨️", "📷",
                    "🎥", "💡", "🔑", "🔒", "🔔", "📚", "💰", "💳",
                    "⏰", "⌛", "📅", "📌", "✂️", "✏️", "📝", "💎",
                    "🎻", "🎺", "🎷", "🛷", "⛸️", "⛳", "🪁", "🪃",
                    "🔭", "🔬", "💊", "🩹", "🩺", "🛠️", "⚙️", "🧰",
                ),
            ),
            EmojiCategory(
                id = "symbols",
                tabLabel = "符号",
                title = "爱心与符号",
                columns = 8,
                batchSize = 48,
                items = listOf(
                    "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
                    "🤎", "💔", "❣️", "💕", "💞", "💓", "💗", "💖",
                    "💘", "💝", "💟", "☮️", "✝️", "☪️", "🕉️", "☸️",
                    "✅", "❌", "⭕", "✔️", "✖️", "➕", "➖", "➗",
                    "❓", "❗", "‼️", "⁉️", "💯", "💢", "💥", "💫",
                    "💦", "💨", "🔥", "⚡", "☁️", "❄️", "☂️", "⚠️",
                    "🎵", "🎶", "♻️", "🔱", "⚜️", "🔰", "🔴", "🟢",
                    "🔵", "🟡", "🟠", "🟣", "⚫", "⚪", "🔶", "🔷",
                    "⬆️", "⬇️", "⬅️", "➡️", "↗️", "↘️", "🔄", "🔝",
                ),
            ),
            EmojiCategory(
                id = "kaomoji",
                tabLabel = "颜文",
                title = "趣味颜文字",
                columns = 3,
                batchSize = 21,
                items = listOf(
                    "(^_^)", "(*^▽^*)", "(｡♥‿♥｡)",
                    "(づ￣ ³￣)づ", "(っ˘ω˘ς)", "o(*￣▽￣*)ブ",
                    "(๑•̀ㅂ•́)و✧", "ヾ(◍°∇°◍)ﾉﾞ", "ヽ(✿ﾟ▽ﾟ)ノ",
                    "(T_T)", "(ಥ﹏ಥ)", "(>_<)",
                    "(⊙o⊙)", "Σ(っ °Д °;)っ", "¯\\_(ツ)_/¯",
                    "(¬_¬)", "(・∀・)", "(つД`)ノ",
                    "(*￣︶￣)", "(´･ω･`)", "(*/ω＼*)",
                    "QAQ", "Orz", "666",
                    "(≧∇≦)ﾉ", "(｡•̀ᴗ-)✧", "(づ｡◕‿‿◕｡)づ",
                    "٩(๑^o^๑)۶", "(ง •̀_•́)ง", "♪(´▽｀)",
                    "(；一_一)", "(=_=)", "(ﾟДﾟ≡ﾟдﾟ)",
                    "☆*:.｡.o(≧▽≦)o.｡.:*☆", "(๑＞ڡ＜)☆", "(●'◡'●)",
                ),
            ),
        )
    }
}
