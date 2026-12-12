package com.stretchplay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.SystemClock
import android.view.View
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HudView(context: Context) : View(context) {

    var showFps = true
    var showBattTemp = true
    var showBatt = true
    var showRam = true
    var showClock = true

    var offsetX = 0f
    var offsetY = 0f

    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 11f * resources.displayMetrics.scaledDensity
        typeface = Typeface.MONOSPACE
        setShadowLayer(4f, 0f, 0f, Color.BLACK)
    }
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private var lastFrames = 0L
    private var lastFpsTs = 0L
    private var fps = 0

    init { 
        setWillNotDraw(false)
        setBackgroundColor(0x33000000)
    }

    fun onFrame() {
        lastFrames++
        val now = SystemClock.elapsedRealtime()
        if (lastFpsTs == 0L) lastFpsTs = now
        if (now - lastFpsTs >= 1000) {
            fps = lastFrames.toInt()
            lastFrames = 0
            lastFpsTs = now
            postInvalidateOnAnimation()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.translate(offsetX, offsetY)

        val ctx = context
        val lines = mutableListOf<String>()
        if (showFps) lines += "FPS $fps"
        if (showBatt) {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val lvl = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            lines += "BAT $lvl%"
        }
        if (showBattTemp) {
            val t = readBatteryTemp()
            if (t != null) lines += "TEMP %.1f°C".format(t)
        }
        if (showRam) {
            val r = readRam()
            if (r != null) lines += "RAM %d/%dM".format(r.first, r.second)
        }
        if (showClock) lines += clock.format(Date())

        var y = 20f * resources.displayMetrics.scaledDensity
        val x = 12f * resources.displayMetrics.density
        for (line in lines) {
            canvas.drawText(line, x, y, p)
            y += p.textSize + 6f
        }
        if (showFps) postInvalidateOnAnimation()
    }

    private fun readBatteryTemp(): Float? = try {
        val f = File("/sys/class/power_supply/battery/temp")
        if (f.exists()) f.readText().trim().toInt() / 10f else null
    } catch (_: Throwable) { null }

    private fun readRam(): Pair<Int, Int>? = try {
        val lines = File("/proc/meminfo").readLines()
        val total = lines.first { it.startsWith("MemTotal") }.split(Regex("\\s+"))[1].toLong() / 1024
        val avail = lines.first { it.startsWith("MemAvailable") }.split(Regex("\\s+"))[1].toLong() / 1024
        ((total - avail).toInt()) to total.toInt()
    } catch (_: Throwable) { null }
}
