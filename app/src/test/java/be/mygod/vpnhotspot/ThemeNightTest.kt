package be.mygod.vpnhotspot

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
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

/** Auto must read the phone's own setting: dark phone -> dark app, light phone -> light app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "night")
class ThemeNightTest {

    @get:Rule val rule = createComposeRule()
    private val dark = mutableStateOf(false)

    @Test
    fun autoOnADarkPhoneIsDark() {
        ThemeMode.mode = ThemeMode.AUTO
        rule.setContent { VpnHotspotTheme { dark.value = isDarkTheme() } }
        rule.waitForIdle()
        assertTrue("Auto on a dark phone must be dark", dark.value)
    }

    @Test
    fun lightStillOverridesADarkPhone() {
        ThemeMode.mode = ThemeMode.LIGHT
        rule.setContent { VpnHotspotTheme { dark.value = isDarkTheme() } }
        rule.waitForIdle()
        assertFalse("Light must win over a dark phone", dark.value)
    }
}
