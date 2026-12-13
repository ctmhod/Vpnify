package be.mygod.vpnhotspot.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import be.mygod.vpnhotspot.ui.theme.isDarkTheme

// One palette for the whole app, and it follows the theme: Auto, Light or Dark from Settings.
// Every screen reads these, so no screen can drift away from the main one or stay white in dark mode.
internal val Background: Color @Composable get() = if (isDarkTheme()) Color(0xFF0E1116) else Color.White
internal val Blue: Color @Composable get() = if (isDarkTheme()) Color(0xFF5B9CFF) else Color(0xFF1F6FEB)
internal val Ink: Color @Composable get() = if (isDarkTheme()) Color(0xFFE9EEF6) else Color(0xFF0F1F3A)
internal val Muted: Color @Composable get() = if (isDarkTheme()) Color(0xFF9AA7B8) else Color(0xFF6B7A93)
/** Destructive actions only: the bin on a server row, the Delete button in its confirmation. */
internal val Danger: Color @Composable get() = if (isDarkTheme()) Color(0xFFFF6B5E) else Color(0xFFD93025)
internal val Faint: Color @Composable get() = if (isDarkTheme()) Color(0xFF74839A) else Color(0xFF96A3B8)
internal val Tint: Color @Composable get() = if (isDarkTheme()) Color(0xFF171C24) else Color(0xFFF3F8FF)
internal val TintLine: Color @Composable get() = if (isDarkTheme()) Color(0xFF2A3441) else Color(0xFFE1ECFC)
internal val Tile: Color @Composable get() = if (isDarkTheme()) Color(0xFF1C2430) else Color(0xFFE9F1FE)
internal val Green = Color(0xFF2FBF71)
/** A row or field that is currently chosen. */
internal val Select: Color @Composable get() = if (isDarkTheme()) Color(0xFF1D2A3D) else Color(0xFFEBF2FE)
/** The soft red behind a field that has an error. */
internal val ErrorTint: Color @Composable get() = if (isDarkTheme()) Color(0xFF3A1D1B) else Color(0xFFFDECEA)
internal val Hair: Color @Composable get() = if (isDarkTheme()) Color(0xFF232A34) else Color(0xFFE8EEF7)

/** Line icons drawn by hand, so every screen uses the same set and the same stroke. */
enum class Glyph { Qr, Link, Copy, Theme, Download, Code, Flag, Mail, Info, Shield, Bolt, Share, Power, Palette }

