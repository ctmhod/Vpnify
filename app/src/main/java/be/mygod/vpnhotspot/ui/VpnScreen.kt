package be.mygod.vpnhotspot.ui

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import be.mygod.vpnhotspot.App.Companion.app
import be.mygod.vpnhotspot.xray.PhoneVpn
import be.mygod.vpnhotspot.xray.XrayController
import be.mygod.vpnhotspot.xray.XrayServer
import kotlinx.coroutines.launch

/** The whole app: one server, one button. */
@Composable
fun VpnScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var links by remember { mutableStateOf(XrayController.savedLinks()) }
    var selected by remember { mutableIntStateOf(XrayController.selected) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var logText by remember { mutableStateOf(XrayController.crashLog() + XrayController.readLog()) }
    var showLog by remember { mutableStateOf(false) }
    val connected by VpnEngine.connected.collectAsState()
    val busy by VpnEngine.busy.collectAsState()
    val status by VpnEngine.status.collectAsState()
    val phoneStatus by PhoneVpn.status.collectAsState()
    val servers = links.map { XrayServer.parse(it) }
    val current = servers.getOrNull(selected)

    var pendingServer by remember { mutableStateOf<XrayServer?>(null) }
    var permFlow by remember { mutableStateOf(false) }
    var permTick by remember { mutableIntStateOf(0) }
    var askedNotif by remember { mutableStateOf(false) }
    var askedBattery by remember { mutableStateOf(false) }

    fun hasNotification(): Boolean = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context,
        Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    fun batteryOk(): Boolean = try {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    } catch (_: Throwable) { true }

    val doConnect: (XrayServer) -> Unit = { server ->
        scope.launch {
            VpnEngine.connect(server)
            logText = XrayController.crashLog() + XrayController.readLog()
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }
    val batteryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { permTick++ }
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val server = pendingServer
        if (server != null) {
            if (result.resultCode == Activity.RESULT_OK) doConnect(server)
            else VpnEngine.setStatus("Android needs the VPN permission before Vpnify can connect.")
        }
    }

    // Notification permission and the battery exemption come first, before anything connects.
    LaunchedEffect(permFlow, permTick) {
        if (!permFlow) return@LaunchedEffect
        if (!hasNotification() && !askedNotif) {
            askedNotif = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return@LaunchedEffect
        }
        if (!batteryOk() && !askedBattery) {
            askedBattery = true
            try {
                batteryLauncher.launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + context.packageName)))
            } catch (_: Throwable) {
                try { batteryLauncher.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Throwable) { }
            }
            return@LaunchedEffect
        }
        val server = pendingServer
        if (server == null) { permFlow = false; return@LaunchedEffect }
        permFlow = false
        val ask = try { PhoneVpn.consentIntent(context) } catch (_: Throwable) { null }
        if (ask != null) vpnLauncher.launch(ask) else doConnect(server)
    }

    // Ask for both once, the first time the app opens, so connecting later is one tap.
    LaunchedEffect(Unit) {
        if (!app.pref.getBoolean("asked_perms", false)) {
            app.pref.edit().putBoolean("asked_perms", true).apply()
            pendingServer = null
            askedNotif = false
            askedBattery = false
            permTick++
            permFlow = true
        }
    }

    fun startConnect(server: XrayServer) {
        pendingServer = server
        askedNotif = false
        askedBattery = false
        permTick++
        permFlow = true
    }

    editing?.let { index ->
        servers.getOrNull(index)?.let { server ->
            ServerEditor(server, connected && index == selected, onClose = { editing = null }, onSave = { updated ->
                links = links.mapIndexed { j, l -> if (j == index) updated.toLink() else l }
                XrayController.saveLinks(links)
                editing = null
                if (connected && index == selected) scope.launch {
                    VpnEngine.disconnect()
                    doConnect(updated)
                }
            })
        }
    }

    if (showLog) AlertDialog(
        onDismissRequest = { showLog = false },
        title = { Text("Error log") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(logText.ifBlank { "No errors" }, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { showLog = false }) { Text("Close") } },
    )

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Vpnify", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            Text("VPN", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (connected) "Connected" else "Not connected",
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                val line = when {
                    status.isNotBlank() -> status
                    current != null -> "${current.name}  \u2022  ${current.protocol} ${current.network}/${current.security}"
                    else -> "Paste a server link below, then press Connect."
                }
                Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (connected && phoneStatus.isNotBlank() && !phoneStatus.startsWith("This device is on the VPN"))
                    Text(phoneStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        if (connected) scope.launch {
                            VpnEngine.disconnect()
                            logText = XrayController.crashLog() + XrayController.readLog()
                        } else {
                            val server = current
                            if (server == null) error = "Paste a server link first"
                            else startConnect(server)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(60.dp),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary)
                    else Text(if (connected) "Disconnect" else "Connect", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Server", style = MaterialTheme.typography.titleMedium)
                if (links.isEmpty()) Text("No server yet. Paste a vless:// or vmess:// link below.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                links.forEachIndexed { i, _ ->
                    val s = servers[i]
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = i == selected, onClick = { selected = i; XrayController.selected = i })
                        Column(Modifier.weight(1f)) {
                            Text(s?.name ?: "Invalid link", style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (s != null) Text("${s.protocol} ${s.network}/${s.security}  ${s.host}:${s.port}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { editing = i }, enabled = s != null) { Text("Edit") }
                        TextButton(onClick = {
                            links = links.filterIndexed { j, _ -> j != i }
                            XrayController.saveLinks(links)
                            if (i < selected) selected -= 1
                            if (selected >= links.size) selected = 0
                            XrayController.selected = selected
                        }) { Text("Remove") }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Paste a vless:// or vmess:// link") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() ?: ""
                            error = null
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 12.dp),
                    ) { Text("Paste") }
                    Button(
                        onClick = {
                            val found = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                            val valid = found.filter { XrayServer.parse(it) != null }
                            if (valid.isEmpty()) error = "No valid vless:// or vmess:// link found" else {
                                links = (links + valid).distinct()
                                XrayController.saveLinks(links)
                                selected = links.lastIndex
                                XrayController.selected = selected
                                text = ""
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(vertical = 12.dp),
                    ) { Text("Add") }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Log", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    val lines = logText.lines().filter { it.isNotBlank() }
                    if (lines.isNotEmpty()) TextButton(onClick = { showLog = true }) { Text("Show all ${lines.size}") }
                }
                val lines = logText.lines().filter { it.isNotBlank() }
                if (lines.isEmpty()) Text("No errors", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                else lines.takeLast(3).forEach {
                    Text(it, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Vpnify log", logText))
                    }) { Text("Copy") }
                    TextButton(onClick = { XrayController.clearLog(); logText = "" }) { Text("Clear") }
                    Spacer(Modifier.weight(1f))
                    Text("v1.0.0", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.width(1.dp))
    }
}
