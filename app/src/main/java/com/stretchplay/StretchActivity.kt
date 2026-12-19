package com.stretchplay

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.opengl.GLSurfaceView
import android.os.BatteryManager
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.topjohnwu.superuser.ipc.RootService
import rikka.shizuku.Shizuku
import java.io.Closeable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Game screen. The virtual display renders into [GameRenderer], which draws every frame stretched
 * over the whole screen. Touches are scaled back to virtual display coordinates and injected there.
 * Crosshair, HUD and a live settings panel sit on top.
 */
class StretchActivity : Activity() {

    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val scale = Matrix()
    private val token = Binder()
    private lateinit var component: String
    private lateinit var engine: String
    private var vw = 0
    private var vh = 0
    private var dpi = 0
    private var rate = 60
    private var fitMode = false
    private var renderBackend = "AUTO"
    private var fitTouchActive = false

    @Volatile private var service: IBinder? = null
    @Volatile private var displayId = -1
    @Volatile private var glSurface: android.view.Surface? = null
    @Volatile private var vulkanSurface: android.view.Surface? = null
    @Volatile private var vulkanReady = false
    private var frameReader: VulkanFrameReader? = null
    private var vulkanSurfaceView: android.view.SurfaceView? = null
    @Volatile private var vulkanFps = 0
    @Volatile private var vulkanFirstFrame = false
    private var fpsFrames = 0
    private var fpsWindowStart = 0L
    private var starting = false
    private var failed = false
    private var lastBack = 0L
    private var adbStream: Closeable? = null

    private lateinit var prefs: OverlayPrefs
    private lateinit var glView: GLSurfaceView
    private lateinit var renderer: GameRenderer
    private lateinit var cross: CrosshairView
    private lateinit var hud: TextView
    private lateinit var gear: TextView
    private lateinit var rootView: FrameLayout
    private lateinit var bar: LinearLayout
    private lateinit var crossBtn: TextView
    private lateinit var hudBtn: TextView
    private lateinit var panelInner: LinearLayout
    private lateinit var panel: ScrollView
    private lateinit var loading: View

    @Volatile private var cpuTemp = -1f
    @Volatile private var gpuTemp = -1f
    @Volatile private var cpuFreq = -1f

    private val args by lazy {
        Shizuku.UserServiceArgs(ComponentName(packageName, StretchService::class.java.name))
            .daemon(false)
            .processNameSuffix("display")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null || !binder.pingBinder()) {
                fail(L.f("svc_fail", engine, "no binder"))
                return
            }
            onService(binder)
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            if (!isFinishing) fail(L.t("svc_stopped"))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        L.load(this)
        prefs = OverlayPrefs(this)
        component = intent.getStringExtra(EXTRA_COMPONENT) ?: run { finish(); return }
        engine = intent.getStringExtra(EXTRA_ENGINE) ?: "root"
        vw = intent.getIntExtra(EXTRA_WIDTH, 1440)
        vh = intent.getIntExtra(EXTRA_HEIGHT, 1080)
        dpi = intent.getIntExtra(EXTRA_DPI, 320)
        rate = intent.getIntExtra(EXTRA_RATE, 60)
        fitMode = intent.getStringExtra(EXTRA_DISPLAY_MODE) == "FIT"
        renderBackend = intent.getStringExtra(EXTRA_RENDER_BACKEND) ?: "AUTO"
        if (renderBackend !in setOf("AUTO", "GLES2", "GLES3", "ANGLE", "VULKAN")) renderBackend = "AUTO"
        val isGame = intent.getBooleanExtra(EXTRA_IS_GAME, true)
        val appOrientation = intent.getStringExtra(EXTRA_ORIENTATION) ?: "LANDSCAPE"
        requestedOrientation = if (isGame) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else if (appOrientation == "PORTRAIT") ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        requestPanelRate()

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        rootView = root

