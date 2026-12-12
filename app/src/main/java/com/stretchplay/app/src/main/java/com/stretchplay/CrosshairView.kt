package com.stretchplay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

class CrosshairView(context: Context) : View(context) {

    enum class Shape { DOT, PLUS, PLUS_GAP, CIRCLE, CIRCLE_DOT, X, T_SHAPE, BRACKETS }

    var shape = Shape.PLUS_GAP
    var size = 48f          // overall radius in dp
    var thickness = 3f      // stroke width in dp
    var gap = 8f            // center gap in dp
    var alpha = 220         // 0..255
    var color = Color.WHITE
    var offsetX = 0f
    var offsetY = 0f

    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val d = resources.displayMetrics.density

    init { setWillNotDraw(false) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f + offsetX * d
        val cy = height / 2f + offsetY * d
        val s = size * d
        val th = thickness * d
        val g = gap * d

        p.color = color
        p.alpha = alpha
        p.strokeWidth = th

        when (shape) {
            Shape.DOT -> {
                p.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, th * 1.5f, p)
            }
            Shape.PLUS -> {
                p.style = Paint.Style.STROKE
                canvas.drawLine(cx - s, cy, cx + s, cy, p)
                canvas.drawLine(cx, cy - s, cx, cy + s, p)
            }
            Shape.PLUS_GAP -> {
                p.style = Paint.Style.STROKE
                canvas.drawLine(cx - s, cy, cx - g, cy, p)
                canvas.drawLine(cx + g, cy, cx + s, cy, p)
                canvas.drawLine(cx, cy - s, cx, cy - g, p)
                canvas.drawLine(cx, cy + g, cx, cy + s, p)
            }
            Shape.CIRCLE -> {
                p.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy, s, p)
            }
            Shape.CIRCLE_DOT -> {
                p.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy, s, p)
                p.style = Paint.Style.FILL
                canvas.drawCircle(cx, cy, th * 1.5f, p)
            }
            Shape.X -> {
                p.style = Paint.Style.STROKE
                canvas.drawLine(cx - s, cy - s, cx + s, cy + s, p)
                canvas.drawLine(cx - s, cy + s, cx + s, cy - s, p)
            }
            Shape.T_SHAPE -> {
                p.style = Paint.Style.STROKE
                canvas.drawLine(cx - s, cy - s, cx + s, cy - s, p)
                canvas.drawLine(cx, cy - s, cx, cy + s, p)
            }
            Shape.BRACKETS -> {
                p.style = Paint.Style.STROKE
                val b = s * 0.35f
                canvas.drawLine(cx - s, cy - s, cx - s + b, cy - s, p)
                canvas.drawLine(cx - s, cy - s, cx - s, cy - s + b, p)
                canvas.drawLine(cx + s, cy - s, cx + s - b, cy - s, p)
                canvas.drawLine(cx + s, cy - s, cx + s, cy - s + b, p)
                canvas.drawLine(cx - s, cy + s, cx - s + b, cy + s, p)
                canvas.drawLine(cx - s, cy + s, cx - s, cy + s - b, p)
                canvas.drawLine(cx + s, cy + s, cx + s - b, cy + s, p)
                canvas.drawLine(cx + s, cy + s, cx + s, cy + s - b, p)
            }
        }
    }
}
