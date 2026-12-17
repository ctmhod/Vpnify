package be.mygod.vpnhotspot

import be.mygod.vpnhotspot.xray.XrayController
import be.mygod.vpnhotspot.xray.XrayServer
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * What the pre-connect check is allowed to try, without a phone.
 *
 * Mahmoud's rule: the app never presents itself to the server as anything but what he saved. No other ALPN, no other
 * fingerprint, no other multiplexing — not even for one session, and nothing is ever written back to the saved link.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackgroundCheckTest {

    private fun ws(mux: Boolean = true) = XrayServer(
        protocol = "vless", name = "test", host = "example.com", port = 443,
        id = "11111111-2222-3333-4444-555555555555",
        network = "ws", security = "tls", sni = "example.com", wsHost = "example.com",
        path = "/x", mux = mux,
    )

    @Test
    fun nothingButTheSavedSettingsIsEverTried() {
        assertEquals(listOf("as saved"), XrayController.candidates(ws()).map { it.first })
        assertEquals(listOf("as saved"), XrayController.candidates(ws(mux = false)).map { it.first })
        assertEquals("the candidate is the link itself, untouched",
            ws().toLink(), XrayController.candidates(ws()).single().second.toLink())
    }

    @Test
    fun aPlainServerIsTriedOnceToo() {
        val plain = ws().copy(network = "tcp", security = "reality", mux = false)
        assertEquals(1, XrayController.candidates(plain).size)
    }
}
