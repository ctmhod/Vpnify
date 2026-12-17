package be.mygod.vpnhotspot.util

import android.content.Context
import be.mygod.vpnhotspot.xray.XrayController
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory

/**
 * Diagnostic only: one line every twenty seconds about what the tunnel can do right now.
 *
 * Each line walks the same three steps a browser walks, through the phone's own SOCKS port: resolve a name and open a
 * TCP connection to it, then finish a TLS handshake. The line says how long each step took, and when one fails it says
 * which step and why. The engine's own log holds the same story for every real destination the apps use.
 *
 * It changes nothing about the tunnel: one TLS handshake to one small address every twenty seconds.
 */
object Diagnostics {
    private const val MAX_BYTES = 200_000
    private const val CANARY_HOST = "connectivitycheck.gstatic.com"
    private const val EVERY_MS = 20_000L

    private var thread: Thread? = null

    fun file(context: Context) = File(context.filesDir, "vpnify-diagnose.log")

    /** Starts the probes, or does nothing when they are already running. */
    @Synchronized
    fun start(context: Context) {
        if (thread?.isAlive == true) return
        val out = file(context.applicationContext)
        val port = XrayController.PHONE_PORT
        val t = Thread {
            try {
                while (!Thread.currentThread().isInterrupted) {
                    val line = probe(port)
                    append(out, line)
                    Thread.sleep(EVERY_MS)
                }
            } catch (_: InterruptedException) {
            } catch (_: Throwable) {
            }
        }
        t.isDaemon = true
        t.name = "vpnify-diagnose"
        t.start()
        thread = t
    }

    @Synchronized
    fun stop() {
        thread?.interrupt()
        thread = null
    }

    private fun append(out: File, line: String) {
        try {
            if (out.length() > MAX_BYTES) {
                val keep = out.readText().takeLast(MAX_BYTES / 2)
                out.writeText(keep)
            }
            out.appendText(line + "\n")
        } catch (_: Throwable) { }
    }

    private fun now(): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    /** One walk through proxy, TCP and TLS, timed step by step. */
    private fun probe(port: Int): String {
        val began = System.currentTimeMillis()
        fun ms() = System.currentTimeMillis() - began
        var socket: java.net.Socket? = null
        try {
            val s = java.net.Socket()
            socket = s
            s.connect(java.net.InetSocketAddress("127.0.0.1", port), 2_000)
            s.soTimeout = 6_000
            val o = s.getOutputStream()
            val i = s.getInputStream()
            o.write(byteArrayOf(5, 1, 0)); o.flush()
            val hello = ByteArray(2)
            if (i.read(hello) != 2 || hello[1].toInt() != 0) return "${now()} proxy refused the SOCKS handshake"
            val host = CANARY_HOST.toByteArray()
            o.write(byteArrayOf(5, 1, 0, 3, host.size.toByte()) + host + byteArrayOf(1, 0xBB.toByte()))
            o.flush()
            val reply = ByteArray(10)
            var n = 0
            while (n < 10) {
                val k = i.read(reply, n, 10 - n)
                if (k < 0) return "${now()} the tunnel closed the connection while opening TCP to $CANARY_HOST (${ms()} ms)"
                n += k
            }
            if (reply[1].toInt() != 0) return "${now()} TCP to $CANARY_HOST:443 refused by the server (code ${reply[1]}, ${ms()} ms)"
            val tcpMs = ms()
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as java.security.KeyStore?)
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, factory.trustManagers, null)
            val ssl = ctx.socketFactory.createSocket(s, CANARY_HOST, 443, true) as SSLSocket
            ssl.sslParameters = ssl.sslParameters.apply { serverNames = listOf(javax.net.ssl.SNIHostName(CANARY_HOST)) }
            ssl.soTimeout = 8_000
            val tlsBegan = ms()
            try {
                ssl.startHandshake()
            } catch (e: Throwable) {
                return "${now()} TLS to $CANARY_HOST failed after TCP was open (tcp ${tcpMs} ms, tls ${ms() - tlsBegan} ms): " +
                    "${e.javaClass.simpleName} ${e.message?.take(80) ?: ""}".trim()
            }
            val proto = ssl.session.protocol
            try { ssl.close() } catch (_: Throwable) { }
            return "${now()} ok: TCP ${tcpMs} ms, TLS ${ms() - tlsBegan} ms ($proto), total ${ms()} ms"
        } catch (e: java.net.SocketTimeoutException) {
            return "${now()} timed out after ${ms()} ms (last step: ${if (socket?.isConnected == true) "inside the tunnel" else "reaching the local proxy"})"
        } catch (e: Throwable) {
            return "${now()} failed after ${ms()} ms: ${e.javaClass.simpleName} ${e.message?.take(80) ?: ""}".trim()
        } finally {
            try { socket?.close() } catch (_: Throwable) { }
        }
    }

    /**
     * Everything a person can copy in one tap: what the app is running, what the tunnel is set to, the probes above,
     * and the engine's own log for real destinations. Ids, links and addresses are hidden by [AppLog.redact].
     */
    fun report(context: Context): String = try {
        val sb = StringBuilder()
        sb.appendLine("Vpnify " + be.mygod.vpnhotspot.BuildConfig.VERSION_NAME + " (" + be.mygod.vpnhotspot.BuildConfig.VERSION_CODE + ")")
        val server = XrayController.savedServers().getOrNull(XrayController.selected)
        sb.appendLine("server: " + (server?.describe() ?: "none"))
        sb.appendLine("tunnel MTU 1280 | DNS " + XrayController.dnsServer)
        sb.appendLine()
        sb.appendLine("---- tunnel probes (DNS+TCP+TLS through the tunnel, every 20 s) ----")
        sb.appendLine(file(context).takeIf { it.exists() }?.readText()?.takeLast(12_000)?.trim().orEmpty())
        sb.appendLine()
        sb.appendLine("---- engine log ----")
        sb.appendLine(AppLog.redact(XrayController.phoneLogTail(400)))
        sb.appendLine()
        sb.appendLine("---- app log ----")
        sb.appendLine(AppLog.read().takeLast(8_000).trim())
        sb.toString()
    } catch (e: Throwable) {
        "Vpnify log could not be built: ${e.javaClass.simpleName}"
    }
}
