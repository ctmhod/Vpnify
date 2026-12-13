package be.mygod.vpnhotspot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import be.mygod.vpnhotspot.ui.VpnScreen
import be.mygod.vpnhotspot.ui.theme.VpnHotspotTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            // The system bars follow the app's own theme, not the phone's: the icons flip the moment the choice changes,
            // so nothing outside Compose keeps a stale colour when Light or Dark is picked.
            val dark = be.mygod.vpnhotspot.ui.theme.isDarkTheme()
            LaunchedEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                          else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
            }
            VpnHotspotTheme { VpnScreen(); be.mygod.vpnhotspot.ui.AppUpdateHost() }
        }
    }
}
