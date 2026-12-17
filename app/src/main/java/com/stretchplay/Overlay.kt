package com.stretchplay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.Gravity
import android.graphics.Typeface
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.max

/** Preference keys for crosshair and HUD. */
object K {
    const val CROSS_ON = "cross_on"
    const val SHAPE = "shape"
    const val SIZE = "size"
    const val THICK = "thick"
    const val GAP = "gap"
    const val ALPHA = "alpha"
    const val COLOR = "color"
    const val OFFX = "offx"
    const val OFFY = "offy"
    const val HUD_ON = "hud_on"
    const val H_FPS = "h_fps"
    const val H_BATT = "h_batt"
    const val H_BATP = "h_batp"
    const val H_CUR = "h_cur"
    const val H_RAM = "h_ram"
    const val H_CPUT = "h_cput"
    const val H_GPUT = "h_gput"
    const val H_FREQ = "h_freq"
    const val H_CLOCK = "h_clock"
    const val HUD_POS = "hud_pos"
    const val GEAR_POS = "gear_pos"
    const val GEAR_X = "gear_x"
    const val GEAR_Y = "gear_y"
    const val HUD_BG_ALPHA = "hud_bg_alpha"
    const val HUD_TEXT_COLOR = "hud_text_color"
    const val HUD_X = "hud_x"
    const val HUD_Y = "hud_y"
    const val HUD_SCREEN_W = "hud_screen_w"
    const val HUD_SCREEN_H = "hud_screen_h"
    const val QUICK = "quick"
}

class OverlayPrefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("overlay", Context.MODE_PRIVATE)
    fun int(k: String, d: Int) = p.getInt(k, d)
    fun bool(k: String, d: Boolean) = p.getBoolean(k, d)
    fun set(k: String, v: Int) = p.edit().putInt(k, v).apply()
    fun set(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()
}

/** Crosshair drawn above the game picture. It never takes touches. */
class CrosshairView(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var on = false
    private var shape = 2
    private var r = 0f
    private var t = 0f
    private var g = 0f
    private var alphaPct = 100
    private var color = OverlayUi.DEFAULT_COLOR
    private var ox = 0f
    private var oy = 0f

    fun apply(p: OverlayPrefs) {
        val d = resources.displayMetrics.density
        on = p.bool(K.CROSS_ON, false)
        shape = p.int(K.SHAPE, 2)
        r = p.int(K.SIZE, 18) * d
        t = p.int(K.THICK, 2) * d
        g = p.int(K.GAP, 4) * d
        alphaPct = p.int(K.ALPHA, 100)
        color = p.int(K.COLOR, OverlayUi.DEFAULT_COLOR)
        ox = p.int(K.OFFX, 0) * d
        oy = p.int(K.OFFY, 0) * d
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        if (!on) return
        val cx = width / 2f + ox
        val cy = height / 2f + oy
        val a = alphaPct * 255 / 100
        val extra = resources.displayMetrics.density * 1.2f
        paint.color = (Color.BLACK and 0x00FFFFFF) or ((a * 6 / 10) shl 24)
        drawShape(c, cx, cy, extra)
        paint.color = (color and 0x00FFFFFF) or (a shl 24)
        drawShape(c, cx, cy, 0f)
    }

    private fun drawShape(c: Canvas, cx: Float, cy: Float, extra: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = t + extra * 2
        paint.strokeCap = Paint.Cap.BUTT
        when (shape) {
            0 -> {
                paint.style = Paint.Style.FILL
                c.drawCircle(cx, cy, max(t * 1.2f, r / 5f) + extra, paint)
            }
            1 -> {
                c.drawLine(cx - r, cy, cx + r, cy, paint)
                c.drawLine(cx, cy - r, cx, cy + r, paint)
            }
            2 -> {
                c.drawLine(cx - r, cy, cx - g, cy, paint)
                c.drawLine(cx + g, cy, cx + r, cy, paint)
                c.drawLine(cx, cy - r, cx, cy - g, paint)
                c.drawLine(cx, cy + g, cx, cy + r, paint)
            }
            3 -> c.drawCircle(cx, cy, r, paint)
            4 -> {
                c.drawCircle(cx, cy, r, paint)
                paint.style = Paint.Style.FILL
                c.drawCircle(cx, cy, max(t, 1.5f * resources.displayMetrics.density) + extra, paint)
            }
            5 -> {
                val d = r * 0.7071f
                val gd = g * 0.7071f
                c.drawLine(cx - d, cy - d, cx - gd, cy - gd, paint)
                c.drawLine(cx + gd, cy - gd, cx + d, cy - d, paint)
                c.drawLine(cx - d, cy + d, cx - gd, cy + gd, paint)
                c.drawLine(cx + gd, cy + gd, cx + d, cy + d, paint)
            }
            6 -> {
                c.drawLine(cx - r, cy, cx - g, cy, paint)
                c.drawLine(cx + g, cy, cx + r, cy, paint)
                c.drawLine(cx, cy + g, cx, cy + r, paint)
            }
            else -> {
                val leg = r * 0.5f
                for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
                    c.drawLine(cx + sx * r, cy + sy * r, cx + sx * (r - leg), cy + sy * r, paint)
                    c.drawLine(cx + sx * r, cy + sy * r, cx + sx * r, cy + sy * (r - leg), paint)
                }
            }
        }
    }
}

