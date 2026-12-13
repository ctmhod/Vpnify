package be.mygod.vpnhotspot.ui

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import be.mygod.vpnhotspot.xray.XrayServer

@Composable
private fun FieldLabel(text: String) {
    Text(text, fontSize = 12.sp, color = Muted, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
}

@Composable
private fun Pick(label: String, value: String, options: List<String>, emptyLabel: String = "none",
                 mod: Modifier = Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(mod) {
        FieldLabel(label)
        Box {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Tint)
                    .clickable { open = true }.padding(horizontal = 14.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(value.ifEmpty { emptyLabel }, fontSize = 16.sp, color = Ink, modifier = Modifier.weight(1f))
                Text("\u25BE", fontSize = 13.sp, color = Muted)
            }
            Box(Modifier.matchParentSize().semantics { contentDescription = "$label: ${value.ifEmpty { emptyLabel }}" })
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(o.ifEmpty { emptyLabel }) }, onClick = { onPick(o); open = false }) }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = Faint,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 4.dp, top = 16.dp, bottom = 2.dp),
    )
}

/** Edit screen for one saved server. Saving the server in use reconnects the VPN with the new settings. */
@Composable
fun ServerEditor(start: XrayServer, inUse: Boolean, onClose: () -> Unit, onSave: (XrayServer) -> Unit, isNew: Boolean = false) {
    var s by remember { mutableStateOf(start) }
    var port by remember { mutableStateOf(start.port.toString()) }
    var error by remember { mutableStateOf<String?>(null) }
    @Composable fun field(label: String, v: String, set: (String) -> Unit, mod: Modifier = Modifier.fillMaxWidth()) =
        Column(mod) {
            FieldLabel(label)
            androidx.compose.foundation.text.BasicTextField(
                value = v,
                onValueChange = set,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, color = Ink),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Tint)
                    .padding(horizontal = 14.dp, vertical = 16.dp),
            )
        }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Close", fontSize = 16.sp, color = Muted,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClose).padding(8.dp))
                    Text(
                        if (isNew) "Add server by hand" else "Edit server (${s.protocol})",
                        Modifier.weight(1f),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        textAlign = TextAlign.Center,
                    )
                    Box(
                        Modifier.clip(RoundedCornerShape(14.dp)).background(Blue).clickable {
                        val p = port.trim().toIntOrNull()
                        val msg = when {
                            s.host.isBlank() -> "Address is empty"
                            p == null || p !in 1..65535 -> "Port must be 1 to 65535"
                            s.id.isBlank() -> "User ID is empty"
                            else -> null
                        }
                        if (msg != null) { error = msg; return@clickable }
                        val out = s.copy(port = p!!, host = s.host.trim(), hostName = "", id = s.id.trim(), name = s.name.ifBlank { s.host })
                        if (XrayServer.parse(out.toLink()) == null) error = "These values do not make a valid link" else onSave(out)
                    }.padding(horizontal = 18.dp, vertical = 10.dp),
                    ) { Text("Save", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White) }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(top = 8.dp, bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (inUse) Text("This server is connected. Saving applies the changes and reconnects the VPN.", style = MaterialTheme.typography.bodySmall)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (isNew) Pick("Protocol", s.protocol, listOf("vless", "vmess")) { s = s.copy(protocol = it) }
                    SectionHeader("SERVER")
                    field("Remarks", s.name, { s = s.copy(name = it) })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        field("Address", s.host, { s = s.copy(host = it) }, Modifier.weight(2f))
                        field("Port", port, { port = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f))
                    }
                    field("User ID", s.id, { s = s.copy(id = it) })
                    if (s.protocol == "vmess") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pick("Encrypt method", s.vmessCipher, listOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero"), mod = Modifier.weight(1f)) { s = s.copy(vmessCipher = it) }
                        field("Alter ID", s.alterId.toString(), { s = s.copy(alterId = it.filter(Char::isDigit).take(4).toIntOrNull() ?: 0) }, Modifier.weight(1f))
                    }
                    SectionHeader("TRANSPORT")
                    if (s.protocol != "vmess") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pick("Flow", s.flow, listOf("", "xtls-rprx-vision"), mod = Modifier.weight(1f)) { s = s.copy(flow = it) }
                        Pick("Transfer protocol", s.network, listOf("tcp", "ws", "grpc", "httpupgrade", "xhttp"), mod = Modifier.weight(1f)) { s = s.copy(network = it) }
                    } else Pick("Transfer protocol", s.network, listOf("tcp", "ws", "grpc", "httpupgrade", "xhttp")) { s = s.copy(network = it) }
                    val hasHost = s.network in listOf("ws", "httpupgrade", "xhttp")
                    if (hasHost || s.network != "tcp") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hasHost) field("Host", s.wsHost, { s = s.copy(wsHost = it) }, Modifier.weight(1f))
                        field(if (s.network == "grpc") "Service name" else "Path", s.path, { s = s.copy(path = it) }, Modifier.weight(1f))
                    }
                    SectionHeader("SECURITY")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pick("TLS type", s.security, listOf("none", "tls", "reality"), mod = Modifier.weight(1f)) { s = s.copy(security = it) }
                        if (s.security != "none") Pick("Fingerprint", s.fingerprint,
                            listOf("", "go", "chrome", "firefox", "safari", "ios", "android", "edge", "random", "randomized"),
                            emptyLabel = "default", mod = Modifier.weight(1f)) { s = s.copy(fingerprint = it) }
                    }
                    if (s.security != "none") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        field("SNI", s.sni, { s = s.copy(sni = it) }, Modifier.weight(1f))
                        Pick("Alpn", s.alpn, listOf("", "h2", "http/1.1", "h2,http/1.1"),
                            emptyLabel = "default", mod = Modifier.weight(1f)) { s = s.copy(alpn = it) }
                    }
                    if (s.security == "reality") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        field("Public key", s.publicKey, { s = s.copy(publicKey = it) }, Modifier.weight(1f))
                        field("Short ID", s.shortId, { s = s.copy(shortId = it) }, Modifier.weight(1f))
                    }
                    Row(Modifier.clickable { s = s.copy(mux = !s.mux) }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = s.mux, onCheckedChange = null)
                        Text("Multiplexing (Mux)")
                    }
                    Text("Leave SNI and Host empty to use the server address. Values you type here are used exactly as written.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
