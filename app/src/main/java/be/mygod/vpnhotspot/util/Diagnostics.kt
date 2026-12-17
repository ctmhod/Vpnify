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
 * Diagnostic only: what the tunnel can do right now, written down so it can be copied and read.
 *
 * The probes run from the moment the app opens, not only once a connection is up, so a connection that never comes up
 * still leaves a record. Each line walks the steps a browser walks through the phone's own SOCKS port: open TCP, then
 * finish TLS. Whenever that fails, one more line says what the server itself answers when the tunnel is not in the way,
 * because that is where the two stories usually part: the tunnel can only do what the phone can do to the server.
 *
 * It changes nothing about the tunnel: one TLS handshake to one small address every twenty seconds.
 */
object Diagnostics {
    private const val MAX_BYTES = 200_000
    private const val CANARY_HOST = "connectivitycheck.gstatic.com"
    private const val EVERY_MS = 20_000L

    @Volatile private var thread: Thread? = null

    fun file(context: Context) = File(context.filesDir, "vpnify-diagnose.log")

    /** Starts the probes, or does nothing when they are already running. */
    @Synchronized
    fun start(context: Context) {
        if (thread?.isAlive == true) return
        val out = file(context.applicationContext)
        val port = XrayController.PHONE_PORT
        val t = Thread {
            append(out, now() + " probes started: local proxy port " + port + ", listening " + (if (listening(port)) "yes" else "no"))
            append(out, directLine())
            while (!Thread.currentThread().isInterrupted) {
                fun once(): String = try {
                    probe(port)
                } catch (e: Throwable) {
                    (now() + " the probe itself failed: " + e.javaClass.simpleName + " " + (e.message ?: "")).trim()
                }
                var line = once()
                if (!line.contains(" ok: ")) {
                    // A lost packet looks exactly like a dead path, so one more try before calling it a failure.
                    append(out, now() + " that attempt failed, trying once more")
                    line = once()
                }
                append(out, line)
                if (!line.contains(" ok: ")) append(out, directLine())
                try {
                    Thread.sleep(EVERY_MS)
                } catch (_: InterruptedException) {
                    break
                }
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

    private fun listening(port: Int): Boolean = try {
        java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), 400); true }
    } catch (_: Throwable) { false }

    private fun trustAll() = object : javax.net.ssl.X509TrustManager {
        override fun checkClientTrusted(c: Array<java.security.cert.X509Certificate>?, a: String?) {}
        override fun checkServerTrusted(c: Array<java.security.cert.X509Certificate>?, a: String?) {}
        override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = arrayOf()
    }

    private fun commonName(c: java.security.cert.X509Certificate): String =
        Regex("CN=([^,]+)").find(c.subjectX500Principal.name)?.groupValues?.get(1) ?: c.subjectX500Principal.name.take(40)