        if (renderBackend == "VULKAN") {
            frameReader = VulkanFrameReader(vw, vh, { width, height, rgba ->
                val now = SystemClock.elapsedRealtime()
                synchronized(this) {
                    fpsFrames++
                    if (fpsWindowStart == 0L) fpsWindowStart = now
                    if (now - fpsWindowStart >= 1000L) {
                        vulkanFps = (fpsFrames * 1000f / (now - fpsWindowStart)).toInt()
                        fpsFrames = 0
                        fpsWindowStart = now
                    }
                }
                if (vulkanReady && VulkanNative.render(width, height, rgba) && !vulkanFirstFrame) {
                    vulkanFirstFrame = true
                    runOnUiThread { hideLoading() }
                }
            }, { error ->
                runOnUiThread { if (!isFinishing) Toast.makeText(this, "Vulkan frame: ${error.message}", Toast.LENGTH_SHORT).show() }
            })
            val view = android.view.SurfaceView(this)
            vulkanSurfaceView = view
            view.holder.addCallback(object : android.view.SurfaceHolder.Callback {
                override fun surfaceCreated(holder: android.view.SurfaceHolder) {
                    vulkanSurface = holder.surface
                }
                override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) {
                    initializeVulkanSurface(holder.surface)
                }
                override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
                    vulkanReady = false
                    vulkanSurface = null
                    worker.execute { VulkanNative.destroy() }
                }
            })
            view.setOnTouchListener { v, ev ->
                forward(ev, v.width, v.height)
                true
            }
            root.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        } else {
            renderer = GameRenderer(vw, vh, fitMode, { s -> onGlSurface(s) }, { runOnUiThread { hideLoading() } })
            glView = GLSurfaceView(this)
            renderer.glView = glView
            // ANGLE is selected by Android per-package driver settings at process startup.
            // This view still creates an EGL/OpenGL ES context through the selected driver.
            // AUTO and ANGLE request the highest supported GLES major version; the driver
            // chooses the available 3.x minor version (3.0, 3.1 or 3.2).
        val supportedGlesMajor = ((getSystemService(ACTIVITY_SERVICE) as ActivityManager)
            .deviceConfigurationInfo.reqGlEsVersion shr 16) and 0xffff
        val requestedGlesMajor = when (renderBackend) {
            "GLES2" -> 2
            "GLES3", "ANGLE" -> if (supportedGlesMajor >= 3) 3 else 2
            else -> if (supportedGlesMajor >= 3) 3 else 2
        }
            glView.setEGLContextClientVersion(requestedGlesMajor)
            glView.setEGLConfigChooser(8, 8, 8, 0, 0, 0)
            glView.setRenderer(renderer)
            glView.renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            glView.setOnTouchListener { v, ev ->
                forward(ev, v.width, v.height)
                true
            }
            root.addView(glView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }

        cross = CrosshairView(this)
        root.addView(cross, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        hud = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            setShadowLayer(3f, 0f, 0f, Color.BLACK)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            background = shape(0x88000000.toInt(), 8)
            visibility = View.GONE
        }
        root.addView(hud, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { setMargins(dp(10), dp(10), dp(10), dp(10)) })

        setupHudDrag()
        buildPanel(root)

        // Quick buttons: crosshair on/off, HUD on/off, settings.
        crossBtn = quickButton("✛") {
            prefs.set(K.CROSS_ON, !prefs.bool(K.CROSS_ON, false))
            applyOverlay()
            refreshPanel()
        }
        hudBtn = quickButton("▤") {
            prefs.set(K.HUD_ON, !prefs.bool(K.HUD_ON, false))
            applyOverlay()
            refreshPanel()
        }
        gear = quickButton("⚙") { togglePanel() }
        bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(crossBtn, buttonParams())
            addView(hudBtn, buttonParams())
        }
        root.addView(bar, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            setMargins(dp(12), dp(12), dp(12), dp(12))
        })
        root.addView(gear, FrameLayout.LayoutParams(dp(42), dp(42)).apply {
            gravity = gravityFor(prefs.int(K.GEAR_POS, 1))
            setMargins(dp(12), dp(12), dp(12), dp(12))
        })
        setupGearDrag()

        loading = buildLoading()
        root.addView(loading, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        setContentView(root)
        hideBars()
        applyOverlay()

        when (engine) {
            "root" -> startBind { RootService.bind(Intent(this, RootBackendService::class.java), conn) }
            "shizuku" -> startBind { Shizuku.bindUserService(args, conn) }
            else -> worker.execute {
                try {
                    val (b, s) = AdbEngine.start(applicationContext)
                    adbStream = s
                    runOnUiThread { onService(b) }
                } catch (t: Throwable) {
                    runOnUiThread { fail(L.f("svc_fail", "ADB", t.message ?: t.toString())) }
                }
            }
        }
    }

    private fun startBind(block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            fail(L.f("svc_fail", engine.uppercase(), t.toString()))
        }
    }

    private fun onService(b: IBinder) {
        service = b
        runCatching { b.linkToDeath({ ui.post { if (!isFinishing) fail(L.t("svc_stopped")) } }, 0) }
        tryStart()
    }

    // ---- surface / display ----

    private fun initializeVulkanSurface(surface: android.view.Surface) {
        vulkanSurface = surface
        vulkanReady = false
        vulkanFirstFrame = false
        worker.execute {
            val result = VulkanNative.create(surface, vw, vh, fitMode)
            ui.post {
                if (isFinishing || vulkanSurface !== surface) return@post
                if (result.startsWith("OK|")) {
                    vulkanReady = true
                    val b = service
                    val readerSurface = frameReader?.surface
                    if (displayId >= 0 && b != null && readerSurface != null) {
                        worker.execute { runCatching { Proto.setSurface(b, readerSurface) } }
                    } else {
                        tryStart()
                    }
                } else {
                    fail(L.f("start_fail", result.substringAfter('|')))
                }
            }
        }
    }

    private fun onGlSurface(s: android.view.Surface) {
        glSurface = s
        ui.post {
            val b = service
            if (displayId >= 0 && b != null) {
                worker.execute { runCatching { Proto.setSurface(b, s) } }
            } else {
                tryStart()
            }
        }
    }

    private fun tryStart() {
        val b = service ?: return
        val surface = if (renderBackend == "VULKAN") frameReader?.surface else glSurface
        if (surface == null) return
        if (renderBackend == "VULKAN" && !vulkanReady) return
        if (starting || displayId >= 0) return
        starting = true
        worker.execute {
            try {
                val id = Proto.createDisplay(b, surface, vw, vh, dpi, rate.toFloat(), token)
                displayId = id
                Proto.launch(b, id, component)
                ui.postDelayed({ hideLoading() }, 10_000)
            } catch (t: Throwable) {
                runOnUiThread { fail(L.f("start_fail", t.message ?: t.toString())) }
            }
        }
    }

    private fun forward(ev: MotionEvent, w: Int, h: Int) {
        val b = service ?: return
        val id = displayId
        if (id < 0 || w == 0 || h == 0) return
        val e = MotionEvent.obtain(ev)
        if (fitMode) {
            val factor = minOf(w.toFloat() / vw.coerceAtLeast(1), h.toFloat() / vh.coerceAtLeast(1))
            val drawW = vw * factor
            val drawH = vh * factor
            val left = (w - drawW) / 2f
            val top = (h - drawH) / 2f
            val right = left + drawW
            val bottom = top + drawH
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                fitTouchActive = ev.x >= left && ev.x <= right && ev.y >= top && ev.y <= bottom
            }
            if (!fitTouchActive) {
                e.recycle()
                return
            }
            val sx = vw.toFloat() / drawW
            val sy = vh.toFloat() / drawH
            scale.setValues(floatArrayOf(sx, 0f, -left * sx, 0f, sy, -top * sy, 0f, 0f, 1f))
        } else {
            fitTouchActive = true
            scale.setScale(vw.toFloat() / w, vh.toFloat() / h)
        }
        e.transform(scale)
        try {
            Proto.inject(b, e, id)
        } catch (_: Throwable) {
        } finally {
            e.recycle()
            if (fitMode && (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL)) {
                fitTouchActive = false
            }
        }
    }

    // ---- overlay ----

    private fun gravityFor(pos: Int) = when (pos) {
        0 -> Gravity.TOP or Gravity.START
        1 -> Gravity.TOP or Gravity.END
        2 -> Gravity.BOTTOM or Gravity.START
        else -> Gravity.BOTTOM or Gravity.END
    }

    private fun applyOverlay() {
        cross.apply(prefs)
        var hx = prefs.int(K.HUD_X, -1)
        var hy = prefs.int(K.HUD_Y, -1)
        val bgAlpha = prefs.int(K.HUD_BG_ALPHA, 53).coerceIn(0, 100) * 255 / 100
        hud.background = shape(withAlpha(Color.BLACK, bgAlpha), 8)
        hud.setTextColor(prefs.int(K.HUD_TEXT_COLOR, Color.WHITE))
        val hlp = hud.layoutParams as FrameLayout.LayoutParams
        if (hx >= 0 && hy >= 0) {
            if (rootView.width > 0 && hud.width > 0) {
                hx = hx.coerceIn(0, (rootView.width - hud.width).coerceAtLeast(0))
                hy = hy.coerceIn(0, (rootView.height - hud.height).coerceAtLeast(0))
            }
            hlp.gravity = Gravity.TOP or Gravity.START
            hlp.setMargins(hx, hy, 0, 0)
        } else {
            hlp.gravity = gravityFor(prefs.int(K.HUD_POS, 0))
            hlp.setMargins(dp(10), dp(10), dp(10), dp(10))
        }
        (bar.layoutParams as FrameLayout.LayoutParams).gravity = Gravity.BOTTOM or Gravity.START
        val gxp = prefs.int(K.GEAR_X, -1)
        val gyp = prefs.int(K.GEAR_Y, -1)
        val glp = gear.layoutParams as FrameLayout.LayoutParams
        if (gxp >= 0 && gyp >= 0) {
            val gx = if (rootView.width > 0 && gear.width > 0) gxp.coerceIn(0, (rootView.width - gear.width).coerceAtLeast(0)) else gxp
            val gy = if (rootView.height > 0 && gear.height > 0) gyp.coerceIn(0, (rootView.height - gear.height).coerceAtLeast(0)) else gyp
            glp.gravity = Gravity.TOP or Gravity.START
            glp.setMargins(gx, gy, 0, 0)
        } else {
            glp.gravity = gravityFor(prefs.int(K.GEAR_POS, 1))
            glp.setMargins(dp(12), dp(12), dp(12), dp(12))
        }
        val quick = if (prefs.bool(K.QUICK, true)) View.VISIBLE else View.GONE
        crossBtn.visibility = quick
        hudBtn.visibility = quick
        crossBtn.alpha = if (prefs.bool(K.CROSS_ON, false)) 1f else 0.45f
        hudBtn.alpha = if (prefs.bool(K.HUD_ON, false)) 1f else 0.45f
        hud.requestLayout()
        bar.requestLayout()
        hud.visibility = if (prefs.bool(K.HUD_ON, false)) View.VISIBLE else View.GONE
        if (hud.visibility == View.VISIBLE) hud.text = buildHud()
    }

    private fun quickButton(label: String, onClick: () -> Unit) = TextView(this).apply {
        text = label
        textSize = 18f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        alpha = 0.45f
        background = shape(0x99000000.toInt(), 21, withAlpha(C.ACCENT, 0x99), 1)
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            onClick()
        }
    }

    private fun buttonParams() = LinearLayout.LayoutParams(dp(42), dp(42)).apply { setMargins(dp(3), 0, dp(3), 0) }

    /** Long-press the HUD, then drag it anywhere; the position is saved. */
    private fun setupHudDrag() {
        var dragging = false
        var offX = 0f
        var offY = 0f
        var startX = 0f
        var startY = 0f
        val arm = Runnable {
            dragging = true
            hud.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            hud.alpha = 0.7f
        }
        hud.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    offX = ev.rawX - v.left
                    offY = ev.rawY - v.top
                    startX = ev.rawX
                    startY = ev.rawY
                    ui.postDelayed(arm, 400)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) {
                        val maxX = (rootView.width - v.width).coerceAtLeast(0)
                        val maxY = (rootView.height - v.height).coerceAtLeast(0)
                        val x = (ev.rawX - offX).toInt().coerceIn(0, maxX)
                        val y = (ev.rawY - offY).toInt().coerceIn(0, maxY)
                        val lp = v.layoutParams as FrameLayout.LayoutParams
                        lp.gravity = Gravity.TOP or Gravity.START
                        lp.setMargins(x, y, 0, 0)
                        v.layoutParams = lp
                    } else if (abs(ev.rawX - startX) > dp(10) || abs(ev.rawY - startY) > dp(10)) {
                        ui.removeCallbacks(arm)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(arm)
                    if (dragging) {
                        val lp = v.layoutParams as FrameLayout.LayoutParams
                        prefs.set(K.HUD_X, lp.leftMargin)
                        prefs.set(K.HUD_Y, lp.topMargin)
                    }
                    dragging = false
                    v.alpha = 1f
                }
            }
            true
        }
    }

    /** Long-press and drag the settings button anywhere; its position persists. */
    private fun setupGearDrag() {
        var dragging = false
        var offX = 0f
        var offY = 0f
        var startX = 0f
        var startY = 0f
        val arm = Runnable {
            dragging = true
            gear.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            gear.alpha = 0.7f
        }
        gear.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    offX = ev.rawX - v.left
                    offY = ev.rawY - v.top
                    startX = ev.rawX
                    startY = ev.rawY
                    ui.postDelayed(arm, 400)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (dragging) {
                        val x = (ev.rawX - offX).toInt().coerceIn(0, (rootView.width - v.width).coerceAtLeast(0))
                        val y = (ev.rawY - offY).toInt().coerceIn(0, (rootView.height - v.height).coerceAtLeast(0))
                        val lp = v.layoutParams as FrameLayout.LayoutParams
                        lp.gravity = Gravity.TOP or Gravity.START
                        lp.setMargins(x, y, 0, 0)
                        v.layoutParams = lp
                    } else if (abs(ev.rawX - startX) > dp(10) || abs(ev.rawY - startY) > dp(10)) {
                        ui.removeCallbacks(arm)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(arm)
                    if (dragging) {
                        prefs.set(K.GEAR_X, v.left)
                        prefs.set(K.GEAR_Y, v.top)
                    } else if (ev.actionMasked == MotionEvent.ACTION_UP) {
                        v.performClick()
                    }
                    dragging = false
                    v.alpha = 1f
                }
            }
            true
        }
    }

    private fun buildPanel(root: FrameLayout) {
        panelInner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = CutDrawable(withAlpha(C.CARD, 0xF2), C.ACCENT, dp(14).toFloat(), dp(1).toFloat())
        }
        fillPanel()
        panel = ScrollView(this).apply {
            visibility = View.GONE
            addView(panelInner)
        }
        val width = minOf(dp(320), (resources.displayMetrics.widthPixels * 0.85f).toInt())
        root.addView(panel, FrameLayout.LayoutParams(width, MATCH_PARENT).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setMargins(dp(8), dp(8), dp(8), dp(8))
        })
    }

    /** Rebuilds the panel content so toggles always show the current values. */
    private fun fillPanel() {
        val inner = panelInner
        inner.removeAllViews()
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = L.t("panel_title")
            textSize = 16f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.2f
            setTextColor(C.ACCENT)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        head.addView(W.chip(this, "✕") { togglePanel() })
        inner.addView(head)
        inner.addView(OverlayUi.controls(this, prefs) { applyOverlay() })
        inner.addView(W.cutButton(this, L.t("exit_game"), withAlpha(C.DANGER, 0x22), C.DANGER, C.DANGER) { finish() },
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(18) })
    }

    private fun refreshPanel() {
        if (panel.visibility == View.VISIBLE) fillPanel()
    }

    private fun togglePanel() {
        val show = panel.visibility != View.VISIBLE
        if (show) fillPanel()
        panel.visibility = if (show) View.VISIBLE else View.GONE
        gear.alpha = if (show) 1f else 0.45f
    }

    private fun buildLoading(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(C.BG)
            isClickable = true
        }
        box.addView(TextView(this).apply {
            text = L.t("deploying")
            textSize = 24f
            typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
            letterSpacing = 0.25f
            setTextColor(C.ACCENT)
            setShadowLayer(dp(10).toFloat(), 0f, 0f, C.ACCENT)
        })
        box.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(C.ACCENT)
        }, LinearLayout.LayoutParams(dp(220), dp(6)).apply { topMargin = dp(18) })
        return box
    }

    private fun hideLoading() {
        if (!::loading.isInitialized || loading.visibility != View.VISIBLE) return
        loading.animate().alpha(0f).setDuration(250).withEndAction { loading.visibility = View.GONE }.start()
    }

    // ---- HUD ----

    private val hudTick = object : Runnable {
        override fun run() {
            if (isDestroyed) return
            if (renderBackend != "VULKAN" && ::glView.isInitialized) glView.requestRender() // refresh GLES FPS while idle
            if (prefs.bool(K.HUD_ON, false)) {
                pollStats()
                hud.text = buildHud()
            }
            ui.postDelayed(this, 1000)
        }
    }

    private fun pollStats() {
        val needs = prefs.bool(K.H_CPUT, true) || prefs.bool(K.H_GPUT, false) || prefs.bool(K.H_FREQ, false)
        val b = service ?: return
        if (!needs) return
        worker.execute {
            runCatching {
                val s = Proto.stats(b)
                cpuTemp = s[0]
                gpuTemp = s[1]
                cpuFreq = s[2]
            }
        }
    }

    private fun on(key: String, def: Boolean) = prefs.bool(key, def)

    private fun buildHud(): String {
        val sb = StringBuilder()
        val bat = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val fps = if (renderBackend == "VULKAN") vulkanFps else if (::renderer.isInitialized) renderer.fps else 0
        if (on(K.H_FPS, true)) sb.append("FPS  ").append(fps).append("  ${vw}x${vh}\n")
        if (on(K.H_BATT, true) || on(K.H_BATP, true)) {
            val temp = (bat?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            val level = bat?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scaleMax = bat?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val plugged = (bat?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) > 0
            sb.append("BAT  ")
            if (on(K.H_BATT, true)) sb.append(String.format(Locale.US, "%.1f°C ", temp))
            if (on(K.H_BATP, true) && level >= 0) sb.append(level * 100 / scaleMax).append("%").append(if (plugged) "+" else "")
            sb.append('\n')
        }
        if (on(K.H_CUR, false)) {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val ma = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) / 1000
            sb.append("CUR  ").append(ma).append("mA\n")
        }
        if (on(K.H_RAM, false)) {
            val mi = ActivityManager.MemoryInfo()
            (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            val g = 1024f * 1024f * 1024f
            sb.append(String.format(Locale.US, "RAM  %.1f/%.1fG\n", (mi.totalMem - mi.availMem) / g, mi.totalMem / g))
        }
        if (on(K.H_CPUT, true) || on(K.H_FREQ, false)) {
            sb.append("CPU  ")
            if (on(K.H_CPUT, true)) sb.append(if (cpuTemp > 0) String.format(Locale.US, "%.0f°C ", cpuTemp) else "--°C ")
            if (on(K.H_FREQ, false)) sb.append(if (cpuFreq > 0) String.format(Locale.US, "%.0fMHz", cpuFreq) else "--MHz")
            sb.append('\n')
        }
        if (on(K.H_GPUT, false)) sb.append("GPU  ").append(if (gpuTemp > 0) String.format(Locale.US, "%.0f°C", gpuTemp) else "--°C").append('\n')
        if (on(K.H_CLOCK, false)) sb.append(SimpleDateFormat("HH:mm", Locale.US).format(Date())).append('\n')
        return sb.toString().trimEnd()
    }

    // ---- lifecycle ----

    override fun onResume() {
        super.onResume()
        if (renderBackend == "VULKAN") {
            vulkanSurface?.takeIf { it.isValid }?.let { initializeVulkanSurface(it) }
        } else if (::glView.isInitialized) {
            glView.onResume()
        }
        hideBars()
        ui.removeCallbacks(hudTick)
        ui.post(hudTick)
    }

    override fun onPause() {
        ui.removeCallbacks(hudTick)
        val b = service
        if (displayId >= 0 && b != null) runCatching { Proto.setSurface(b, null) }
        if (renderBackend == "VULKAN") {
            vulkanReady = false
            worker.execute { VulkanNative.destroy() }
        } else if (::glView.isInitialized) {
            glView.onPause()
        }
        super.onPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (panel.visibility == View.VISIBLE) {
            togglePanel()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastBack < 2000) {
            finish()
        } else {
            lastBack = now
            Toast.makeText(this, L.t("back_again"), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        if (!::engine.isInitialized) {
            super.onDestroy()
            return
        }
        ui.removeCallbacksAndMessages(null)
        val b = service
        if (b != null) {
            runCatching { Proto.release(b) }
            if (engine == "adb") runCatching { Proto.destroy(b) }
        }
        when (engine) {
            "root" -> runCatching { RootService.unbind(conn) }
            "shizuku" -> runCatching { Shizuku.unbindUserService(args, conn, true) }
            else -> runCatching { adbStream?.close() }
        }
        runCatching { frameReader?.close() }
        runCatching { VulkanNative.destroy() }
        if (::renderer.isInitialized) runCatching { renderer.release() }
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun fail(msg: String) {
        if (failed || isFinishing) return
        failed = true
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("StretchPlay")
            .setMessage(msg)
            .setCancelable(false)
            .setPositiveButton(L.t("close")) { _, _ -> finish() }
            .show()
    }

    /** Ask the real panel to run at the chosen refresh rate while this screen is shown. */
    @Suppress("DEPRECATION")
    private fun requestPanelRate() {
        val modes = windowManager.defaultDisplay.supportedModes
        val mode = modes.filter { abs(it.refreshRate - rate) < 1f }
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
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    companion object {
        const val EXTRA_COMPONENT = "component"
        const val EXTRA_WIDTH = "width"
        const val EXTRA_HEIGHT = "height"
        const val EXTRA_DPI = "dpi"
        const val EXTRA_RATE = "rate"
        const val EXTRA_ENGINE = "engine"
        const val EXTRA_IS_GAME = "is_game"
        const val EXTRA_ORIENTATION = "app_orientation"
        const val EXTRA_DISPLAY_MODE = "display_mode"
        const val EXTRA_RENDER_BACKEND = "render_backend"
    }
}