/** Crosshair + HUD controls, shared by the main menu and the in-game panel. */
object OverlayUi {
    val DEFAULT_COLOR = 0xFF00FF66.toInt()
    private val SHAPES = listOf("DOT", "PLUS", "SPLIT", "RING", "RING+DOT", "X", "T", "BRACKET")
    private val SWATCHES = intArrayOf(
        0xFFFFFFFF.toInt(), 0xFFFF2D2D.toInt(), 0xFF00FF66.toInt(), 0xFF00E5FF.toInt(),
        0xFFFF2E88.toInt(), 0xFFFFE600.toInt(), 0xFFFF8A00.toInt(),
    )

    fun controls(ctx: Context, p: OverlayPrefs, onChange: () -> Unit): LinearLayout {
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        fun sub(text: String) = W.label(ctx, text)

        val crosshairPanel = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        crosshairPanel.addView(W.toggle(ctx, L.t("show"), p.bool(K.CROSS_ON, false)) { p.set(K.CROSS_ON, it); onChange() },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        crosshairPanel.addView(sub(L.t("shape")))
        crosshairPanel.addView(W.group(ctx, SHAPES, p.int(K.SHAPE, 2)) { p.set(K.SHAPE, it); onChange() })
        crosshairPanel.addView(W.slider(ctx, L.t("size"), 4, 80, p.int(K.SIZE, 18), "dp") { p.set(K.SIZE, it); onChange() })
        crosshairPanel.addView(W.slider(ctx, L.t("thick"), 1, 10, p.int(K.THICK, 2), "dp") { p.set(K.THICK, it); onChange() })
        crosshairPanel.addView(W.slider(ctx, L.t("gap"), 0, 40, p.int(K.GAP, 4), "dp") { p.set(K.GAP, it); onChange() })
        crosshairPanel.addView(W.slider(ctx, L.t("opacity"), 10, 100, p.int(K.ALPHA, 100), "%") { p.set(K.ALPHA, it); onChange() })
        crosshairPanel.addView(W.slider(ctx, L.t("offx"), -150, 150, p.int(K.OFFX, 0), "") { p.set(K.OFFX, it); onChange() })
        crosshairPanel.addView(W.slider(ctx, L.t("offy"), -150, 150, p.int(K.OFFY, 0), "") { p.set(K.OFFY, it); onChange() })

        // ---- colour ----
        crosshairPanel.addView(sub(L.t("color")))
        val swatches = ArrayList<View>()
        fun styleSwatches() {
            val cur = p.int(K.COLOR, DEFAULT_COLOR)
            swatches.forEachIndexed { i, v ->
                val sel = SWATCHES[i] == cur
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(SWATCHES[i])
                    setStroke(ctx.dp(if (sel) 3 else 1), if (sel) Color.WHITE else C.STROKE)
                }
            }
        }
        val swRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        SWATCHES.forEachIndexed { i, col ->
            val v = View(ctx)
            v.setOnClickListener { p.set(K.COLOR, col); styleSwatches(); onChange() }
            swatches.add(v)
            swRow.addView(v, LinearLayout.LayoutParams(ctx.dp(32), ctx.dp(32)).apply { setMargins(0, 0, ctx.dp(10), 0) })
        }
        styleSwatches()
        crosshairPanel.addView(swRow)
        val hsv = FloatArray(3)
        Color.colorToHSV(p.int(K.COLOR, DEFAULT_COLOR), hsv)
        crosshairPanel.addView(W.slider(ctx, L.t("hue"), 0, 360, hsv[0].toInt(), "°") { h ->
            p.set(K.COLOR, Color.HSVToColor(floatArrayOf(h.toFloat(), 1f, 1f)))
            styleSwatches()
            onChange()
        })

        box.addView(collapsible(ctx, "CROSSHAIR", crosshairPanel))

        val hudPanel = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        hudPanel.addView(W.toggle(ctx, L.t("show"), p.bool(K.HUD_ON, false)) { p.set(K.HUD_ON, it); onChange() },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        hudPanel.addView(W.slider(ctx, L.t("hud_bg_opacity"), 0, 100, p.int(K.HUD_BG_ALPHA, 53), "%") { p.set(K.HUD_BG_ALPHA, it); onChange() })
        hudPanel.addView(sub(L.t("hud_text_color")))
        val hudSwatches = intArrayOf(0xFFFFFFFF.toInt(), 0xFFFF2D2D.toInt(), 0xFF00FF66.toInt(), 0xFF00E5FF.toInt(), 0xFFFF2E88.toInt(), 0xFFFFE600.toInt(), 0xFFFF8A00.toInt())
        val hudSwatchViews = ArrayList<View>()
        fun styleHudSwatches() {
            val cur = p.int(K.HUD_TEXT_COLOR, Color.WHITE)
            hudSwatchViews.forEachIndexed { i, v ->
                val sel = hudSwatches[i] == cur
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(hudSwatches[i])
                    setStroke(ctx.dp(if (sel) 3 else 1), if (sel) Color.WHITE else C.STROKE)
                }
            }
        }
        val hudSwatchRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        hudSwatches.forEach { col ->
            val v = View(ctx)
            v.setOnClickListener { p.set(K.HUD_TEXT_COLOR, col); styleHudSwatches(); onChange() }
            hudSwatchViews.add(v)
            hudSwatchRow.addView(v, LinearLayout.LayoutParams(ctx.dp(32), ctx.dp(32)).apply { setMargins(0, 0, ctx.dp(10), 0) })
        }
        styleHudSwatches()
        hudPanel.addView(hudSwatchRow)
        val items = listOf(
            K.H_FPS to "h_fps", K.H_BATT to "h_batt", K.H_BATP to "h_batp", K.H_CUR to "h_cur",
            K.H_RAM to "h_ram", K.H_CPUT to "h_cput", K.H_GPUT to "h_gput", K.H_FREQ to "h_freq", K.H_CLOCK to "h_clock",
        )
        val defaults = setOf(K.H_FPS, K.H_BATT, K.H_BATP, K.H_CPUT)
        hudPanel.addView(Space(ctx, 8))
        hudPanel.addView(W.grid(ctx, items.map { (key, label) ->
            W.toggle(ctx, L.t(label), p.bool(key, key in defaults)) { p.set(key, it); onChange() }
        }, 2))
        val corners = listOf(L.t("tl"), L.t("tr"), L.t("bl"), L.t("br"))
        hudPanel.addView(sub(L.t("hud_pos")))
        hudPanel.addView(W.group(ctx, corners, p.int(K.HUD_POS, 0)) {
            p.set(K.HUD_POS, it)
            p.set(K.HUD_X, -1)
            p.set(K.HUD_Y, -1)
            onChange()
        })
        hudPanel.addView(W.label(ctx, L.t("hud_drag_hint")).apply { textSize = 10f })
        hudPanel.addView(W.chip(ctx, L.t("hud_reset")) {
            p.set(K.HUD_X, -1)
            p.set(K.HUD_Y, -1)
            onChange()
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        hudPanel.addView(sub(L.t("gear_pos")))
        hudPanel.addView(W.group(ctx, corners, p.int(K.GEAR_POS, 1)) {
            p.set(K.GEAR_POS, it)
            p.set(K.GEAR_X, -1)
            p.set(K.GEAR_Y, -1)
            onChange()
        })
        hudPanel.addView(Space(ctx, 10))
        hudPanel.addView(W.toggle(ctx, L.t("quick"), p.bool(K.QUICK, true)) { p.set(K.QUICK, it); onChange() },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        box.addView(collapsible(ctx, "HUD · SYSTEM INFO", hudPanel))
        return box
    }


    private fun collapsible(ctx: Context, title: String, content: LinearLayout): LinearLayout {
        val arrow = TextView(ctx).apply {
            text = "▼"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF17152F.toInt())
            gravity = Gravity.CENTER
        }
        val heading = TextView(ctx).apply {
            text = title
            textSize = 13f
            letterSpacing = 0.10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(0xFF17152F.toInt())
            gravity = Gravity.CENTER_VERTICAL
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(18), 0, ctx.dp(14), 0)
            background = GradientDrawable().apply {
                setColor(0xFFE4E3FF.toInt())
                cornerRadius = ctx.dp(16).toFloat()
            }
            addView(heading, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(arrow, LinearLayout.LayoutParams(ctx.dp(32), WRAP_CONTENT))
            minimumHeight = ctx.dp(52)
            isClickable = true
            isFocusable = true
        }
        content.visibility = View.GONE
        content.setPadding(0, ctx.dp(8), 0, 0)
        header.setOnClickListener {
            val expanded = content.visibility != View.VISIBLE
            content.visibility = if (expanded) View.VISIBLE else View.GONE
            arrow.text = if (expanded) "▲" else "▼"
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(content, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            setPadding(0, ctx.dp(6), 0, ctx.dp(8))
        }
    }

    @Suppress("FunctionName")
    private fun Space(ctx: Context, dp: Int) = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, ctx.dp(dp))
    }
}
