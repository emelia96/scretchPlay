package com.stretchplay

import android.annotation.TargetApi
import android.content.AttributionSource
import android.content.Context
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.display.VirtualDisplayConfig
import android.hardware.input.InputManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.system.Os
import android.util.Log
import android.view.InputEvent
import android.view.MotionEvent
import android.view.Surface
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import kotlin.system.exitProcess

/** Binder protocol shared by the app and the Shizuku user service. */
object Proto {
    const val DESCRIPTOR = "com.stretchplay.IStretchService"
    const val CREATE = IBinder.FIRST_CALL_TRANSACTION
    const val SET_SURFACE = IBinder.FIRST_CALL_TRANSACTION + 1
    const val LAUNCH = IBinder.FIRST_CALL_TRANSACTION + 2
    const val INJECT = IBinder.FIRST_CALL_TRANSACTION + 3
    const val RELEASE = IBinder.FIRST_CALL_TRANSACTION + 4

    /** Code Shizuku sends to make a user service exit. */
    const val DESTROY = 16777115

    fun createDisplay(b: IBinder, s: Surface, w: Int, h: Int, dpi: Int, rate: Float): Int =
        call(b, CREATE, {
            writeInt(w); writeInt(h); writeInt(dpi); writeFloat(rate)
            s.writeToParcel(this, 0)
        }) { readInt() }

    fun setSurface(b: IBinder, s: Surface?) = call(b, SET_SURFACE, {
        if (s == null) writeInt(0) else {
            writeInt(1)
            s.writeToParcel(this, 0)
        }
    }) {}

    fun launch(b: IBinder, displayId: Int, component: String) =
        call(b, LAUNCH, { writeInt(displayId); writeString(component) }) {}

    fun release(b: IBinder) = call(b, RELEASE, {}) {}

    /** One-way, so touches never wait for the service. */
    fun inject(b: IBinder, ev: MotionEvent, displayId: Int) {
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(displayId)
            ev.writeToParcel(data, 0)
            b.transact(INJECT, data, null, IBinder.FLAG_ONEWAY)
        } finally {
            data.recycle()
        }
    }

    private inline fun <T> call(b: IBinder, code: Int, write: Parcel.() -> Unit, read: Parcel.() -> T): T {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.write()
            b.transact(code, data, reply, 0)
            reply.readException()
            return reply.read()
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}

/**
 * Runs inside the Shizuku process (shell uid, or root which drops to shell).
 * Creates the virtual display, launches the app on it and injects touches.
 */
class StretchService : Binder {

    private val context: Context?
    private var display: VirtualDisplay? = null

    constructor() : super() {
        context = null
        setup()
    }

    constructor(context: Context) : super() {
        this.context = context
        setup()
    }

