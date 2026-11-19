package com.flashvoice.ime

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 键盘顶部工具栏、候选栏与更多面板共享的矢量图标绘制工具。
 * 统一使用几何路径绘制与精确边界居中，保证深灰单色风格与视觉居中一致。
 */
object ImeIcons {

    enum class Icon {
        MORE_GRID,
        MIC,
        TRAD_SIMP,
        TRANSLATE,
        EMOJI_SMILE,
        SUN,
        MOON,
        RESIZE,
        GEAR,
        CHEVRON_DOWN,
        CHEVRON_UP,
        BACK_ARROW,
    }

    private val rect = RectF()
    private val path = Path()
    private val auxPath = Path()
    private val textBounds = Rect()

    fun draw(
        canvas: Canvas,
        icon: Icon,
        cx: Float,
        cy: Float,
        size: Float,
        strokePaint: Paint,
        textPaint: Paint? = null,
        label: String = "",
    ) {
        when (icon) {
            Icon.MORE_GRID -> drawFourSquares(canvas, cx, cy, size, strokePaint)
            Icon.MIC -> drawMic(canvas, cx, cy, size, strokePaint)
            Icon.SUN -> drawSun(canvas, cx, cy, size, strokePaint)
            Icon.MOON -> drawMoon(canvas, cx, cy, size, strokePaint)
            Icon.RESIZE -> drawResize(canvas, cx, cy, size, strokePaint)
            Icon.GEAR -> drawGear(canvas, cx, cy, size, strokePaint)
            Icon.CHEVRON_DOWN -> drawChevron(canvas, cx, cy, size, down = true, strokePaint)
            Icon.CHEVRON_UP -> drawChevron(canvas, cx, cy, size, down = false, strokePaint)
            Icon.BACK_ARROW -> drawBackArrow(canvas, cx, cy, size, strokePaint)
            Icon.TRANSLATE -> drawTranslate(canvas, cx, cy, size, strokePaint, textPaint)
            Icon.EMOJI_SMILE -> drawEmojiSmile(canvas, cx, cy, size, strokePaint)
            Icon.TRAD_SIMP -> {
                if (textPaint != null && label.isNotEmpty()) {
                    drawCenteredText(canvas, label, cx, cy, textPaint)
                }
            }
        }
    }

    fun drawCenteredText(canvas: Canvas, text: String, cx: Float, cy: Float, paint: Paint) {
        paint.getTextBounds(text, 0, text.length, textBounds)
        val prevAlign = paint.textAlign
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(
            text,
            cx - textBounds.exactCenterX(),
            cy - textBounds.exactCenterY(),
            paint,
        )
        paint.textAlign = prevAlign
    }

    private fun drawFourSquares(canvas: Canvas, cx: Float, cy: Float, size: Float, paint: Paint) {
        val outer = size * 0.40f
        val gap = size * 0.08f
        val r = size * 0.11f
        // 左上
        rect.set(cx - outer, cy - outer, cx - gap, cy - gap)
        canvas.drawRoundRect(rect, r, r, paint)
        // 右上
        rect.set(cx + gap, cy - outer, cx + outer, cy - gap)
        canvas.drawRoundRect(rect, r, r, paint)
        // 左下
        rect.set(cx - outer, cy + gap, cx - gap, cy + outer)
        canvas.drawRoundRect(rect, r, r, paint)
        // 右下
        rect.set(cx + gap, cy + gap, cx + outer, cy + outer)
        canvas.drawRoundRect(rect, r, r, paint)
    }

