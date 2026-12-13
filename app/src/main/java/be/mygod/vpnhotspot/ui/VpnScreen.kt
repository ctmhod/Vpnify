package be.mygod.vpnhotspot.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import be.mygod.vpnhotspot.App.Companion.app
import be.mygod.vpnhotspot.xray.PhoneVpn
import be.mygod.vpnhotspot.xray.XrayController
import be.mygod.vpnhotspot.xray.XrayServer
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch

internal val Blue = androidx.compose.ui.graphics.Color(0xFF1F6FEB)
internal val Ink = androidx.compose.ui.graphics.Color(0xFF0F1F3A)
internal val Muted = androidx.compose.ui.graphics.Color(0xFF6B7A93)
internal val Faint = androidx.compose.ui.graphics.Color(0xFF96A3B8)
internal val Tint = androidx.compose.ui.graphics.Color(0xFFF3F8FF)
internal val TintLine = androidx.compose.ui.graphics.Color(0xFFE1ECFC)

private enum class Screen { Main, Servers, Add, Share, Scan, Settings }

/** The whole app: one server chip, one big button, and a sheet for everything about servers. */
@Composable
fun VpnScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var links by remember { mutableStateOf(XrayController.savedLinks()) }
    var selected by remember { mutableIntStateOf(XrayController.selected) }
    val servers = links.map { XrayServer.parse(it) }
    val current = servers.getOrNull(selected)
    var screen by remember { mutableStateOf(Screen.Main) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var pasteOpen by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var pasteError by remember { mutableStateOf<String?>(null) }
    val connected by VpnEngine.connected.collectAsState()
    val busy by VpnEngine.busy.collectAsState()
    val engineStatus by VpnEngine.status.collectAsState()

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
    fun save(list: List<String>, pick: Int) {
        links = list
        selected = pick.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        XrayController.saveLinks(list)
        XrayController.selected = selected
    }
    fun addLink(link: String) {
        if (XrayServer.parse(link) == null) return
        val list = (links + link.trim()).distinct()
        save(list, list.indexOf(link.trim()))
    }

    val doConnect: (XrayServer) -> Unit = { server ->
        scope.launch { VpnEngine.connect(server) }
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
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) screen = Screen.Scan else VpnEngine.setStatus("Camera permission is needed to scan a code.")
    }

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

    LaunchedEffect(Unit) {
        if (AppSettings.autoConnect && !VpnEngine.connected.value) {
            val s = XrayController.savedServers().getOrNull(XrayController.selected)
            if (s != null) {
                val ask = try { PhoneVpn.consentIntent(context) } catch (_: Throwable) { null }
                if (ask == null) doConnect(s)
            }
        }
    }

    editing?.let { index ->
        servers.getOrNull(index)?.let { server ->
            ServerEditor(server, connected && index == selected, onClose = { editing = null }, onSave = { updated ->
                val list = links.mapIndexed { j, l -> if (j == index) updated.toLink() else l }
                save(list, selected)
                editing = null
                if (connected && index == selected) scope.launch {
                    VpnEngine.disconnect()
                    doConnect(updated)
                }
            })
        }
    }

    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.White)) {
        MainScreen(
            brand = "Vpnify",
            serverName = current?.name ?: "No server yet",
            serverHint = if (current == null) "Tap to add your server" else "Tap to choose another server",
            connected = connected,
            busy = busy,
            status = if (connected) engineStatus.ifBlank { "Connected" } else engineStatus,
            onChip = { screen = Screen.Servers },
            onSettings = { screen = Screen.Settings },
            onCircle = {
                if (connected) scope.launch { VpnEngine.disconnect() }
                else {
                    val server = current
                    if (server == null) { screen = Screen.Add } else startConnect(server)
                }
            },
        )
        if (screen == Screen.Servers) {
            Scrim(onDismiss = { screen = Screen.Main }) {
                Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Servers", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Spacer(Modifier.height(4.dp))
                    if (servers.isEmpty()) Text("No servers yet.", fontSize = 17.sp, color = Muted)
                    servers.forEachIndexed { i, s ->
                        ServerRow(
                            name = s?.name ?: "Invalid link",
                            note = if (i == selected) "In use" else "Tap to switch",
                            selectedNow = i == selected,
                            onClick = { save(links, i); screen = Screen.Main },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    ActionRow("+", "Add a server") { screen = Screen.Add }
                    ActionRow("\u2197", "Share this server") { if (current != null) screen = Screen.Share }
                    SheetButton("Done") { screen = Screen.Main }
                }
            }
        }
        if (screen == Screen.Add) {
            Scrim(onDismiss = { screen = Screen.Main }) {
                Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add a server", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("Two ways, both quick", fontSize = 16.sp, color = Muted)
                    Spacer(Modifier.height(6.dp))
                    ActionRow("\u25A3", "Scan QR code", "Point the camera at the code") {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                            screen = Screen.Scan
                        else cameraLauncher.launch(Manifest.permission.CAMERA)
                    }
                    ActionRow("\u2398", "Paste a link", "vless:// or vmess://") {
                        pasteText = ""
                        pasteError = null
                        pasteOpen = true
                    }
                    SheetButton("Cancel") { screen = Screen.Main }
                }
            }
        }
        if (screen == Screen.Share && current != null) {
            ShareScreen(
                server = current,
                onBack = { screen = Screen.Main },
                onEdit = { editing = selected },
            )
        }
        if (screen == Screen.Settings) {
            SettingsScreen(onBack = { screen = Screen.Main })
        }
        if (screen == Screen.Scan) {
            ScanScreen(
                onBack = { screen = Screen.Main },
                onCode = { code ->
                    if (XrayServer.parse(code) != null) {
                        addLink(code)
                        screen = Screen.Main
                    }
                },
            )
        }
    }

    if (pasteOpen) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pasteOpen = false },
            title = { Text("Paste a server link") },
            text = {
                Column {
                    OutlinedTextField(
                        value = pasteText,
                        onValueChange = { pasteText = it; pasteError = null },
                        placeholder = { Text("vless:// or vmess://") },
                        modifier = Modifier.fillMaxWidth(),
                        isError = pasteError != null,
                        supportingText = pasteError?.let { { Text(it) } },
                    )
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        pasteText = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString() ?: ""
                        pasteError = null
                    }) { Text("Paste from clipboard") }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (XrayServer.parse(pasteText) == null) pasteError = "That is not a valid vless:// or vmess:// link"
                    else { addLink(pasteText); pasteOpen = false; screen = Screen.Main }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { pasteOpen = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun MainScreen(
    brand: String,
    serverName: String,
    serverHint: String,
    connected: Boolean,
    busy: Boolean,
    status: String,
    onChip: () -> Unit,
    onCircle: () -> Unit,
    onSettings: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 44.dp, bottom = 26.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(brand, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Blue, modifier = Modifier.weight(1f))
            Box(Modifier.size(42.dp).clip(CircleShape).background(Tint).clickable(onClick = onSettings), contentAlignment = Alignment.Center) {
                Text("\u2699", fontSize = 20.sp, color = Blue)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Tint)
                .clickable(onClick = onChip).padding(horizontal = 20.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(if (connected) androidx.compose.ui.graphics.Color(0xFF2FBF71) else androidx.compose.ui.graphics.Color(0xFFC3D2E8)))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(serverName, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(serverHint, fontSize = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("\u203A", fontSize = 26.sp, color = Blue)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                if (connected) "Connected" else if (busy) "Connecting..." else "Not connected",
                fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Ink,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    connected -> "Your connection is private"
                    busy -> "Just a moment"
                    status.isNotBlank() -> status
                    else -> "Tap the button to connect"
                },
                fontSize = 16.sp, color = Muted,
            )
            Spacer(Modifier.height(28.dp))
            Box(Modifier.size(250.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(0xFFEEF4FE)), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(230.dp).clip(CircleShape)
                        .background(if (connected) Blue else androidx.compose.ui.graphics.Color.White)
                        .clickable(enabled = !busy, onClick = onCircle),
                    contentAlignment = Alignment.Center,
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(56.dp), color = Blue, strokeWidth = 6.dp)
                    else PowerGlyph(if (connected) androidx.compose.ui.graphics.Color.White else Blue)
                }
            }
        }
        Text(
            "Your data is never recorded or tracked",
            modifier = Modifier.fillMaxWidth(), fontSize = 13.sp, color = Faint,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
private fun PowerGlyph(color: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.Canvas(Modifier.size(72.dp)) {
        val w = 8.dp.toPx()
        drawArc(
            color = color, startAngle = -62f, sweepAngle = 304f, useCenter = false,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w, cap = androidx.compose.ui.graphics.StrokeCap.Round),
            topLeft = androidx.compose.ui.geometry.Offset(w / 2, w / 2),
            size = androidx.compose.ui.geometry.Size(size.width - w, size.height - w),
        )
        drawLine(
            color = color,
            start = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * 0.04f),
            end = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * 0.44f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun Scrim(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0x330F1F3A))
            .clickable(interactionSource = interaction, indication = null, onClick = onDismiss),
    ) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(androidx.compose.ui.graphics.Color.White)
                .clickable(interactionSource = interaction, indication = null) { }
                .padding(top = 18.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(width = 54.dp, height = 5.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(0xFFDCE4F0)))
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
private fun ServerRow(name: String, note: String, selectedNow: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (selectedNow) androidx.compose.ui.graphics.Color(0xFFEBF2FE) else Tint)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape)
                .background(if (selectedNow) Blue else androidx.compose.ui.graphics.Color.Transparent)
                .then(if (selectedNow) Modifier else Modifier.background(androidx.compose.ui.graphics.Color(0xFFC6D2E4))),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(note, fontSize = 13.sp, color = Muted)
        }
    }
}

