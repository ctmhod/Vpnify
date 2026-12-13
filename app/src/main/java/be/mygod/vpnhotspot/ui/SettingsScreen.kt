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
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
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
    var helpOpen by remember { mutableStateOf(false) }
    var newOpen by remember { mutableStateOf(false) }
    var privacyOpen by remember { mutableStateOf(false) }
    var dnsDraft by remember { mutableStateOf(AppSettings.dns) }
    var dnsError by remember { mutableStateOf<String?>(null) }
    fun open(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Throwable) { }
    }
    Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
        ScreenBar(title = "Settings", onBack = onBack)
        Spacer(Modifier.height(12.dp))
        Text(
            "General", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink,
            modifier = Modifier.padding(start = 22.dp, top = 6.dp, bottom = 6.dp),
        )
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
        }
        // His order, and his count: six rows always, plus Source code only when developer mode is on.
        UpdateRow()
        ListRow(Glyph.Link, "Share the app", "Send the download link", onClick = {
            try {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "Vpnify: https://ctmhod.github.io/Vpnify/"), "Share the app"))
            } catch (_: Throwable) { }
        })
        ListRow(Glyph.Info, "How to use", "Set it up in a few steps", onClick = { helpOpen = true })
        ListRow(Glyph.Bolt, "What's new", "What changed in each version", onClick = { newOpen = true })
        ListRow(Glyph.Mail, "Contact developer", "@ctmhod on Telegram", onClick = { open("https://t.me/ctmhod") })
        ListRow(Glyph.Shield, "Privacy policy", "What Vpnify does with your data", onClick = { privacyOpen = true })
        // Same rule as his other apps: the error log row exists only when Android Developer options are on.
        val developerOptionsOn = try {
            android.provider.Settings.Global.getInt(context.contentResolver,
                android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        } catch (_: Throwable) { false }
        if (developerOptionsOn) ListRow(Glyph.Code, "Source code", "github.com/ctmhod/Vpnify",
            onClick = { open("https://github.com/ctmhod/Vpnify") })
        if (developerOptionsOn) ListRow(Glyph.Info, "Error log", logNote.ifBlank { "Copy the connection log" }, onClick = {
            val text = be.mygod.vpnhotspot.xray.XrayController.logExcerpt("phone.log")
            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Vpnify log", text))
            logNote = "Copied"
        })
        Spacer(Modifier.height(26.dp))
    }
    if (dnsOpen) DnsScreen(dnsDraft, dnsError, onDraft = { dnsDraft = it; dnsError = null },
        onClose = { dnsOpen = false },
        onSave = {
            val v = dnsDraft.trim()
            // IPv4 only: the tunnel carries no IPv6, so an IPv6 resolver here would never be used.
            val valid = v.isEmpty() || (v.split('.').size == 4 && v.split('.').all { p -> p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && p.toInt() in 0..255 })
            if (!valid) dnsError = if (v.contains(':')) "Only IPv4 is used" else "That is not an IPv4 address"
            else { val clean = v.ifEmpty { "8.8.8.8" }; AppSettings.dns = clean; dnsValue = clean; dnsOpen = false }
        })
    if (themeOpen) ThemeScreen(theme, onPick = { theme = it; AppSettings.theme = it }, onClose = { themeOpen = false })
    if (helpOpen) InfoScreen("How to use", listOf(
        "Paste your server link, then tap the big button to connect.",
        "The first time, Android asks for permission to set up a VPN. Allow it.",
        "To add another server, tap the server box at the top, then Add a server: scan a QR code or paste the link.",
        "To share a server with someone, open the server list and tap Share this server.",
        "Your server link stays on this phone. Nothing is uploaded anywhere.",
    ), onClose = { helpOpen = false })
    if (newOpen) InfoScreen("What's new", listOf(
        "1.0.14  Delete a server from the list, and new DNS and Theme screens.",
        "1.0.13  The version number is no longer shown.",
        "1.0.12  The in-app update is the same one as in the other apps.",
        "1.0.11  Long values in the server editor stay on one line.",
        "1.0.10  The server editor has a new look.",
        "1.0.9   The in-app update installs again, and the server box is cleaner.",
        "1.0.8   Add a server asks first, and the launch logo is never cropped.",
        "1.0.7   The tunnel is IPv4-only, which fixed \"connected but no internet\".",
    ), onClose = { newOpen = false })
    if (privacyOpen) InfoScreen("Privacy policy", listOf(
        "Vpnify collects nothing about you. There is no account, no analytics and no advertising.",
        "Your server link is stored on this phone only.",
        "Your internet traffic goes through the VPN server you chose, and nowhere else.",
        "The app uses the network for two things: the VPN tunnel, and checking GitHub for a newer version of the app.",
        "Nothing is sent to the developer.",
    ), onClose = { privacyOpen = false })
}


