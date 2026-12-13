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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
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

private val Page = Color(0xFFF4F6FA)
private val Title = Color(0xFF1F1F1F)
private val Sub = Color(0xFF5F6368)
private val Accent = Color(0xFF1F6FEB)
private val Rule = Color(0xFFDCE0E7)

/** Plain Material list, the same shape as the Settings screen in his other apps. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = remember { CoroutineScope(Dispatchers.Main) }
    var auto by remember { mutableStateOf(AppSettings.autoConnect) }
    var theme by remember { mutableStateOf(AppSettings.theme) }
    var themeOpen by remember { mutableStateOf(false) }
    var updateNote by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    fun open(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Throwable) { }
    }
    Column(Modifier.fillMaxSize().background(Page).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 26.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("\u2190", fontSize = 24.sp, color = Title, modifier = Modifier.clickable(onClick = onBack).padding(8.dp))
            Spacer(Modifier.width(16.dp))
            Text("Settings", fontSize = 22.sp, color = Title)
        }
        SettingRow(icon = "\u23FB", title = "Connect automatically", subtitle = "Connect when Vpnify opens") {
            Switch(checked = auto, onCheckedChange = { auto = it; AppSettings.autoConnect = it })
        }
        SettingRow(
            icon = "\u25D1",
            title = "Theme",
            subtitle = when (theme) { 1 -> "Light"; 2 -> "Dark"; else -> "System" },
            onClick = { themeOpen = true },
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(1.dp).background(Rule)) { }
        Text("About", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Title,
            modifier = Modifier.padding(start = 24.dp, top = 22.dp, bottom = 8.dp))
        SettingRow(
            icon = "\u2193",
            title = "Check updates",
            subtitle = updateNote.ifBlank { if (working) "Checking..." else "Look for a newer version and install it" },
            onClick = {
                if (working) return@SettingRow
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
        SettingRow(icon = "< >", title = "Source code", subtitle = "github.com/ctmhod/Vpnify",
            onClick = { open("https://github.com/ctmhod/Vpnify") })
        SettingRow(icon = "\u2691", title = "Report issue", subtitle = "github.com/ctmhod/Vpnify/issues",
            onClick = { open("https://github.com/ctmhod/Vpnify/issues") })
        SettingRow(icon = "\u2709", title = "Contact developer", subtitle = "@ctmhod on Telegram",
            onClick = { open("https://t.me/ctmhod") })
        SettingRow(icon = "\u24D8", title = "Version", subtitle = BuildConfig.VERSION_NAME)
        Spacer(Modifier.height(24.dp))
    }
    if (themeOpen) AlertDialog(
        onDismissRequest = { themeOpen = false },
        title = { Text("Theme") },
        text = {
            Column {
                listOf("System", "Light", "Dark").forEachIndexed { i, label ->
                    Row(
                        Modifier.fillMaxWidth().clickable { theme = i; AppSettings.theme = i; themeOpen = false }
                            .padding(vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = theme == i, onClick = { theme = i; AppSettings.theme = i; themeOpen = false })
                        Spacer(Modifier.width(8.dp))
                        Text(label, fontSize = 17.sp, color = Title)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { themeOpen = false }) { Text("Close") } },
    )
}

@Composable
private fun SettingRow(
    icon: String,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(icon, fontSize = 20.sp, color = Title, modifier = Modifier.width(44.dp).padding(top = 2.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Medium, color = Title)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, fontSize = 15.sp, color = Sub, lineHeight = 20.sp)
        }
        if (trailing != null) trailing()
    }
}
