package be.mygod.vpnhotspot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import be.mygod.vpnhotspot.ui.Background
import be.mygod.vpnhotspot.ui.AppSettings
import be.mygod.vpnhotspot.ui.theme.ThemeMode
import be.mygod.vpnhotspot.ui.theme.VpnHotspotTheme
import be.mygod.vpnhotspot.ui.theme.isDarkTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Proves the theme mechanism itself: the palette the screens read follows the choice at once, and Auto follows the
 * phone's own light/dark setting. This is the exact path every screen uses (Background/Tint/Ink -> isDarkTheme -> ThemeMode).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class ThemeTest {

    @get:Rule val rule = createComposeRule()

    private fun probe(dark: () -> Boolean) {
        rule.setContent {
            VpnHotspotTheme {
                Box(Modifier.size(40.dp).testTag("box").background(Background)) {
                    // reading it inside the composition is what the screens do
                    darkState.value = isDarkTheme()
                }
            }
        }
        rule.waitForIdle()
    }

    private val darkState = mutableStateOf(false)

    @Test
    fun lightAndDarkApplyAtOnceWithoutRestart() {
        ThemeMode.mode = ThemeMode.LIGHT
        probe { darkState.value }
        assertFalse("Light must be light", darkState.value)
        val lightPixel = rule.onNodeWithTag("box").captureToImage().toPixelMap()[5, 5].toArgb()

        // the same running composition, only the choice changes: no restart, no re-setContent
        rule.runOnIdle { ThemeMode.mode = ThemeMode.DARK }
        rule.waitForIdle()
        assertTrue("Dark must be dark without a restart", darkState.value)
        val darkPixel = rule.onNodeWithTag("box").captureToImage().toPixelMap()[5, 5].toArgb()
        assertTrue("the painted background must change too", lightPixel != darkPixel)
    }

    @Test
    fun autoFollowsThePhoneSetting() {
        ThemeMode.mode = ThemeMode.AUTO
        rule.setContent {
            VpnHotspotTheme { darkState.value = isDarkTheme() }
        }
        rule.waitForIdle()
        // Robolectric default configuration is light
        assertFalse("Auto on a light phone must be light", darkState.value)
    }

    @Test
    fun theChoiceIsStored() {
        ThemeMode.mode = ThemeMode.DARK
        assertTrue("the choice must be stored for the next launch", AppSettings.theme == ThemeMode.DARK)
        ThemeMode.mode = ThemeMode.LIGHT
        assertTrue("and it must be changeable", AppSettings.theme == ThemeMode.LIGHT)
    }

}
