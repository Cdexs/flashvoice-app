package com.flashvoice.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View

/**
 * 灰色半透明键盘尺寸与位置调整覆盖面板（对齐用户附图交互规范）：
 * - 全区域半透明深灰蒙层，无蓝色边框虚线；
 * - 四条边正中绘制「两条平行短线」拖动把手：
 *   - 上边：调节键盘行高（整体增高/变矮）
 *   - 底边：调节键盘底部与屏幕底部空白高度（bottomPadDp）
 *   - 左边/右边：调节键盘左右边距缩进（调整宽度与左右边位置）
 * - 面板正中：圆形「移动」按钮（四向箭头，上下左右拖动整体位置）
 *   - 中间左侧「取消」按钮（撤销圆弧箭头），恢复调整前状态并关闭面板
 *   - 中间右侧「设置」按钮（对勾图标），应用保存当前尺寸和位置并关闭面板
 */
class ResizeOverlayView(context: Context) : View(context) {

    /** 拖动顶边，参数为自按下以来相对 Y 位移（向下为正，dp） */
    var onTopDragDeltaDp: ((deltaYDp: Float) -> Unit)? = null

    /** 拖动底边，参数为自按下以来相对 Y 位移（向下为正，dp） */
    var onBottomDragDeltaDp: ((deltaYDp: Float) -> Unit)? = null

    /** 拖动左边，参数为自按下以来相对 X 位移（向右为正，dp） */
    var onLeftDragDeltaDp: ((deltaXDp: Float) -> Unit)? = null

    /** 拖动右边，参数为自按下以来相对 X 位移（向右为正，dp） */
    var onRightDragDeltaDp: ((deltaXDp: Float) -> Unit)? = null

    /** 拖动中间移动按钮，参数为自按下以来相对位移（dp） */
    var onMoveDeltaDp: ((deltaXDp: Float, deltaYDp: Float) -> Unit)? = null

    /** 手指按下开始某个拖拽动作时通知服务保存当前快照作为起点 */
    var onDragStart: (() -> Unit)? = null

    /** 点击左侧取消按钮 */
    var onCancel: (() -> Unit)? = null