@Composable
private fun ActionRow(icon: String, label: String, note: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(androidx.compose.ui.graphics.Color(0xFFE9F1FE)),
            contentAlignment = Alignment.Center,
        ) { Text(icon, fontSize = 20.sp, color = Blue, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(16.dp))
        Column {
            Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Blue)
            if (note != null) Text(note, fontSize = 13.sp, color = Muted)
        }
    }
}

@Composable
private fun SheetButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(18.dp)).background(Tint).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Blue) }
}

@Composable
private fun ShareScreen(server: XrayServer, onBack: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val link = server.toLink()
    val qr = remember(link) { qrBitmap(link, 900) }
    Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.White).padding(horizontal = 22.dp).padding(top = 40.dp, bottom = 26.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Vpnify", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Blue, modifier = Modifier.weight(1f))
            Box(Modifier.size(44.dp).clip(CircleShape).background(Tint).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Text("\u2039", fontSize = 26.sp, color = Blue, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(server.name, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Share code", fontSize = 15.sp, color = Muted)
            Spacer(Modifier.height(16.dp))
            if (qr != null) Image(
                qr.asImageBitmap(), contentDescription = "QR code for this server",
                modifier = Modifier.size(268.dp).clip(RoundedCornerShape(16.dp)),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Scan this with the other phone's camera, or screenshot it and send it.",
                fontSize = 14.sp, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Anyone with this code can use your server, so only share it with someone you trust.",
                fontSize = 13.sp, color = Faint, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        Spacer(Modifier.weight(1f))
        SheetPrimary("Share server") {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, link)
            }
            context.startActivity(Intent.createChooser(send, "Share server"))
        }
        Spacer(Modifier.height(10.dp))
        SheetButton("Copy link") {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Vpnify server", link))
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text("Edit this server", color = Muted, fontSize = 14.sp) }
    }
}

@Composable
private fun SheetPrimary(label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(20.dp)).background(Blue).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White) }
}

private fun qrBitmap(text: String, size: Int): Bitmap? = try {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    for (x in 0 until matrix.width) for (y in 0 until matrix.height)
        bmp.setPixel(x, y, if (matrix[x, y]) AColor.BLACK else AColor.WHITE)
    bmp
} catch (_: Throwable) { null }

