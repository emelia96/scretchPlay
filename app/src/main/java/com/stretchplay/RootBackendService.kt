package com.stretchplay

import android.content.Intent
import android.os.IBinder
import com.topjohnwu.superuser.ipc.RootService

class RootBackendService : RootService() {
    private var impl: StretchService? = null

    override fun onBind(intent: Intent): IBinder {
        val s = StretchService(this)
        impl = s
        return s
    }

    override fun onDestroy() {
        impl?.shutdown()
        super.onDestroy()
    }
}