    /** 点击右侧设置按钮 */
    var onConfirm: (() -> Unit)? = null

    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(182, 56, 58, 63)
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E6E8ED")
        style = Paint.Style.STROKE
        strokeWidth = dpF(2.0f)
        strokeCap = Paint.Cap.ROUND
    }
    private val activeHandlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dpF(2.4f)
        strokeCap = Paint.Cap.ROUND
    }
    private val moveCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 132, 136, 142)
    }
    private val moveCirclePressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(240, 152, 156, 164)
    }
    private val whiteFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val whiteStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = dpF(3.2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = spF(13f)
        typeface = Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val path = Path()

    private var activeTarget = TARGET_NONE
    private var startRawX = 0f
    private var startRawY = 0f

    // 三个中心操作区坐标（在绘制与点击检测间共享）
    private var centerCy = 0f
    private var iconCy = 0f
    private var cancelCx = 0f
    private var moveCx = 0f
    private var confirmCx = 0f

    fun applyTheme(@Suppress("UNUSED_PARAMETER") p: ImeTheme.Palette) {
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // 1. 灰色半透明背景面板
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, dpF(6f), dpF(6f), overlayPaint)

        // 2. 四条边正中绘制两条平行短线拖动把手
        drawEdgeHandles(canvas, w, h)

        // 3. 中央三个功能控件：取消 | 移动 | 设置
        val spread = (w * 0.27f).coerceIn(dpF(74f), dpF(112f))
        moveCx = w / 2f
        cancelCx = moveCx - spread
        confirmCx = moveCx + spread
        centerCy = h / 2f
        iconCy = centerCy - dpF(8f)
        val labelY = iconCy + dpF(40f)

        // 3.1 左侧：取消（左旋撤销圆弧箭头 + 文案）
        drawCancelIcon(canvas, cancelCx, iconCy, dpF(14f))
        canvas.drawText("取消", cancelCx, labelY, labelPaint)

        // 3.2 中间：移动（圆圈 + 中央圆点与四向小箭头 + 文案）
        val moveRadius = dpF(27f)
        canvas.drawCircle(
            moveCx,
            iconCy,
            moveRadius,
            if (activeTarget == TARGET_MOVE) moveCirclePressedPaint else moveCirclePaint,
        )
        drawFourWayArrows(canvas, moveCx, iconCy)
        canvas.drawText("移动", moveCx, labelY, labelPaint)

        // 3.3 右侧：设置（白色对勾 + 文案）
        drawCheckIcon(canvas, confirmCx, iconCy, dpF(14f))
        canvas.drawText("设置", confirmCx, labelY, labelPaint)
    }

    private fun drawEdgeHandles(canvas: Canvas, w: Float, h: Float) {
        val len = dpF(26f)
        val halfLen = len / 2f
        val gap = dpF(4.2f)
        val inset = dpF(7f)

        // 顶边（两条水平线）
        val topPaint = if (activeTarget == TARGET_TOP) activeHandlePaint else handlePaint
        canvas.drawLine(w / 2f - halfLen, inset, w / 2f + halfLen, inset, topPaint)
        canvas.drawLine(w / 2f - halfLen, inset + gap, w / 2f + halfLen, inset + gap, topPaint)

        // 底边（两条水平线）
        val botPaint = if (activeTarget == TARGET_BOTTOM) activeHandlePaint else handlePaint
        canvas.drawLine(w / 2f - halfLen, h - inset - gap, w / 2f + halfLen, h - inset - gap, botPaint)
        canvas.drawLine(w / 2f - halfLen, h - inset, w / 2f + halfLen, h - inset, botPaint)

        // 左边（两条垂直线）
        val leftPaint = if (activeTarget == TARGET_LEFT) activeHandlePaint else handlePaint
        canvas.drawLine(inset, h / 2f - halfLen, inset, h / 2f + halfLen, leftPaint)
        canvas.drawLine(inset + gap, h / 2f - halfLen, inset + gap, h / 2f + halfLen, leftPaint)

        // 右边（两条垂直线）
        val rightPaint = if (activeTarget == TARGET_RIGHT) activeHandlePaint else handlePaint
        canvas.drawLine(w - inset - gap, h / 2f - halfLen, w - inset - gap, h / 2f + halfLen, rightPaint)
        canvas.drawLine(w - inset, h / 2f - halfLen, w - inset, h / 2f + halfLen, rightPaint)
    }

    private fun drawCancelIcon(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        rect.set(cx - r, cy - r, cx + r, cy + r)
        path.reset()
        path.arcTo(rect, 195f, 255f, false)
        canvas.drawPath(path, whiteStrokePaint)

        // 弧线起点箭头（指向左上/左方）
        val head = dpF(7f)
        val ax = cx - r * 0.94f
        val ay = cy - r * 0.25f
        path.reset()
        path.moveTo(ax - dpF(1f), ay - head)
        path.lineTo(ax, ay + dpF(1f))
        path.lineTo(ax + head, ay - dpF(0.5f))
        canvas.drawPath(path, whiteStrokePaint)
    }

    private fun drawFourWayArrows(canvas: Canvas, cx: Float, cy: Float) {
        // 中央实心圆点
        canvas.drawCircle(cx, cy, dpF(4.2f), whiteFillPaint)
        val dist = dpF(12.5f)
        val halfBase = dpF(4.6f)
        val tipH = dpF(5.5f)

        // 上三角
        path.reset()
        path.moveTo(cx, cy - dist - tipH)
        path.lineTo(cx - halfBase, cy - dist)
        path.lineTo(cx + halfBase, cy - dist)
        path.close()
        canvas.drawPath(path, whiteFillPaint)

        // 下三角
        path.reset()
        path.moveTo(cx, cy + dist + tipH)
        path.lineTo(cx - halfBase, cy + dist)
        path.lineTo(cx + halfBase, cy + dist)
        path.close()
        canvas.drawPath(path, whiteFillPaint)

        // 左三角
        path.reset()
        path.moveTo(cx - dist - tipH, cy)
        path.lineTo(cx - dist, cy - halfBase)
        path.lineTo(cx - dist, cy + halfBase)
        path.close()
        canvas.drawPath(path, whiteFillPaint)

        // 右三角
        path.reset()
        path.moveTo(cx + dist + tipH, cy)
        path.lineTo(cx + dist, cy - halfBase)
        path.lineTo(cx + dist, cy + halfBase)
        path.close()
        canvas.drawPath(path, whiteFillPaint)
    }

    private fun drawCheckIcon(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        path.reset()
        path.moveTo(cx - r * 0.9f, cy + r * 0.05f)
        path.lineTo(cx - r * 0.2f, cy + r * 0.72f)
        path.lineTo(cx + r * 0.95f, cy - r * 0.65f)
        canvas.drawPath(path, whiteStrokePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.x
                val y = event.y
                activeTarget = hitTestTarget(x, y)
                startRawX = event.rawX
                startRawY = event.rawY
                if (activeTarget in TARGET_TOP..TARGET_MOVE) {
                    onDragStart?.invoke()
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val density = resources.displayMetrics.density
                val dxDp = (event.rawX - startRawX) / density
                val dyDp = (event.rawY - startRawY) / density
                when (activeTarget) {
                    TARGET_TOP -> onTopDragDeltaDp?.invoke(dyDp)
                    TARGET_BOTTOM -> onBottomDragDeltaDp?.invoke(dyDp)
                    TARGET_LEFT -> onLeftDragDeltaDp?.invoke(dxDp)
                    TARGET_RIGHT -> onRightDragDeltaDp?.invoke(dxDp)
                    TARGET_MOVE -> onMoveDeltaDp?.invoke(dxDp, dyDp)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val target = activeTarget
                activeTarget = TARGET_NONE
                invalidate()
                if (target == TARGET_CANCEL && isNear(event.x, event.y, cancelCx, centerCy, dpF(42f))) {
                    onCancel?.invoke()
                } else if (target == TARGET_CONFIRM && isNear(event.x, event.y, confirmCx, centerCy, dpF(42f))) {
                    onConfirm?.invoke()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                activeTarget = TARGET_NONE
                invalidate()
                return true
            }
        }
        return true
    }

    private fun hitTestTarget(x: Float, y: Float): Int {
        // 优先匹配中间按钮与边缘把手
        val btnRadius = dpF(36f)
        if (isNear(x, y, cancelCx, centerCy, btnRadius)) return TARGET_CANCEL
        if (isNear(x, y, confirmCx, centerCy, btnRadius)) return TARGET_CONFIRM
        if (isNear(x, y, moveCx, centerCy, btnRadius)) return TARGET_MOVE

        val edgeThickness = dpF(30f)
        val halfHandleZone = dpF(48f)
        val cx = width / 2f
        val cy = height / 2f

        if (y <= edgeThickness && kotlin.math.abs(x - cx) <= halfHandleZone) return TARGET_TOP
        if (y >= height - edgeThickness && kotlin.math.abs(x - cx) <= halfHandleZone) return TARGET_BOTTOM
        if (x <= edgeThickness && kotlin.math.abs(y - cy) <= halfHandleZone) return TARGET_LEFT
        if (x >= width - edgeThickness && kotlin.math.abs(y - cy) <= halfHandleZone) return TARGET_RIGHT

        // 四角或边缘余下区域容错落入对应边
        if (y <= edgeThickness) return TARGET_TOP
        if (y >= height - edgeThickness) return TARGET_BOTTOM
        if (x <= edgeThickness) return TARGET_LEFT
        if (x >= width - edgeThickness) return TARGET_RIGHT
        return TARGET_NONE
    }

    private fun isNear(x: Float, y: Float, cx: Float, cy: Float, radius: Float): Boolean {
        val dx = x - cx
        val dy = y - cy
        return dx * dx + dy * dy <= radius * radius
    }

    private fun dpF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun spF(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    private companion object {
        const val TARGET_NONE = 0
        const val TARGET_TOP = 1
        const val TARGET_BOTTOM = 2
        const val TARGET_LEFT = 3
        const val TARGET_RIGHT = 4
        const val TARGET_MOVE = 5
        const val TARGET_CANCEL = 6
        const val TARGET_CONFIRM = 7
    }
}