    private fun drawMic(canvas: Canvas, cx: Float, cy: Float, size: Float, paint: Paint) {
        val capW = size * 0.15f
        val capTop = cy - size * 0.42f
        val capBottom = cy + size * 0.08f
        rect.set(cx - capW, capTop, cx + capW, capBottom)
        canvas.drawRoundRect(rect, capW, capW, paint)

        val arcR = size * 0.27f
        val arcCy = cy - size * 0.07f
        rect.set(cx - arcR, arcCy - arcR, cx + arcR, arcCy + arcR)
        canvas.drawArc(rect, 0f, 180f, false, paint)

        val stemTop = arcCy + arcR
        val stemBottom = cy + size * 0.39f
        canvas.drawLine(cx, stemTop, cx, stemBottom, paint)
        canvas.drawLine(cx - size * 0.17f, stemBottom, cx + size * 0.17f, stemBottom, paint)
    }

    private fun drawSun(canvas: Canvas, cx: Float, cy: Float, size: Float, paint: Paint) {
        canvas.drawCircle(cx, cy, size * 0.19f, paint)
        val r1 = size * 0.30f
        val r2 = size * 0.43f
        for (i in 0 until 8) {
            val angle = i * PI / 4.0
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            canvas.drawLine(cx + r1 * cosA, cy + r1 * sinA, cx + r2 * cosA, cy + r2 * sinA, paint)
        }
    }

    private fun drawMoon(canvas: Canvas, cx: Float, cy: Float, size: Float, paint: Paint) {
        // 参考行业标准简洁弯月：外弧与右上偏移内凹弧于两处尖角精确交汇，圆润对称
        val rOuter = size * 0.38f
        val rInner = size * 0.307f
        val offset = size * 0.195f

        path.reset()
        rect.set(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter)
        path.arcTo(rect, 8f, 254f, false)

        val icx = cx + offset
        val icy = cy - offset
        rect.set(icx - rInner, icy - rInner, icx + rInner, icy + rInner)
        path.arcTo(rect, 216.1f, -162.2f, false)
        path.close()

        path.computeBounds(rect, true)
        path.offset(cx - rect.centerX(), cy - rect.centerY())
        canvas.drawPath(path, paint)
    }

    private fun drawResize(canvas: Canvas, cx: Float, cy: Float, size: Float, paint: Paint) {
        val d = size * 0.36f
        val inner = size * 0.09f
        val head = size * 0.20f
        // 右上箭头
        canvas.drawLine(cx + inner, cy - inner, cx + d, cy - d, paint)
        canvas.drawLine(cx + d - head, cy - d, cx + d, cy - d, paint)
        canvas.drawLine(cx + d, cy - d + head, cx + d, cy - d, paint)
        // 左下箭头
        canvas.drawLine(cx - inner, cy + inner, cx - d, cy + d, paint)
        canvas.drawLine(cx - d + head, cy + d, cx - d, cy + d, paint)
        canvas.drawLine(cx - d, cy + d - head, cx - d, cy + d, paint)
    }

    private fun drawGear(canvas: Canvas, cx: Float, cy: Float, size: Float, paint: Paint) {
        canvas.drawCircle(cx, cy, size * 0.13f, paint)
        path.reset()
        val teeth = 8
        val rInner = size * 0.28f
        val rOuter = size * 0.40f
        val step = (2.0 * PI / teeth)
        for (i in 0 until teeth) {
            val base = i * step
            val a1 = base - step * 0.22
            val a2 = base - step * 0.12
            val a3 = base + step * 0.12
            val a4 = base + step * 0.22
            val a5 = base + step * 0.50
            val p1x = cx + (rInner * cos(a1)).toFloat()
            val p1y = cy + (rInner * sin(a1)).toFloat()
            if (i == 0) path.moveTo(p1x, p1y) else path.lineTo(p1x, p1y)
            path.lineTo(cx + (rOuter * cos(a2)).toFloat(), cy + (rOuter * sin(a2)).toFloat())
            path.lineTo(cx + (rOuter * cos(a3)).toFloat(), cy + (rOuter * sin(a3)).toFloat())
            path.lineTo(cx + (rInner * cos(a4)).toFloat(), cy + (rInner * sin(a4)).toFloat())
            path.lineTo(cx + (rInner * cos(a5)).toFloat(), cy + (rInner * sin(a5)).toFloat())
        }
        path.close()
        canvas.drawPath(path, paint)
    }

