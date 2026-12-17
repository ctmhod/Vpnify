/*
 * AppUpdate.kt
 * Checks GitHub releases for a newer version of the app,
 * downloads the APK with a progress dialog and offers to install it.
 *
 * Copied as a whole from Stationify (app/src/main/java/com/ctmhod/stationify/helpers/AppUpdateHelper.kt).
 * Only the app's own identity changed: the repository, the download page, the APK file names and the user agent.
 */

package be.mygod.vpnhotspot.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import be.mygod.vpnhotspot.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL


/* Blocking helpers - call from a background thread */
object AppUpdateHelper {

    private const val LATEST_RELEASE_URL = "https://api.github.com/repos/ctmhod/Vpnify/releases/latest"

    const val DOWNLOAD_PAGE = "https://ctmhod.github.io/Vpnify/"

    data class ReleaseInfo(val versionName: String, val apkUrl: String, val apkName: String, val sizeBytes: Long = 0L)

    /* Fetches the latest release. Returns null on any error. */
    fun fetchLatestRelease(): ReleaseInfo? {
        return try {
            val connection: HttpURLConnection = URL(LATEST_RELEASE_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "Vpnify-Android")
            if (connection.responseCode != 200) return null
            val body: String = connection.inputStream.bufferedReader().readText()
            connection.disconnect()
            val json = JSONObject(body)
            val tag: String = json.optString("tag_name").removePrefix("v")
            val assets = json.optJSONArray("assets") ?: return null
            var best: ReleaseInfo? = null
            var bestRank = Int.MAX_VALUE
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val name = asset.optString("name")
                if (!name.endsWith(".apk")) continue
                // Current releases ship ONE all-device APK (Vpnify-v<version>.apk); accept the static Vpnify.apk too
                val rank = if (Regex("^Vpnify-v[0-9.]+\\.apk$").matches(name)) 0
                    else if (name.contains("arm64")) 1
                    else if (name.contains("universal")) 2 else 3
                if (rank < bestRank) {
                    bestRank = rank
                    best = ReleaseInfo(tag, asset.getString("browser_download_url"), name, asset.optLong("size", 0L))
                }
            }
            if (best != null) return best
            null
        } catch (e: Exception) {
            null
        }
    }

    /* True when latest ("0.1.5") is newer than installed ("0.1.4") */
    fun isNewer(latest: String, installed: String): Boolean {
        val latestParts: List<String> = latest.removePrefix("v").split(".")
        val installedParts: List<String> = installed.removePrefix("v").split(".")
        for (i in 0 until maxOf(latestParts.size, installedParts.size)) {
            val l: Int = latestParts.getOrNull(i)?.toIntOrNull() ?: 0
            val c: Int = installedParts.getOrNull(i)?.toIntOrNull() ?: 0
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }

    /* ---- One shared download for the whole app: a second tap joins it, never starts another ---- */

    /* Events go to whichever screen is current: percent (-1 = unknown), finished file, failed */
    interface Listener { fun onProgress(percent: Int); fun onDone(file: File); fun onFailed() }

    @Volatile var listener: Listener? = null
    @Volatile private var job: Job? = null
    @Volatile var progress: Int = -1
    @Volatile var downloadingTag: String = ""
        private set
    /* A finished download nobody has installed yet, or an install waiting for the unknown-apps permission */
    @Volatile var pendingInstall: File? = null
    private val main = Handler(Looper.getMainLooper())

    val isDownloading: Boolean get() = job?.isActive == true

    private fun updatesDir(context: Context): File = File(context.cacheDir, "updates").also { it.mkdirs() }

    private fun apkFile(context: Context, version: String): File = File(updatesDir(context), "Vpnify-$version.apk")

    /* Deletes every leftover in the updates folder (partial, old or renamed copies) except the file to keep */
    private fun cleanup(context: Context, keep: File?) {
        updatesDir(context).listFiles()?.forEach { if (keep == null || it.absolutePath != keep.absolutePath) it.delete() }
    }

    /* On app start: removes downloaded update files that are already installed (or older), plus partial downloads.
       A newer, complete file stays so a pending install can still continue. */
    fun cleanupInstalled(context: Context) {
        if (isDownloading) return
        // Older versions saved the update in the app's external files folder: remove what they left there
        File(context.getExternalFilesDir(null), "updates").deleteRecursively()
        val installed: String = BuildConfig.VERSION_NAME
        updatesDir(context).listFiles()?.forEach { f ->
            val v: String? = Regex("^Vpnify-(.+)\\.apk$").find(f.name)?.groupValues?.get(1)
            if (v == null || !isNewer(v, installed)) f.delete()
        }
    }

    /* An already downloaded, complete copy of exactly this version, or null */
    fun cachedApk(context: Context, version: String): File? {
        val f: File = apkFile(context, version)
        if (!f.exists() || f.length() == 0L) return null
        val info = context.packageManager.getPackageArchiveInfo(f.absolutePath, 0)
        return if (info != null && info.versionName == version) f else null
    }

    /* Starts the download unless one is already running (then it just keeps going). Returns true if a new one started. */
    @Synchronized
    fun startDownload(context: Context, release: ReleaseInfo): Boolean {
        if (isDownloading) return false
        downloadingTag = release.versionName
        val appContext: Context = context.applicationContext
        val target: File = apkFile(appContext, release.versionName)
        cleanup(appContext, null)
        progress = -1
        pendingInstall = null
        job = CoroutineScope(Dispatchers.IO).launch {
            val part = File(target.parentFile, target.name + ".part")
            var connection: HttpURLConnection? = null
            var ok = false
            try {
                connection = URL(release.apkUrl).openConnection() as HttpURLConnection
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("User-Agent", "Vpnify-Android")
                if (connection.responseCode == 200) {
                    val total: Long = connection.contentLengthLong
                    var read: Long = 0
                    connection.inputStream.use { input ->
                        FileOutputStream(part).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (isActive) {
                                val count: Int = input.read(buffer)
                                if (count < 0) { ok = total <= 0 || read == total; break }
                                output.write(buffer, 0, count)
                                read += count
                                if (total > 0) {
                                    val pct: Int = ((read * 100) / total).toInt()
                                    if (pct != progress) { progress = pct; main.post { listener?.onProgress(pct) } }
                                }
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                ok = false
            } finally {
                connection?.disconnect()
            }
            if (ok && isActive && part.renameTo(target)) {
                pendingInstall = target
                main.post { listener?.onDone(target) }
            } else {
                part.delete()
                if (isActive) main.post { listener?.onFailed() }
            }
        }
        return true
    }

    /* Stops the running download and removes its partial file */
    @Synchronized
    fun cancelDownload(context: Context) {
        job?.cancel()
        job = null
        progress = -1
        main.postDelayed({ cleanup(context.applicationContext, pendingInstall) }, 300)
    }

    /* Launches the Android package installer for the downloaded APK */
    fun installApk(context: Context, apkFile: File) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        pendingInstall = null
        context.startActivity(intent)
    }

    fun canInstallPackages(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()
}


/* The user-facing flow: check -> inform or download -> install. Only one screen is ever shown at a time. */
sealed interface UpdateUi {
    data object Hidden : UpdateUi
    data object Checking : UpdateUi
    data object Latest : UpdateUi
    data class Available(val release: AppUpdateHelper.ReleaseInfo) : UpdateUi
    data class Downloading(val percent: Int) : UpdateUi
    data class Permission(val apk: File) : UpdateUi
    data object Error : UpdateUi
}

object AppUpdate {

    val state = MutableStateFlow<UpdateUi>(UpdateUi.Hidden)

    private const val PREFS = "vpnify_update"
    private const val AWAITING = "awaiting_install"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun installedVersionForCheck(context: Context): String =
        (if (BuildConfig.DEBUG) (context as? android.app.Activity)?.intent?.getStringExtra("vpnify_fake_version") else null)
            ?: BuildConfig.VERSION_NAME

    fun dismiss() { state.value = UpdateUi.Hidden }

    /* Entry point: the "Check updates" row */
    fun check(context: Context) {
        val app = context.applicationContext
        // A download is already running, or finished and waiting: go back to that single screen
        if (AppUpdateHelper.isDownloading) { showProgress(app); return }
        val waiting: File? = AppUpdateHelper.pendingInstall
        if (waiting != null && waiting.exists()) { install(app, waiting); return }
        state.value = UpdateUi.Checking
        CoroutineScope(Dispatchers.IO).launch {
            val release: AppUpdateHelper.ReleaseInfo? = AppUpdateHelper.fetchLatestRelease()
            withContext(Dispatchers.Main) {
                if (state.value != UpdateUi.Checking) return@withContext
                state.value = when {
                    release == null -> UpdateUi.Error
                    !AppUpdateHelper.isNewer(release.versionName, installedVersionForCheck(app)) -> UpdateUi.Latest
                    else -> UpdateUi.Available(release)
                }
            }
        }
    }

    /* Reuse a finished download, join a running one, or start exactly one new one */
    fun startOrJoin(context: Context, release: AppUpdateHelper.ReleaseInfo) {
        val app = context.applicationContext
        if (!AppUpdateHelper.isDownloading) {
            val cached: File? = AppUpdateHelper.cachedApk(app, release.versionName)
            if (cached != null) { install(app, cached); return }
            AppUpdateHelper.startDownload(app, release)
        }
        showProgress(app)
    }

    fun cancel(context: Context) {
        AppUpdateHelper.listener = null
        AppUpdateHelper.cancelDownload(context.applicationContext)
        state.value = UpdateUi.Hidden
    }

    fun openDownloadPage(context: Context) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AppUpdateHelper.DOWNLOAD_PAGE))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { }
    }

    /* The single progress screen. Replaces any earlier one and listens to the one shared download. */
    private fun showProgress(context: Context) {
        val app = context.applicationContext
        state.value = UpdateUi.Downloading(AppUpdateHelper.progress)
        AppUpdateHelper.listener = object : AppUpdateHelper.Listener {
            override fun onProgress(percent: Int) { state.value = UpdateUi.Downloading(percent) }
            override fun onDone(file: File) {
                AppUpdateHelper.listener = null
                install(app, file)
            }
            override fun onFailed() {
                AppUpdateHelper.listener = null
                state.value = UpdateUi.Error
            }
        }
    }

    fun install(context: Context, apk: File) {
        if (AppUpdateHelper.canInstallPackages(context)) {
            Toast.makeText(context, "The update is ready. Tap Install on the next screen.", Toast.LENGTH_LONG).show()
            state.value = UpdateUi.Hidden
            try { AppUpdateHelper.installApk(context, apk) } catch (e: Exception) { state.value = UpdateUi.Error }
        } else {
            AppUpdateHelper.pendingInstall = apk
            state.value = UpdateUi.Permission(apk)
        }
    }

    fun openPermissionSettings(context: Context, apk: File) {
        prefs(context).edit().putString(AWAITING, apk.absolutePath).apply()
        state.value = UpdateUi.Hidden
        try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { }
    }

    /* Called when the app comes back to the front: after the user allowed app installs, start the installer exactly once;
       otherwise rejoin a running download. Survives the app being restarted by Android when the permission changes. */
    fun onResume(context: Context) {
        val path: String? = prefs(context).getString(AWAITING, null)
        if (path != null) {
            prefs(context).edit().remove(AWAITING).apply()
            val apk = File(path)
            if (apk.exists() && AppUpdateHelper.canInstallPackages(context)) {
                state.value = UpdateUi.Hidden
                try { AppUpdateHelper.installApk(context, apk) } catch (e: Exception) { state.value = UpdateUi.Error }
            }
            return
        }
        if (AppUpdateHelper.isDownloading && state.value !is UpdateUi.Downloading) showProgress(context)
    }
}

