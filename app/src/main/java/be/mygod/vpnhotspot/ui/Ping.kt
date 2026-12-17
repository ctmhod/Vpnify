package be.mygod.vpnhotspot.ui

import be.mygod.vpnhotspot.xray.XrayServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/** Measures how long the server takes to answer a plain TCP connection, which is what "ping" means here. */
object Ping {
    suspend fun measure(server: XrayServer): String = withContext(Dispatchers.IO) {
        val started = System.nanoTime()
        try {
            Socket().use { s ->
                s.connect(InetSocketAddress(server.host, server.port), 4000)
            }
            val ms = (System.nanoTime() - started) / 1_000_000
            "${server.name} \u00B7 $ms ms"
        } catch (e: Throwable) {
            "No answer from ${server.name}"
        }
    }
}