    private fun drawChevron(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        down: Boolean,
        paint: Paint,
    ) {
        val dx = size * 0.34f
        val dy = size * 0.16f
        path.reset()
        if (down) {
            path.moveTo(cx - dx, cy - dy)
            path.lineTo(cx, cy + dy)
            path.lineTo(cx + dx, cy - dy)
        } else {
            path.moveTo(cx - dx, cy + dy)
            path.lineTo(cx, cy - dy)
            path.lineTo(cx + dx, cy + dy)
        }
        canvas.drawPath(path, paint)
    }

    private fun drawBackArrow(canvas: Canvas, cx: Float, cy: Float, size: Float, paint: Paint) {
        val halfW = size * 0.30f
        val head = size * 0.23f
        canvas.drawLine(cx - halfW, cy, cx + halfW, cy, paint)
        path.reset()
        path.moveTo(cx - halfW + head, cy - head)
        path.lineTo(cx - halfW, cy)
        path.lineTo(cx - halfW + head, cy + head)
        canvas.drawPath(path, paint)
    }

    private fun drawTranslate(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        strokePaint: Paint,
        textPaint: Paint?,
    ) {
        val tp = textPaint ?: Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokePaint.color
        }
        val prevSize = tp.textSize
        val prevStroke = strokePaint.strokeWidth
        tp.textSize = size * 0.48f
        drawCenteredText(canvas, "文", cx - size * 0.20f, cy - size * 0.18f, tp)
        drawCenteredText(canvas, "A", cx + size * 0.20f, cy + size * 0.20f, tp)
        tp.textSize = prevSize

        // 右上角与左下角转换弧形小箭头
        strokePaint.strokeWidth = prevStroke * 0.85f
        val arcR = size * 0.36f
        rect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        canvas.drawArc(rect, -68f, 44f, false, strokePaint)
        canvas.drawArc(rect, 112f, 44f, false, strokePaint)

        // 右上箭头尖端
        val tipX1 = cx + arcR * 0.90f
        val tipY1 = cy - arcR * 0.41f
        canvas.drawLine(tipX1 - size * 0.11f, tipY1 - size * 0.04f, tipX1, tipY1, strokePaint)
        canvas.drawLine(tipX1 + size * 0.02f, tipY1 - size * 0.11f, tipX1, tipY1, strokePaint)

        // 左下箭头尖端
        val tipX2 = cx - arcR * 0.90f
        val tipY2 = cy + arcR * 0.41f
        canvas.drawLine(tipX2 + size * 0.11f, tipY2 + size * 0.04f, tipX2, tipY2, strokePaint)
        canvas.drawLine(tipX2 - size * 0.02f, tipY2 + size * 0.11f, tipX2, tipY2, strokePaint)
        strokePaint.strokeWidth = prevStroke
    }

    private fun drawEmojiSmile(canvas: Canvas, cx: Float, cy: Float, size: Float, strokePaint: Paint) {
        val r = size * 0.40f
        canvas.drawCircle(cx, cy, r, strokePaint)

        val prevStyle = strokePaint.style
        strokePaint.style = Paint.Style.FILL
        val eyeOffsetX = size * 0.135f
        val eyeOffsetY = size * 0.08f
        val eyeR = size * 0.052f
        canvas.drawCircle(cx - eyeOffsetX, cy - eyeOffsetY, eyeR, strokePaint)
        canvas.drawCircle(cx + eyeOffsetX, cy - eyeOffsetY, eyeR, strokePaint)
        strokePaint.style = prevStyle

        val smileRx = size * 0.21f
        val smileTop = cy - size * 0.15f
        val smileBottom = cy + size * 0.22f
        rect.set(cx - smileRx, smileTop, cx + smileRx, smileBottom)
        canvas.drawArc(rect, 22f, 136f, false, strokePaint)
    }
}