/** One look for every update dialog: main button filled, the rest framed, stacked full width. */
@Composable
private fun StackedButton(text: String, primary: Boolean, onClick: () -> Unit) {
    if (primary) Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text(text, fontWeight = FontWeight.Bold)
    } else OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text(text, fontWeight = FontWeight.Bold)
    }
}

/** The update dialogs, the same screens and words as Stationify's. Hosted once at the root, so a rotation or a trip to
 *  Android's settings cannot lose the download. */
@Composable
fun AppUpdateHost() {
    val context = LocalContext.current
    val s by AppUpdate.state.collectAsState()
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        // Housekeeping only: it must never be the reason the app fails to open.
        try { AppUpdateHelper.cleanupInstalled(context.applicationContext) } catch (e: Exception) { }
    }
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) AppUpdate.onResume(context)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    if (s is UpdateUi.Hidden) return
    AlertDialog(
        onDismissRequest = {
            when (s) {
                is UpdateUi.Downloading -> AppUpdate.cancel(context)
                else -> AppUpdate.dismiss()
            }
        },
        title = { Text("Check updates") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (val st = s) {
                    is UpdateUi.Checking -> Text("Checking for updates...")
                    is UpdateUi.Latest -> Text("You are on the latest version")
                    is UpdateUi.Available -> Text("A new version is available")
                    is UpdateUi.Downloading -> {
                        if (st.percent >= 0) {
                            LinearProgressIndicator(progress = { st.percent / 100f }, modifier = Modifier.fillMaxWidth())
                            Text("Downloading update... ${st.percent}%")
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("Downloading update...")
                        }
                    }
                    is UpdateUi.Permission -> Text("To install the update, allow Vpnify to install other apps. Open Settings?")
                    is UpdateUi.Error -> Text("Could not check for updates. Check your connection and try again.")
                    is UpdateUi.Hidden -> {}
                }
                when (val st = s) {
                    is UpdateUi.Latest -> StackedButton("Close", false) { AppUpdate.dismiss() }
                    is UpdateUi.Available -> {
                        StackedButton("Download", true) { AppUpdate.startOrJoin(context, st.release) }
                        StackedButton("Close", false) { AppUpdate.dismiss() }
                    }
                    is UpdateUi.Downloading -> StackedButton("Cancel", false) { AppUpdate.cancel(context) }
                    is UpdateUi.Permission -> {
                        StackedButton("Open Settings", true) { AppUpdate.openPermissionSettings(context, st.apk) }
                        StackedButton("Close", false) { AppUpdate.dismiss() }
                    }
                    is UpdateUi.Error -> {
                        StackedButton("Open download page", true) { AppUpdate.openDownloadPage(context) }
                        StackedButton("Retry", false) { AppUpdate.check(context) }
                        StackedButton("Close", false) { AppUpdate.dismiss() }
                    }
                    else -> {}
                }
            }
        },
        confirmButton = {},
        dismissButton = {},
    )
}
