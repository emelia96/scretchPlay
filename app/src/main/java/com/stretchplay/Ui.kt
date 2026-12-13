package com.stretchplay

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.roundToInt

/** Gaming palette. */
object C {
    val BG = 0xFF070B14.toInt()
    val CARD = 0xFF0F1626.toInt()
    val FIELD = 0xFF0B1120.toInt()
    val STROKE = 0xFF1E2A42.toInt()
    val TEXT = 0xFFE6EDF7.toInt()
    val SUB = 0xFF7B8BA6.toInt()
    val ACCENT = 0xFF00E5FF.toInt()
    val ACCENT_DARK = 0xFF0091EA.toInt()
    val ACCENT2 = 0xFFFF2E88.toInt()
    val OK = 0xFF39FF88.toInt()
    val WARN = 0xFFFFC93C.toInt()
    val DANGER = 0xFFFF4D6A.toInt()
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

/** Rounded rectangle; radius and stroke width are in dp. */
fun Context.shape(color: Int, radiusDp: Int, stroke: Int? = null, strokeDp: Int = 1) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radiusDp).toFloat()
    if (stroke != null) setStroke(dp(strokeDp), stroke)
}

/** Panel with two cut (angled) corners, like a sci-fi HUD plate. */
class CutDrawable(
    private val fill: Int,
    private val stroke: Int,
    private val cut: Float,
    private val strokeW: Float,
    private val endFill: Int? = null,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun draw(c: Canvas) {
        val r = RectF(bounds)
        r.inset(strokeW / 2f, strokeW / 2f)
        path.reset()
        path.moveTo(r.left + cut, r.top)
        path.lineTo(r.right, r.top)
        path.lineTo(r.right, r.bottom - cut)
        path.lineTo(r.right - cut, r.bottom)
        path.lineTo(r.left, r.bottom)
        path.lineTo(r.left, r.top + cut)
        path.close()
        paint.style = Paint.Style.FILL
        paint.shader = if (endFill != null) LinearGradient(r.left, 0f, r.right, 0f, fill, endFill, Shader.TileMode.CLAMP) else null
        paint.color = fill
        c.drawPath(path, paint)
        paint.shader = null
        if (strokeW > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = strokeW
            paint.color = stroke
            c.drawPath(path, paint)
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Dark gradient with a faint cyan grid and a magenta glow in the corner. */
class GridDrawable(private val step: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        paint.shader = LinearGradient(0f, 0f, 0f, h, 0xFF070B14.toInt(), 0xFF0C1330.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = RadialGradient(w, 0f, w * 0.9f, intArrayOf(0x33FF2E88, 0x00FF2E88), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        paint.color = 0x1000E5FF
        var x = 0f
        while (x <= w) { c.drawLine(x, 0f, x, h, paint); x += step }
        var y = 0f
        while (y <= h) { c.drawLine(0f, y, w, y, paint); y += step }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.OPAQUE
}

/** Reusable widgets in the gaming style. */
object W {
    fun label(ctx: Context, text: String) = TextView(ctx).apply {
        this.text = text
        textSize = 11f
        letterSpacing = 0.2f
        typeface = Typeface.MONOSPACE
        setTextColor(C.SUB)
        setPadding(0, ctx.dp(12), 0, ctx.dp(8))
    }

    fun style(ctx: Context, v: TextView, selected: Boolean) {
        v.setTextColor(if (selected) C.ACCENT else C.SUB)
        v.background = if (selected) ctx.shape(withAlpha(C.ACCENT, 0x26), 10, C.ACCENT, 2)
        else ctx.shape(C.FIELD, 10, C.STROKE)
    }

    fun chip(ctx: Context, text: String, onClick: (TextView) -> Unit): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 13f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(ctx.dp(16), ctx.dp(9), ctx.dp(16), ctx.dp(9))
        style(ctx, this, false)
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick(this)
        }
    }

    /** Single-choice chip row (scrolls horizontally). */
    fun group(ctx: Context, labels: List<String>, selected: Int, onSelect: (Int) -> Unit): View {
        val chips = ArrayList<TextView>()
        val row = LinearLayout(ctx)
        labels.forEachIndexed { i, l ->
            val c = chip(ctx, l) {
                chips.forEachIndexed { j, v -> style(ctx, v, j == i) }
                onSelect(i)
            }
            chips.add(c)
            style(ctx, c, i == selected)
            row.addView(c)
            row.addView(View(ctx), LinearLayout.LayoutParams(ctx.dp(8), 1))
        }
        return HorizontalScrollView(ctx).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row)
        }
    }

    fun toggle(ctx: Context, text: String, initial: Boolean, onChange: (Boolean) -> Unit): TextView {
        var on = initial
        val v = chip(ctx, text) { t ->
            on = !on
            style(ctx, t, on)
            onChange(on)
        }
        style(ctx, v, on)
        return v
    }

    /** Lays views out in rows of [perRow] equal-width cells. */
    fun grid(ctx: Context, views: List<View>, perRow: Int): LinearLayout {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        views.chunked(perRow).forEach { rowViews ->
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            rowViews.forEach {
                row.addView(it, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { setMargins(0, 0, ctx.dp(8), ctx.dp(8)) })
            }
            repeat(perRow - rowViews.size) { row.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f)) }
            box.addView(row)
        }
        return box
    }

    fun slider(ctx: Context, title: String, lo: Int, hi: Int, value: Int, unit: String, onChange: (Int) -> Unit): LinearLayout {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, ctx.dp(10), 0, 0)
        }
        val name = TextView(ctx).apply {
            text = title
            textSize = 11f
            letterSpacing = 0.2f
            typeface = Typeface.MONOSPACE
            setTextColor(C.SUB)
        }
        val num = TextView(ctx).apply {
            textSize = 12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(C.ACCENT)
            text = "$value$unit"
        }
        head.addView(name, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        head.addView(num)
        val sb = SeekBar(ctx)
        sb.max = hi - lo
        sb.progress = value - lo
        val tint = ColorStateList.valueOf(C.ACCENT)
        sb.progressTintList = tint
        sb.thumbTintList = tint
        sb.progressBackgroundTintList = ColorStateList.valueOf(C.STROKE)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = p + lo
                num.text = "$v$unit"
                if (fromUser) onChange(v)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(head)
        box.addView(sb, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return box
    }

    /** Button with cut corners, optional gradient. */
    fun cutButton(
        ctx: Context, text: String, fill: Int, stroke: Int, fg: Int, endFill: Int? = null,
        onClick: (TextView) -> Unit,
    ): TextView = TextView(ctx).apply {
        this.text = text
        textSize = 14f
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        letterSpacing = 0.12f
        gravity = Gravity.CENTER
        setTextColor(fg)
        setPadding(ctx.dp(16), ctx.dp(14), ctx.dp(16), ctx.dp(14))
        background = CutDrawable(fill, stroke, ctx.dp(10).toFloat(), ctx.dp(1).toFloat(), endFill)
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick(this)
        }
    }
}
