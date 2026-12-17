package be.mygod.vpnhotspot

import be.mygod.vpnhotspot.ui.VpnEngine
import be.mygod.vpnhotspot.xray.XrayController
import be.mygod.vpnhotspot.xray.XrayServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The background check, without a phone: which settings it measures and in what order, and when it is worth switching.
 *
 * The order matters. It is the order the app has always used, and the check must not quietly change which settings are
 * tried or in which order they are tried.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackgroundCheckTest {

    private fun ws() = XrayServer(
        protocol = "vless", name = "test", host = "example.com", port = 443,
        id = "11111111-2222-3333-4444-555555555555",
        network = "ws", security = "tls", sni = "example.com", wsHost = "example.com",
        path = "/x", mux = true,
    )

    @Test
    fun theSettingsAreMeasuredInTheOriginalOrder() {
        val labels = XrayController.candidates(ws()).map { it.first }
        assertEquals(
            listOf(
                "as saved",
                "ALPN http/1.1",
                "multiplexing off",
                "ALPN http/1.1, multiplexing off",
                "fingerprint chrome",
                "fingerprint go",
            ),
            labels,
        )
    }

    @Test
    fun theSameSettingsAreNeverMeasuredTwice() {
        val links = XrayController.candidates(ws()).map { it.second.toLink() }
        assertEquals(links.size, links.distinct().size)
        // with mux already off, "multiplexing off" is the saved link again and must not be measured again
        val noMux = XrayController.candidates(ws().copy(mux = false)).map { it.second.toLink() }
        assertEquals(noMux.size, noMux.distinct().size)
        assertTrue("a plain server needs one measurement only", XrayController.candidates(
            ws().copy(network = "tcp", security = "reality", mux = false)).size == 1)
    }

    @Test
    fun onlyAClearDifferenceIsWorthSwitching() {
        assertTrue("twice as fast is clearly faster", VpnEngine.clearlyFaster(2000, 1000))
        assertTrue("one and a half times is the line", VpnEngine.clearlyFaster(1500, 1000))
        assertFalse("a little faster is not worth a reconnect", VpnEngine.clearlyFaster(1499, 1000))
        assertFalse("no measurement on one side says nothing", VpnEngine.clearlyFaster(0, 1000))
        assertFalse("no measurement on the other side says nothing too", VpnEngine.clearlyFaster(2000, -1))
    }
}
