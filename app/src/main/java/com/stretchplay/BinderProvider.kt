package com.stretchplay

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Receives the service Binder from the ADB-started shell process.
 * Protected by a signature-level permission that only shell/system hold.
 */
class BinderProvider : ContentProvider() {

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method == "binder") {
            val b = extras?.getBinder("binder")
            if (b != null) {
                binder = b
                latch.countDown()
            }
        }
        return Bundle.EMPTY
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        @Volatile private var binder: IBinder? = null
        @Volatile private var latch = CountDownLatch(1)

        fun reset() {
            binder = null
            latch = CountDownLatch(1)
        }

        fun await(ms: Long): IBinder? {
            latch.await(ms, TimeUnit.MILLISECONDS)
            return binder?.takeIf { it.pingBinder() }
        }
    }
}
