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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
    var confirmDelete by remember { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
    var pasteOpen by remember { mutableStateOf(false) }
    var testOpen by remember { mutableStateOf(false) }
    var pingText by remember { mutableStateOf("") }
    var pinging by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }
    var pasteError by remember { mutableStateOf<String?>(null) }
    val connected by VpnEngine.connected.collectAsState()
    val busy by VpnEngine.busy.collectAsState()
    val engineStatus by VpnEngine.status.collectAsState()
    val pendingFix by VpnEngine.pendingFix.collectAsState()

    var pendingServer by remember { mutableStateOf<XrayServer?>(null) }
    var permFlow by remember { mutableStateOf(false) }
    var permTick by remember { mutableIntStateOf(0) }
    var askedBattery by remember { mutableStateOf(false) }
    var vpnGranted by remember { mutableStateOf(false) }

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
    /** Removes one server. If it was the one in use, the VPN is stopped and the first remaining server takes over. */
    fun deleteLink(index: Int) {
        if (index !in links.indices) return
        val wasInUse = index == selected
        val list = links.toMutableList().also { it.removeAt(index) }
        if (editing == index) editing = null
        if (wasInUse && connected) scope.launch { VpnEngine.disconnect() }
        val pick = when {
            list.isEmpty() -> 0
            wasInUse -> 0
            index < selected -> selected - 1
            else -> selected
        }
        save(list, pick)
    }
    fun addLink(link: String) {
        if (XrayServer.parse(link) == null) return
        val list = (links + link.trim()).distinct()
        save(list, list.indexOf(link.trim()))
    }

    val doConnect: (XrayServer) -> Unit = { server ->
        scope.launch { VpnEngine.connect(server) }
    }
    val batteryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { permTick++ }
    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            vpnGranted = true
            permTick++
        } else {
            permFlow = false
            VpnEngine.setStatus("Android needs the VPN permission before Vpnify can connect.")
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) screen = Screen.Scan else VpnEngine.setStatus("Camera permission is needed to scan a code.")
    }

    LaunchedEffect(permFlow, permTick) {
        if (!permFlow) return@LaunchedEffect
        val server = pendingServer
        if (server == null) { permFlow = false; return@LaunchedEffect }
        // 1. The VPN permission first.
        if (!vpnGranted) {
            val ask = try { PhoneVpn.consentIntent(context) } catch (_: Throwable) { null }
            if (ask != null) {
                try { vpnLauncher.launch(ask) } catch (e: Throwable) {
                    XrayController.appendLog("VPN consent: ${e.javaClass.simpleName}")
                    VpnEngine.setStatus("Could not open the VPN permission screen. Try again.")
                    permFlow = false
                }
                return@LaunchedEffect
            }
            vpnGranted = true
        }
        // 2. Then the battery exemption.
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
        permFlow = false
        doConnect(server)
    }
    fun startConnect(server: XrayServer) {
        pendingServer = server
        vpnGranted = false
        askedBattery = false
        permTick++
        permFlow = true
    }

    // Measurement only: sample the phone's traffic while the VPN is up, so a leak outside the tunnel shows up.
    LaunchedEffect(connected) {
        try { if (connected) TrafficWatch.start(context) else TrafficWatch.stop() } catch (e: Throwable) {
            XrayController.appendLog("Traffic sample: ${e.javaClass.simpleName}")
        }
    }
    LaunchedEffect(Unit) {
        // Opening the app must never fail because of this: a broken saved link or a refused intent only means no
        // automatic connect, and the reason goes to the log.
        try {
            if (AppSettings.autoConnect && !VpnEngine.connected.value) {
                val s = XrayController.savedServers().getOrNull(XrayController.selected)
                if (s != null) startConnect(s)
            }
        } catch (e: Throwable) {
            XrayController.appendLog("Auto connect: ${e.javaClass.simpleName} ${e.message}")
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

    Box(Modifier.fillMaxSize().background(Background)) {
        MainScreen(
            brand = "Vpnify",
            serverName = current?.name ?: "No server yet",
            serverHint = if (current == null) "Tap to add your server" else "Tap to choose another server",
            connected = connected,
            busy = busy,
            status = engineStatus,
            fixPending = pendingFix != null,
            onSaveFix = { VpnEngine.keepPendingFix() },
            onDropFix = { VpnEngine.dropPendingFix() },
            onChip = { screen = Screen.Servers },
            onEdit = { if (current != null) editing = selected },
            hasServer = current != null,
            pingText = pingText,
            pinging = pinging,
            onPing = {
                val server = current
                if (server != null && !pinging) {
                    pinging = true
                    pingText = ""
                    scope.launch {
                        pingText = Ping.measure(server)
                        pinging = false
                    }
                }
            },
            onSettings = { screen = Screen.Settings },
            onCircle = {
                if (connected) scope.launch { VpnEngine.disconnect() }
                else {
                    val server = current
                    if (server == null) { screen = Screen.Add } else startConnect(server)
                }
            },
        )
        confirmDelete?.let { index ->
            val victim = servers.getOrNull(index)
            AlertDialog(
                onDismissRequest = { confirmDelete = null },
                title = { Text("Delete server?") },
                text = { Text("${victim?.name ?: "This server"} will be removed from Vpnify. You can add it again by pasting its link.") },
                confirmButton = {
                    TextButton(onClick = { deleteLink(index); confirmDelete = null }) { Text("Delete", color = Danger) }
                },
                dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
            )
        }
        if (screen == Screen.Servers) {
            Scrim(onDismiss = { screen = Screen.Main }) {
                Column(Modifier.padding(bottom = 20.dp)) {
                    ScreenBar(
                        title = "Servers",
                        subtitle = if (servers.isEmpty()) "Add your first server to connect"
                        else "Tap a server to use it, the pencil to edit it",
                    )
                    Spacer(Modifier.height(10.dp))
                    servers.forEachIndexed { i, s ->
                        ServerRow(
                            name = s?.name ?: "Invalid link",
                            note = if (i == selected) "In use" else "Tap to switch",
                            selectedNow = i == selected,
                            onClick = { save(links, i); screen = Screen.Main },
                            onEdit = { editing = i },
                            onDelete = { confirmDelete = i },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    HairLine()
                    Spacer(Modifier.height(4.dp))
                    if (current != null) ListRow(Glyph.Bolt, "Test connection",
                        "Tries the server and says where the problem is", onClick = { testOpen = true })
                    ListRow(Glyph.Qr, "Add a server", "Scan a code or paste a link", onClick = { screen = Screen.Add })
                    // Only when there is a server to share; with none, "Add a server" is the only row.
                    if (current != null) ListRow(Glyph.Link, "Share this server", "QR code, share sheet or copy the link",
                        onClick = { screen = Screen.Share })
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.padding(horizontal = 22.dp)) {
                        GhostButton("Done") { screen = Screen.Main }
                    }
                }
            }
        }
        if (screen == Screen.Add) {
            Scrim(onDismiss = { screen = Screen.Main }) {
                Column(Modifier.padding(bottom = 20.dp)) {
                    ScreenBar(title = "Add a server", subtitle = "Scan the code, or paste the link")
                    Spacer(Modifier.height(10.dp))
                    ListRow(Glyph.Qr, "Scan QR code", "Point the camera at the code", onClick = {
                        // Nothing opens until he picks this row.
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
                            screen = Screen.Scan
                        else cameraLauncher.launch(Manifest.permission.CAMERA)
                    })
                    ListRow(Glyph.Link, "Paste a link", "vless:// or vmess://", onClick = {
                        pasteText = ""
                        pasteError = null
                        pasteOpen = true
                    })
                    Spacer(Modifier.height(14.dp))
                    Column(Modifier.padding(horizontal = 22.dp)) {
                        GhostButton("Cancel") { screen = Screen.Main }
                    }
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
        if (testOpen && current != null) {
            TestSheet(
                server = current,
                onClose = { testOpen = false },
                onApply = { picked ->
                    save(links.map { if (it == current.toLink()) picked.toLink() else it }, selected)
                    testOpen = false
                    if (connected) scope.launch { VpnEngine.disconnect(); VpnEngine.connect(picked) }
                },
            )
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
            containerColor = Background,
            title = { Text("Paste a server link", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Ink) },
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
                }) { Text("Add", color = Blue, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { pasteOpen = false }) { Text("Cancel", color = Muted) } },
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
    onEdit: () -> Unit,
    hasServer: Boolean,
    pingText: String,
    pinging: Boolean,
    onPing: () -> Unit,
    onCircle: () -> Unit,
    onSettings: () -> Unit,
    fixPending: Boolean,
    onSaveFix: () -> Unit,
    onDropFix: () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).padding(top = 44.dp, bottom = 26.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(brand, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Blue, modifier = Modifier.weight(1f))
            Box(Modifier.size(42.dp).clip(CircleShape).background(Tint).clickable(onClick = onSettings), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Blue, modifier = Modifier.size(21.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Tint)
                .clickable(onClick = onChip).padding(horizontal = 20.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(if (connected) Green else TintLine))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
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
                    // While connecting, this line is the real step the app is on, never a placeholder.
                    busy -> status.ifBlank { "Just a moment" }
                    connected && status.isNotBlank() && status != "Connected" -> status
                    connected -> "Your connection is private"
                    status.isNotBlank() -> status
                    else -> "Tap the button to connect"
                },
                fontSize = 16.sp, color = Muted, lineHeight = 22.sp,
            )
            // The saved settings did not work and another setting did. He is told, and nothing is written unless he
            // taps the button himself.
            if (fixPending) {
                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Tint)
                        .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                ) {
                    Text("Connected with a different setting. Keep it?", fontSize = 14.sp, color = Ink, lineHeight = 20.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDropFix) { Text("No", color = Muted) }
                        TextButton(onClick = onSaveFix) { Text("Keep", color = Blue, fontWeight = FontWeight.Bold) }
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            Box(Modifier.size(250.dp).clip(CircleShape).background(Tint), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(230.dp).clip(CircleShape)
                        .background(if (connected) Blue else Background)
                        .clickable(enabled = !busy, onClick = onCircle),
                    contentAlignment = Alignment.Center,
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(56.dp), color = Blue, strokeWidth = 6.dp)
                    else PowerGlyph(if (connected) androidx.compose.ui.graphics.Color.White else Blue)
                }
            }
        }
        if (connected) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onPing).padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (pinging) {
                CircularProgressIndicator(Modifier.size(14.dp), color = Faint, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Measuring...", fontSize = 13.sp, color = Faint)
            } else {
                LineIcon(Glyph.Bolt, Faint, 15.dp, 1.5.dp)
                Spacer(Modifier.width(7.dp))
                Text(pingText.ifBlank { "Test ping" }, fontSize = 13.sp, color = Faint)
            }
        }
        }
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
                .background(Background)
                .clickable(interactionSource = interaction, indication = null) { }
                .padding(top = 18.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(width = 54.dp, height = 5.dp).clip(CircleShape).background(TintLine))
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
private fun ServerRow(name: String, note: String, selectedNow: Boolean, onClick: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(vertical = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selectedNow) Select else Tint)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp).clip(CircleShape)
                .background(if (selectedNow) Blue else Faint),
            contentAlignment = Alignment.Center,
        ) { if (selectedNow) Icon(Icons.Filled.Check, contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(15.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(note, fontSize = 13.sp, color = Muted)
        }
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(Background)
                .clickable(onClick = onEdit),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Edit, contentDescription = "Edit this server", tint = Blue, modifier = Modifier.size(19.dp)) }
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier.size(42.dp).clip(CircleShape).background(Background)
                .clickable(onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Filled.Delete, contentDescription = "Delete this server", tint = Danger, modifier = Modifier.size(19.dp)) }
    }
}

