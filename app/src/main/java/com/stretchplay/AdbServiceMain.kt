package com.stretchplay

import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Parcel

object AdbServiceMain {
    @JvmStatic
    fun main(args: Array<String>) {
        Looper.prepareMainLooper()
        try {
            org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("L")
            
            val service = StretchService()
            val binder = service as IBinder

            val am = Class.forName("android.app.ActivityManager")
                .getMethod("getService")
                .invoke(null) as IBinder

            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            data.writeInterfaceToken("android.app.IActivityManager")
            data.writeString("com.stretchplay")
            data.writeString("com.stretchplay.AdbContentProvider")
            data.writeString(null)
            data.writeString("sendBinder")
            data.writeString(null)

            val extras = Bundle()
            extras.putBinder("binder", binder)
            extras.writeToParcel(data, 0)

            am.transact(IBinder.FIRST_CALL_TRANSACTION + 29, data, reply, 0)
            reply.readException()
            
            Looper.loop()
        } catch (e: Throwable) {
            e.printStackTrace()
        }
    }
}
