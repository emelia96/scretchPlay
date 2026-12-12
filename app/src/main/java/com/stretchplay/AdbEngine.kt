package com.stretchplay

import com.tananaev.adblib.AdbConnection
import com.tananaev.adblib.AdbCrypto
import java.net.Socket

object AdbEngine {
    private var connection: AdbConnection? = null
    private var crypto: AdbCrypto? = null

    fun init() {
        if (crypto == null) {
            crypto = AdbCrypto.generateAdbKeyPair(null)
        }
    }

    fun pair(host: String, port: Int, code: String): Boolean {
        return try {
            val socket = Socket(host, port)
            val paired = AdbCrypto.pair(socket, code, crypto)
            socket.close()
            paired
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun connect(host: String, port: Int): Boolean {
        return try {
            val socket = Socket(host, port)
            connection = AdbConnection.create(socket, crypto)
            connection?.connect()
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun execute(cmd: String) {
        try {
            connection?.open("shell:$cmd")?.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
