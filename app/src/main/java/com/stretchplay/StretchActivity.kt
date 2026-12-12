package com.stretchplay

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Color
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.topjohnwu.superuser.ipc.RootService
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

class StretchActivity : Activity(), SurfaceHolder.Callback {

    private val worker = Executors.newSingleThreadExecutor()
    private val scale = Matrix()
    private lateinit var component: String
    private var vw = 0
    private var vh = 0
    private var dpi = 0
    private var rate = 60
    private var engine = "shizuku"

    @Volatile private var service: IBinder? = null
    @Volatile private var displayId = -1
    private var holderReady: SurfaceHolder? = null
    private var starting = false
    private var failed = false
    private var lastBack = 0L

    private lateinit var crosshair: CrosshairView
    private lateinit var hud: HudView
    private lateinit var settingsPanel: LinearLayout
    private lateinit var gearBtn: TextView
    private var settingsOpen = false

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, StretchService::class.java.name))
            .daemon(false).processNameSuffix("display")
            .debuggable(BuildConfig.DEBUG).version(BuildConfig.VERSION_CODE)
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.pingBinder()) { fail("Could not connect to service."); return }
            service = binder; tryStart()
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            if (!isFinishing) fail("Service stopped.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        component = intent.getStringExtra(EXTRA_COMPONENT) ?: run { finish(); return }
        vw = intent.getIntExtra(EXTRA_WIDTH, 1440)
        vh = intent.getIntExtra(EXTRA_HEIGHT, 1080)
        dpi = intent.getIntExtra(EXTRA_DPI, 320)
        rate = intent.getIntExtra(EXTRA_RATE, 60)
        engine = intent.getStringExtra(EXTRA_ENGINE) ?: "shizuku"

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        requestPanelRate()

        val root = FrameLayout(this)

        val surface = SurfaceView(this)
        surface.holder.setFixedSize(vw, vh)
        surface.holder.addCallback(this)
        surface.setOnTouchListener { v, ev -> forward(ev, v.width, v.height); true }
        root.addView(surface, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        crosshair = CrosshairView(this)
        root.addView(crosshair, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        hud = HudView(this)
        val hudParams = FrameLayout.LayoutParams(dp(130), dp(100), Gravity.TOP or Gravity.START).apply {
            setMargins(dp(16), dp(16), 0, 0)
        }
        root.addView(hud, hudParams)

        gearBtn = TextView(this).apply {
            text = "⚙"
            textSize = 22f
            gravity = Gravity.CENTER
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundColor(0x66000000)
            setOnClickListener { toggleSettings() }
        }
        val gearParams = FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END or Gravity.CENTER_VERTICAL).apply {
            marginEnd = dp(4)
        }
        root.addView(gearBtn, gearParams)

        settingsPanel = buildSettingsPanel()
        settingsPanel.visibility = View.GONE
        root.addView(settingsPanel, FrameLayout.LayoutParams(
            dp(280), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            marginEnd = dp(58)
        })

        setupDraggable(gearBtn)
        setupDraggable(hud)

        setContentView(root)
        hideBars()

        try {
            when (engine) {
                "root" -> RootService.bind(Intent(this, RootBackendService::class.java), conn)
                "shizuku" -> Shizuku.bindUserService(args, conn)
                "adb" -> startAdbService()
                else -> fail("Unknown engine: $engine")
            }
        } catch (t: Throwable) { fail("Engine error ($engine):\n$t") }
    }

    private fun startAdbService() {
        AdbContentProvider.binderCallback = { binder ->
            service = binder
            tryStart()
        }
        val cmd = "export CLASSPATH=$(pm path $packageName | cut -d: -f2) && app_process /system/bin com.stretchplay.AdbServiceMain"
        AdbEngine.execute(cmd)
    }

    private fun setupDraggable(view: View) {
        var dX = 0f
        var dY = 0f
        var lastAction = 0
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dX = v.x - event.rawX
                    dY = v.y - event.rawY
                    lastAction = MotionEvent.ACTION_DOWN
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(event.rawX + dX - v.x) > 10 || abs(event.rawY + dY - v.y) > 10) {
                        lastAction = MotionEvent.ACTION_MOVE
                        v.x = event.rawX + dX
                        v.y = event.rawY + dY
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (lastAction == MotionEvent.ACTION_MOVE) {
                        true
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
    }

    private fun buildSettingsPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setBackgroundColor(0xDD0F1626.toInt())
        }
        
        val headerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val title = TextView(this).apply {
            text = Lang.s("crosshair")
            setTextColor(0xFF00E5FF.toInt())
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, dp(8))
        }
        headerRow.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val switchCross = Switch(this).apply {
            isChecked = crosshair.isVisible
            setOnCheckedChangeListener { _, isChecked ->
                crosshair.isVisible = isChecked
                crosshair.invalidate()
            }
        }
        headerRow.addView(switchCross)
        panel.addView(headerRow)

        panel.addView(slider("size", 5f, 200f, crosshair.size) {
            crosshair.size = it; crosshair.invalidate()
        })
        panel.addView(slider("thickness", 1f, 20f, crosshair.thickness) {
            crosshair.thickness = it; crosshair.invalidate()
        })
        panel.addView(slider("gap", 0f, 60f, crosshair.gap) {
            crosshair.gap = it; crosshair.invalidate()
        })
        panel.addView(slider("alpha", 0f, 255f, crosshair.alpha.toFloat()) {
            crosshair.alpha = it.roundToInt(); crosshair.invalidate()
        })

        val colorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(6))
        }
        val colors = listOf(
            Color.WHITE, Color.RED, Color.GREEN, Color.CYAN, Color.MAGENTA, Color.YELLOW
        )
        colors.forEach { c ->
            val btn = View(this).apply {
                setBackgroundColor(c)
                setOnClickListener {
                    crosshair.color = c
                    crosshair.invalidate()
                }
            }
            colorRow.addView(btn, LinearLayout.LayoutParams(0, dp(24), 1f).apply { marginEnd = dp(4) })
        }
        panel.addView(colorRow)

        val shapes = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        CrosshairView.Shape.values().forEach { s ->
            val btn = TextView(this).apply {
                text = s.name.take(2)
                textSize = 11f
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(6), dp(8), dp(6))
                setTextColor(0xFFE6EDF7.toInt())
                setOnClickListener {
                    crosshair.shape = s; crosshair.invalidate()
                }
            }
            shapes.addView(btn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        panel.addView(shapes)

        val close = TextView(this).apply {
            text = Lang.s("close")
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(8))
            setTextColor(0xFFFF2E88.toInt())
            setOnClickListener { toggleSettings() }
        }
        panel.addView(close)
        return panel
    }

    private fun slider(label: String, min: Float, max: Float, value: Float, onChange: (Float) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val labelTv = TextView(this).apply {
            text = "$label: ${value.roundToInt()}"
            setTextColor(0xFF7B8BA6.toInt())
            textSize = 11f
        }
        val bar = SeekBar(this).apply {
            this.max = ((max - min) * 100).toInt()
            progress = ((value - min) * 100).toInt().coerceIn(0, this.max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = min + p / 100f
                    labelTv.text = "$label: ${v.roundToInt()}"
                    onChange(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        row.addView(labelTv); row.addView(bar)
        return row
    }

    private fun toggleSettings() {
        settingsOpen = !settingsOpen
        settingsPanel.visibility = if (settingsOpen) View.VISIBLE else View.GONE
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        holderReady = holder
        val b = service
        if (displayId >= 0 && b != null) runCatching { Proto.setSurface(b, holder.surface) }
        else tryStart()
    }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        holderReady = null
        val b = service
        if (displayId >= 0 && b != null) runCatching { Proto.setSurface(b, null) }
    }

    private fun tryStart() {
        runOnUiThread {
            val b = service ?: return@runOnUiThread
            val s = holderReady?.surface ?: return@runOnUiThread
            if (starting || displayId >= 0) return@runOnUiThread
            starting = true
            worker.execute {
                try {
                    val id = Proto.createDisplay(b, s, vw, vh, dpi, rate.toFloat())
                    displayId = id
                    Proto.launch(b, id, component)
                } catch (t: Throwable) {
                    runOnUiThread { fail("Failed to start:\n${t.message ?: t}") }
                }
            }
        }
    }

    private fun forward(ev: MotionEvent, w: Int, h: Int) {
        val b = service ?: return
        val id = displayId
        if (id < 0 || w == 0 || h == 0) return
        val e = MotionEvent.obtain(ev)
        scale.setScale(vw.toFloat() / w, vh.toFloat() / h)
        e.transform(scale)
        try { Proto.inject(b, e, id) } catch (_: Throwable) {} finally { e.recycle() }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val now = SystemClock.uptimeMillis()
        if (now - lastBack < 2000) finish()
        else { lastBack = now; Toast.makeText(this, "Press back again to exit", Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroy() {
        AdbContentProvider.binderCallback = null
        val b = service
        if (b != null) runCatching { Proto.release(b) }
        runCatching {
            if (engine == "root") RootService.unbind(conn)
            else if (engine == "shizuku") Shizuku.unbindUserService(args, conn, true)
            else if (engine == "adb") AdbEngine.execute("pkill -f com.stretchplay.AdbServiceMain")
        }
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun fail(msg: String) {
        if (failed || isFinishing) return
        failed = true
        AlertDialog.Builder(this).setTitle("StretchPlay").setMessage(msg)
            .setCancelable(false).setPositiveButton("Close") { _, _ -> finish() }.show()
    }

    @Suppress("DEPRECATION")
    private fun requestPanelRate() {
        val modes = windowManager.defaultDisplay.supportedModes
        val mode = modes.filter { kotlin.math.abs(it.refreshRate - rate) < 1f }
            .maxByOrNull { it.physicalWidth * it.physicalHeight } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = mode.modeId }
    }

    @Suppress("DEPRECATION")
    private fun hideBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let {
                it.hide(WindowInsets.Type.systemBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    companion object {
        const val EXTRA_COMPONENT = "component"
        const val EXTRA_WIDTH = "width"
        const val EXTRA_HEIGHT = "height"
        const val EXTRA_DPI = "dpi"
        const val EXTRA_RATE = "rate"
        const val EXTRA_ENGINE = "engine"
    }
}
