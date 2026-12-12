package com.stretchplay

import com.tananaev.adblib.AdbConnection
import com.tananaev.adblib.AdbCrypto
import java.net.Socket

object AdbEngine {
    private var connection: AdbConnection? = null
    private var crypto: AdbCrypto? = null

    fun init() {
        if (crypto == null) {
            // Generate key pair (diperlukan untuk autentikasi)
            crypto = AdbCrypto.generateAdbKeyPair(null)
        }
    }

    // Fungsi pair dihapus karena tidak didukung library ini
    // Jika ingin pairing, gunakan library libadb-android (lihat catatan di bawah)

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
