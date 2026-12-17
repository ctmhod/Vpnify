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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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

    /** Only one background measurement at a time, however many connects happen. */
    @Volatile private var measuring = false

    @Volatile private var port = -1
    @Volatile private var watcher: Thread? = null
    @Volatile private var lastServer: XrayServer? = null
    /** One dispatcher for the whole connect path, so no bare threads race the UI. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var supervisorJob: Job? = null
    @Volatile private var netCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var backoffMs = 2_000L
    /** Only one connect attempt may be in flight, whatever asks for it. */
    private val attempt = java.util.concurrent.atomic.AtomicBoolean(false)
    /** Counts Disconnects: an attempt that started before one gives up instead of finishing behind the user's back. */
    private val epoch = java.util.concurrent.atomic.AtomicInteger(0)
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
        val mine = epoch.get()
        fun stale() = epoch.get() != mine
        _busy.value = true
        try {
            _status.value = "Preparing the connection…"
            // Same pre-check Routify does before connecting: a server whose TLS name is wrong gets its certificate
            // pinned first, and the saved link is updated the same way. Every step it takes is shown on screen.
            val fixed = try {
                XrayController.autoFix(server) { step -> if (!stale()) _status.value = step }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                XrayController.appendLog("Pre-check: ${e.javaClass.simpleName}")
                server
            }
            // A setting that works for now is used for this session. Which setting is fastest is decided in the
            // background once the tunnel is up, and that decision is the one that is saved (see [measureInBackground]).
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
            port = p
            PhoneVpn.setStatus("")
            _status.value = "Putting this device on the VPN…"
            PhoneVpn.begin(p, false)
            // The service creates the interface. Give it up to six seconds, then believe only what it says.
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
            // The one and only automatic settling, and only for a server that has never been settled before.
            if (!XrayController.isTuned(fixed)) startBackgroundMeasure(fixed)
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
        if (supervisorJob?.isActive != true) {
            supervisorJob = scope.launch {
                while (isActive) {
                    delay(5_000)
                    if (!_connected.value) { backoffMs = 2_000; failedTries = 0; continue }
                    if (PhoneVpnService.instance?.isUp() == true) { backoffMs = 2_000; failedTries = 0; continue }
                    val server = lastServer ?: continue
                    val ok = connect(server)
                    if (ok) {
                        backoffMs = 2_000
                        failedTries = 0
                        continue
                    }
                    if (attemptSkipped) continue // someone else is already trying
                    failedTries++
                    if (failedTries >= MAX_TRIES) {
                        _connected.value = false
                        _status.value = "Cannot reach the server. Check the server or the network, then tap Connect."
                        try { XrayController.stopPhoneEngine() } catch (_: Throwable) { }
                        failedTries = 0
                        backoffMs = 2_000
                        continue
                    }
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
                }
            }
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
                        // connect() refuses when an attempt is already running, so this can never become
                        // a second concurrent engine start.
                        scope.launch { connect(server) }
                    }
                }

                override fun onLost(network: Network) {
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

    /**
     * Measures the other settings beside the live tunnel once, and keeps the fastest one, without a screen and without
     * asking. The tunnel is only rebuilt when a setting is clearly faster (one and a half times). The server is then
     * marked as settled for good: it is never measured or changed again, whatever happens later, and whatever the
     * person then types into it by hand stays his.
     */
    private fun startBackgroundMeasure(server: XrayServer) {
        if (measuring) return
        measuring = true
        scope.launch {
            try {
                val found = XrayController.measureInBackground(server)
                // Whatever the outcome, this server is settled now: one measurement in its life, never a loop.
                XrayController.markTuned(server)
                if (found == null) return@launch
                if (found.server.toLink() == server.toLink()) {
                    XrayController.appendLog("Background check: the saved setting is the fastest (${found.kbps} kbps)")
                    return@launch
                }
                if (!clearlyFaster(found.kbps, found.savedKbps)) {
                    XrayController.appendLog("Background check: \"${found.label}\" is not clearly faster " +
                        "(${found.kbps} vs ${found.savedKbps} kbps), the saved setting stays")
                    return@launch
                }
                XrayController.appendLog("Background check: \"${found.label}\" is faster " +
                    "(${found.kbps} vs ${found.savedKbps} kbps); saving it and switching once")
                XrayController.saveLinks(XrayController.savedLinks().map {
                    if (it == server.toLink()) found.server.toLink() else it
                })
                if (_connected.value && lastServer?.toLink() == server.toLink()) {
                    disconnect()
                    connect(found.server)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                XrayController.appendLog("Background check failed: ${e.javaClass.simpleName}")
            } finally {
                measuring = false
            }
        }
    }

    /**
     * One and a half times, and both numbers real: a setting that is only a little faster is not worth rebuilding a
     * working tunnel for, and a measurement that produced no speed says nothing at all.
     */
    internal fun clearlyFaster(bestKbps: Long, savedKbps: Long): Boolean =
        bestKbps > 0 && savedKbps > 0 && bestKbps >= savedKbps * 3 / 2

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
            var misses = 0
            try {
                while (_connected.value) {
                    Thread.sleep(10_000)
                    if (!_connected.value) break
                    val now = totalMoved()
                    val moved = if (last < 0 || now < 0) -1L else now - last
                    last = now
                    if (PhoneVpnService.instance?.isUp() != true) {
                        // One missed poll can be a hiccup. Two in a row is a real drop.
                        misses++
                        if (misses >= 2) {
                            _status.value = "Reconnecting..."
                            tick = 0
                            last = totalMoved()
                        }
                        continue
                    }
                    misses = 0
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
