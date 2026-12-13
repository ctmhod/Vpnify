package be.mygod.vpnhotspot.ui

import android.content.Context
import android.net.TrafficStats
import android.os.Process
import be.mygod.vpnhotspot.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Measurement only. While the VPN is up this records, every ten seconds:
 *  - what the whole phone moved (all apps together),
 *  - what Vpnify itself moved. Vpnify is the one app excluded from its own VPN, so its bytes are the tunnel's outer
 *    connection to the server plus any update it downloaded. That number is the traffic that legitimately leaves
 *    the tunnel,
 *  - what each installed app moved.
 *
 * How to read it: if an app's bytes are larger than Vpnify's over the same window, that app's traffic did not go
 * through the tunnel. If the apps add up to roughly what Vpnify moved, everything went through the tunnel and the
 * bytes on the operator's own counter are the same bytes, counted differently.
 *
 * It changes nothing about the tunnel: no new permission, no engine setting, no traffic is touched.
 */
object TrafficWatch {

    private const val INTERVAL_MS = 10_000L
    private const val KEEP_LINES = 400
    private const val MAX_APPS = 6

    private var job: Job? = null

    fun logFile(context: Context) = File(context.filesDir, "vpnify-traffic.log")

    /** Starts sampling, or does nothing if it is already running. */
    @Synchronized
    fun start(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        val out = logFile(app)
        out.parentFile?.mkdirs()
        if (!out.exists() || out.length() == 0L) {
            out.writeText(
                "Traffic sample. Every 10 s: phone total, Vpnify itself, and the apps that moved the most.\n" +
                "Vpnify is outside its own VPN, so its number is the tunnel's outer connection (plus any app update).\n" +
                "If an app moved more than Vpnify did in the same window, that app's traffic did not go through the tunnel.\n" +
                "One line per sample, oldest first.\n\n")
        }
        job = CoroutineScope(Dispatchers.IO).launch {
            val pm = app.packageManager
            val myUid = Process.myUid()
            var lastTotal = -1L
            var lastOwn = -1L
            var lastUid = HashMap<Int, Long>()
            var warnedUnavailable = false
            var ticks = 0
            while (isActive) {
                delay(INTERVAL_MS)
                ticks++
                try {
                    val totalRx = TrafficStats.getTotalRxBytes()
                    val totalTx = TrafficStats.getTotalTxBytes()
                    val total = if (totalRx < 0 || totalTx < 0) -1L else totalRx + totalTx
                    val ownRx = TrafficStats.getUidRxBytes(myUid)
                    val ownTx = TrafficStats.getUidTxBytes(myUid)
                    val own = if (ownRx < 0 || ownTx < 0) -1L else ownRx + ownTx

                    // Per-app counters. Not available on every Android build; when they are not, say so once.
                    val now = HashMap<Int, Long>()
                    var perAppOk = true
                    val uids = try {
                        pm.getInstalledApplications(0).map { it.uid }.distinct()
                    } catch (_: Throwable) { emptyList() }
                    for (u in uids) {
                        val rx = TrafficStats.getUidRxBytes(u)
                        val tx = TrafficStats.getUidTxBytes(u)
                        if (rx < 0 || tx < 0) { perAppOk = false; continue }
                        now[u] = rx + tx
                    }
                    if (!perAppOk && !warnedUnavailable) {
                        warnedUnavailable = true
                        append(out, "note: this Android build does not expose per-app byte counters, so only the phone total and Vpnify are shown")
                    }

                    val dTotal = if (total >= 0 && lastTotal >= 0) total - lastTotal else -1L
                    val dOwn = if (own >= 0 && lastOwn >= 0) own - lastOwn else -1L
                    val movers = ArrayList<Pair<String, Long>>()
                    if (perAppOk && lastUid.isNotEmpty()) {
                        for ((u, v) in now) {
                            val before = lastUid[u] ?: v
                            val d = v - before
                            if (d > 0 && u != myUid) {
                                val name = try { pm.getNameForUid(u) ?: u.toString() } catch (_: Throwable) { u.toString() }
                                movers.add(name.substringBefore(':') to d)
                            }
                        }
                    }
                    val top = movers.sortedByDescending { it.second }.take(MAX_APPS)
                    val line = buildString {
                        append("t=").append(ticks * 10).append("s")
                        append("  phone ").append(mb(dTotal))
                        append("  vpnify ").append(mb(dOwn))
                        if (top.isEmpty()) append("  apps -")
                        else {
                            append("  apps ")
                            append(top.joinToString(", ") { it.first + " " + mb(it.second) })
                        }
                    }
                    append(out, line)
                    if (total >= 0) lastTotal = total
                    if (own >= 0) lastOwn = own
                    if (perAppOk && now.isNotEmpty()) lastUid = now
                } catch (_: Throwable) { }
            }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
    }

    fun read(context: Context): String = try {
        logFile(context).takeIf { it.exists() }?.readText().orEmpty()
    } catch (_: Throwable) { "" }

    private fun mb(v: Long): String = when {
        v < 0 -> "?"
        v < 1024 -> "$v B"
        v < 1024 * 1024 -> String.format("%.1f KB", v / 1024.0)
        else -> String.format("%.2f MB", v / (1024.0 * 1024.0))
    }

    @Synchronized
    private fun append(f: File, line: String) {
        try {
            val old = if (f.exists()) f.readText() else ""
            val kept = old.lines().let { if (it.size > KEEP_LINES) it.take(4) + it.takeLast(KEEP_LINES - 4) else it }
            f.writeText(kept.joinToString("\n") + line + "\n")
        } catch (_: Throwable) { }
    }
}
