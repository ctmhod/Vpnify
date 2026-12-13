package be.mygod.vpnhotspot.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import be.mygod.vpnhotspot.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One plain list, the same shapes and the same type as the rest of the app: an icon tile, a bold title,
 * a grey line under it, a toggle where it belongs, a rule between blocks, and About at the bottom.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = remember { CoroutineScope(Dispatchers.Main) }
    var auto by remember { mutableStateOf(AppSettings.autoConnect) }
    var theme by remember { mutableStateOf(AppSettings.theme) }
    var themeOpen by remember { mutableStateOf(false) }
    var updateNote by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var logNote by remember { mutableStateOf("") }
    var dnsValue by remember { mutableStateOf(AppSettings.dns) }
    var dnsOpen by remember { mutableStateOf(false) }
    var dnsDraft by remember { mutableStateOf(AppSettings.dns) }
    var dnsError by remember { mutableStateOf<String?>(null) }
    fun open(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Throwable) { }
    }
    Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
        ScreenBar(title = "Settings", onBack = onBack)
        Spacer(Modifier.height(12.dp))
        ListRow(
            kind = Glyph.Shield,
            title = "Connect automatically",
            subtitle = "Connect as soon as Vpnify opens",
            trailing = {
                Switch(
                    checked = auto,
                    onCheckedChange = { auto = it; AppSettings.autoConnect = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = Blue, checkedThumbColor = Color.White),
                )
            },
        )
        ListRow(
            kind = Glyph.Link,
            title = "DNS server",
            subtitle = dnsValue,
            onClick = { dnsDraft = dnsValue; dnsError = null; dnsOpen = true },
        )
        ListRow(
            kind = Glyph.Theme,
            title = "Theme",
            subtitle = when (theme) { 1 -> "Light"; 2 -> "Dark"; else -> "System" },
            onClick = { themeOpen = true },
        )
        Spacer(Modifier.height(10.dp))
        HairLine()
        Row(
            Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("About", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f))
            Text(BuildConfig.VERSION_NAME, fontSize = 13.sp, color = Faint)
        }
        ListRow(
            kind = Glyph.Download,
            title = "Check updates",
            subtitle = updateNote.ifBlank { "Look for a newer version and install it" },
            onClick = {
                val activity = context.findActivity()
                if (activity == null) { updateNote = "Could not open the installer here"; return@ListRow }
                if (AppUpdateHelper.isDownloading) return@ListRow
                AppUpdateHelper.pendingInstall?.takeIf { it.exists() }?.let { file ->
                    if (AppUpdateHelper.canInstallPackages(activity)) AppUpdateHelper.installApk(activity, file)
                    else AppUpdateHelper.openInstallPermission(activity)
                    return@ListRow
                }
                if (working) return@ListRow
                working = true
                updateNote = "Checking..."
                AppUpdateHelper.listener = object : AppUpdateHelper.Listener {
                    override fun onProgress(percent: Int) {
                        updateNote = if (percent >= 0) "Downloading... $percent%" else "Downloading..."
                    }
                    override fun onDone(file: java.io.File) {
                        working = false
                        updateNote = ""
                        if (AppUpdateHelper.canInstallPackages(activity)) AppUpdateHelper.installApk(activity, file)
                        else {
                            updateNote = "Allow installs, then tap again"
                            AppUpdateHelper.openInstallPermission(activity)
                        }
                    }
                    override fun onFailed() {
                        working = false
                        updateNote = "Could not download the update. Check your connection."
                    }
                }
                scope.launch {
                    val release = withContext(Dispatchers.IO) { AppUpdateHelper.fetchLatestRelease() }
                    working = false
                    when {
                        release == null -> updateNote = "No connection. Could not check for updates."
                        !AppUpdateHelper.isNewer(release.versionName, BuildConfig.VERSION_NAME) ->
                            updateNote = "You are on the latest version"
                        else -> {
                            updateNote = "Downloading..."
                            AppUpdateHelper.startDownload(context, release)
                        }
                    }
                }
            },
        )
        ListRow(Glyph.Code, "Source code", "github.com/ctmhod/Vpnify", onClick = { open("https://github.com/ctmhod/Vpnify") })
        ListRow(Glyph.Flag, "Report issue", "github.com/ctmhod/Vpnify/issues", onClick = { open("https://github.com/ctmhod/Vpnify/issues") })
        ListRow(Glyph.Mail, "Contact developer", "@ctmhod on Telegram", onClick = { open("https://t.me/ctmhod") })
        // Same rule as his other apps: the error log row exists only when Android Developer options are on.
        val developerOptionsOn = try {
            android.provider.Settings.Global.getInt(context.contentResolver,
                android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        } catch (_: Throwable) { false }
        if (developerOptionsOn) ListRow(Glyph.Info, "Error log", logNote.ifBlank { "Copy the connection log" }, onClick = {
            val text = be.mygod.vpnhotspot.xray.XrayController.logExcerpt("phone.log")
            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Vpnify log", text))
            logNote = "Copied"
        })
        Spacer(Modifier.height(26.dp))
    }
    if (dnsOpen) AlertDialog(
        onDismissRequest = { dnsOpen = false },
        containerColor = Color.White,
        title = { Text("DNS server", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = dnsDraft,
                onValueChange = { dnsDraft = it; dnsError = null },
                placeholder = { Text("8.8.8.8") },
                modifier = Modifier.fillMaxWidth(),
                isError = dnsError != null,
                supportingText = { Text(dnsError ?: "IPv4 or IPv6. Empty goes back to 8.8.8.8.") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val v = dnsDraft.trim()
                val valid = v.isEmpty() || (if (v.contains(':')) v.matches(Regex("^[0-9A-Fa-f:]{2,45}$")) && v.count { it == ':' } >= 2
                    else v.split('.').size == 4 && v.split('.').all { p -> p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && p.toInt() in 0..255 })
                if (!valid) dnsError = "That is not an IPv4 or IPv6 address"
                else {
                    val clean = v.ifEmpty { "8.8.8.8" }
                    AppSettings.dns = clean
                    dnsValue = clean
                    dnsOpen = false
                }
            }) { Text("Save", color = Blue, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { dnsOpen = false }) { Text("Cancel", color = Muted) } },
    )
    if (themeOpen) AlertDialog(
        onDismissRequest = { themeOpen = false },
        containerColor = Color.White,
        title = { Text("Theme", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink) },
        text = {
            Column {
                listOf("System", "Light", "Dark").forEachIndexed { i, label ->
                    Row(
                        Modifier.fillMaxWidth().clickable { theme = i; AppSettings.theme = i; themeOpen = false }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = theme == i,
                            onClick = { theme = i; AppSettings.theme = i; themeOpen = false },
                            colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = Blue),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(label, fontSize = 17.sp, color = Ink)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { themeOpen = false }) { Text("Close", color = Blue) } },
    )
}

/** The Activity behind a Compose context, or null when there is none. */
private fun android.content.Context.findActivity(): android.app.Activity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}
