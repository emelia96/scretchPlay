package com.stretchplay

import android.content.AttributionSource
import android.content.Context
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import org.lsposed.hiddenapibypass.HiddenApiBypass
import kotlin.system.exitProcess

/**
 * Entry point of the built-in ADB engine. The app starts this inside a shell-uid process:
 *   CLASSPATH=<apk> app_process / com.stretchplay.AdbServer <package>
 * It creates the service and hands its Binder back to the app through [BinderProvider].
 */
object AdbServer {

    @JvmStatic
    fun main(args: Array<String>) {
        val pkg = args.firstOrNull() ?: exitProcess(2)
        try {
            if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
            if (Build.VERSION.SDK_INT >= 28) runCatching { HiddenApiBypass.addHiddenApiExemptions("L") }
            val service = StretchService(systemContext())
            service.standalone = true

            var sent = false
            var lastError = ""
            for (i in 0 until 25) {
                try {
                    BinderSender.send(pkg, service)
                    sent = true
                    break
                } catch (t: Throwable) {
                    lastError = (t.cause ?: t).toString()
                    Thread.sleep(300)
                }
            }
            if (!sent) {
                println("STRETCHPLAY_FAIL $lastError")
                exitProcess(3)
            }
            println("STRETCHPLAY_OK")
            Looper.loop()
        } catch (t: Throwable) {
            println("STRETCHPLAY_FAIL $t")
            t.printStackTrace(System.out)
            exitProcess(1)
        }
    }

    /** A system Context inside a plain app_process (same trick scrcpy uses). */
    private fun systemContext(): Context {
        val atClass = Class.forName("android.app.ActivityThread")
        val ctor = atClass.getDeclaredConstructor().apply { isAccessible = true }
        val at = ctor.newInstance()
        atClass.getDeclaredField("sCurrentActivityThread").apply { isAccessible = true }.set(null, at)
        atClass.getDeclaredField("mSystemThread").apply { isAccessible = true }.setBoolean(at, true)
        return atClass.getDeclaredMethod("getSystemContext").invoke(at) as Context
    }
}

/** Delivers a Binder to the app by calling its [BinderProvider] without needing an app Context. */
object BinderSender {

    fun send(pkg: String, binder: IBinder) {
        val authority = "$pkg.bridge"
        val am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)!!
        val token = Binder()
        val getProvider = am.javaClass.methods.first { it.name == "getContentProviderExternal" && it.parameterTypes.size == 4 }
        val holder = getProvider.invoke(am, authority, 0, token, "stretchplay")
            ?: throw IllegalStateException("provider $authority not found (is StretchPlay installed?)")
        val provider = holder.javaClass.getField("provider").get(holder)
            ?: throw IllegalStateException("provider $authority is not running")

        val extras = Bundle().apply { putBinder("binder", binder) }
        val iface = Class.forName("android.content.IContentProvider")
        if (Build.VERSION.SDK_INT >= 31) {
            val src = AttributionSource.Builder(Process.myUid()).setPackageName("com.android.shell").build()
            val m = iface.getMethod(
                "call", AttributionSource::class.java, String::class.java, String::class.java, String::class.java, Bundle::class.java,
            )
            m.invoke(provider, src, authority, "binder", null, extras)
        } else {
            val m = iface.getMethod(
                "call", String::class.java, String::class.java, String::class.java, String::class.java, String::class.java, Bundle::class.java,
            )
            m.invoke(provider, "com.android.shell", null, authority, "binder", null, extras)
        }
        runCatching {
            am.javaClass.methods.firstOrNull { it.name == "removeContentProviderExternal" && it.parameterTypes.size == 2 }
                ?.invoke(am, authority, token)
        }
    }
}
