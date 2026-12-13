package com.stretchplay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.IBinder
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import sun.security.x509.AlgorithmId
import sun.security.x509.CertificateAlgorithmId
import sun.security.x509.CertificateExtensions
import sun.security.x509.CertificateIssuerName
import sun.security.x509.CertificateSerialNumber
import sun.security.x509.CertificateSubjectName
import sun.security.x509.CertificateValidity
import sun.security.x509.CertificateVersion
import sun.security.x509.CertificateX509Key
import sun.security.x509.KeyIdentifier
import sun.security.x509.PrivateKeyUsageExtension
import sun.security.x509.SubjectKeyIdentifierExtension
import sun.security.x509.X500Name
import sun.security.x509.X509CertImpl
import sun.security.x509.X509CertInfo
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.Random

/** ADB client built into the app: keys are generated once and kept in the app's files. */
class StretchAdbManager private constructor(ctx: Context) : AbsAdbConnectionManager() {
    private var privKey: PrivateKey
    private var cert: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        val keyFile = File(ctx.filesDir, "adb_key.der")
        val certFile = File(ctx.filesDir, "adb_cert.der")
        var k: PrivateKey? = null
        var c: Certificate? = null
        try {
            if (keyFile.exists() && certFile.exists()) {
                k = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                c = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(certFile.readBytes()))
            }
        } catch (_: Throwable) {
            k = null
            c = null
        }
        if (k == null || c == null) {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048, SecureRandom())
            val pair = kpg.generateKeyPair()
            val pub = pair.public
            val priv = pair.private
            k = priv
            val algo = "SHA512withRSA"
            val notBefore = Date()
            val notAfter = Date(System.currentTimeMillis() + 10L * 365 * 24 * 3600 * 1000)
            val ext = CertificateExtensions()
            ext.set("SubjectKeyIdentifier", SubjectKeyIdentifierExtension(KeyIdentifier(pub).identifier))
            val name = X500Name("CN=StretchPlay")
            ext.set("PrivateKeyUsage", PrivateKeyUsageExtension(notBefore, notAfter))
            val info = X509CertInfo()
            info.set("version", CertificateVersion(2))
            info.set("serialNumber", CertificateSerialNumber(Random().nextInt() and Int.MAX_VALUE))
            info.set("algorithmID", CertificateAlgorithmId(AlgorithmId.get(algo)))
            info.set("subject", CertificateSubjectName(name))
            info.set("key", CertificateX509Key(pub))
            info.set("validity", CertificateValidity(notBefore, notAfter))
            info.set("issuer", CertificateIssuerName(name))
            info.set("extensions", ext)
            val impl = X509CertImpl(info)
            impl.sign(priv, algo)
            c = impl
            runCatching {
                keyFile.writeBytes(priv.encoded)
                certFile.writeBytes(impl.encoded)
            }
        }
        privKey = k!!
        cert = c!!
    }

    override fun getPrivateKey(): PrivateKey = privKey
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "StretchPlay"

    companion object {
        @Volatile private var inst: StretchAdbManager? = null

        fun get(ctx: Context): StretchAdbManager =
            inst ?: synchronized(this) { inst ?: StretchAdbManager(ctx.applicationContext).also { inst = it } }

        fun connectedNow(): Boolean = try { inst?.isConnected == true } catch (_: Throwable) { false }
    }
}

/** Starts the service through the built-in ADB connection. */
object AdbEngine {

