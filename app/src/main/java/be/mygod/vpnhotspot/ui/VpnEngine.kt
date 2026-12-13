package be.mygod.vpnhotspot.ui

import android.net.ConnectivityManager
import android.net.Network
import android.net.TrafficStats
import be.mygod.vpnhotspot.App.Companion.app
import be.mygod.vpnhotspot.xray.HealthGate
import be.mygod.vpnhotspot.xray.PhoneVpn
import be.mygod.vpnhotspot.xray.PhoneVpnService
import be.mygod.vpnhotspot.xray.XrayController
import be.mygod.vpnhotspot.xray.XrayServer
import be.mygod.vpnhotspot.xray.XrayService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Connect and disconnect for this device. It uses Routify's own VPN path, in the same order:
 * start the Xray engine for this phone, test the server through it, then put the phone on the VPN
 * through [PhoneVpnService], with [XrayService] keeping it alive in the background.
 */
object VpnEngine {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> get() = _connected
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> get() = _busy
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> get() = _status

    fun setStatus(text: String) { _status.value = text }

    @Volatile private var port = -1
    @Volatile private var watcher: Thread? = null
    @Volatile private var lastServer: XrayServer? = null
    @Volatile private var supervisor: Thread? = null
    @Volatile private var netCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var backoffMs = 2_000L
    /** Only one connect attempt may be in flight, whatever asks for it. */
    private val attempt = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var attemptSkipped = false
    @Volatile private var failedTries = 0
    private const val MAX_TRIES = 5

