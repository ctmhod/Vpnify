package be.mygod.vpnhotspot.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/*
 * Ported from his Stationify app, same behaviour: check GitHub releases, download the APK inside the app with
 * progress, then hand it to Android's package installer. No branch of this opens a web page.
 */
object AppUpdateHelper {

    private const val LATEST_RELEASE_URL = "https://api.github.com/repos/ctmhod/Vpnify/releases/latest"

    data class ReleaseInfo(val versionName: String, val apkUrl: String, val apkName: String, val sizeBytes: Long = 0L)

    /** Fetches the latest release. Returns null on any error, including no network. */
    fun fetchLatestRelease(): ReleaseInfo? = try {
        val connection = URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "Vpnify-Android")
        if (connection.responseCode != 200) null
        else {
            val body = connection.inputStream.bufferedReader().readText()
            connection.disconnect()
            val json = JSONObject(body)
            val tag = json.optString("tag_name").removePrefix("v")
            val assets = json.optJSONArray("assets")
            var best: ReleaseInfo? = null
            var bestRank = Int.MAX_VALUE
            if (assets != null) for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val name = asset.optString("name")
                if (!name.endsWith(".apk")) continue
                val rank = if (Regex("^Vpnify-v[0-9.]+\\.apk$").matches(name)) 0
                else if (name.contains("arm64")) 1
                else if (name.contains("universal")) 2 else 3
                if (rank < bestRank) {
                    bestRank = rank
                    best = ReleaseInfo(tag, asset.getString("browser_download_url"), name, asset.optLong("size", 0L))
                }
            }
            best
        }
    } catch (_: Throwable) {
        null
    }

    /** True when latest ("1.0.6") is newer than installed ("1.0.5"). */
    fun isNewer(latest: String, installed: String): Boolean {
        val latestParts = latest.removePrefix("v").split(".")
        val installedParts = installed.removePrefix("v").split(".")
        for (i in 0 until maxOf(latestParts.size, installedParts.size)) {
            val l = latestParts.getOrNull(i)?.toIntOrNull() ?: 0
            val c = installedParts.getOrNull(i)?.toIntOrNull() ?: 0
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }

    interface Listener { fun onProgress(percent: Int); fun onDone(file: File); fun onFailed() }

    @Volatile var listener: Listener? = null
    @Volatile private var job: Job? = null
    @Volatile var progress: Int = -1
    @Volatile var downloadingTag: String = ""
        private set
    @Volatile var pendingInstall: File? = null
    private val main = Handler(Looper.getMainLooper())

    val isDownloading: Boolean get() = job?.isActive == true

    private fun updatesDir(context: Context): File = File(context.cacheDir, "updates").also { it.mkdirs() }

    private fun apkFile(context: Context, version: String): File = File(updatesDir(context), "Vpnify-$version.apk")

    /** Starts the download unless one is already running. Returns true if a new one started. */
    @Synchronized
    fun startDownload(context: Context, release: ReleaseInfo): Boolean {
        if (job?.isActive == true) return false
        downloadingTag = release.versionName
        progress = -1
        val app = context.applicationContext
        job = CoroutineScope(Dispatchers.IO).launch {
            var connection: HttpURLConnection? = null
            try {
                val target = apkFile(app, release.versionName)
                val tmp = File(target.absolutePath + ".part")
                connection = URL(release.apkUrl).openConnection() as HttpURLConnection
                connection.instanceFollowRedirects = true
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                connection.setRequestProperty("User-Agent", "Vpnify-Android")
                val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.sizeBytes
                connection.inputStream.use { input ->
                    tmp.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (total > 0) {
                                val pct = ((done * 100) / total).toInt()
                                if (pct != progress) { progress = pct; main.post { listener?.onProgress(pct) } }
                            }
                        }
                    }
                }
                if (total > 0 && tmp.length() != total) throw IllegalStateException("short download")
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) throw IllegalStateException("could not keep the file")
                pendingInstall = target
                main.post { listener?.onDone(target) }
            } catch (_: Throwable) {
                main.post { listener?.onFailed() }
            } finally {
                try { connection?.disconnect() } catch (_: Throwable) { }
            }
        }
        return true
    }

    @Synchronized
    fun cancelDownload() {
        job?.cancel()
        job = null
        progress = -1
    }

    /** Launches Android's package installer for the downloaded APK. */
    fun installApk(activity: Activity, apkFile: File) {
        val uri: Uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        pendingInstall = null
        activity.startActivity(intent)
    }

    fun canInstallPackages(activity: Activity): Boolean = activity.packageManager.canRequestPackageInstalls()

    /** The system screen that allows installing apps from this one. Not a web page. */
    fun openInstallPermission(activity: Activity) {
        try {
            activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.packageName)))
        } catch (_: Throwable) { }
    }
}