    fun isPaired(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("adb_paired", false)

    fun setPaired(ctx: Context, v: Boolean) =
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("adb_paired", v).apply()

    /** Blocking. Connects to the phone's own adbd (Wireless debugging). */
    fun connect(ctx: Context): Boolean {
        val m = StretchAdbManager.get(ctx)
        if (m.isConnected) return true
        return m.autoConnect(ctx, 10_000)
    }

    /** Blocking. Returns the service Binder and the open ADB stream to close when done. */
    fun start(ctx: Context): Pair<IBinder, Closeable> {
        L.load(ctx)
        if (!connect(ctx)) throw IllegalStateException(L.t("adb_conn_fail"))
        val m = StretchAdbManager.get(ctx)
        BinderProvider.reset()
        val apk = ctx.applicationInfo.sourceDir
        val cmd = "CLASSPATH='$apk' exec /system/bin/app_process /system/bin " +
            "--nice-name=stretchplay_adb com.stretchplay.AdbServer ${ctx.packageName}"
        val stream = m.openStream("shell:$cmd")
        val log = StringBuffer()
        Thread {
            runCatching { stream.openInputStream().bufferedReader().forEachLine { log.append(it).append('\n') } }
        }.start()
        val binder = BinderProvider.await(15_000)
        if (binder == null) {
            runCatching { stream.close() }
            throw IllegalStateException(L.t("adb_server_fail") + "\n" + log.toString().takeLast(700))
        }
        return binder to stream
    }
}

/** Finds the pairing port with mDNS and asks for the 6-digit code through a notification. */
object AdbPairing {
    private const val CHANNEL = "pairing"
    private const val NOTIF_ID = 42
    private var nsd: NsdManager? = null
    private var listener: NsdManager.DiscoveryListener? = null
    @Volatile var onResult: ((Boolean, String) -> Unit)? = null

    fun start(ctx: Context) {
        stop()
        val app = ctx.applicationContext
        L.load(app)
        val mgr = app.getSystemService(Context.NSD_SERVICE) as NsdManager
        nsd = mgr
        val dl = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            @Suppress("DEPRECATION")
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(si: NsdServiceInfo) {
                        val host = si.host?.hostAddress ?: return
                        postPrompt(app, host, si.port)
                    }
                })
            }
        }
        listener = dl
        mgr.discoverServices("_adb-tls-pairing._tcp", NsdManager.PROTOCOL_DNS_SD, dl)
    }

    fun stop() {
        runCatching { listener?.let { nsd?.stopServiceDiscovery(it) } }
        listener = null
    }

    private fun manager(ctx: Context): NotificationManager {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Pairing", NotificationManager.IMPORTANCE_HIGH))
        }
        return nm
    }

    private fun postPrompt(ctx: Context, host: String, port: Int) {
        val nm = manager(ctx)
        val ri = RemoteInput.Builder("code").setLabel(L.t("pair_code_label")).build()
        val i = Intent(ctx, PairReceiver::class.java).putExtra("host", host).putExtra("port", port)
        val pi = PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        val action = Notification.Action.Builder(
            Icon.createWithResource(ctx, android.R.drawable.ic_dialog_info), L.t("pair_enter"), pi,
        ).addRemoteInput(ri).build()
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(L.t("pair_notif_title"))
            .setContentText(L.t("pair_notif_text"))
            .addAction(action)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        nm.notify(NOTIF_ID, n)
    }

    fun finish(ctx: Context, ok: Boolean, msg: String) {
        val nm = manager(ctx)
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(L.t("pair_notif_title"))
            .setContentText(if (ok) L.t("pair_done") else L.t("pair_failed") + ": " + msg.take(80))
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, n)
        if (ok) stop()
        onResult?.invoke(ok, msg)
    }
}

/** Receives the pairing code typed into the notification. */
class PairReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        L.load(context)
        val code = RemoteInput.getResultsFromIntent(intent)?.getCharSequence("code")?.toString()?.trim()
        val host = intent.getStringExtra("host")
        val port = intent.getIntExtra("port", 0)
        if (code.isNullOrEmpty() || host == null || port == 0) return
        val pending = goAsync()
        val app = context.applicationContext
        Thread {
            var ok = false
            var msg = ""
            try {
                ok = StretchAdbManager.get(app).pair(host, port, code)
                if (!ok) msg = "wrong code?"
            } catch (t: Throwable) {
                msg = t.message ?: t.toString()
            }
            if (ok) AdbEngine.setPaired(app, true)
            AdbPairing.finish(app, ok, msg)
            pending.finish()
        }.start()
    }
}