@Composable
private fun ShareScreen(server: XrayServer, onBack: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val link = server.toLink()
    val qr = remember(link) { qrBitmap(link, 900) }
    Column(Modifier.fillMaxSize().background(Background)) {
        ScreenBar(title = server.name, subtitle = "Share code", onBack = onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(30.dp))
            Box(Modifier.clip(RoundedCornerShape(24.dp)).background(Tint).padding(18.dp)) {
                if (qr != null) Image(
                    qr.asImageBitmap(), contentDescription = "QR code for this server",
                    modifier = Modifier.size(262.dp).clip(RoundedCornerShape(14.dp)),
                ) else LineIcon(Glyph.Qr, Faint, 120.dp, 3.dp)
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "Scan this with the other phone's camera, or screenshot it and send it.",
                fontSize = 15.sp, color = Muted, lineHeight = 21.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                LineIcon(Glyph.Shield, Faint, 16.dp, 1.6.dp)
                Spacer(Modifier.width(7.dp))
                Text("Anyone with this code can use your server.", fontSize = 13.sp, color = Faint)
            }
            Spacer(Modifier.height(20.dp))
        }
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Share server") {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, link)
                }
                context.startActivity(Intent.createChooser(send, "Share server"))
            }
            GhostButton("Copy link", Glyph.Copy) {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Vpnify server", link))
            }
        }
    }
}