/** One shape and one height for everything on these two screens, the same as the Edit server screen. */
private val SheetShape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp)
private val SheetFieldHeight = 52.dp

/** The Settings header shape: round back button, bold title, 22dp side margins. */
@Composable
private fun SheetBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 40.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Box(
            Modifier.height(44.dp).width(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Tint)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { androidx.compose.material3.Icon(Icons.Filled.ArrowBack,
            contentDescription = "Back", tint = Blue, modifier = Modifier.height(22.dp).width(22.dp)) }
        Spacer(Modifier.width(14.dp))
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** DNS server: one field, one Save. Same validation and the same empty-means-8.8.8.8 rule as before. */
@Composable
private fun DnsScreen(draft: String, error: String?, onDraft: (String) -> Unit, onClose: () -> Unit, onSave: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                SheetBar("DNS server", onClose)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(top = 6.dp)) {
                    Text("Server", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Muted,
                        modifier = Modifier.padding(start = 4.dp, bottom = 7.dp))
                    androidx.compose.foundation.text.BasicTextField(
                        value = draft,
                        onValueChange = onDraft,
                        singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = Ink),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(Blue),
                        modifier = Modifier.fillMaxWidth().heightIn(min = SheetFieldHeight).clip(SheetShape)
                            .background(if (error != null) Color(0xFFFDECEA) else Tint),
                        decorationBox = { inner -> androidx.compose.foundation.layout.Box(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                            contentAlignment = Alignment.CenterStart) { inner() } },
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(error ?: "A fast public DNS such as 8.8.8.8 or 1.1.1.1 usually works well.", fontSize = 12.sp,
                        color = if (error != null) Danger else Muted, lineHeight = 18.sp,
                        modifier = Modifier.padding(start = 4.dp))
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 18.dp, top = 4.dp)) {
                    PrimaryButton("Save", onClick = onSave)
                }
            }
        }
    }
}

/** A plain in-app text screen: the Settings header, readable paragraphs, one Done button. */
@Composable
private fun InfoScreen(title: String, lines: List<String>, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                SheetBar(title, onClose)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(top = 6.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)) {
                    lines.forEach { line ->
                        Text(line, fontSize = 16.sp, color = Ink, lineHeight = 24.sp)
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 18.dp, top = 4.dp)) {
                    PrimaryButton("Done", onClick = onClose)
                }
            }
        }
    }
}

/** Theme: the three choices as full-width rows, the one in use marked with a blue tick. Picking one applies it at once. */
@Composable
private fun ThemeScreen(current: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                SheetBar("Theme", onClose)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(top = 6.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                    listOf("System", "Light", "Dark").forEachIndexed { i, label ->
                        val chosen = current == i
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(SheetShape)
                                .background(if (chosen) Color(0xFFEBF2FE) else Tint)
                                .clickable { onPick(i) }.padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(label, fontSize = 17.sp, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (chosen) Blue else Ink, modifier = Modifier.weight(1f))
                            if (chosen) androidx.compose.material3.Icon(Icons.Filled.Check,
                                contentDescription = "Selected", tint = Blue, modifier = Modifier.height(20.dp).width(20.dp))
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 18.dp, top = 4.dp)) {
                    PrimaryButton("Done", onClick = onClose)
                }
            }
        }
    }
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
