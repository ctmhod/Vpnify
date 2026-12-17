package be.mygod.vpnhotspot.ui

import be.mygod.vpnhotspot.xray.PhoneVpn
import be.mygod.vpnhotspot.xray.PhoneVpnService
import be.mygod.vpnhotspot.xray.XrayController
import be.mygod.vpnhotspot.xray.XrayServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * Connect and disconnect for this device, in Routify's own order and with nothing added: check the saved link once,
 * start the engine for this phone, send one small request through it, then put the phone on the VPN.
 *
 * Nothing here measures the line, reconnects by itself, restarts the tunnel or writes to a saved server. What runs is
 * exactly what the person saved, and the only thing that changes the connection is his own tap.
 */
object VpnEngine {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> get() = _connected
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> get() = _busy
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> get() = _status

    fun setStatus(text: String) { _status.value = text }

    /** Counts Disconnects: an attempt that started before one gives up instead of finishing behind the user's back. */
    private val epoch = java.util.concurrent.atomic.AtomicInteger(0)
    /** Only one connect attempt may be in flight, whatever asks for it. */
    private val attempt = java.util.concurrent.atomic.AtomicBoolean(false)

    suspend fun connect(server: XrayServer): Boolean {
        if (!attempt.compareAndSet(false, true)) return false
        val mine = epoch.get()
        fun stale() = epoch.get() != mine
        _busy.value = true
        try {
            _status.value = "Preparing the connection…"
            // Routify's pre-connect check, and it tests only the link he saved: it never switches ALPN, fingerprint or
            // multiplexing, and it never writes anything back to the saved server.
            val fixed = try {
                XrayController.autoFix(server) { step -> if (!stale()) _status.value = step }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                XrayController.appendLog("Pre-check: ${e.javaClass.simpleName}")
                server
            }
            if (stale()) { XrayController.appendLog("Connect: cancelled during the server check"); return false }
            _status.value = "Starting the connection engine…"
            val p = XrayController.startPhoneEngine(fixed)
            if (p == null) {
                XrayController.appendLog("Phone engine did not start: ${XrayController.logExcerpt("phone.log")}")
                _status.value = "The connection engine did not start. Close the app, open it again and try once more."
                return false
            }
            if (stale()) { XrayController.stopPhoneEngine(); return false }
            _status.value = "Checking the server…"
            val bad = withContext(Dispatchers.IO) { PhoneVpn.serverCheck(p) }
            if (bad.isNotEmpty()) {
                XrayController.stopPhoneEngine()
                XrayController.appendLog("Not connected: $bad. ${XrayController.logExcerpt("phone.log")}")
                _status.value = "The server did not answer: ${Messages.reason(bad)}"
                return false
            }
            if (stale()) { XrayController.stopPhoneEngine(); return false }
            PhoneVpn.setStatus("")
            _status.value = "Putting this device on the VPN…"
            PhoneVpn.begin(p, false)
            // The service creates the interface and starts the engine's background notification itself.
            var up = false
            for (i in 0 until 12) {
                if (PhoneVpnService.instance?.isUp() == true) { up = true; break }
                delay(500)
            }
            if (!up) {
                _status.value = PhoneVpn.status.value.ifBlank { "Android did not bring the VPN up. Try again." }
                try { XrayController.stopPhoneEngine() } catch (_: Throwable) { }
                return false
            }
            if (stale()) {
                try { PhoneVpn.stop() } catch (_: Throwable) { }
                try { XrayController.stopPhoneEngine() } catch (_: Throwable) { }
                return false
            }
            _connected.value = true
            _status.value = "Connected"
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            XrayController.appendLog("Connect failed: ${e.javaClass.simpleName} ${e.message}")
            _status.value = "The connection failed. Try again."
            return false
        } finally {
            _busy.value = false
            attempt.set(false)
        }
    }

    suspend fun disconnect() {
        // Anything already in flight belongs to before this tap: it must not bring the VPN back.
        epoch.incrementAndGet()
        _busy.value = true
        try {
            _connected.value = false
            try { PhoneVpn.stop() } catch (_: Throwable) { }
            try { XrayController.stopPhoneEngine() } catch (_: Throwable) { }
            _status.value = ""
        } finally {
            _busy.value = false
        }
    }
}