@Composable
internal fun LineIcon(kind: Glyph, tint: Color = Blue, size: Dp = 24.dp, stroke: Dp = 1.8.dp) {
    Canvas(Modifier.size(size)) {
        val w = stroke.toPx()
        val s = this.size.width
        val pad = w
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, Offset(x1, y1), Offset(x2, y2), w, StrokeCap.Round)
        fun rect(x: Float, y: Float, rw: Float, rh: Float, radius: Float = 3f) =
            drawRoundRect(tint, Offset(x, y), Size(rw, rh), androidx.compose.ui.geometry.CornerRadius(radius, radius), style = Stroke(w))
        when (kind) {
            Glyph.Qr -> {
                val b = s * 0.30f
                rect(pad, pad, b, b, 2f); rect(s - pad - b, pad, b, b, 2f); rect(pad, s - pad - b, b, b, 2f)
                drawRect(tint, Offset(s * 0.62f, s * 0.62f), Size(s * 0.20f, s * 0.20f))
            }
            Glyph.Link -> {
                val r = s * 0.26f
                drawRoundRect(tint, Offset(s * 0.06f, s * 0.34f), Size(s * 0.44f, r), androidx.compose.ui.geometry.CornerRadius(r / 2, r / 2), style = Stroke(w))
                drawRoundRect(tint, Offset(s * 0.50f, s * 0.34f), Size(s * 0.44f, r), androidx.compose.ui.geometry.CornerRadius(r / 2, r / 2), style = Stroke(w))
            }
            Glyph.Copy -> {
                rect(s * 0.16f, s * 0.16f, s * 0.50f, s * 0.50f, 3f)
                rect(s * 0.34f, s * 0.34f, s * 0.50f, s * 0.50f, 3f)
            }
            Glyph.Theme -> {
                drawCircle(tint, radius = s * 0.34f, style = Stroke(w))
                val p = Path().apply {
                    moveTo(s * 0.5f, s * 0.16f); lineTo(s * 0.5f, s * 0.84f); close()
                }
                drawPath(p, tint)
            }
            Glyph.Download -> {
                line(s * 0.5f, s * 0.12f, s * 0.5f, s * 0.62f)
                line(s * 0.5f, s * 0.62f, s * 0.30f, s * 0.42f)
                line(s * 0.5f, s * 0.62f, s * 0.70f, s * 0.42f)
                line(s * 0.16f, s * 0.84f, s * 0.84f, s * 0.84f)
            }
            Glyph.Code -> {
                line(s * 0.38f, s * 0.28f, s * 0.14f, s * 0.5f)
                line(s * 0.14f, s * 0.5f, s * 0.38f, s * 0.72f)
                line(s * 0.62f, s * 0.28f, s * 0.86f, s * 0.5f)
                line(s * 0.86f, s * 0.5f, s * 0.62f, s * 0.72f)
            }
            Glyph.Flag -> {
                line(s * 0.26f, s * 0.12f, s * 0.26f, s * 0.88f)
                val p = Path().apply {
                    moveTo(s * 0.26f, s * 0.16f); lineTo(s * 0.82f, s * 0.30f); lineTo(s * 0.26f, s * 0.46f); close()
                }
                drawPath(p, tint, style = Stroke(w))
            }
            Glyph.Mail -> {
                rect(s * 0.10f, s * 0.24f, s * 0.80f, s * 0.52f, 4f)
                line(s * 0.14f, s * 0.28f, s * 0.5f, s * 0.54f)
                line(s * 0.86f, s * 0.28f, s * 0.5f, s * 0.54f)
            }
            Glyph.Info -> {
                drawCircle(tint, radius = s * 0.36f, style = Stroke(w))
                line(s * 0.5f, s * 0.44f, s * 0.5f, s * 0.68f)
                drawCircle(tint, radius = w * 0.6f, center = Offset(s * 0.5f, s * 0.32f))
            }
            Glyph.Bolt -> {
                val p = Path().apply {
                    moveTo(s * 0.56f, s * 0.10f); lineTo(s * 0.28f, s * 0.54f); lineTo(s * 0.47f, s * 0.54f)
                    lineTo(s * 0.42f, s * 0.90f); lineTo(s * 0.72f, s * 0.44f); lineTo(s * 0.52f, s * 0.44f); close()
                }
                drawPath(p, tint)
            }
            Glyph.Share -> {
                // The standard Android share mark: one node on the right joined to two on the left.
                val r = s * 0.10f
                val top = Offset(s * 0.78f, s * 0.22f)
                val mid = Offset(s * 0.22f, s * 0.50f)
                val bot = Offset(s * 0.78f, s * 0.78f)
                line(mid.x, mid.y, top.x, top.y)
                line(mid.x, mid.y, bot.x, bot.y)
                drawCircle(tint, radius = r, center = top, style = Stroke(w))
                drawCircle(tint, radius = r, center = bot, style = Stroke(w))
                drawCircle(tint, radius = r, center = mid, style = Stroke(w))
            }
            Glyph.Power -> {
                // The power mark: a ring open at the top with the bar through it.
                drawArc(tint, 300f, 300f, false,
                    topLeft = Offset(pad, pad * 1.7f), size = Size(s - pad * 2, s - pad * 2),
                    style = Stroke(w, cap = StrokeCap.Round))
                line(s * 0.5f, s * 0.10f, s * 0.5f, s * 0.46f)
            }
            Glyph.Palette -> {
                // An artist's palette: an open ring with paint dots inside.
                drawArc(tint, 40f, 300f, false,
                    topLeft = Offset(pad, pad), size = Size(s - pad * 2, s - pad * 2),
                    style = Stroke(w, cap = StrokeCap.Round))
                drawCircle(tint, radius = s * 0.055f, center = Offset(s * 0.36f, s * 0.34f))
                drawCircle(tint, radius = s * 0.055f, center = Offset(s * 0.58f, s * 0.29f))
                drawCircle(tint, radius = s * 0.055f, center = Offset(s * 0.67f, s * 0.52f))
            }
            Glyph.Shield -> {
                val p = Path().apply {
                    moveTo(s * 0.5f, s * 0.10f); lineTo(s * 0.84f, s * 0.24f)
                    lineTo(s * 0.84f, s * 0.52f)
                    cubicTo(s * 0.84f, s * 0.74f, s * 0.66f, s * 0.86f, s * 0.5f, s * 0.90f)
                    cubicTo(s * 0.34f, s * 0.86f, s * 0.16f, s * 0.74f, s * 0.16f, s * 0.52f)
                    lineTo(s * 0.16f, s * 0.24f); close()
                }
                drawPath(p, tint, style = Stroke(w))
            }
        }
    }
}

/** The header every inner screen uses: a round back button, a big title, an optional line under it. */
@Composable
internal fun ScreenBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 40.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Tint).clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back", tint = Blue, modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.width(14.dp))
            }
            Text(title, fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailing != null) trailing()
        }
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, fontSize = 15.sp, color = Muted, lineHeight = 21.sp)
        }
    }
}

/** A rounded icon tile, the same shape on every row in the app. */
@Composable
internal fun IconTile(kind: Glyph, tint: Color = Blue, background: Color = Tile, size: Dp = 46.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(15.dp)).background(background), contentAlignment = Alignment.Center) {
        LineIcon(kind, tint, 23.dp)
    }
}

/** One tappable row: icon tile, bold title, grey subtitle, optional trailing content. */
@Composable
internal fun ListRow(
    kind: Glyph?,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 22.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (kind != null) {
            IconTile(kind)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, fontSize = 14.sp, color = Muted, lineHeight = 19.sp)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
internal fun HairLine(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp).height(1.dp).background(Hair))
}

@Composable
internal fun PrimaryButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(58.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (enabled) Blue else TintLine)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (enabled) Color.White else Faint) }
}

@Composable
internal fun GhostButton(label: String, kind: Glyph? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(20.dp)).background(Tint).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (kind != null) { LineIcon(kind, Blue, 20.dp); Spacer(Modifier.width(10.dp)) }
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Blue)
    }
}
