package com.stretchplay

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Matrix
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Toast
import com.topjohnwu.superuser.ipc.RootService
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

/**
 * Full-screen view. Its surface buffer has the virtual display size (e.g. 1440x1080),
 * while the view fills the whole screen, so the system stretches the picture.
 * Touches are scaled back to virtual display coordinates and injected there.
 */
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
                fail("Could not connect to the Shizuku service.")
                return
            }
            service = binder
            tryStart()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            if (!isFinishing) fail("The Shizuku service stopped.")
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

        val view = SurfaceView(this)
        view.holder.setFixedSize(vw, vh)
        view.holder.addCallback(this)
        view.setOnTouchListener { v, ev ->
            forward(ev, v.width, v.height)
            true
        }
        setContentView(view)
        hideBars()

        try {
            if (engine == "root") {
                RootService.bind(Intent(this, RootBackendService::class.java), conn)
            } else {
                Shizuku.bindUserService(args, conn)
            }
        } catch (t: Throwable) {
            fail("Engine is not available ($engine):\n$t")
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        holderReady = holder
        val b = service
        if (displayId >= 0 && b != null) {
            runCatching { Proto.setSurface(b, holder.surface) }
        } else {
            tryStart()
        }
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
            val surface = holderReady?.surface ?: return@runOnUiThread
            if (starting || displayId >= 0) return@runOnUiThread
            starting = true
            worker.execute {
                try {
                    val id = Proto.createDisplay(b, surface, vw, vh, dpi, rate.toFloat())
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
        try {
            Proto.inject(b, e, id)
        } catch (_: Throwable) {
        } finally {
            e.recycle()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val now = SystemClock.uptimeMillis()
        if (now - lastBack < 2000) {
            finish()
        } else {
            lastBack = now
            Toast.makeText(this, "Press back again to exit", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        val b = service
        if (b != null) runCatching { Proto.release(b) }
        runCatching {
            if (engine == "root") RootService.unbind(conn) else Shizuku.unbindUserService(args, conn, true)
        }
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun fail(msg: String) {
        if (failed || isFinishing) return
        failed = true
        AlertDialog.Builder(this)
            .setTitle("StretchPlay")
            .setMessage(msg)
            .setCancelable(false)
            .setPositiveButton("Close") { _, _ -> finish() }
            .show()
    }

    /** Ask the real panel to run at the chosen refresh rate while this screen is shown. */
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
    }
}
