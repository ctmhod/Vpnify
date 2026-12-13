package be.mygod.vpnhotspot.ui

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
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

/** One shape and one height for every field on this screen, so rows line up whatever they hold. */
private val FieldShape = RoundedCornerShape(18.dp)
private val FieldMinHeight = 52.dp

@Composable
private fun FieldLabel(text: String) {
    Text(text, fontSize = 12.sp, color = Muted, fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(start = 4.dp, bottom = 7.dp))
}

/** A field box: tinted, 18dp corners, 52dp tall, value vertically centred. */
@Composable
private fun FieldBox(mod: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        mod.fillMaxWidth().heightIn(min = FieldMinHeight).clip(FieldShape).background(Tint)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        contentAlignment = Alignment.CenterStart,
        content = content,
    )
}

@Composable
private fun Pick(label: String, value: String, options: List<String>, emptyLabel: String = "none",
                 mod: Modifier = Modifier, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(mod) {
        FieldLabel(label)
        Box {
            FieldBox(Modifier.clip(FieldShape).clickable { open = true }) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(value.ifEmpty { emptyLabel }, fontSize = 16.sp, color = Ink, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Text("\u25BE", fontSize = 13.sp, color = Muted)
                }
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
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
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
            // One line, always: while typing the field scrolls sideways, and when it is not being edited a long value ends
            // in an ellipsis so it is obvious there is more. Nothing can wrap into a second line inside the fixed height.
            var editing by remember { mutableStateOf(false) }
            BasicTextField(
                value = v,
                onValueChange = set,
                singleLine = true,
                textStyle = TextStyle(fontSize = 16.sp, color = Ink),
                cursorBrush = SolidColor(Blue),
                modifier = Modifier.fillMaxWidth().heightIn(min = FieldMinHeight).clip(FieldShape).background(Tint)
                    .onFocusChanged { editing = it.isFocused },
                decorationBox = { inner -> Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
                    contentAlignment = Alignment.CenterStart) {
                    if (editing) inner() else Text(v, fontSize = 16.sp, color = Ink, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, softWrap = false)
                } },
            )
        }
    fun save() {
        val p = port.trim().toIntOrNull()
        val msg = when {
            s.host.isBlank() -> "Address is empty"
            p == null || p !in 1..65535 -> "Port must be 1 to 65535"
            s.id.isBlank() -> "User ID is empty"
            else -> null
        }
        if (msg != null) { error = msg; return }
        val out = s.copy(port = p!!, host = s.host.trim(), hostName = "", id = s.id.trim(), name = s.name.ifBlank { s.host })
        if (XrayServer.parse(out.toLink()) == null) error = "These values do not make a valid link" else onSave(out)
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                // The same bar as Settings: tinted round back button, bold title, 22dp side padding.
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 40.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(Tint).clickable(onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = Blue, modifier = Modifier.size(22.dp)) }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        if (isNew) "Add server by hand" else "Edit server (${s.protocol})",
                        Modifier.weight(1f),
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                    )
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp).padding(top = 4.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (inUse) Box(Modifier.fillMaxWidth().clip(FieldShape).background(Tint).padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("This server is connected. Saving applies the changes and reconnects the VPN.", fontSize = 13.sp, color = Muted, lineHeight = 19.sp)
                    }
                    error?.let { Box(Modifier.fillMaxWidth().clip(FieldShape).background(androidx.compose.ui.graphics.Color(0xFFFDECEA)).padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(it, fontSize = 13.sp, color = androidx.compose.ui.graphics.Color(0xFFB3261E), lineHeight = 19.sp)
                    } }
                    if (isNew) Pick("Protocol", s.protocol, listOf("vless", "vmess")) { s = s.copy(protocol = it) }
                    SectionHeader("SERVER")
                    field("Remarks", s.name, { s = s.copy(name = it) })
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        field("Address", s.host, { s = s.copy(host = it) }, Modifier.weight(2f))
                        field("Port", port, { port = it.filter(Char::isDigit).take(5) }, Modifier.weight(1f))
                    }
                    field("User ID", s.id, { s = s.copy(id = it) })
                    if (s.protocol == "vmess") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pick("Encrypt method", s.vmessCipher, listOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero"), mod = Modifier.weight(1f)) { s = s.copy(vmessCipher = it) }
                        field("Alter ID", s.alterId.toString(), { s = s.copy(alterId = it.filter(Char::isDigit).take(4).toIntOrNull() ?: 0) }, Modifier.weight(1f))
                    }
                    SectionHeader("TRANSPORT")
                    if (s.protocol != "vmess") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pick("Flow", s.flow, listOf("", "xtls-rprx-vision"), mod = Modifier.weight(1f)) { s = s.copy(flow = it) }
                        Pick("Transfer protocol", s.network, listOf("tcp", "ws", "grpc", "httpupgrade", "xhttp"), mod = Modifier.weight(1f)) { s = s.copy(network = it) }
                    } else Pick("Transfer protocol", s.network, listOf("tcp", "ws", "grpc", "httpupgrade", "xhttp")) { s = s.copy(network = it) }
                    val hasHost = s.network in listOf("ws", "httpupgrade", "xhttp")
                    if (hasHost || s.network != "tcp") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (hasHost) field("Host", s.wsHost, { s = s.copy(wsHost = it) }, Modifier.weight(1f))
                        field(if (s.network == "grpc") "Service name" else "Path", s.path, { s = s.copy(path = it) }, Modifier.weight(1f))
                    }
                    SectionHeader("SECURITY")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pick("TLS type", s.security, listOf("none", "tls", "reality"), mod = Modifier.weight(1f)) { s = s.copy(security = it) }
                        if (s.security != "none") Pick("Fingerprint", s.fingerprint,
                            listOf("", "go", "chrome", "firefox", "safari", "ios", "android", "edge", "random", "randomized"),
                            emptyLabel = "default", mod = Modifier.weight(1f)) { s = s.copy(fingerprint = it) }
                    }
                    if (s.security != "none") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        field("SNI", s.sni, { s = s.copy(sni = it) }, Modifier.weight(1f))
                        Pick("Alpn", s.alpn, listOf("", "h2", "http/1.1", "h2,http/1.1"),
                            emptyLabel = "default", mod = Modifier.weight(1f)) { s = s.copy(alpn = it) }
                    }
                    if (s.security == "reality") Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        field("Public key", s.publicKey, { s = s.copy(publicKey = it) }, Modifier.weight(1f))
                        field("Short ID", s.shortId, { s = s.copy(shortId = it) }, Modifier.weight(1f))
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = FieldMinHeight).clip(FieldShape).background(Tint)
                            .clickable { s = s.copy(mux = !s.mux) }.padding(start = 6.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = s.mux, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = Blue, uncheckedColor = Faint))
                        Spacer(Modifier.width(6.dp))
                        Text("Multiplexing (Mux)", fontSize = 16.sp, color = Ink)
                    }
                    Text("Leave SNI and Host empty to use the server address. Values you type here are used exactly as written.",
                        fontSize = 12.sp, color = Muted, lineHeight = 18.sp, modifier = Modifier.padding(start = 4.dp))
                }
                // The save action sits at the bottom, full width and 58dp tall, like every primary button in the app.
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 18.dp, top = 4.dp)) {
                    PrimaryButton("Save", onClick = { save() })
                }
            }
        }
    }
}
