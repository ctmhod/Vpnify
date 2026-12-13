package be.mygod.vpnhotspot.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import be.mygod.vpnhotspot.BuildConfig
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Checks GitHub for a newer release and installs it. Same behaviour as his other apps. */
object Updates {
    private const val API = "https://api.github.com/repos/ctmhod/Vpnify/releases/latest"

    sealed class Result {
        object Latest : Result()
        class Newer(val tag: String, val url: String, val size: Long) : Result()
        class Failed(val why: String) : Result()
    }

    fun check(): Result = try {
        val c = URL(API).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        val body = c.inputStream.bufferedReader().readText()
        c.disconnect()
        val j = JSONObject(body)
        val tag = j.optString("tag_name")
        val assets = j.optJSONArray("assets")
        // Pick the asset this phone can actually install. A release can carry more than one APK
        // (per-ABI builds), and taking whichever one is listed first can hand Android a file it refuses.
        val arm64 = Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", true) }
        var url: String? = null
        var size = 0L
        var fallback: JSONObject? = null
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            val name = a.optString("name")
            if (!name.endsWith(".apk", true)) continue
            if (fallback == null) fallback = a
            if (arm64 && !name.contains("arm64", true)) continue
            url = a.optString("browser_download_url")
            size = a.optLong("size")
            break
        }
        if (url.isNullOrBlank()) fallback?.let { url = it.optString("browser_download_url"); size = it.optLong("size") }
        if (tag.isBlank() || url.isNullOrBlank()) Result.Failed("no release found")
        else if (tag.trimStart('v') == BuildConfig.VERSION_NAME) Result.Latest
        else Result.Newer(tag, url, size)
    } catch (e: Throwable) {
        Result.Failed(e.javaClass.simpleName)
    }

    /** Downloads the APK to the cache and hands it to Android's installer. */
    fun downloadAndInstall(context: Context, url: String, expectedSize: Long): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val out = File(dir, "Vpnify.apk")
        c.inputStream.use { input -> out.outputStream().use { input.copyTo(it) } }
        val got = out.length()
        c.disconnect()
        // A half-finished download would otherwise reach Android's installer as a broken APK.
        if (got <= 0L || (expectedSize > 0L && got != expectedSize))
            return "The download did not finish (${got} of $expectedSize bytes). Try again."
        val info = context.packageManager.getPackageArchiveInfo(out.absolutePath, 0)
        if (info == null || info.packageName != context.packageName)
            return "That file is not a Vpnify update. Nothing was installed."

        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", out)
        val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(install)
        null
    } catch (e: Throwable) {
        if (Build.VERSION.SDK_INT >= 26) "Could not install: ${e.javaClass.simpleName}" else "Could not install"
    }
}