    suspend fun connect(server: XrayServer): Boolean {
        // The screen, the supervisor and the network callback can all ask at the same moment.
        // One attempt at a time, so two engine starts never race each other.
        if (!attempt.compareAndSet(false, true)) {
            attemptSkipped = true
            return false
        }
        attemptSkipped = false
        _busy.value = true
        try {
            _status.value = "Connecting..."
            // Same pre-check Routify does before connecting: a server whose TLS name is wrong gets its certificate
            // pinned first, and the saved link is updated the same way.
            val fixed = try {
                XrayController.autoFix(server).also { if (it != server) XrayController.saveLinks(
                    XrayController.savedLinks().map { l -> if (l == server.toLink()) it.toLink() else l }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                XrayController.appendLog("Pre-check: ${e.javaClass.simpleName}")
                server
            }
            val p = XrayController.startPhoneEngine(fixed)
            if (p == null) {
                val why = XrayController.logExcerpt("phone.log").take(160).ifBlank { "no engine log" }
                _status.value = "The engine did not start: $why"
                return false
            }
            val bad = withContext(Dispatchers.IO) { PhoneVpn.serverCheck(p) }
            if (bad.isNotEmpty()) {
                XrayController.stopPhoneEngine()
                XrayController.appendLog("Not connected: $bad. ${XrayController.logExcerpt("phone.log")}")
                _status.value = "The server did not answer: $bad"
                return false
            }
            port = p
            PhoneVpn.setStatus("")
            PhoneVpn.begin(p, false)
            // The VPN interface is created by the service; give it a moment, then believe only what it says.
            kotlinx.coroutines.delay(1500)
            if (PhoneVpnService.instance?.isUp() != true) {
                _status.value = PhoneVpn.status.value.ifBlank { "Android did not bring the VPN up." }
                try { XrayController.stopPhoneEngine() } catch (_: Throwable) { }
                return false
            }
            try { XrayService.start() } catch (e: Throwable) {
                XrayController.appendLog("Background notification: ${e.javaClass.simpleName}")
            }
            lastServer = fixed
            failedTries = 0
            backoffMs = 2_000L
            _connected.value = true
            _status.value = "Connected"
            startWatcher(p)
            startSupervisor()
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            XrayController.appendLog("Connect failed: ${e.javaClass.simpleName} ${e.message}")
            _status.value = "Connect failed: ${e.message?.take(120) ?: e.javaClass.simpleName}"
            return false
        } finally {
            _busy.value = false
            attempt.set(false)
        }
    }

    suspend fun disconnect() {
        _busy.value = true
        try {
            _connected.value = false
            try { PhoneVpn.stop() } catch (_: Throwable) { }
            try { XrayController.stopPhoneEngine() } catch (_: Throwable) { }
            try { XrayService.stop() } catch (_: Throwable) { }
            _status.value = ""
        } finally {
            _busy.value = false
        }
    }

    /**
     * Keeps the tunnel alive on its own: while the user wants to be connected, a tunnel that has gone away is
     * rebuilt, with growing delays so a dead server is not hammered, and a change of network triggers an immediate try.
     * Runs next to [XrayService], which is a foreground service, so it survives the app being backgrounded or swiped away.
     */
    private fun startSupervisor() {
        if (supervisor?.isAlive != true) {
            val thread = Thread {
                while (true) {
                    try {
                        Thread.sleep(5_000)
                    } catch (_: Throwable) {
                        return@Thread
                    }
                    if (!_connected.value) { backoffMs = 2_000; failedTries = 0; continue }
                    if (PhoneVpnService.instance?.isUp() == true) { backoffMs = 2_000; failedTries = 0; continue }
                    val server = lastServer ?: continue
                    val ok = runBlocking { connect(server) }
                    if (ok) {
                        backoffMs = 2_000
                        failedTries = 0
                        continue
                    }
                    if (attemptSkipped) continue // someone else is already trying
                    failedTries++
                    if (failedTries >= MAX_TRIES) {
                        // Stop trying and say so, instead of retrying a dead server for ever behind a screen
                        // that still says connected.
                        _connected.value = false
                        _status.value = "Cannot reach the server. Check the server or the network, then tap Connect."
                        try { XrayController.stopPhoneEngine() } catch (_: Throwable) { }
                        failedTries = 0
                        backoffMs = 2_000
                        continue
                    }
                    try { Thread.sleep(backoffMs) } catch (_: Throwable) { return@Thread }
                    backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                }
            }
            thread.isDaemon = true
            thread.name = "vpnify-supervisor"
            thread.start()
            supervisor = thread
        }
        if (netCallback == null) try {
            val cm = app.getSystemService(ConnectivityManager::class.java)
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    // A new network while the tunnel is up: re-point the live interface and keep it.
                    if (_connected.value && PhoneVpnService.instance?.isUp() == true) {
                        PhoneVpnService.instance?.useNetwork(network)
                        return
                    }
                    if (_connected.value) {
                        val server = lastServer ?: return
                        // connect() itself refuses when an attempt is already running, so this can never
                        // become a second concurrent engine start.
                        Thread { runBlocking { connect(server) } }.start()
                    }
                }

                override fun onLost(network: Network) {
                    // The network we were using went away. Do not tear anything down: the supervisor
                    // rebuilds only if the tunnel really stopped, and the next onAvailable re-points it.
                    XrayController.appendLog("Network lost; waiting for the next one")
                }

                override fun onCapabilitiesChanged(network: Network, caps: android.net.NetworkCapabilities) {
                    if (_connected.value && PhoneVpnService.instance?.isUp() == true &&
                        caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                        PhoneVpnService.instance?.useNetwork(network)
                    }
                }
            }
            cm.registerDefaultNetworkCallback(cb)
            netCallback = cb
        } catch (_: Throwable) { }
    }

    /** Bytes this phone has moved, or -1 when Android does not report it. */
    private fun totalMoved(): Long = try {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        if (rx < 0 || tx < 0) -1L else rx + tx
    } catch (_: Throwable) { -1L }

    /**
     * The same check Routify runs while connected: every 30 seconds a small request through the tunnel, and a server
     * that has stopped answering twice takes this device off the VPN so the normal connection works again.
     */
    private fun startWatcher(p: Int) {
        if (watcher?.isAlive == true) return
        val thread = Thread {
            var last = totalMoved()
            var tick = 0
            try {
                while (_connected.value) {
                    Thread.sleep(10_000)
                    if (!_connected.value) break
                    val now = totalMoved()
                    val moved = if (last < 0 || now < 0) -1L else now - last
                    last = now
                    if (PhoneVpnService.instance?.isUp() != true) {
                        // The tunnel went away. Stay in the "wants to be connected" state and let the
                        // supervisor rebuild it; the supervisor gives up and reports if it cannot.
                        _status.value = "Reconnecting..."
                        tick = 0
                        last = totalMoved()
                        continue
                    }
                    if (++tick % 3 == 0) PhoneVpn.failover(moved >= HealthGate.DEFAULT_BUSY_BYTES)
                }
            } catch (_: Throwable) { }
        }
        thread.isDaemon = true
        thread.name = "vpnify-watch"
        thread.start()
        watcher = thread
    }
}