    private fun setup() {
        if (Build.VERSION.SDK_INT >= 28) runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }
    }

    /** Called by the root engine when the app unbinds. */
    fun shutdown() {
        runCatching { display?.release() }
        display = null
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == Proto.DESTROY) {
            runCatching { display?.release() }
            exitProcess(0)
        }
        if (code < Proto.CREATE || code > Proto.RELEASE) return super.onTransact(code, data, reply, flags)
        data.enforceInterface(Proto.DESCRIPTOR)
        try {
            when (code) {
                Proto.CREATE -> {
                    val w = data.readInt()
                    val h = data.readInt()
                    val dpi = data.readInt()
                    val rate = data.readFloat()
                    val surface = Surface.CREATOR.createFromParcel(data)
                    val id = createDisplay(w, h, dpi, rate, surface)
                    reply?.writeNoException()
                    reply?.writeInt(id)
                    return true
                }
                Proto.SET_SURFACE -> {
                    val s = if (data.readInt() != 0) Surface.CREATOR.createFromParcel(data) else null
                    display?.surface = s
                }
                Proto.LAUNCH -> launch(data.readInt(), data.readString() ?: "")
                Proto.INJECT -> {
                    val id = data.readInt()
                    val ev = MotionEvent.CREATOR.createFromParcel(data)
                    try {
                        inject(ev, id)
                    } finally {
                        ev.recycle()
                    }
                }
                Proto.RELEASE -> {
                    display?.release()
                    display = null
                }
            }
            reply?.writeNoException()
        } catch (t: Throwable) {
            val cause = (t as? InvocationTargetException)?.targetException ?: t
            Log.e(TAG, "call $code failed", cause)
            reply?.writeException(
                IllegalStateException(cause.toString() + "\n" + Log.getStackTraceString(cause).take(1500))
            )
        }
        return true
    }

    private fun createDisplay(w: Int, h: Int, dpi: Int, rate: Float, surface: Surface): Int {
        display?.release()
        display = null
        // The display service only accepts "com.android.shell" from the shell uid, so leave root.
        if (Os.getuid() == 0) Os.setuid(SHELL_UID)
        val base = context
            ?: throw IllegalStateException("Shizuku did not provide a Context. Update Shizuku to v13 or newer.")
        val dm = DisplayManager::class.java.getDeclaredConstructor(Context::class.java)
            .apply { isAccessible = true }
            .newInstance(ShellContext(base))

        var f = FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_SUPPORTS_TOUCH or FLAG_DESTROY_CONTENT_ON_REMOVAL
        if (Build.VERSION.SDK_INT >= 33) {
            f = f or FLAG_TRUSTED or FLAG_OWN_DISPLAY_GROUP or FLAG_ALWAYS_UNLOCKED or FLAG_TOUCH_FEEDBACK_DISABLED
        }
        if (Build.VERSION.SDK_INT >= 34) f = f or FLAG_OWN_FOCUS or FLAG_DEVICE_DISPLAY_GROUP

        val vd = (if (Build.VERSION.SDK_INT >= 34 && rate > 0f) createWithRate(dm, w, h, dpi, surface, f, rate) else null)
            ?: dm.createVirtualDisplay("StretchPlay", w, h, dpi, surface, f)
            ?: throw IllegalStateException("createVirtualDisplay returned null")
        display = vd
        return vd.display.displayId
    }

    /** Android 14+: ask the virtual display to run at the chosen refresh rate. Falls back if unsupported. */
    @TargetApi(34)
    private fun createWithRate(
        dm: DisplayManager, w: Int, h: Int, dpi: Int, surface: Surface, flags: Int, rate: Float,
    ): VirtualDisplay? = try {
        val config = VirtualDisplayConfig.Builder("StretchPlay", w, h, dpi)
            .setSurface(surface)
            .setFlags(flags)
            .setRequestedRefreshRate(rate)
            .build()
        val m = (DisplayManager::class.java.methods + DisplayManager::class.java.declaredMethods)
            .firstOrNull { it.name == "createVirtualDisplay" && it.parameterTypes.firstOrNull() == VirtualDisplayConfig::class.java }
        if (m == null) null else {
            m.isAccessible = true
            val args = arrayOfNulls<Any>(m.parameterTypes.size)
            args[0] = config
            m.invoke(dm, *args) as VirtualDisplay?
        }
    } catch (t: Throwable) {
        Log.w(TAG, "refresh rate not applied", t)
        null
    }

    private fun launch(displayId: Int, component: String) {
        // -S restarts the app so it opens on the virtual display instead of its old one.
        val p = ProcessBuilder("/system/bin/am", "start", "-S", "--display", displayId.toString(), "-n", component)
            .redirectErrorStream(true)
            .start()
        val out = p.inputStream.bufferedReader().use { it.readText() }
        p.waitFor()
        if (out.contains("Error") || out.contains("Exception")) throw IllegalStateException(out.trim())
    }

    private val inputManager: Any by lazy {
        if (Build.VERSION.SDK_INT >= 34) {
            Class.forName("android.hardware.input.InputManagerGlobal").getMethod("getInstance").invoke(null)!!
        } else {
            InputManager::class.java.getDeclaredMethod("getInstance").invoke(null)!!
        }
    }
    private val injectMethod: Method by lazy {
        inputManager.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
    }
    private val setDisplayId: Method by lazy {
        InputEvent::class.java.getMethod("setDisplayId", Int::class.javaPrimitiveType)
    }

    private fun inject(ev: MotionEvent, displayId: Int) {
        setDisplayId.invoke(ev, displayId)
        injectMethod.invoke(inputManager, ev, 0) // 0 = INJECT_INPUT_EVENT_MODE_ASYNC
    }

    /** Makes system services see the caller as the shell package. */
    private class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName() = SHELL_PACKAGE
        override fun getOpPackageName() = SHELL_PACKAGE

        @TargetApi(31)
        override fun getAttributionSource(): AttributionSource =
            AttributionSource.Builder(SHELL_UID).setPackageName(SHELL_PACKAGE).build()
    }

    companion object {
        private const val TAG = "StretchPlay"
        private const val SHELL_UID = 2000
        private const val SHELL_PACKAGE = "com.android.shell"

        private const val FLAG_PUBLIC = 1
        private const val FLAG_OWN_CONTENT_ONLY = 1 shl 3
        private const val FLAG_SUPPORTS_TOUCH = 1 shl 6
        private const val FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8
        private const val FLAG_TRUSTED = 1 shl 10
        private const val FLAG_OWN_DISPLAY_GROUP = 1 shl 11
        private const val FLAG_ALWAYS_UNLOCKED = 1 shl 12
        private const val FLAG_TOUCH_FEEDBACK_DISABLED = 1 shl 13
        private const val FLAG_OWN_FOCUS = 1 shl 14
        private const val FLAG_DEVICE_DISPLAY_GROUP = 1 shl 15
    }
}