    /** The selected server, with the tunnel out of the way: the same TCP and TLS the engine has to do first. */
    private fun directLine(): String {
        val s = try {
            XrayController.parsedServer(XrayController.selected)
        } catch (_: Throwable) {
            null
        } ?: return now() + " direct: no server selected"
        val name = s.sni.ifEmpty { s.wsHost.ifEmpty { s.host } }
        val began = System.currentTimeMillis()
        fun ms() = System.currentTimeMillis() - began
        var raw: java.net.Socket? = null
        return try {
            raw = java.net.Socket()
            raw.connect(java.net.InetSocketAddress(s.host, s.port), 8_000)
            val tcp = ms()
            raw.soTimeout = 8_000
            val ctx = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll()), null) }
            val ssl = ctx.socketFactory.createSocket(raw, name, s.port, true) as SSLSocket
            ssl.sslParameters = ssl.sslParameters.apply {
                if (!Regex("^[0-9.]+$").matches(name) && ':' !in name) serverNames = listOf(javax.net.ssl.SNIHostName(name))
            }
            ssl.soTimeout = 8_000
            ssl.startHandshake()
            val proto = ssl.session.protocol
            val cert = ssl.session.peerCertificates[0] as java.security.cert.X509Certificate
            try { ssl.close() } catch (_: Throwable) { }
            now() + " direct: TCP " + tcp + " ms, TLS ok (" + proto + "), certificate for " + commonName(cert) + ", " + ms() + " ms"
        } catch (e: Throwable) {
            now() + " direct: " + e.javaClass.simpleName + " after " + ms() + " ms to " + s.host + ":" + s.port + " with sni " + name
        } finally {
            try { raw?.close() } catch (_: Throwable) { }
        }
    }

    /** One walk through the tunnel: TCP to the canary, then TLS, timed step by step. */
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
            if (i.read(hello) != 2 || hello[1].toInt() != 0) return now() + " proxy refused the SOCKS handshake"
            val host = CANARY_HOST.toByteArray()
            o.write(byteArrayOf(5, 1, 0, 3, host.size.toByte()) + host + byteArrayOf(1, 0xBB.toByte()))
            o.flush()
            val reply = ByteArray(10)
            var n = 0
            while (n < 10) {
                val k = i.read(reply, n, 10 - n)
                if (k < 0) return now() + " the tunnel closed the connection while opening TCP to " + CANARY_HOST + " (" + ms() + " ms)"
                n += k
            }
            if (reply[1].toInt() != 0) return now() + " TCP to " + CANARY_HOST + ":443 refused by the server (code " + reply[1] + ", " + ms() + " ms)"
            val tcpMs = ms()
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(null as java.security.KeyStore?)
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, factory.trustManagers, null)
            val ssl = ctx.socketFactory.createSocket(s, CANARY_HOST, 443, true) as SSLSocket
            ssl.sslParameters = ssl.sslParameters.apply { serverNames = listOf(javax.net.ssl.SNIHostName(CANARY_HOST)) }
            // Three seconds, not eight: the probe is there to say quickly that this path is not carrying TLS.
            ssl.soTimeout = 3_000
            val tlsBegan = ms()
            try {
                ssl.startHandshake()
            } catch (e: Throwable) {
                return now() + " TLS to " + CANARY_HOST + " failed after TCP was open (tcp " + tcpMs + " ms, tls " + (ms() - tlsBegan) + " ms): " +
                    (e.javaClass.simpleName + " " + (e.message ?: "")).trim()
            }
            val proto = ssl.session.protocol
            try { ssl.close() } catch (_: Throwable) { }
            return now() + " ok: TCP " + tcpMs + " ms, TLS " + (ms() - tlsBegan) + " ms (" + proto + "), total " + ms() + " ms"
        } catch (e: java.net.SocketTimeoutException) {
            return now() + " timed out after " + ms() + " ms (last step: " + (if (socket?.isConnected == true) "inside the tunnel" else "reaching the local proxy") + ")"
        } catch (e: Throwable) {
            return now() + " failed after " + ms() + " ms: " + (e.javaClass.simpleName + " " + (e.message ?: "")).trim()
        } finally {
            try { socket?.close() } catch (_: Throwable) { }
        }
    }

    /**
     * Everything a person can copy in one tap: what the app is running, what the tunnel is set to, the probes above,
     * both engine logs and the app log. Ids and links are hidden by [AppLog.redact]; a section with nothing in it says
     * why it is empty instead of leaving a blank space.
     */
    fun report(context: Context): String {
        return try {
            val sb = StringBuilder()
            sb.appendLine("Vpnify " + be.mygod.vpnhotspot.BuildConfig.VERSION_NAME + " (" + be.mygod.vpnhotspot.BuildConfig.VERSION_CODE + ")")
            val all = XrayController.savedServers()
            sb.appendLine("servers: " + all.size + ", selected index " + XrayController.selected)
            sb.appendLine("server: " + (all.getOrNull(XrayController.selected)?.describe() ?: "none"))
            sb.appendLine("tunnel MTU " + XrayController.currentMtu() + " | DNS " + XrayController.dnsServer)
            sb.appendLine("last connection trial: " + XrayController.lastTrialInfo().ifEmpty { "(none yet)" })
            sb.appendLine("pinned certificate for this server: " + XrayController.pinState())
            sb.appendLine()
            sb.appendLine("---- probes: the tunnel every 20 s, the server directly whenever the tunnel fails ----")
            val f = file(context)
            sb.appendLine(when {
                !f.exists() -> "no probe file: nothing started the probes"
                f.length() == 0L -> "the probe file is empty: the probes started but wrote nothing"
                else -> f.readText().takeLast(12_000).trim()
            })
            sb.appendLine()
            sb.appendLine("---- engine log, phone.log ----")
            sb.appendLine(XrayController.logSection("phone.log", 400))
            sb.appendLine()
            sb.appendLine("---- engine log, test.log (the trial engine) ----")
            sb.appendLine(XrayController.logSection("test.log", 150))
            sb.appendLine()
            sb.appendLine("---- app log ----")
            sb.appendLine(AppLog.read().takeLast(8_000).trim().ifEmpty { "(empty)" })
            sb.toString()
        } catch (e: Throwable) {
            "Vpnify log could not be built: " + e.javaClass.simpleName
        }
    }
}