/**
 * The deep test behind "Test connection": every setting is tried with a real request, and each line is shown the moment
 * it is known. Nothing is saved until the person taps the setting that worked, so a test never changes his server.
 */
@Composable
private fun TestSheet(server: XrayServer, onClose: () -> Unit, onApply: (XrayServer) -> Unit) {
    val lines = remember { mutableStateListOf<String>() }
    val ui = rememberCoroutineScope()
    var running by remember { mutableStateOf(true) }
    var best by remember { mutableStateOf<XrayServer?>(null) }
    var bestLabel by remember { mutableStateOf("") }
    // Leaving the sheet cancels the test: the temporary engine is stopped by connectionTest's own finally block.
    LaunchedEffect(server.toLink()) {
        val out = try {
            XrayController.connectionTest(server) { line -> ui.launch { lines.add(line) } }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            lines.add("The test stopped: ${e.javaClass.simpleName}")
            emptyList()
        }
        val pass = out.filter { it.ok }
        val top = pass.maxByOrNull { it.kbps }
        if (top != null && top.label != XrayController.SAVED_LABEL) {
            best = top.server
            bestLabel = top.label
        }
        running = false
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().background(Background).statusBarsPadding().navigationBarsPadding()) {
                ScreenBar(title = "Test connection", subtitle = server.name, onBack = onClose)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                    lines.forEach { line ->
                        val ok = line.startsWith("  WORKS")
                        val bad = line.startsWith("  FAILS")
                        val result = line.startsWith("Result")
                        Text(
                            line,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = when {
                                ok -> Green
                                bad -> Danger
                                result -> Ink
                                else -> Muted
                            },
                            fontWeight = if (result) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    }
                    if (running) {
                        Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(14.dp), color = Blue, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Trying... this can take a minute", fontSize = 13.sp, color = Faint)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                Column(
                    Modifier.padding(horizontal = 22.dp).padding(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val pick = best
                    if (pick != null) PrimaryButton("Use \"$bestLabel\"") { onApply(pick) }
                    GhostButton(if (running) "Stop" else "Done", onClick = onClose)
                }
            }
        }
    }
}

private fun qrBitmap(text: String, size: Int): Bitmap? = try {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
    for (x in 0 until matrix.width) for (y in 0 until matrix.height)
        bmp.setPixel(x, y, if (matrix[x, y]) AColor.BLACK else AColor.WHITE)
    bmp
} catch (_: Throwable) { null }


/** True for a dotted IPv4 address or anything that looks like an IPv6 address. */
private fun isIpAddress(text: String): Boolean {
    if (text.contains(':')) return text.matches(Regex("^[0-9A-Fa-f:]{2,45}$")) && text.count { it == ':' } >= 2
    val parts = text.split('.')
    if (parts.size != 4) return false
    return parts.all { p -> p.isNotEmpty() && p.length <= 3 && p.all { it.isDigit() } && p.toInt() in 0..255 }
}
