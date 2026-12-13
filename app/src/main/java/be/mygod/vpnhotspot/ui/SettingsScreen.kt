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
            kind = Glyph.Theme,
            title = "Theme",
            subtitle = when (theme) { 1 -> "Light"; 2 -> "Dark"; else -> "System" },
            onClick = { themeOpen = true },
        )
        Spacer(Modifier.height(10.dp))
        HairLine()
        Text(
            "About", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink,
            modifier = Modifier.padding(start = 22.dp, top = 18.dp, bottom = 6.dp),
        )
        ListRow(
            kind = Glyph.Download,
            title = "Check updates",
            subtitle = updateNote.ifBlank { if (working) "Checking..." else "Look for a newer version and install it" },
            onClick = {
                if (working) return@ListRow
                working = true
                scope.launch {
                    val r = withContext(Dispatchers.IO) { Updates.check() }
                    working = false
                    updateNote = when (r) {
                        is Updates.Result.Latest -> "You are on the latest version"
                        is Updates.Result.Failed -> "Could not check (${r.why})"
                        is Updates.Result.Newer -> withContext(Dispatchers.IO) { Updates.downloadAndInstall(context, r.url, r.size) }
                            ?: "Downloading ${r.tag}..."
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
        ListRow(Glyph.Info, "Version", BuildConfig.VERSION_NAME)
        Spacer(Modifier.height(26.dp))
    }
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
