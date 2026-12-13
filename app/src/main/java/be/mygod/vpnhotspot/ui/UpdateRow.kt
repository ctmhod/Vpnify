package be.mygod.vpnhotspot.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** The Settings row. All of the update work lives in AppUpdate.kt, copied from Stationify. */
@Composable
fun UpdateRow() {
    val context = LocalContext.current
    ListRow(
        kind = Glyph.Download,
        title = "Check updates",
        subtitle = "Look for a newer version and install it",
        onClick = { AppUpdate.check(context) },
    )
}
