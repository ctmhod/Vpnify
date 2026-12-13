package be.mygod.vpnhotspot.root

import be.mygod.vpnhotspot.limits.RunShell

/**
 * Vpnify never uses root: it is a plain VPN app, and a VPN interface does not need it. This stands in for Routify's
 * root session so the engine file stays exactly as it is. Every root-only path in the engine asks here and fails
 * immediately, which is what we want: no firewall rules are ever applied.
 */
object RootManager {
    class Client {
        fun execute(command: RunShell): Boolean = throw UnsupportedOperationException("Vpnify does not use root")
    }

    suspend fun <T> use(block: suspend (Client) -> T): T = block(Client())

    suspend fun closeExisting() { }
}
