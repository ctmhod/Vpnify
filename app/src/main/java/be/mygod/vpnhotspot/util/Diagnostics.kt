package be.mygod.vpnhotspot.util

import android.content.Context
import be.mygod.vpnhotspot.xray.XrayController

/**
 * The error log behind Settings > Error log, which his other apps have too: one tap copies what the app is running, what
 * the tunnel is set to and the last lines of both engine logs.
 *
 * It reads and writes nothing that decides anything: no probe runs in the background, nothing is measured and nothing is
 * changed. The engine's own log is the record, and this only hands it over.
 */
object Diagnostics {

    /**
     * Everything a person can copy in one tap. Ids and links are hidden by [AppLog.redact] inside the engine log reader; a
     * section with nothing in it says why it is empty instead of leaving a blank space.
     */
    fun report(context: Context): String {
        return try {
            val sb = StringBuilder()
            sb.appendLine("Vpnify " + be.mygod.vpnhotspot.BuildConfig.VERSION_NAME + " (" + be.mygod.vpnhotspot.BuildConfig.VERSION_CODE + ")")
            val all = XrayController.savedServers()
            sb.appendLine("servers: " + all.size + ", selected index " + XrayController.selected)
            sb.appendLine("server: " + (all.getOrNull(XrayController.selected)?.describe() ?: "none"))
            sb.appendLine("tunnel: 1500, IPv4 only | DNS " + XrayController.dnsServer)
            sb.appendLine()
            sb.appendLine("---- engine log, phone.log ----")
            sb.appendLine(XrayController.logSection("phone.log", 400))
            sb.appendLine()
            sb.appendLine("---- engine log, test.log (the pre-connect check) ----")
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
